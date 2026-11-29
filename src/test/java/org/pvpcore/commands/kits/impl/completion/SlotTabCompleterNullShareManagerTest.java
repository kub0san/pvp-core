package org.pvpcore.commands.kits.impl.completion;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.KitsCommands;
import org.pvpcore.features.kits.KitsContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression for G-P1-01: slot completers must not NPE when kits has no share manager yet. */
class SlotTabCompleterNullShareManagerTest {

    private ServerMock server;
    private Player player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        KitsCommands.setActiveKits(new KitsContext(plugin));
        player = server.addPlayer();
    }

    @AfterEach
    void tearDown() {
        KitsCommands.setActiveKits(null);
        MockBukkit.unmock();
    }

    @Test
    void kitSlotCompleterReturnsEmptyWhenShareManagerMissing() {
        assertEquals(List.of(), new KitSlotTabCompleter().onTabComplete(player, null, "kit", new String[0]));
    }

    @Test
    void ecSlotCompleterReturnsEmptyWhenShareManagerMissing() {
        assertEquals(List.of(), new ECSlotTabCompleter().onTabComplete(player, null, "ec", new String[0]));
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override
        public void onLoad() {
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }
}
