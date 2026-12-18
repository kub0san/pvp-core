package org.pvpcore.features.practice;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** LOCAL sessions have no arena center: the guard must still find them by participant. */
class PracticeListenerLocalGuardTest {

    private ServerMock server;
    private Plugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void localPlaceIsBlockedWhenBlockChangesAreDisabled() {
        PracticeConfig config = config(false, 65536);
        PracticeManager manager = new PracticeManager(plugin, config, null);
        PracticeListener listener = new PracticeListener(manager, config, null);
        Player player = playerInWorld("local-guard-off");
        assertTrue(manager.start(player, PracticeMode.LOCAL));

        BlockPlaceEvent event = place(player);
        listener.onPlaceGuard(event);
        assertTrue(event.isCancelled(), "LOCAL must be guarded too");
    }

    @Test
    void localPlaceIsBlockedWhenJournalIsFull() {
        PracticeConfig config = config(true, 1);
        PracticeManager manager = new PracticeManager(plugin, config, null);
        PracticeListener listener = new PracticeListener(manager, config, null);
        Player player = playerInWorld("local-guard-cap");
        assertTrue(manager.start(player, PracticeMode.LOCAL));
        PracticeSession session = manager.session(player.getUniqueId());
        Block journaled = player.getLocation().getBlock().getRelative(BlockFace.SOUTH);
        assertTrue(session.recordOriginalBlock(journaled, journaled.getState(true)));

        BlockPlaceEvent event = place(player);
        listener.onPlaceGuard(event);
        assertTrue(event.isCancelled());
        assertTrue(session.journalOverflowed());
    }

    @Test
    void localPlaceIsAllowedWithRoomInTheJournal() {
        PracticeConfig config = config(true, 65536);
        PracticeManager manager = new PracticeManager(plugin, config, null);
        PracticeListener listener = new PracticeListener(manager, config, null);
        Player player = playerInWorld("local-guard-allow");
        assertTrue(manager.start(player, PracticeMode.LOCAL));

        BlockPlaceEvent event = place(player);
        listener.onPlaceGuard(event);
        assertFalse(event.isCancelled());
    }

    private Player playerInWorld(String worldName) {
        Player player = server.addPlayer();
        player.addAttachment(plugin, "pvpcore.practice.use", true);
        WorldMock world = server.addSimpleWorld(worldName);
        player.teleport(world.getSpawnLocation());
        return player;
    }

    private BlockPlaceEvent place(Player player) {
        Block block = player.getLocation().getBlock().getRelative(BlockFace.NORTH);
        return new BlockPlaceEvent(block, block.getState(), block.getRelative(BlockFace.DOWN),
                new ItemStack(Material.STONE), player, true, EquipmentSlot.HAND);
    }

    private static PracticeConfig config(boolean allowBlockChanges, int journalCap) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("void-world.allow-block-changes", allowBlockChanges);
        yaml.set("void-world.max-journaled-blocks", journalCap);
        return PracticeConfig.from(yaml);
    }
}
