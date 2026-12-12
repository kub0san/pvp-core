package org.pvpcore.config.profile;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerProfileTest {

    private final Set<String> allMechanicIds = Set.of(
            "attributeswap", "fastercrystals", "shieldfixes", "shieldstun", "shieldsync",
            "antitotemghost", "custompearlvelocity", "legacyprojectiles", "legacyknockback",
            "nospread", "knockbacksync", "consistentdurability", "clumps", "legacypearls",
            "consistentipc");

    @Test
    void everyProfileCoversEveryMechanic() {
        for (ServerProfile profile : ServerProfile.values()) {
            assertEquals(allMechanicIds, profile.mechanics().keySet(), profile.name());
        }
    }

    @Test
    void survivalDisablesKitsAndQueueKeepsVanillaRespawn() {
        ServerProfile survival = ServerProfile.SURVIVAL;
        assertFalse(survival.kitsEnabled());
        assertFalse(survival.rtpqEnabled());
        assertTrue(survival.teleportEnabled());
        assertTrue(survival.enforcementBlockTeleports());
        assertTrue(survival.respectBedAndAnchor());
        assertEquals("drop", survival.penaltyMode());
        assertEquals(Boolean.TRUE, survival.mechanics().get("clumps"));
        assertEquals(Boolean.FALSE, survival.mechanics().get("fastercrystals"));
        assertEquals(Boolean.FALSE, survival.mechanics().get("antitotemghost"));
    }

    @Test
    void practiceDisablesEnforcementAndKitGates() {
        ServerProfile practice = ServerProfile.PRACTICE;
        assertTrue(practice.kitsEnabled());
        assertTrue(practice.rtpqEnabled());
        assertTrue(practice.enforcementActionBar());
        assertFalse(practice.enforcementBlockTeleports());
        assertFalse(practice.enforcementBlockKitActions());
        assertEquals("none", practice.penaltyMode());
        assertEquals(0, practice.kitLoadCooldownSeconds());
        assertFalse(practice.kitOverflowDrop());
        assertEquals(Boolean.TRUE, practice.mechanics().get("fastercrystals"));
        assertEquals(Boolean.TRUE, practice.mechanics().get("consistentipc"));
        assertEquals(Boolean.FALSE, practice.mechanics().get("attributeswap"));
    }

    @Test
    void crystalEnablesPacketMechanicsAndStrongEnforcement() {
        ServerProfile crystal = ServerProfile.CRYSTAL;
        assertTrue(crystal.kitsEnabled());
        assertEquals(Boolean.TRUE, crystal.mechanics().get("fastercrystals"));
        assertEquals(Boolean.TRUE, crystal.mechanics().get("antitotemghost"));
        assertEquals(Boolean.TRUE, crystal.mechanics().get("shieldsync"));
        assertEquals(Boolean.FALSE, crystal.mechanics().get("legacyprojectiles"));
        assertEquals(Boolean.FALSE, crystal.mechanics().get("knockbacksync"));
        assertTrue(crystal.enforcementBlockTeleports());
        assertEquals("drop", crystal.penaltyMode());
        assertEquals(5, crystal.kitLoadCooldownSeconds());
        assertTrue(crystal.kitOverflowDrop());
    }

    @Test
    void practiceTogglePerProfile() {
        assertTrue(ServerProfile.PRACTICE.practiceEnabled());
        assertTrue(ServerProfile.CRYSTAL.practiceEnabled());
        assertFalse(ServerProfile.SURVIVAL.practiceEnabled());
    }

    @Test
    void parseIsCaseInsensitiveAndRejectsUnknown() {
        assertEquals(ServerProfile.SURVIVAL, ServerProfile.parse("Survival").orElseThrow());
        assertTrue(ServerProfile.parse("nope").isEmpty());
        assertTrue(ServerProfile.parse(null).isEmpty());
    }
}
