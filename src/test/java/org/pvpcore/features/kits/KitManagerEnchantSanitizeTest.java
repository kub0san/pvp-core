package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.storage.kits.StorageManager;
import org.pvpcore.util.kits.Lang;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 4 choke points: kit saves sanitize enchants unconditionally (items kept,
 * source unmutated), even when whole-item filtering is gated off. A fake in-memory
 * StorageManager lets the async write succeed so the cached save is not reverted.
 */
class KitManagerEnchantSanitizeTest {
    private ServerMock server;
    private PvPCorePlugin plugin;
    private KitsContext kits;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
        GUI.shutdown();
        kits = new KitsContext(plugin);
        kits.setLang(new SilentLang(plugin));
        kits.setStorageManager(new FakeStorageManager());
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        MockBukkit.unmock();
    }

    private KitManager managerWith(YamlConfiguration config) {
        kits.setConfig(config);
        kits.setItemFilter(new ItemFilter(kits));
        KitManager manager = new KitManager(kits);
        kits.setKitManager(manager);
        return manager;
    }

    private static ItemStack enchanted(ItemStack source, int level) {
        ItemStack item = source.clone();
        ItemMeta meta = item.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, level, true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack unbreakable(ItemStack item) {
        ItemStack clone = item.clone();
        ItemMeta meta = clone.getItemMeta();
        meta.setUnbreakable(true);
        clone.setItemMeta(meta);
        return clone;
    }

    @Test
    void publicChokePointClampsAndDoesNotMutateSource() {
        KitManager manager = managerWith(new YamlConfiguration());
        ItemStack[] kit = new ItemStack[41];
        kit[0] = enchanted(new ItemStack(Material.DIAMOND_SWORD), 9);

        assertTrue(manager.savePublicKit("test", kit));

        ItemStack[] cached = manager.getPublicKit("test");
        assertNotNull(cached);
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), cached[0].getEnchantmentLevel(Enchantment.SHARPNESS));
        assertEquals(9, kit[0].getEnchantmentLevel(Enchantment.SHARPNESS), "source array unmutated");
    }

    @Test
    void gateBypassSavekitClampsDespiteFilterSavesFalseAndKeepsUnbreakable() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.filter-saves", false);
        config.set("customize.enchantments.allow-over-levelled", true);
        config.set("customize.enchantments.allow-incompatible", true);
        KitManager manager = managerWith(config);
        assertTrue(kits.itemFilter().enabled());
        assertEquals(false, kits.itemFilter().filtersSaves());

        UUID uuid = UUID.randomUUID();
        ItemStack[] kit = new ItemStack[41];
        kit[0] = enchanted(new ItemStack(Material.DIAMOND_SWORD), 9);
        kit[1] = unbreakable(new ItemStack(Material.DIAMOND_SWORD));

        assertTrue(manager.savekit(uuid, 1, kit, true));

        ItemStack[] cached = manager.getPlayerKit(uuid, 1);
        assertNotNull(cached);
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), cached[0].getEnchantmentLevel(Enchantment.SHARPNESS),
                "sanitize ran despite filtersSaves()==false");
        assertTrue(cached[1].getItemMeta().isUnbreakable(),
                "whole-item filtering still gated off: unbreakable item survives");
        assertEquals(9, kit[0].getEnchantmentLevel(Enchantment.SHARPNESS), "source unmutated");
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

    private static final class FakeStorageManager implements StorageManager {
        private final Map<String, String> data = new ConcurrentHashMap<>();

        @Override public boolean isConnected() { return true; }
        @Override public void connect() { }
        @Override public void init() { }
        @Override public void close() { }
        @Override public void keepAlive() { }
        @Override public void saveKitDataByID(String kitID, String value) { data.put(kitID, value); }
        @Override public String getKitDataByID(String kitID) { return data.get(kitID); }
        @Override public boolean doesKitExistByID(String kitID) { return data.containsKey(kitID); }
        @Override public void deleteKitByID(String kitID) { data.remove(kitID); }
        @Override public Set<String> getAllKitIDs() { return Set.copyOf(data.keySet()); }
    }
}
