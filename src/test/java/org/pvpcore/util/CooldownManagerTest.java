package org.pvpcore.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CooldownManagerTest {

    @Test
    void absentKeyIsNotOnCooldownAndHasNoTimeLeft() {
        CooldownManager cooldowns = new CooldownManager(5);
        assertFalse(cooldowns.isOnCooldown("never-used"));
        assertEquals(0, cooldowns.getTimeLeft("never-used"), "getTimeLeft must not NPE on an absent key");
        assertEquals(0, cooldowns.getTimeLeft(UUID.randomUUID()));
    }

    @Test
    void setKeyStartsTheCooldown() {
        CooldownManager cooldowns = new CooldownManager(5);
        UUID player = UUID.randomUUID();
        cooldowns.setCooldown(player);

        assertTrue(cooldowns.isOnCooldown(player));
        assertTrue(cooldowns.getTimeLeft(player) > 0);
    }

    @Test
    void expiredEntryIsEvictedOnCheck() {
        CooldownManager cooldowns = new CooldownManager(0);
        cooldowns.setCooldown("player");

        assertFalse(cooldowns.isOnCooldown("player"));
        assertEquals(0, cooldowns.getTimeLeft("player"));
    }
}
