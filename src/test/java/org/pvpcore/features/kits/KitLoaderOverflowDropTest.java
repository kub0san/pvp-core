package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #80: a loud kit load with {@code kits.load-overflow: drop} drops the
 * entire previous inventory at the player's feet, but dropped items must not
 * be instantly re-pickable by a stationary player (60-tick pickup delay).
 * Silent loads and {@code destroy} never drop.
 */
class KitLoaderOverflowDropTest {

    private static final String KIT_ID = IDUtil.getPublicKitId("test");

    private ServerMock server;
    private PvPCorePlugin plugin;
    private Player player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        player = server.addPlayer();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void loudDropLoadDropsPreviousInventoryWithPickupDelay() {
        KitLoader loader = loaderFor("drop");
        player.getInventory().setItem(0, new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertKitInInventory();

        Item dropped = player.getWorld().getEntitiesByClass(Item.class).stream()
                .filter(item -> item.getItemStack().getType() == Material.DIAMOND)
                .findFirst().orElse(null);
        assertNotNull(dropped, "previous diamond stack should drop at the player's feet");
        assertEquals(3, dropped.getItemStack().getAmount());
        assertEquals(60, dropped.getPickupDelay());
    }

    @Test
    void silentLoadNeverDropsPreviousInventory() {
        KitLoader loader = loaderFor("drop");
        player.getInventory().setItem(0, new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));

        assertTrue(loader.loadKitInternal(player, KIT_ID, null, false, null));
        assertKitInInventory();
        assertTrue(player.getWorld().getEntitiesByClass(Item.class).isEmpty(),
                "silent loads discard replaced items instead of dropping them");
    }

    @Test
    void destroyOverflowNeverDropsPreviousInventory() {
        KitLoader loader = loaderFor("destroy");
        player.getInventory().setItem(0, new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, null));
        assertKitInInventory();
        assertTrue(player.getWorld().getEntitiesByClass(Item.class).isEmpty(),
                "destroy overflow deletes replaced items instead of dropping them");
    }

    private void assertKitInInventory() {
        assertEquals(Material.EMERALD, player.getInventory().getItem(0).getType());
        assertEquals(2, player.getInventory().getItem(0).getAmount());
    }

    private KitLoader loaderFor(String overflow) {
        KitsContext ctx = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("kits.load-overflow", overflow);
        config.set("kits.load-cooldown-seconds", 0);
        ctx.setConfig(config);
        ctx.setLang(new SilentLang(plugin));
        ctx.setItemFilter(new ItemFilter(ctx));

        KitCache cache = new KitCache();
        org.bukkit.inventory.ItemStack[] kit = new org.bukkit.inventory.ItemStack[41];
        kit[0] = new org.bukkit.inventory.ItemStack(Material.EMERALD, 2);
        cache.cacheKit(KIT_ID, kit);

        PlayerKitSession sessions = new PlayerKitSession(ctx, cache,
                new KitRecordStore(ctx, cache), () -> 9, (p, s) -> false);
        return new KitLoader(ctx, cache, sessions);
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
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
