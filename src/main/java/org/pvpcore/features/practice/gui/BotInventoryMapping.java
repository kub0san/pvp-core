package org.pvpcore.features.practice.gui;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.pvpcore.features.practice.model.BotSettings;

/** Translates between the bot's 41-slot kit template and a player inventory. */
public final class BotInventoryMapping {

    private BotInventoryMapping() {
    }

    public static void applyKit(PlayerInventory inventory, ItemStack[] kit41) {
        if (inventory == null) {
            return;
        }
        for (int i = 0; i < BotSettings.MAIN_SLOTS; i++) {
            inventory.setItem(i, cloneOrNull(kit41 == null ? null : at(kit41, i)));
        }
        inventory.setBoots(cloneOrNull(kit41 == null ? null : at(kit41, BotSettings.ARMOR_OFFSET)));
        inventory.setLeggings(cloneOrNull(kit41 == null ? null : at(kit41, BotSettings.ARMOR_OFFSET + 1)));
        inventory.setChestplate(cloneOrNull(kit41 == null ? null : at(kit41, BotSettings.ARMOR_OFFSET + 2)));
        inventory.setHelmet(cloneOrNull(kit41 == null ? null : at(kit41, BotSettings.ARMOR_OFFSET + 3)));
        inventory.setItemInOffHand(cloneOrNull(kit41 == null ? null : at(kit41, BotSettings.OFFHAND_SLOT)));
    }

    public static ItemStack[] fromPlayerInventory(PlayerInventory inventory) {
        ItemStack[] kit = new ItemStack[BotSettings.KIT_SLOTS];
        if (inventory == null) {
            return kit;
        }
        for (int i = 0; i < BotSettings.MAIN_SLOTS; i++) {
            kit[i] = cloneOrNull(inventory.getItem(i));
        }
        kit[BotSettings.ARMOR_OFFSET] = cloneOrNull(inventory.getBoots());
        kit[BotSettings.ARMOR_OFFSET + 1] = cloneOrNull(inventory.getLeggings());
        kit[BotSettings.ARMOR_OFFSET + 2] = cloneOrNull(inventory.getChestplate());
        kit[BotSettings.ARMOR_OFFSET + 3] = cloneOrNull(inventory.getHelmet());
        kit[BotSettings.OFFHAND_SLOT] = cloneOrNull(inventory.getItemInOffHand());
        return kit;
    }

    public static ItemStack cloneOrNull(ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    private static ItemStack at(ItemStack[] kit, int index) {
        return index < kit.length ? kit[index] : null;
    }
}
