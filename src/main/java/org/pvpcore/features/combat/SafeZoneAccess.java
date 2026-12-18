package org.pvpcore.features.combat;

/**
 * Pure entry decision for the WorldGuard safe-zone guard. Kept free of WorldGuard types so it
 * can be unit-tested without the optional plugin on the classpath.
 */
final class SafeZoneAccess {

    /** Result of one region query. UNKNOWN means WorldGuard failed and the answer is not known. */
    enum Zone { SAFE, UNSAFE, UNKNOWN }

    private SafeZoneAccess() {
    }

    /**
     * Entry-only rule: a tagged player may stay in or leave a safe zone, but must not enter one.
     * UNKNOWN blocks entry because an unverifiable destination could be a safe zone.
     */
    static boolean blocksEntry(Zone from, Zone to) {
        return from != Zone.SAFE && to != Zone.UNSAFE;
    }
}
