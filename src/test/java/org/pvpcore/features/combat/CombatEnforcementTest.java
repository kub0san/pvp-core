package org.pvpcore.features.combat;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatEnforcementTest {
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private CombatConfig config(Object... keysAndValues) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", true);
        for (int i = 0; i < keysAndValues.length; i += 2) {
            yaml.set((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return CombatConfig.from(yaml, Logger.getLogger("test"));
    }

    @Test
    void enforcementDefaultsToAllOn() {
        CombatConfig config = config();
        assertTrue(config.enforcementActionBar());
        assertTrue(config.enforcementBlockTeleports());
        assertTrue(config.enforcementBlockKitActions());
    }

    @Test
    void enforcementFlagsParseAndInvalidFallsBack() {
        CombatConfig config = config(
                "enforcement.block-teleports", false,
                "enforcement.action-bar", "yes-please");
        assertFalse(config.enforcementBlockTeleports());
        assertTrue(config.enforcementActionBar(), "non-boolean must fall back to default true");
        assertTrue(config.enforcementBlockKitActions());
    }

    @Test
    void taggedPlayerCannotTeleportOrUseKitActionsWhenEnforced() {
        CombatManager manager = new CombatManager(config());
        UUID player = server.addPlayer().getUniqueId();
        UUID opponent = server.addPlayer().getUniqueId();
        manager.tagBoth(player, opponent, CombatCause.PLAYER_MELEE);

        assertFalse(manager.canTeleport(player));
        assertFalse(manager.canUseKitAction(player));
        long remaining = manager.remainingSeconds(player);
        assertTrue(remaining > 0 && remaining <= 15, "remaining was " + remaining);
    }

    @Test
    void enforcementFlagsAllowTaggedPlayer() {
        CombatManager manager = new CombatManager(config(
                "enforcement.block-teleports", false,
                "enforcement.block-kit-actions", false));
        UUID player = server.addPlayer().getUniqueId();
        UUID opponent = server.addPlayer().getUniqueId();
        manager.tagBoth(player, opponent, CombatCause.PLAYER_MELEE);

        assertTrue(manager.canTeleport(player));
        assertTrue(manager.canUseKitAction(player));
    }

    @Test
    void untaggedPlayerIsNeverBlockedAndHasNoRemaining() {
        CombatManager manager = new CombatManager(config());
        UUID player = server.addPlayer().getUniqueId();

        assertTrue(manager.canTeleport(player));
        assertTrue(manager.canUseKitAction(player));
        assertEquals(-1L, manager.remainingSeconds(player));
    }
}
