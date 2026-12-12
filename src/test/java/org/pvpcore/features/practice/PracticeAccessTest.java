package org.pvpcore.features.practice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeAccessTest {

    @Test
    void combatTagGateHonoursBypassAndConfig() {
        assertFalse(PracticeAccess.canEnter(true, false, true));   // tagged, no bypass
        assertTrue(PracticeAccess.canEnter(true, true, true));     // bypass
        assertTrue(PracticeAccess.canEnter(true, false, false));   // gate configured off
        assertTrue(PracticeAccess.canEnter(false, false, true));   // not tagged
    }
}
