package org.pvpcore.gui.kits.editor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.ItemFilter;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.util.kits.Lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #78: import into a non-empty editor must be confirm-gated by
 * {@link EditorSpec#importButton}. These tests pin the two primitives the gate
 * is built from: {@code hasItems} (is anything in the import range?) and
 * {@code importNow} (the plain in-place replace). The GuiConfirm wiring itself
 * cannot run under MockBukkit (see EditorSaverTest), so it is smoke-tested live.
 */
class EditorSpecImportTest {
    private static final int START = 0;
    private static final int LENGTH = 41; // kit range: slots 0..40

    private ServerMock server;
    private PvPCorePlugin plugin;
    private KitsContext kits;
    private Player player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
        GUI.shutdown();
        kits = new KitsContext(plugin);
        kits.setConfig(new YamlConfiguration());
        kits.setLang(new SilentLang(plugin));
        kits.setItemFilter(new ItemFilter(kits));
        player = server.addPlayer();
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void emptyInventoryHasNoItems() {
        assertFalse(EditorSpec.hasItems(editorTop(), START, LENGTH));
    }

    @Test
    void airOnlyInventoryHasNoItems() {
        Inventory top = editorTop();
        top.setItem(0, new ItemStack(Material.AIR));
        top.setItem(40, new ItemStack(Material.AIR));
        assertFalse(EditorSpec.hasItems(top, START, LENGTH));
    }

    @Test
    void itemAtFirstSlotCounts() {
        Inventory top = editorTop();
        top.setItem(0, new ItemStack(Material.DIAMOND));
        assertTrue(EditorSpec.hasItems(top, START, LENGTH));
    }

    @Test
    void itemAtOffhandEndOfRangeCounts() {
        Inventory top = editorTop();
        top.setItem(40, new ItemStack(Material.SHIELD));
        assertTrue(EditorSpec.hasItems(top, START, LENGTH));
    }

    @Test
    void itemOutsideRangeDoesNotCount() {
        Inventory top = editorTop();
        top.setItem(42, new ItemStack(Material.DIAMOND));
        assertFalse(EditorSpec.hasItems(top, START, LENGTH));
    }

    @Test
    void importNowCopiesSourceIntoTopRange() {
        Inventory top = editorTop();
        player.openInventory(top);
        ItemStack[] source = new ItemStack[LENGTH];
        source[0] = new ItemStack(Material.DIAMOND);
        source[2] = new ItemStack(Material.BREAD);

        EditorSpec.importNow(kits, player, p -> source, START, LENGTH);

        assertEquals(Material.DIAMOND, top.getItem(0).getType());
        assertNull(top.getItem(1));
        assertEquals(Material.BREAD, top.getItem(2).getType());
    }

    @Test
    void importNowWithAllNullSourceWipesRange() {
        Inventory top = editorTop();
        top.setItem(0, new ItemStack(Material.DIAMOND_SWORD));
        top.setItem(40, new ItemStack(Material.SHIELD));
        player.openInventory(top);

        EditorSpec.importNow(kits, player, p -> new ItemStack[LENGTH], START, LENGTH);

        for (int i = START; i < START + LENGTH; i++) {
            assertNull(top.getItem(i), "slot " + i + " must be wiped");
        }
    }

    @Test
    void importNowSanitizesOverLevelledSwordWhenFiltersImportsOff() {
        // Default empty config: item-filter disabled, so filtersImports()==false.
        assertFalse(kits.itemFilter().filtersImports());
        Inventory top = editorTop();
        player.openInventory(top);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, 9, true);
        sword.setItemMeta(meta);
        ItemStack[] source = new ItemStack[LENGTH];
        source[0] = sword;

        EditorSpec.importNow(kits, player, p -> source, START, LENGTH);

        ItemStack imported = top.getItem(0);
        assertEquals(Material.DIAMOND_SWORD, imported.getType(), "item kept");
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), imported.getEnchantmentLevel(Enchantment.SHARPNESS));
        assertEquals(9, source[0].getEnchantmentLevel(Enchantment.SHARPNESS), "source unmutated");
    }

    private static Inventory editorTop() {
        return Bukkit.createInventory(null, 45);
    }

    /** Loaded by MockBukkit for a real plugin classloader, without the heavy full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
        @Override public void onDisable() { }
    }

    private static final class SilentLang extends Lang {
        SilentLang(Plugin plugin) {
            super(plugin);
        }

        @Override public void send(CommandSender sender, String key) { }
        @Override public void send(CommandSender sender, String key, String... pairs) { }
    }
}
