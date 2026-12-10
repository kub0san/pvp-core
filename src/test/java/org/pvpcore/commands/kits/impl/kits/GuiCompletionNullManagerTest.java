package org.pvpcore.commands.kits.impl.kits;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.KitsCommands;
import org.pvpcore.commands.kits.impl.admin.KitRoomCommand;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.features.kits.PublicKit;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression: GUI-backed completers must not NPE when kits is enabled but no kit manager is published. */
class GuiCompletionNullManagerTest {

    private ServerMock server;
    private Player player;
    private PvPCorePlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        KitsContext active = new KitsContext(plugin);
        YamlConfiguration activeConfig = new YamlConfiguration();
        activeConfig.set("enabled", true);
        active.setConfig(activeConfig);
        KitsCommands.setActiveKits(active); // enabled, kitManager() null
        player = server.addPlayer("Sender");
    }

    @AfterEach
    void tearDown() {
        KitsCommands.setActiveKits(null);
        MockBukkit.unmock();
    }

    @Test
    void publicKitCompleterReturnsEmptyWithoutManager() {
        assertDoesNotThrow(() -> assertEquals(List.of(),
                new PublicKitCommand(plugin).onTabComplete(player, null, "publickit", new String[]{"a"})));
    }

    @Test
    void publicKitCompleterReturnsEmptyForExtraArgs() {
        assertDoesNotThrow(() -> assertEquals(List.of(),
                new PublicKitCommand(plugin).onTabComplete(player, null, "publickit", new String[]{"a", "b"})));
    }

    @Test
    void publicKitCompleterFiltersByPrefix() {
        KitsContext context = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("enabled", true);
        context.setConfig(config);
        KitManager km = new KitManager(context);
        context.setKitManager(km);
        KitsCommands.setActiveKits(context);
        km.registerPublicKit(new PublicKit("Alpha", "Alpha", Material.STONE));
        km.registerPublicKit(new PublicKit("armor", "Armor", Material.STONE));
        km.registerPublicKit(new PublicKit("beta", "Beta", Material.STONE));

        PublicKitCommand command = new PublicKitCommand(plugin);
        assertEquals(List.of("Alpha", "armor"), command.onTabComplete(player, null, "publickit", new String[]{"a"}));
        assertEquals(List.of(), command.onTabComplete(player, null, "publickit", new String[]{"zz"}));
        assertEquals(List.of("Alpha", "armor", "beta"), command.onTabComplete(player, null, "publickit", new String[]{""}));
        assertEquals(List.of(), command.onTabComplete(player, null, "publickit", new String[]{"a", "b"}));
    }

    @Test
    void kitRoomCompleterReturnsEmptyForExtraArgs() {
        assertDoesNotThrow(() -> assertEquals(List.of(),
                new KitRoomCommand().onTabComplete(player, null, "kitroom", new String[]{"a", "b"})));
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
