package org.pvpcore.commands.kits.impl.admin;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.KitsCommands;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.features.kits.PublicKit;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Regression: no item filter must not break saves, and completers must never return null. */
class SavePublicKitCommandGuardsTest {

    private ServerMock server;
    private Player player;
    private KitsContext context;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        context = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("enabled", true);
        context.setConfig(config);
        KitManager kitManager = new StubKitManager(context);
        kitManager.registerPublicKit(new PublicKit("public", "Public", Material.DIAMOND));
        context.setKitManager(kitManager);
        KitsCommands.setActiveKits(context);
        player = server.addPlayer("Sender");
    }

    @AfterEach
    void tearDown() {
        KitsCommands.setActiveKits(null);
        MockBukkit.unmock();
    }

    @Test
    void nullItemFilterSkipsFilteringAndReachesSave() {
        player.getInventory().setItem(0, new ItemStack(Material.DIAMOND));
        assertThrows(SaveReached.class,
                () -> new SavePublicKitCommand().onCommand(player, null, "savepublickit", new String[]{"public"}));
    }

    @Test
    void emptyPublicKitListCompletesWithEmptyList() {
        context.kitManager().clearPublicKits();
        assertEquals(List.of(),
                new SavePublicKitCommand().onTabComplete(player, null, "savepublickit", new String[]{"p"}));
    }

    @Test
    void extraArgsCompleteWithEmptyList() {
        assertEquals(List.of(),
                new SavePublicKitCommand().onTabComplete(player, null, "savepublickit", new String[]{"p", "extra"}));
    }

    @Test
    void nullKitsContextCompletesWithEmptyList() {
        KitsCommands.setActiveKits(null);
        assertEquals(List.of(),
                new SavePublicKitCommand().onTabComplete(player, null, "savepublickit", new String[]{"p"}));
    }

    private static final class SaveReached extends RuntimeException {
    }

    private static final class StubKitManager extends KitManager {
        private StubKitManager(KitsContext context) {
            super(context);
        }

        @Override
        public boolean savePublicKit(String id, ItemStack[] contents) {
            if (contents.length != 41 || contents[0] == null || contents[0].getType() != Material.DIAMOND) {
                throw new AssertionError("Inventory was not passed through unfiltered");
            }
            throw new SaveReached();
        }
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
