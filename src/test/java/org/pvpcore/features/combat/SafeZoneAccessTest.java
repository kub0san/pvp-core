package org.pvpcore.features.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeZoneAccessTest {

    @Test
    void enteringSafeZoneIsBlocked() {
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.SAFE, false));
    }

    @Test
    void unknownDestinationIsBlockedFailClosed() {
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.UNKNOWN, false));
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.UNKNOWN, false));
        assertTrue(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.SAFE, false));
    }

    @Test
    void wildernessMovementIsAllowed() {
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNSAFE, SafeZoneAccess.Zone.UNSAFE, false));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.UNKNOWN, SafeZoneAccess.Zone.UNSAFE, false));
    }

    @Test
    void leavingOrStayingInsideSafeZoneIsAllowed() {
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.SAFE, false));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.UNSAFE, false));
        assertFalse(SafeZoneAccess.blocksEntry(SafeZoneAccess.Zone.SAFE, SafeZoneAccess.Zone.UNKNOWN, false));
    }

    @Test
    void combatBypassPermissionNeverBlocksEntry() {
        for (SafeZoneAccess.Zone from : SafeZoneAccess.Zone.values()) {
            for (SafeZoneAccess.Zone to : SafeZoneAccess.Zone.values()) {
                assertFalse(SafeZoneAccess.blocksEntry(from, to, true),
                        "bypass must allow " + from + " -> " + to);
            }
        }
    }
}
