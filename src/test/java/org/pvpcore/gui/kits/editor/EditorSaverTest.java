package org.pvpcore.gui.kits.editor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import net.kyori.adventure.text.Component;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.inventory.InventoryMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.ItemFilter;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.listeners.kits.KitEditorDropGuard;
import org.pvpcore.util.kits.Lang;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GUI2-5: the delete-confirm callback closes the screen before it runs, so a late
 * deletion flag is consumed by the NEXT inspection close and silently drops that edit.
 * The full confirm harness needs a plugin classloader (GuiConfirm.open calls
 * JavaPlugin.getProvidingPlugin) plus an initialised InventoryFramework, neither of
 * which MockBukkit provides; these tests pin the flag-consumption path directly.
 */
class EditorSaverTest {
    private ServerMock server;
    private PvPCorePlugin plugin;
    private KitsContext kits;
    private RecordingKitManager manager;
    private Player staff;
    private UUID target;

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
        target = UUID.randomUUID();
        ItemStack[] stored = new ItemStack[41];
        stored[0] = new ItemStack(Material.DIAMOND_SWORD);
        manager = new RecordingKitManager(kits, stored);
        kits.setKitManager(manager);
        new GUI(plugin, kits);

        staff = server.addPlayer();
        staff.addAttachment(plugin, "perplayerkit.admin", true);
        staff.addAttachment(plugin, "perplayerkit.kit", true);
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void inspectionEditIsSavedWhenDeleteConfirmLeftNoFlag() {
        // After the fix the delete-confirm callback does not mark a deletion: the confirm
        // screen closes before the callback runs, so there is no flag to consume later.
        assertFalse(GUI.removeKitDeletionFlag(staff), "delete-confirm must not leave a stale flag");

        EditorSaver.save(kits, staff, inspectionContext(), inventoryWith(new ItemStack(Material.DIAMOND_PICKAXE)));

        assertTrue(manager.saved, "a real inspection edit must reach the manager, not be dropped");
        assertEquals(target, manager.savedTarget);
        assertEquals(0, manager.savedSlot);
        assertEquals(Material.DIAMOND_PICKAXE, manager.savedItems[0].getType());
    }

    @Test
    void staleDeletionFlagConsumesAndDropsAnInspectionEdit() {
        // The old late callback set this after the close event had already passed. Document
        // why it had to go: the next inspection close consumes it and loses a real change.
        GUI.markKitDeleted(staff);

        EditorSaver.save(kits, staff, inspectionContext(), inventoryWith(new ItemStack(Material.DIAMOND_PICKAXE)));

        assertFalse(manager.saved, "a stale deletion flag drops the edit");
        assertFalse(GUI.removeKitDeletionFlag(staff), "the stale flag is consumed even though no delete happened");
    }

    @Test
    void publicKitUntouchedCloseAfterDisplayFilteringDoesNotSave() {
        // Stored public kit carries a legacy over-levelled enchant; the editor view is
        // populated display-filtered (sanitized), so an untouched close must skip the save.
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, 9, true);
        sword.setItemMeta(meta);
        ItemStack[] storedPublic = new ItemStack[41];
        storedPublic[0] = sword;
        manager.publicStored = storedPublic;

        Inventory top = Bukkit.createInventory(null, GUI.EditorType.PUBLIC_KIT.topSize());
        top.setItem(GUI.EditorType.PUBLIC_KIT.contentStart(),
                kits.itemFilter().filterItemStack(storedPublic)[0]);

        EditorSaver.save(kits, staff,
                new GUI.EditorContext(GUI.EditorType.PUBLIC_KIT, 0, "testpub", null, null), top);

        assertFalse(manager.publicSaved, "untouched public close must not reach manager.savePublicKit");
    }

    @Test
    void modifiedPublicKitCloseReachesManagerSave() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, 9, true);
        sword.setItemMeta(meta);
        ItemStack[] storedPublic = new ItemStack[41];
        storedPublic[0] = sword;
        manager.publicStored = storedPublic;

        Inventory top = Bukkit.createInventory(null, GUI.EditorType.PUBLIC_KIT.topSize());
        int start = GUI.EditorType.PUBLIC_KIT.contentStart();
        top.setItem(start, kits.itemFilter().filterItemStack(storedPublic)[0]);
        top.setItem(start + 1, new ItemStack(Material.DIAMOND_PICKAXE));

        EditorSaver.save(kits, staff,
                new GUI.EditorContext(GUI.EditorType.PUBLIC_KIT, 0, "testpub", null, null), top);

        assertTrue(manager.publicSaved, "modified public close must reach manager.savePublicKit");
        assertEquals(Material.DIAMOND_PICKAXE, manager.publicSavedItems[1].getType());
    }

    // Issue #77: a stack carried on the cursor must be reclaimed into the editor
    // contents before the save of any close path, never deposited into the
    // player's own inventory (that is what turned right-click copy into a mint).
    @Test
    void flushReclaimsCursorIntoSavedKit() {
        Inventory top = editorTop();
        staff.openInventory(top);
        GUI.setEditorContext(staff, new GUI.EditorContext(GUI.EditorType.KIT, 0, null, null, null));
        staff.setItemOnCursor(new ItemStack(Material.DIAMOND, 3));

        GUI.get().flushOpenEditor(staff);

        assertTrue(manager.saved, "flush must save the editor");
        assertEquals(Material.DIAMOND, manager.savedItems[0].getType());
        assertEquals(3, manager.savedItems[0].getAmount());
        assertTrue(cursorEmpty(staff), "cursor must be cleared by the flush reclaim");
        assertFalse(playerHasDiamond(staff), "reclaimed stack must not reach the player inventory");
    }

    @Test
    void closeReclaimsCursorIntoEditorTop() {
        Inventory top = editorTop();
        staff.openInventory(top);
        GUI.setEditorContext(staff, new GUI.EditorContext(GUI.EditorType.KIT, 0, null, null, null));
        staff.setItemOnCursor(new ItemStack(Material.DIAMOND, 3));

        new KitEditorDropGuard().onClose(new InventoryCloseEvent(staff.getOpenInventory()));

        assertEquals(Material.DIAMOND, top.getItem(0).getType());
        assertEquals(3, top.getItem(0).getAmount());
        assertTrue(cursorEmpty(staff), "cursor must be cleared on close");
        assertFalse(playerHasDiamond(staff), "reclaimed stack must not reach the player inventory");
    }

    @Test
    void quitClearsCursorWithoutMintingToPlayerInventory() {
        Inventory top = editorTop();
        staff.openInventory(top);
        GUI.setEditorContext(staff, new GUI.EditorContext(GUI.EditorType.KIT, 0, null, null, null));
        staff.setItemOnCursor(new ItemStack(Material.DIAMOND, 3));

        new KitEditorDropGuard().onQuit(new PlayerQuitEvent(staff, Component.empty()));

        assertTrue(cursorEmpty(staff), "cursor must not be preserved on quit");
        assertFalse(playerHasDiamond(staff), "quit must not deposit the cursor stack into the player inventory");
        assertEquals(Material.DIAMOND, top.getItem(0).getType(), "cursor stack is reclaimed into the open top");
    }

    // A GUI inventory has no location (MockBukkit inventories invent one, which
    // the production editor validation rightly rejects as a world container).
    private static Inventory editorTop() {
        return new InventoryMock(null, 45, InventoryType.CHEST) {
            @Override public org.bukkit.Location getLocation() {
                return null;
            }
        };
    }

    private static boolean cursorEmpty(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        return cursor == null || cursor.getType().isAir();
    }

    private static boolean playerHasDiamond(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.DIAMOND) return true;
        }
        return false;
    }

    private GUI.EditorContext inspectionContext() {
        return new GUI.EditorContext(GUI.EditorType.INSPECT_KIT, 0, null, target, "Target");
    }

    private static Inventory inventoryWith(ItemStack edit) {
        Inventory inventory = Bukkit.createInventory(null, 45);
        inventory.setItem(0, edit);
        return inventory;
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

    private static final class RecordingKitManager extends KitManager {
        final ItemStack[] stored;
        boolean saved;
        UUID savedTarget;
        int savedSlot;
        ItemStack[] savedItems;

        ItemStack[] publicStored;
        boolean publicSaved;
        String publicSavedId;
        ItemStack[] publicSavedItems;

        RecordingKitManager(KitsContext context, ItemStack[] stored) {
            super(context);
            this.stored = stored;
        }

        @Override public ItemStack[] getPublicKit(String id) {
            return publicStored;
        }

        @Override public boolean savePublicKit(Player player, String id, ItemStack[] kit) {
            publicSaved = true;
            publicSavedId = id;
            publicSavedItems = kit;
            return true;
        }

        @Override public ItemStack[] getPlayerKit(UUID uuid, int slot) {
            return stored;
        }

        @Override public boolean savekit(UUID uuid, int slot, ItemStack[] kit) {
            saved = true;
            savedTarget = uuid;
            savedSlot = slot;
            savedItems = kit;
            return true;
        }

        @Override public boolean savekit(UUID uuid, int slot, ItemStack[] kit, boolean silent) {
            saved = true;
            savedTarget = uuid;
            savedSlot = slot;
            savedItems = kit;
            return true;
        }
    }
}
