package org.pvpcore.features.combat;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatTagFeatureZoneTest {
    private ServerMock server;
    private CombatManager manager;
    private CombatTagFeature feature;

    @BeforeEach
    void setUp() throws Exception {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        // combat-zone trigger on; the rest match the standard test config.
        CombatConfig config = new CombatConfig(true, 15_000_000_000L, 3_000_000_000L,
                2.0, PenaltyMode.NONE, true, true, true, 10.0, true);
        manager = new CombatManager(config);
        feature = new CombatTagFeature(plugin);
        Field field = CombatTagFeature.class.getDeclaredField("combatManager");
        field.setAccessible(true);
        field.set(feature, manager);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** COMBAT2-02: the 1 Hz proximity scan must not overwrite a real hit's opponent or expiry. */
    @Test
    void proximityScanDoesNotOverwriteRealHit() throws Exception {
        PlayerMock tagged = server.addPlayer();
        PlayerMock nearby = server.addPlayer();
        tagged.teleport(new Location(tagged.getWorld(), 0, 64, 0));
        nearby.teleport(new Location(nearby.getWorld(), 1, 64, 0));
        assertTrue(tagged.getWorld().getNearbyPlayers(tagged.getLocation(), 10.0).contains(nearby),
                "the harness must place both players inside the combat zone radius");

        UUID realOpponent = UUID.randomUUID();
        manager.tagBoth(tagged.getUniqueId(), realOpponent, CombatCause.PLAYER_MELEE);
        CombatSession before = manager.getSession(tagged.getUniqueId()).orElseThrow();

        Method scan = CombatTagFeature.class.getDeclaredMethod("scanCombatZone");
        scan.setAccessible(true);
        scan.invoke(feature);

        CombatSession after = manager.getSession(tagged.getUniqueId()).orElseThrow();
        assertEquals(realOpponent, after.opponentId(), "a real hit's opponent must survive the zone scan");
        assertEquals(before.expiresAtNanos(), after.expiresAtNanos(),
                "a real hit's expiry must not be refreshed by the zone scan");
        assertEquals(CombatCause.PLAYER_MELEE, after.lastCause(), "the zone scan must not change the cause");
    }
}
