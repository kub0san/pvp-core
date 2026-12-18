package org.pvpcore.mechanic.nospread;

import org.bukkit.util.Vector;

/**
 * Works out the direction a projectile would have had without the random spread.
 *
 * <p>Vanilla keeps the aim direction for every vanilla launch path, so the jitter-free direction
 * can be reconstructed from the shooter's rotation. The one exception is a Multishot crossbow,
 * which fires its extra arrows at a fixed offset either side of the aim; each arrow is snapped to
 * the offset it was fired at instead of onto the crosshair.</p>
 *
 * <p>The reconstruction is only trusted while the vanilla shot is close to one of the candidate
 * directions. That keeps the mechanic from touching projectiles that a plugin launched with a
 * direction of its own (a gun plugin, a custom ability) just because a player is the shooter.</p>
 */
final class AimDirection {

    /**
     * How far the vanilla shot may be from a candidate direction and still be treated as a
     * spread deviation. The random add is at most about 1.7 degrees, so this is generous while
     * staying well clear of any intentional aim.
     */
    static final double SNAP_TOLERANCE_DEGREES = 4.0;

    /** Vanilla Multishot fires the extra arrows 10 degrees per level either side of the aim. */
    static final double MULTISHOT_DEGREES_PER_LEVEL = 10.0;

    private AimDirection() {
    }

    /**
     * Finds the exact direction behind a vanilla shot.
     *
     * @param eyeDirection   the shooter's look direction (eye location)
     * @param shot           the projectile's velocity, including the random spread
     * @param multishotLevel the Multishot level of the used weapon, or {@code 0}
     * @return the closest candidate direction, with the angle it differs from the shot
     */
    static Aim nearest(Vector eyeDirection, Vector shot, int multishotLevel) {
        Vector look = eyeDirection.clone().normalize();
        Aim best = measure(shot, look);
        if (multishotLevel > 0) {
            // Vanilla rotates Multishot arrows around the view-up axis
            // (CrossbowItem: livingEntity.getUpVector), not around world Y.
            Vector up = viewUp(look);
            double offset = Math.toRadians(MULTISHOT_DEGREES_PER_LEVEL * multishotLevel);
            best = closer(best, measure(shot, look.clone().rotateAroundAxis(up, offset)));
            best = closer(best, measure(shot, look.clone().rotateAroundAxis(up, -offset)));
        }
        return best;
    }

    /** The view-up axis for a look direction: world up made perpendicular to it. */
    static Vector viewUp(Vector look) {
        Vector up = Math.abs(look.getY()) > 0.999 ? new Vector(0, 0, 1) : new Vector(0, 1, 0);
        return up.subtract(look.clone().multiply(look.dot(up))).normalize();
    }

    /**
     * Removes the shooter's own movement from a shot velocity. Vanilla adds it to
     * every projectile ({@code Projectile.shootFromRotation} → {@code addDeltaMovement}),
     * so a sprinting player's shot can otherwise look several degrees off aim.
     */
    static Vector withoutShooterMovement(Vector shot, Vector shooterMovement, boolean onGround) {
        return shot.clone().subtract(new Vector(
                shooterMovement.getX(), onGround ? 0.0 : shooterMovement.getY(), shooterMovement.getZ()));
    }

    private static Aim measure(Vector shot, Vector candidate) {
        return new Aim(candidate.normalize(), Math.toDegrees(shot.angle(candidate)));
    }

    private static Aim closer(Aim current, Aim candidate) {
        return candidate.degreesOff() < current.degreesOff() ? candidate : current;
    }

    /**
     * The yaw vanilla would store for a shot with this direction. Bukkit's yaw grows
     * clockwise seen from above (0 = south/+Z, 90 = west/-X), hence the negated X.
     */
    static float yaw(Vector direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ()));
    }

    /**
     * The pitch vanilla would store for a shot with this direction. Bukkit's pitch is
     * positive when looking down, hence the negated Y.
     */
    static float pitch(Vector direction) {
        double horizontal = Math.sqrt(direction.getX() * direction.getX()
                + direction.getZ() * direction.getZ());
        return (float) Math.toDegrees(Math.atan2(-direction.getY(), horizontal));
    }

    /** A candidate direction and how far the vanilla shot was from it. */
    record Aim(Vector direction, double degreesOff) {
    }
}
