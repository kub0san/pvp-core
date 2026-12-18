package org.pvpcore.features.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeZoneAccessTest {

    @Test
    void enteringSafeZoneIsBlocked() {
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.SAFE));
    }

    @Test
    void unknownDestinationIsBlockedFailClosed() {
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.UNKNOWN));
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.UNKNOWN));
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.SAFE));
    }

    @Test
    void wildernessMovementIsAllowed() {
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.UNSAFE));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.UNSAFE));
    }

    @Test
    void leavingOrStayingInsideSafeZoneIsAllowed() {
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.SAFE));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.UNSAFE));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.UNKNOWN));
    }
}
