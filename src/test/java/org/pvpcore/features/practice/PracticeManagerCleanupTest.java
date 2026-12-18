package org.pvpcore.features.practice;

import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.exception.UnimplementedOperationException;
import org.pvpcore.features.practice.bot.PracticeBot;
import org.pvpcore.features.practice.bot.PracticeBotBridge;
import org.pvpcore.features.practice.bot.RecordingBody;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeManagerCleanupTest {

    private ServerMock server;
    private Plugin plugin;
    private PracticeManager manager;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        manager = new PracticeManager(plugin, PracticeConfig.from(new YamlConfiguration()), null);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test void endAllKeepsEndingSessionsAfterAHookFailure() {
        Player aPlayer = server.addPlayer();
        Player bPlayer = server.addPlayer();
        giveUse(aPlayer);
        giveUse(bPlayer);
        assertTrue(manager.start(aPlayer, PracticeMode.LOCAL));
        assertTrue(manager.start(bPlayer, PracticeMode.LOCAL));
        UUID a = aPlayer.getUniqueId(), b = bPlayer.getUniqueId();
        // Order-independent: throw on the first hook call whatever its id, because
        // ConcurrentHashMap iteration order over random UUIDs is not controlled.
        int[] hookCalls = {0};
        manager.setSessionEndHook(id -> {
            hookCalls[0]++;
            if (hookCalls[0] == 1) {
                throw new IllegalStateException("boom");
            }
        });
        // QUIT, not RELOAD: the return teleport would hit MockBukkit's unimplemented
        // teleportAsync and abort the test as skipped instead of failing it.
        manager.endAll(EndReason.QUIT);
        // A non-isolating endAll aborts on the first throw, so it calls the hook once
        // no matter which session is visited first; isolation calls it for both.
        assertEquals(2, hookCalls[0], "endAll must visit every session despite a hook failure");
        assertNull(manager.session(a));
        assertNull(manager.session(b));
    }

    @Test void endSessionStillReturnsTheOwnerWhenBridgeRemovalThrows() {
        Player player = server.addPlayer();
        giveUse(player);
        Location target = player.getLocation().clone().add(5, 0, 5);
        player.teleport(target);
        assertTrue(manager.start(player, PracticeMode.LOCAL));
        // Move away so the landed-location assertion below is meaningful: only the
        // return teleport (not the setup) can put the player back at target.
        player.teleport(target.clone().add(10, 0, 0));
        PracticeSession session = manager.session(player.getUniqueId());
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), new RecordingBody(player), null);
        session.setBot(bot);
        manager.registerBot(bot);
        manager.setBridge(throwingBridge());
        // Deviation per brief: MockBukkit's teleportAsync is unimplemented (throws
        // synchronously) rather than merely incomplete, so catch that here and
        // assert the in-flight returning flag instead of the landed location.
        try {
            manager.endSession(player.getUniqueId(), EndReason.LEAVE);
        } catch (UnimplementedOperationException ignored) {
            // teleportAsync unavailable in MockBukkit; returning flag asserted below
        }
        server.getScheduler().performTicks(1);
        assertNull(manager.session(player.getUniqueId()));
        assertNull(session.bot());
        assertFalse(manager.isBot(bot.uuid()));
        if (target.equals(player.getLocation())) {
            assertEquals(target, player.getLocation());
        } else {
            assertTrue(manager.isReturning(player.getUniqueId()),
                    "owner return must be in flight when the teleport has not landed yet");
        }
    }

    @Test void endSessionStillCleansUpWhenTheHookThrows() {
        Player player = server.addPlayer();
        giveUse(player);
        Location target = player.getLocation().clone().add(5, 0, 5);
        player.teleport(target);
        assertTrue(manager.start(player, PracticeMode.LOCAL));
        PracticeSession session = manager.session(player.getUniqueId());
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), new RecordingBody(player), null);
        session.setBot(bot);
        manager.registerBot(bot);
        manager.setSessionEndHook(id -> {
            throw new IllegalStateException("boom");
        });
        try {
            manager.endSession(player.getUniqueId(), EndReason.LEAVE);
        } catch (UnimplementedOperationException ignored) {
            // teleportAsync unavailable in MockBukkit
        }
        server.getScheduler().performTicks(1);
        assertNull(manager.session(player.getUniqueId()));
        assertNull(session.bot());
        assertFalse(manager.isBot(bot.uuid()));
        assertTrue(target.equals(player.getLocation()) || manager.isReturning(player.getUniqueId()),
                "the owner return must still be attempted after a hook failure");
    }

    @Test void destroyArenaReleasesTheSlotEvenWithoutAWorld() {
        org.pvpcore.features.practice.world.PocketDimensionManager dimension =
                new org.pvpcore.features.practice.world.PocketDimensionManager(
                        plugin, PracticeConfig.from(new YamlConfiguration()));
        int slot = dimension.slots().allocate();
        PracticeSession session = new PracticeSession(UUID.randomUUID(),
                new org.pvpcore.features.practice.model.BotSettings(
                        PracticeConfig.from(new YamlConfiguration())), null);
        session.setGridSlot(slot);
        session.setArenaCenter(server.addSimpleWorld("arena-slot-world").getSpawnLocation());
        dimension.destroyArena(session);
        assertEquals(-1, session.gridSlot());
        assertNull(session.arenaCenter());
        assertEquals(1, dimension.slots().freeCount(), "a failing reset must not leak the slot");
    }

    @Test void deathHandsTheReturnTargetToRespawnInsteadOfTeleportingInDeath() {
        Player player = server.addPlayer();
        giveUse(player);
        Location target = player.getLocation().clone().add(5, 0, 5);
        player.teleport(target);
        assertTrue(manager.start(player, PracticeMode.LOCAL));
        manager.endSession(player.getUniqueId(), EndReason.DEATH);
        Location pending = manager.takePendingReturn(player.getUniqueId());
        assertEquals(target.getWorld(), pending.getWorld());
        assertEquals(target.getBlockX(), pending.getBlockX());
        assertEquals(target.getBlockY(), pending.getBlockY());
        assertEquals(target.getBlockZ(), pending.getBlockZ());
        assertNull(manager.takePendingReturn(player.getUniqueId()), "pending return is consumed once");
    }

    private void giveUse(Player player) {
        player.addAttachment(plugin, "pvpcore.practice.use", true);
    }

    private PracticeBotBridge throwingBridge() {
        return new PracticeBotBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public String unavailableDetail() { return "unused"; }
            @Override public PracticeBot spawn(PracticeSession session) { return null; }
            @Override public void remove(PracticeBot bot) { throw new IllegalStateException("boom"); }
            @Override public void setUsingShield(PracticeBot bot, boolean using) { }
            @Override public void nudgeActiveItem(PracticeBot bot) { }
            @Override public void hideBotFrom(PracticeBot bot, Player viewer) { }
            @Override public void showBotTo(PracticeBot bot, Player viewer) { }
        };
    }
}
