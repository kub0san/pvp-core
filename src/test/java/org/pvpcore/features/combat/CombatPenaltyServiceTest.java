package org.pvpcore.features.combat;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for L-06: the deferred kill must resolve the target by UUID, not capture the join-event Player. */
class CombatPenaltyServiceTest {
    private ServerMock server;
    private PluginMock plugin;
    private NamespacedKey marker;
    private int deaths;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        CombatConfig config = new CombatConfig(true, 15_000_000_000L, 3_000_000_000L,
                2.0, PenaltyMode.KILL, true, true, false, 10.0, true);
        CombatPenaltyService service = new CombatPenaltyService(plugin, config, new CombatMessages(null, null));
        marker = new NamespacedKey(plugin, "combat_pending_death");
        Bukkit.getPluginManager().registerEvents(service, plugin);
        Bukkit.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            void onDeath(PlayerDeathEvent event) {
                deaths++;
            }
        }, plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerMock markedPlayer(String name) {
        PlayerMock player = server.addPlayer(name);
        player.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);
        Bukkit.getPluginManager().callEvent(new PlayerJoinEvent(player, "joined"));
        return player;
    }

    /** The kill waits a tick (join damage protection); the marker lives until it runs. */
    @Test
    void pendingDeathMarkerSurvivesUntilTheDeferredKillRuns() {
        PlayerMock player = markedPlayer("Pending");
        double health = player.getHealth();

        assertTrue(player.getPersistentDataContainer().has(marker, PersistentDataType.BYTE),
                "the marker must stay until the deferred kill applies (#90)");
        assertEquals(health, player.getHealth(), "no penalty may land during the join event");
        assertEquals(0, deaths);

        server.getScheduler().performTicks(1);

        assertTrue(player.isDead());
        assertEquals(1, deaths);
        assertFalse(player.getPersistentDataContainer().has(marker, PersistentDataType.BYTE),
                "the death clears the marker");
    }

    /** Issue #90: a player gone before the task runs must keep the marker for the next join. */
    @Test
    void offlineAtTaskTimeKeepsTheMarker() {
        PlayerMock player = markedPlayer("Gone");
        assertTrue(player.disconnect());

        server.getScheduler().performTicks(1);

        assertTrue(player.getPersistentDataContainer().has(marker, PersistentDataType.BYTE),
                "an offline target must not consume the pending-death marker");
        assertEquals(0, deaths);
    }

    /** A quit/rejoin with the same UUID must kill exactly one player: the one online at tick time. */
    @Test
    void deferredKillTargetsRejoinedPlayerWithSameUuid() {
        PlayerMock first = markedPlayer("Rejoin");
        UUID id = first.getUniqueId();
        assertTrue(first.disconnect());

        PlayerMock second = new PlayerMock(server, "Rejoin", id);
        server.addPlayer(second);
        assertEquals(second, server.getPlayer(id));

        server.getScheduler().performTicks(1);

        assertFalse(first.isDead(), "the stale join-event Player must not be killed");
        assertTrue(second.isDead(), "the rejoined Player must be killed");
        assertEquals(1, deaths, "exactly one death");
    }
}
