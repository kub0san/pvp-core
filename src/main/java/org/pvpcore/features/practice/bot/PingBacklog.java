package org.pvpcore.features.practice.bot;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * One owner's in-flight delayed-ping backlog. A counter instance belongs to a
 * session: a resend captures its own instance, so a stale resend after a session
 * restart can never decrement the new session's counter. At the cap a packet is
 * dropped instead of being delivered immediately, which would break the
 * monotonic delivery order.
 */
final class PingBacklog {

    static final int MAX_PENDING = 256;

    private final AtomicInteger pending = new AtomicInteger();

    /** Reserves one slot; false at the cap, where the caller must drop the packet. */
    boolean tryReserve() {
        int current;
        do {
            current = pending.get();
            if (current >= MAX_PENDING) {
                return false;
            }
        } while (!pending.compareAndSet(current, current + 1));
        return true;
    }

    void release() {
        pending.decrementAndGet();
    }

    int pending() {
        return pending.get();
    }
}
