package org.pvpcore.mechanic.nospread;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimDirectionTest {

    @Test
    void multishotCandidatesFollowTheViewUpAxisAtSteepPitch() {
        Vector look = new Vector(0.2, -0.95, -0.24).normalize();
        Vector up = AimDirection.viewUp(look);
        assertEquals(0.0, up.dot(look), 1.0E-9, "view up must be perpendicular to the look direction");

        Vector arrow = look.clone().rotateAroundAxis(up, Math.toRadians(10));
        AimDirection.Aim aim = AimDirection.nearest(look, arrow, 1);

        assertTrue(aim.degreesOff() < 0.5,
                "a view-up-rotated Multishot arrow must be recognised, was " + aim.degreesOff());
    }

    @Test
    void worldUpIsUsedWhenLookingStraightUp() {
        Vector look = new Vector(0, 1, 0);
        Vector up = AimDirection.viewUp(look);
        assertEquals(0.0, up.dot(look), 1.0E-9);
        assertEquals(1.0, up.length(), 1.0E-9);
    }

    @Test
    void shooterMovementIsRemovedFromTheShot() {
        Vector shot = new Vector(0.5, 0.1, -3.0);
        Vector moved = AimDirection.withoutShooterMovement(shot, new Vector(0.28, 0.4, 0), true);
        assertEquals(0.22, moved.getX(), 1.0E-9);
        assertEquals(0.1, moved.getY(), 1.0E-9, "on the ground vanilla ignores vertical movement");
        assertEquals(-3.0, moved.getZ(), 1.0E-9);

        Vector airborne = AimDirection.withoutShooterMovement(shot, new Vector(0.28, 0.4, 0), false);
        assertEquals(-0.3, airborne.getY(), 1.0E-9, "airborne movement is subtracted on every axis");
    }

    @Test
    void yawAndPitchFollowBukkitSigns() {
        // Yaw: 0 = south (+Z), 90 = west (-X), -90 = east (+X), +/-180 = north (-Z).
        assertEquals(0.0, AimDirection.yaw(new Vector(0, 0, 1)), 1.0E-4);
        assertEquals(90.0, AimDirection.yaw(new Vector(-1, 0, 0)), 1.0E-4);
        assertEquals(-90.0, AimDirection.yaw(new Vector(1, 0, 0)), 1.0E-4);
        assertEquals(180.0, Math.abs(AimDirection.yaw(new Vector(0, 0, -1))), 1.0E-4);
        // Pitch is positive when looking down.
        assertEquals(90.0, AimDirection.pitch(new Vector(0, -1, 0)), 1.0E-4);
        assertEquals(-90.0, AimDirection.pitch(new Vector(0, 1, 0)), 1.0E-4);
        assertEquals(0.0, AimDirection.pitch(new Vector(0, 0, 1)), 1.0E-4);
    }

    @Test
    void spreadJitterWithinToleranceStillSnaps() {
        Vector look = new Vector(0, 0, -1);
        Vector jittered = look.clone().rotateAroundY(Math.toRadians(1.7));
        assertTrue(AimDirection.nearest(look, jittered, 0).degreesOff() <= AimDirection.SNAP_TOLERANCE_DEGREES);
    }
}
