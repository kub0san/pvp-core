package org.pvpcore.features.practice.bot;

import java.util.concurrent.TimeUnit;

/** Converts simulated ping (ms) into scheduler ticks and keeps delivery monotonic. */
public final class BotReactionScheduler {

    private BotReactionScheduler() {
    }

    /** One tick is 50 ms; any positive ping is at least one tick. */
    public static long delayTicks(int pingMs) {
        if (pingMs <= 0) {
            return 0;
        }
        return (long) Math.ceil(pingMs / 50.0);
    }

    /**
     * Never delivers an older packet after a newer one: the target tick is the
     * maximum of the previous target and now + delay. Lowering ping mid-fight
     * therefore cannot reorder already queued packets.
     */
    public static long nextDeliveryTick(long lastTargetTick, long currentTick, int pingMs) {
        return Math.max(lastTargetTick, currentTick + delayTicks(pingMs));
    }

    static long millisToNanos(int pingMs) {
        return TimeUnit.MILLISECONDS.toNanos(Math.max(0, pingMs));
    }
}
