package org.pvpcore.features.kits;

import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;

/** Stored layouts and ownership rules shared by kit saving, loading, and editors. */
public final class KitContents {
    public static final int INVENTORY_SIZE = 41;
    public static final int ENDERCHEST_SIZE = 27;
    public static final int ROOM_SIZE = 45;

    private KitContents() {}

    public static boolean hasSize(ItemStack[] items, int size) {
        return items != null && items.length == size;
    }

    public static boolean isEmpty(ItemStack[] items) {
        if (items == null) return true;
        for (ItemStack item : items) {
            if (!isEmpty(item)) return false;
        }
        return true;
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    public static ItemStack[] copy(ItemStack[] items) {
        if (items == null) return null;
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) copy[i] = items[i] == null ? null : items[i].clone();
        return copy;
    }

    public static ItemStack[] copyRange(ItemStack[] items, int start, int count) {
        Objects.checkFromIndexSize(start, count, items.length);
        return copy(Arrays.copyOfRange(items, start, start + count));
    }

    /** Returns an owned, nonempty snapshot, or null when the save is invalid. */
    static ItemStack[] prepare(ItemStack[] items, boolean enderchest) {
        if (!hasSize(items, enderchest ? ENDERCHEST_SIZE : INVENTORY_SIZE)) return null;
        ItemStack[] prepared = copy(items);
        for (int i = 0; i < prepared.length; i++) {
            if (isEmpty(prepared[i])) prepared[i] = null;
        }
        if (!enderchest) {
            // Use strict EquipmentSlot matching instead of string contains.
            // A non-empty armor item in the wrong slot rejects the whole kit.
            if (!keepArmor(prepared, 36, org.bukkit.inventory.EquipmentSlot.FEET)) return null;
            if (!keepArmor(prepared, 37, org.bukkit.inventory.EquipmentSlot.LEGS)) return null;
            if (!keepArmor(prepared, 38, org.bukkit.inventory.EquipmentSlot.CHEST)) return null;
            if (!keepArmor(prepared, 39, org.bukkit.inventory.EquipmentSlot.HEAD)) return null;
        }
        return isEmpty(prepared) ? null : prepared;
    }

    /** Returns true when the slot is acceptable (empty or correct slot). */
    private static boolean keepArmor(ItemStack[] items, int slot, org.bukkit.inventory.EquipmentSlot expectedSlot) {
        ItemStack item = items[slot];
        if (item == null) return true;
        if (item.getType().getEquipmentSlot() != expectedSlot) {
            return false;
        }
        return true;
    }
}
