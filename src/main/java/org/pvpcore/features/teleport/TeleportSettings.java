package org.pvpcore.features.teleport;

/** Typed, clamped view of teleportation/config.yml. Immutable, so reads never race a reload. */
public record TeleportSettings(
        boolean enabled,
        int requestExpirySeconds,
        int requestCooldownSeconds,
        int warmupSeconds,
        boolean cancelWarmupOnMove,
        int cooldownSeconds,
        boolean respectBedAndAnchor) {

    /** Upper bound for warmup/cooldown style delays so a typo cannot lock a player out for years. */
    public static final int MAX_DELAY_SECONDS = 86_400;
}