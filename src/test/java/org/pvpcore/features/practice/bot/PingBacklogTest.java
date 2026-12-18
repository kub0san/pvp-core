package org.pvpcore.features.practice.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingBacklogTest {

    @Test
    void capDropsInsteadOfQueueingMore() {
        PingBacklog backlog = new PingBacklog();
        for (int i = 0; i < PingBacklog.MAX_PENDING; i++) {
            assertTrue(backlog.tryReserve());
        }
        assertFalse(backlog.tryReserve());
        assertEquals(PingBacklog.MAX_PENDING, backlog.pending());
    }

    @Test
    void aStaleResendNeverTouchesANewSessionsCounter() {
        PingBacklog oldSession = new PingBacklog();
        assertTrue(oldSession.tryReserve());
        PingBacklog newSession = new PingBacklog();
        assertTrue(newSession.tryReserve());

        oldSession.release(); // resend captured before the session restart

        assertEquals(1, newSession.pending());
        assertEquals(0, oldSession.pending());
    }
}
