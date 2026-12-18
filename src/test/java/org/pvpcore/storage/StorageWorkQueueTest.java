package org.pvpcore.storage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageWorkQueueTest {

    /** Regression for DB2-8: close() must drain queued writes instead of killing them. */
    @Test
    void closeDrainsQueuedWrites() {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"));
        AtomicInteger completed = new AtomicInteger();
        for (int i = 0; i < 15; i++) {
            queue.run(() -> {
                try {
                    Thread.sleep(400);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                completed.incrementAndGet();
            });
        }

        queue.close();

        assertEquals(15, completed.get(), "all queued storage writes must finish before close returns");
    }

    /**
     * Regression for the shutdown data-loss finding: writes that never start before the drain
     * timeout must reach their recovery handler instead of disappearing with the executor queue.
     */
    @Test
    void closeHandsNeverStartedWorkToRecovery() {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"), 1);
        CountDownLatch release = new CountDownLatch(1);
        queue.run(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        AtomicInteger recovered = new AtomicInteger();
        for (int i = 0; i < 3; i++) {
            queue.run(() -> { }, recovered::incrementAndGet);
        }

        queue.close();

        assertEquals(3, recovered.get(),
                "queued writes discarded on forced shutdown must reach their recovery handler");
    }

    @Test
    void interruptedCloseRecoversEveryDiscardedWriteAndCompletesItsFuture() throws Exception {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"), 30);
        CountDownLatch workerStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch workerDone = new CountDownLatch(1);
        queue.run(() -> {
            workerStarted.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                workerDone.countDown();
            }
        });
        workerStarted.await();

        AtomicInteger recovered = new AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean interruptedAfter = new java.util.concurrent.atomic.AtomicBoolean();
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            futures.add(queue.run(() -> { }, recovered::incrementAndGet));
        }

        Thread closer = new Thread(() -> {
            queue.close();
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        });
        closer.start();
        // Deterministic: interrupt only once close() is actually blocked in awaitTermination.
        while (closer.getState() != Thread.State.WAITING && closer.getState() != Thread.State.TIMED_WAITING) {
            Thread.onSpinWait();
        }
        closer.interrupt();
        closer.join(5000);

        assertEquals(3, recovered.get());
        assertTrue(futures.stream().allMatch(CompletableFuture::isDone));
        assertTrue(futures.stream().allMatch(CompletableFuture::isCompletedExceptionally));
        assertTrue(interruptedAfter.get(), "close() must preserve the caller's interrupt status");
        assertEquals(0, workerDone.getCount(), "close() must not return before the worker terminated");
    }

    @Test
    void throwingDiscardHandlerDoesNotStopOtherRecoveryHandlers() throws Exception {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"), 1);
        CountDownLatch release = new CountDownLatch(1);
        queue.run(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        AtomicInteger recovered = new AtomicInteger();
        queue.run(() -> { }, () -> {
            throw new IllegalStateException("boom");
        });
        queue.run(() -> { }, recovered::incrementAndGet);

        queue.close();

        assertEquals(1, recovered.get());
    }

    /** DB2-5: reentrant storage reads must recognise the worker and never queue behind themselves. */
    @Test
    void workerThreadIsIdentifiableForReentrantWork() throws Exception {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"));
        try {
            assertFalse(queue.isWorkerThread(), "the caller is not the storage worker");
            assertTrue(queue.supply(queue::isWorkerThread).get(5, java.util.concurrent.TimeUnit.SECONDS),
                    "work runs on the storage worker");
        } finally {
            queue.close();
        }
    }

    @Test
    void submissionAfterShutdownIsARejectedFailedFutureAndRunsTheDiscardHandler() {
        StorageWorkQueue queue = new StorageWorkQueue(Logger.getLogger("test"));
        queue.close();
        AtomicInteger discarded = new AtomicInteger();
        CompletableFuture<Void> future = queue.run(() -> { }, discarded::incrementAndGet);
        assertTrue(future.isCompletedExceptionally());
        assertEquals(1, discarded.get());
    }
}
