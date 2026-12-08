package org.pvpcore.storage;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
