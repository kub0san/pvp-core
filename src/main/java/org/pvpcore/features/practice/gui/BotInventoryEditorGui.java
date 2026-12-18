package org.pvpcore.features.practice.gui;

import com.github.stefvanschie.inventoryframework.gui.type.ChestGui;
import com.github.stefvanschie.inventoryframework.pane.StaticPane;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.practice.PracticeModule;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.model.BotSettings;
import org.pvpcore.gui.base.GuiDock;
import org.pvpcore.gui.base.GuiFrame;
import org.pvpcore.gui.base.GuiGuard;
import org.pvpcore.gui.base.GuiScreen;
import org.pvpcore.gui.base.GuiSession;
import org.pvpcore.gui.base.GuiTheme;
import org.pvpcore.util.kits.SoundManager;

/**
 * 54-slot bot inventory template editor. Items dragged in from the player's
 * inventory are cloned into the template; nothing ever moves between the
 * template and the real inventory. The template is saved back when the editor
 * closes, so Back/ESC never discards edits silently.
 */
public final class BotInventoryEditorGui extends GuiScreen {

    private static final int ARMOR_SLOT_START = BotSettings.ARMOR_OFFSET;
    private static final int ARMOR_SLOT_END = BotSettings.ARMOR_OFFSET + 4; // exclusive
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private final PracticeModule module;
    private final BotSettings settings;
    private final ItemStack[] template;

    public BotInventoryEditorGui(GuiSession session, Player player, PracticeModule module,
                                 BotSettings settings) {
        super(session, player, 6, GuiFrame.Density.EDITOR_ARMOR, "pvpcore.practice.use", null);
        this.module = module;
        this.settings = settings;
        this.template = settings.kitContents();
    }

    public static void open(PracticeModule module, Player player) {
        PracticeSession session = module.manager() == null ? null
                : module.manager().session(player.getUniqueId());
        if (session == null) {
            module.messages().notReady(player);
            return;
        }
        new BotInventoryEditorGui(GuiSession.ofPlugin(module.plugin()), player,
                module, session.settings()).show();
    }

    @Override
    protected String title() {
        return "Bot inventory";
    }

    @Override
    protected void renderContent(StaticPane content) {
        content.addItem(GuiScreen.wrap(session.plugin(), GuiTheme.named(Material.CHEST,
                        GuiTheme.AQUA + "<bold>Copy my inventory</bold>",
                        GuiTheme.hint("Click", "copy")),
                (p, e) -> {
                    SoundManager.playClick(p);
                    ItemStack[] own = BotInventoryMapping.templateFromPlayerInventory(p.getInventory());
                    System.arraycopy(own, 0, template, 0, template.length);
                    refresh();
                }, player), 0, 5);

        content.addItem(GuiScreen.wrap(session.plugin(), GuiTheme.named(Material.BOOK,
                        GuiTheme.AQUA + "<bold>Slot guide</bold>",
                        GuiTheme.dim("0-35 inventory"),
                        GuiTheme.dim("36 boots · 37 leggings · 38 chest · 39 helmet · 40 offhand")),
                (p, e) -> { }, player), 2, 5);

        content.addItem(GuiScreen.wrap(session.plugin(), GuiTheme.named(Material.LIME_DYE,
                        GuiTheme.GREEN + "<bold>Save & back</bold>",
                        GuiTheme.hint("Click", "save")),
                (p, e) -> {
                    SoundManager.playClick(p);
                    saveToCurrentSettings(p);
                    PracticeSession session = module.manager().session(p.getUniqueId());
                    if (session != null && session.bot() != null && session.bot().entity() != null) {
                        session.bot().applyKit(session.settings().kitContents());
                    }
                    PracticeMainGui.open(module, p);
                }, player), 4, 5);

        content.addItem(GuiScreen.wrap(session.plugin(), GuiTheme.named(Material.BARRIER,
                        GuiTheme.RED + "<bold>Clear</bold>",
                        GuiTheme.hint("Click", "clear")),
                (p, e) -> {
                    SoundManager.playClick(p);
                    java.util.Arrays.fill(template, null);
                    refresh();
                }, player), 8, 5);
    }

    @Override
    protected void renderChrome(StaticPane chrome) {
        GuiDock.of(this).back((p, e) -> {
            SoundManager.playClick(p);
            PracticeMainGui.open(module, p);
        }).applyTo(chrome);
    }

    /** Autosave on any close (Back, ESC, session end) into the session's current settings. */
    @Override
    protected void configure(ChestGui chest) {
        chest.setOnClose(event -> {
            if (event.getPlayer() instanceof Player closer) {
                saveToCurrentSettings(closer);
            }
        });
    }

    /** Re-resolves the session at save time: the settings object may have been replaced while open. */
    private void saveToCurrentSettings(Player p) {
        PracticeSession session = module.manager() == null ? null
                : module.manager().session(p.getUniqueId());
        if (session != null) {
            session.settings().setKitContents(template, "custom");
        }
    }

    @Override
    protected void afterInventory(Inventory inventory, boolean refresh) {
        for (int slot = 0; slot < BotSettings.KIT_SLOTS; slot++) {
            inventory.setItem(slot, BotInventoryMapping.cloneOrNull(template[slot]));
        }
    }

    @Override
    protected void protect(ChestGui chest) {
        GuiGuard.editable(chest, "pvpcore.practice.use", null,
                raw -> raw >= 0 && raw < BotSettings.KIT_SLOTS, topSize(),
                this::onTopClick, null);
        chest.setOnGlobalDrag(event -> {
            for (int raw : event.getRawSlots()) {
                if (raw >= 0 && raw < topSize()
                        && !(raw >= 0 && raw < BotSettings.KIT_SLOTS)) {
                    event.setCancelled(true);
                    return;
                }
            }
            ItemStack cursor = event.getCursor();
            boolean touchedTemplate = false;
            for (int raw : event.getRawSlots()) {
                if (raw >= 0 && raw < BotSettings.KIT_SLOTS) {
                    if (!acceptsArmor(raw, cursor)) {
                        event.setCancelled(true);
                        module.messages().sendMessage(player, "invalid-armor-slot");
                        return;
                    }
                    touchedTemplate = true;
                    template[raw] = BotInventoryMapping.cloneOrNull(cursor);
                }
            }
            if (touchedTemplate) {
                event.setCancelled(true);
                refresh();
            }
        });
    }

    /** Armor template slots only accept an item made for that equipment slot; empty always clears. */
    static boolean acceptsArmor(int rawSlot, ItemStack item) {
        if (rawSlot < ARMOR_SLOT_START || rawSlot >= ARMOR_SLOT_END) {
            return true;
        }
        if (item == null || item.getType().isAir()) {
            return true;
        }
        return item.getType().getEquipmentSlot() == ARMOR_SLOTS[rawSlot - ARMOR_SLOT_START];
    }

    static boolean isForbiddenTemplateAction(InventoryAction action, ClickType click) {
        return action == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || action == InventoryAction.HOTBAR_SWAP
                || action == InventoryAction.HOTBAR_MOVE_AND_READD
                || action == InventoryAction.COLLECT_TO_CURSOR
                || click == ClickType.SWAP_OFFHAND;
    }

    private void onTopClick(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        ItemStack cursor = event.getCursor();
        boolean rejectedArmor = raw >= 0 && raw < BotSettings.KIT_SLOTS
                && cursor != null && !cursor.getType().isAir() && !acceptsArmor(raw, cursor);
        if (applyTemplateClick(template, event)) {
            refresh();
        } else if (rejectedArmor) {
            module.messages().sendMessage(player, "invalid-armor-slot");
        }
    }

    /**
     * Applies one click on a template slot and always cancels it. The unconditional
     * cancel closes the dupe race: {@link #refresh()} is deferred to the next tick, so
     * a second click in the same tick would otherwise read the stale slot and let
     * vanilla pick a free copy onto the cursor.
     *
     * @return true when the template changed and the view must be refreshed
     */
    static boolean applyTemplateClick(ItemStack[] template, InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= BotSettings.KIT_SLOTS) {
            return false;
        }
        event.setCancelled(true);
        if (isForbiddenTemplateAction(event.getAction(), event.getClick())) {
            return false;
        }
        ItemStack cursor = event.getCursor();
        if (cursor != null && !cursor.getType().isAir()) {
            if (!acceptsArmor(raw, cursor)) {
                return false; // onTopClick reports the rejected armor slot
            }
            template[raw] = BotInventoryMapping.cloneOrNull(cursor);
            return true;
        }
        if (template[raw] != null) {
            // Empty cursor: clear the template slot; never pull into the player's inventory.
            template[raw] = null;
            return true;
        }
        return false;
    }
}
