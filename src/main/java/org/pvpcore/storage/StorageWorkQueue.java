package org.pvpcore.storage;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Kits-storage");
        thread.setDaemon(true);
        return thread;
    });
    private final Logger logger;
    private final long drainTimeoutSeconds;

    public StorageWorkQueue(Logger logger) {
        this(logger, 30);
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
        executor.execute(new QueuedTask<>(future, work, onDiscard));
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

    @Override
    public void close() {
        executor.shutdown();
        try {
            // Every already-submitted write must reach a terminal state before the storage
            // layer closes: either it runs, or its discard handler journals it for recovery.
            if (!executor.awaitTermination(drainTimeoutSeconds, TimeUnit.SECONDS)) {
                List<Runnable> neverStarted = executor.shutdownNow();
                int recovered = 0;
                for (Runnable task : neverStarted) {
                    if (task instanceof QueuedTask<?> queued) {
                        queued.onDiscard().onDiscard();
                        recovered++;
                    }
                }
                logger.warning("Storage work queue did not drain within " + drainTimeoutSeconds
                        + "s: " + neverStarted.size() + " queued operations discarded, "
                        + recovered + " handed to recovery");
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
