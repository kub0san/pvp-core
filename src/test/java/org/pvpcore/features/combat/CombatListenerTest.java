package org.pvpcore.features.combat;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.damage.DamageSourceMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatListenerTest {
    private ServerMock server;
    private CombatManager manager;
    private World from;
    private World to;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        from = server.createWorld(new WorldCreator("combat-from"));
        to = server.createWorld(new WorldCreator("combat-to"));
        CombatConfig config = new CombatConfig(true, 15_000_000_000L, 3_000_000_000L,
                2.0, PenaltyMode.NONE, true, true, false, 10.0, true);
        manager = new CombatManager(config);
        Bukkit.getPluginManager().registerEvents(
                new CombatListener(manager, event -> Optional.empty(), null), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Regression for L-05: a world change must clear the player's combat tag. */
    @Test
    void worldChangeClearsCombatTag() {
        Player player = server.addPlayer();
        UUID id = player.getUniqueId();
        manager.tagPlayer(id, CombatCause.PLAYER_MELEE);

        assertTrue(manager.isInCombat(id));
        Bukkit.getPluginManager().callEvent(new PlayerChangedWorldEvent(player, from));
        assertFalse(manager.isInCombat(id), "combat state must not follow a player across worlds");
    }

    /** Pearl tagging deliberately survives the hop; world-change clearing must not undo it. */
    @Test
    void pearlTagSurvivesCrossWorldHop() {
        Player player = server.addPlayer();
        UUID id = player.getUniqueId();

        Bukkit.getPluginManager().callEvent(new PlayerTeleportEvent(player,
                new Location(from, 0, 64, 0), new Location(to, 0, 64, 0),
                PlayerTeleportEvent.TeleportCause.ENDER_PEARL));
        Bukkit.getPluginManager().callEvent(new PlayerChangedWorldEvent(player, from));

        assertTrue(manager.isInCombat(id), "the pearl tag must still apply after a cross-world hop");
    }

    @Test
    void pearlTagAppliesEvenWithoutWorldChangeEvent() {
        Player player = server.addPlayer();
        UUID id = player.getUniqueId();

        Bukkit.getPluginManager().callEvent(new PlayerTeleportEvent(player,
                new Location(from, 0, 64, 0), new Location(to, 0, 64, 0),
                PlayerTeleportEvent.TeleportCause.ENDER_PEARL));

        assertTrue(manager.isInCombat(id), "tag must not depend on a world-change event arriving");
    }

    /** Regression for COMBAT2-15: an unattributed explosion still tags, but with UNKNOWN. */
    @Test
    void unattributedExplosionTagsWithUnknownCause() {
        Player player = server.addPlayer();
        UUID id = player.getUniqueId();
        DamageSource source = new DamageSourceMock(DamageType.EXPLOSION, null, null, null);
        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.BLOCK_EXPLOSION, source, 10.0);

        Bukkit.getPluginManager().callEvent(event);

        assertEquals(CombatCause.UNKNOWN, manager.getSession(id).orElseThrow().lastCause(),
                "an explosion with no attributed player must use UNKNOWN, not a player cause");
    }
}
