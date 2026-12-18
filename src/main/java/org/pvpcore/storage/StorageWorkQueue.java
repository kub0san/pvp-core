package org.pvpcore.storage;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Orders kit writes, deletes and subsequent join reads; drains before storage closes. */
public final class StorageWorkQueue implements AutoCloseable {
    /** Recovery hook for work that was accepted but discarded before it could start. */
    @FunctionalInterface
    public interface DiscardHandler {
        void onDiscard();
    }

    private volatile Thread workerThread;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Kits-storage");
        thread.setDaemon(true);
        workerThread = thread;
        return thread;
    });
    private final Logger logger;
    private final long drainTimeoutSeconds;
    /** False when close() could not prove the worker stopped; callers must not tear down under it. */
    private volatile boolean terminatedSafely = true;

    public StorageWorkQueue(Logger logger) {
        this(logger, 30);
    }

    /** True on the storage worker itself; lets reentrant work run directly instead of deadlocking. */
    public boolean isWorkerThread() {
        return Thread.currentThread() == workerThread;
    }

    StorageWorkQueue(Logger logger, long drainTimeoutSeconds) {
        this.logger = logger;
        this.drainTimeoutSeconds = drainTimeoutSeconds;
    }

    public CompletableFuture<Void> run(Runnable work) {
        return run(work, () -> { });
    }

    /**
     * Queues {@code work}; if the queue is force-closed before it starts,
     * {@code onDiscard} runs so the caller can persist or journal the work another way.
     */
    public CompletableFuture<Void> run(Runnable work, DiscardHandler onDiscard) {
        return supply(() -> { work.run(); return null; }, onDiscard);
    }

    public <T> CompletableFuture<T> supply(Supplier<T> work) {
        return supply(work, () -> { });
    }

    public <T> CompletableFuture<T> supply(Supplier<T> work, DiscardHandler onDiscard) {
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            executor.execute(new QueuedTask<>(future, work, onDiscard));
        } catch (RejectedExecutionException rejected) {
            // The write was accepted by the caller but never queued: same outcome as a
            // never-started task, so the recovery handler still journals it exactly once -
            // and before the future resolves, so the failure never precedes the journal.
            try {
                onDiscard.onDiscard();
            } catch (RuntimeException handlerFailure) {
                logger.log(Level.SEVERE, "Storage recovery handler failed on rejected submission", handlerFailure);
            } finally {
                future.completeExceptionally(rejected);
            }
        }
        return future.whenComplete((value, error) -> {
            if (error == null) return;
            Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null
                    ? error.getCause() : error;
            logger.log(Level.SEVERE, "Storage operation failed: " + cause.getMessage(), cause);
        });
    }

    private record QueuedTask<T>(CompletableFuture<T> future, Supplier<T> work,
                                 DiscardHandler onDiscard) implements Runnable {
        @Override
        public void run() {
            try {
                future.complete(work.get());
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        }
    }

    /**
     * Recovers every task that never started: each future reaches a terminal state and each
     * recovery handler runs at most once, even when one of them throws.
     */
    private void discardRemaining(List<Runnable> neverStarted) {
        int recovered = 0;
        for (Runnable task : neverStarted) {
            if (!(task instanceof QueuedTask<?> queued)) continue;
            // The recovery handler runs before the future resolves, so a caller that sees the
            // failure can rely on the write having been journaled.
            try {
                queued.onDiscard().onDiscard();
                recovered++;
            } catch (RuntimeException handlerFailure) {
                logger.log(Level.SEVERE, "Storage recovery handler failed", handlerFailure);
            } finally {
                queued.future().completeExceptionally(new CancellationException("storage queue shut down"));
            }
        }
        logger.warning("Storage work queue forced shut down: " + neverStarted.size()
                + " queued operations discarded, " + recovered + " handed to recovery");
    }

    @Override
    public void close() {
        executor.shutdown();
        boolean interrupted = false;
        try {
            // Every already-submitted write must reach a terminal state before the storage
            // layer closes: either it runs, or its discard handler journals it for recovery.
            if (!executor.awaitTermination(drainTimeoutSeconds, TimeUnit.SECONDS)) {
                discardRemaining(executor.shutdownNow());
            }
        } catch (InterruptedException e) {
            interrupted = true;
            discardRemaining(executor.shutdownNow());
        }
        // The active worker must be gone before the recovery file is written or SQLite closes,
        // otherwise it could still update failedWrites or touch the connection. The interrupt
        // flag is restored only afterwards, or this wait would abort immediately.
        try {
            if (!executor.awaitTermination(drainTimeoutSeconds, TimeUnit.SECONDS)) {
                terminatedSafely = false;
                logger.severe("Storage worker did not terminate; shutdown is not safe");
            }
        } catch (InterruptedException e) {
            interrupted = true;
            terminatedSafely = false;
            logger.severe("Interrupted while waiting for the storage worker; shutdown is not safe");
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /** True when close() proved the storage worker terminated. */
    public boolean isTerminatedSafely() {
        return terminatedSafely;
    }
}
