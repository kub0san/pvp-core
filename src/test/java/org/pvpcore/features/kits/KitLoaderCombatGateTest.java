package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.combat.CombatCause;
import org.pvpcore.features.combat.CombatConfig;
import org.pvpcore.features.combat.CombatManager;
import org.pvpcore.features.combat.CombatTagFeature;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Lang;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #81: pins the combat/cooldown gate in {@link KitLoader#loudLoadBlocked}
 * (combat first, then cooldown) on every loud load path, and the deliberate
 * exemption of silent (respawn-rekit) loads. Characterization tests for
 * behaviour already in HEAD — not production changes.
 */
class KitLoaderCombatGateTest {

    private static final String KIT_ID = IDUtil.getPublicKitId("test");

    private ServerMock server;
    private PvPCorePlugin plugin;
    private PlayerMock player;
    private Player opponent;
    private RecordingLang lang;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin); // addAttachment requires an enabled plugin
        player = server.addPlayer();
        player.setOp(false);
        opponent = server.addPlayer();
        opponent.setOp(false);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void taggedPlayerLoudLoadBlocked() throws Exception {
        CombatManager manager = injectCombat(true);
        tag(manager);
        KitLoader loader = loaderFor(0);
        sentinelInInventory();

        assertFalse(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertEquals(Material.DIAMOND, player.getInventory().getItem(0).getType(),
                "blocked loud load must leave the inventory unchanged");
        assertEquals(3, player.getInventory().getItem(0).getAmount());
        assertTrue(lang.sentKeys.contains("error.in-combat"),
                "expected error.in-combat feedback, got " + lang.sentKeys);
    }

    @Test
    void untaggedLoudLoadAllowed() throws Exception {
        injectCombat(true);
        KitLoader loader = loaderFor(0);
        sentinelInInventory();

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertKitInInventory();
        assertFalse(lang.sentKeys.contains("error.in-combat"));
    }

    @Test
    void taggedSilentLoadAllowed() throws Exception {
        CombatManager manager = injectCombat(true);
        tag(manager);
        KitLoader loader = loaderFor(0);
        sentinelInInventory();

        assertTrue(loader.loadKitInternal(player, KIT_ID, null, false, null),
                "silent (rekit) loads intentionally bypass the loud gate");
        assertKitInInventory();
        assertFalse(lang.sentKeys.contains("error.in-combat"),
                "silent load must not emit in-combat feedback, got " + lang.sentKeys);
    }

    @Test
    void taggedBypassHolderAllowed() throws Exception {
        CombatManager manager = injectCombat(true);
        tag(manager);
        player.addAttachment(plugin, CombatTagFeature.BYPASS_PERMISSION, true);
        assertTrue(player.hasPermission(CombatTagFeature.BYPASS_PERMISSION),
                "precondition: bypass attachment must grant " + CombatTagFeature.BYPASS_PERMISSION);
        KitLoader loader = loaderFor(0);
        sentinelInInventory();

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertKitInInventory();
    }

    @Test
    void blockKitActionsDisabledAllowsTaggedLoad() throws Exception {
        CombatManager manager = injectCombat(false);
        tag(manager);
        KitLoader loader = loaderFor(0);
        sentinelInInventory();

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertKitInInventory();
    }

    @Test
    void cooldownGateStillBlocksSecondLoad() throws Exception {
        injectCombat(true);
        KitLoader loader = loaderFor(5);
        sentinelInInventory();

        assertTrue(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }));
        assertKitInInventory();

        sentinelInInventory();
        assertFalse(loader.loadKitInternal(player, KIT_ID, () -> { }, false, () -> { }),
                "second loud load inside the cooldown window must be blocked");
        assertEquals(Material.DIAMOND, player.getInventory().getItem(0).getType());
        assertTrue(lang.sentKeys.contains("error.kit-load-cooldown"),
                "expected error.kit-load-cooldown feedback, got " + lang.sentKeys);
    }

    private void tag(CombatManager manager) {
        manager.tagBoth(player.getUniqueId(), opponent.getUniqueId(), CombatCause.PLAYER_MELEE);
    }

    private void sentinelInInventory() {
        player.getInventory().setItem(0, new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));
    }

    private void assertKitInInventory() {
        assertEquals(Material.EMERALD, player.getInventory().getItem(0).getType());
        assertEquals(2, player.getInventory().getItem(0).getAmount());
    }

    /** Injects a real CombatManager into plugin.combat() (CombatTagFeatureZoneTest pattern). */
    private CombatManager injectCombat(boolean blockKitActions) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", true);
        yaml.set("enforcement.block-kit-actions", blockKitActions);
        CombatConfig config = CombatConfig.from(yaml, Logger.getLogger("test"));
        CombatManager manager = new CombatManager(config);
        Field field = CombatTagFeature.class.getDeclaredField("combatManager");
        field.setAccessible(true);
        field.set(plugin.combat(), manager);
        return manager;
    }

    private KitLoader loaderFor(int cooldownSeconds) {
        lang = new RecordingLang(plugin);
        KitsContext ctx = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("kits.load-overflow", "destroy");
        config.set("kits.load-cooldown-seconds", cooldownSeconds);
        ctx.setConfig(config);
        ctx.setLang(lang);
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

    private static final class RecordingLang extends Lang {
        private final List<String> sentKeys = new ArrayList<>();

        RecordingLang(Plugin plugin) {
            super(plugin);
        }

        @Override public void send(CommandSender sender, String key) {
            sentKeys.add(key);
        }

        @Override public void send(CommandSender sender, String key, String... pairs) {
            sentKeys.add(key);
        }
    }
}
