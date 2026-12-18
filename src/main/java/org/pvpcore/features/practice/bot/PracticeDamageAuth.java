package org.pvpcore.features.practice.bot;

import java.util.UUID;

/** Pure damage-attribution rule for mannequin bots; bounds checks are computed by the listener. */
public final class PracticeDamageAuth {

    private PracticeDamageAuth() {
    }

    /**
     * @param ownerId            session owner whose attributed damage is always allowed
     * @param attributedPlayerId direct damager if a player, else projectile shooter if a player, else null
     * @param explosiveOwnerId   player credited with the crystal/TNT, or null when unknown
     * @param explosiveInBounds  crystal/TNT-primed damager inside the session arena bounds
     * @param blockExplosionInBounds BLOCK_EXPLOSION cause with the victim inside the arena bounds
     * @param entityExplosionInBounds ENTITY_EXPLOSION cause (e.g. a TNT minecart, which carries no
     *                               player source) inside the session arena bounds
     */
    public static boolean isDamageAllowed(UUID ownerId, UUID attributedPlayerId, UUID explosiveOwnerId,
                                          boolean explosiveInBounds, boolean blockExplosionInBounds,
                                          boolean entityExplosionInBounds) {
        boolean ownerExplosive = explosiveInBounds && ownerId != null && ownerId.equals(explosiveOwnerId);
        return (ownerId != null && ownerId.equals(attributedPlayerId))
                || ownerExplosive || blockExplosionInBounds || entityExplosionInBounds;
    }

    /** LOCAL fallback for the arena-bounds test: true iff the distance is within a non-negative max. */
    public static boolean inLocalRange(double distanceBlocks, double maxDistanceBlocks) {
        return maxDistanceBlocks >= 0 && distanceBlocks <= maxDistanceBlocks;
    }
}
