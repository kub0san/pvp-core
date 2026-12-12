package org.pvpcore.features.practice.bot;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.pvpcore.features.practice.model.BotSettings;
import org.pvpcore.features.practice.model.RegearMode;

/** Pure defensive decisions for the practice bot. */
public final class BotDecisions {

    /** No totem anywhere. */
    public static final int NO_TOTEM = -1;

    private BotDecisions() {
    }

    /**
     * First main-inventory totem slot, else {@link BotSettings#OFFHAND_SLOT}, else
     * {@link #NO_TOTEM}. The sentinel is a slot index, not an item.
     */
    public static int totemSourceSlot(PlayerInventory inventory) {
        if (inventory == null) {
            return NO_TOTEM;
        }
        for (int slot = 0; slot < BotSettings.MAIN_SLOTS; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack != null && stack.getType() == Material.TOTEM_OF_UNDYING) {
                return slot;
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (offhand != null && offhand.getType() == Material.TOTEM_OF_UNDYING) {
            return BotSettings.OFFHAND_SLOT;
        }
        return NO_TOTEM;
    }

    /** Auto shield owns the offhand, so totems then go to the main hand. */
    public static boolean totemGoesToOffhand(boolean autoShield) {
        return !autoShield;
    }

    public static boolean shouldRegear(RegearMode mode, double health, double threshold,
                                       long msSinceDamage) {
        if (mode == null) {
            return false;
        }
        return switch (mode) {
            case ON_DEATH -> false; // the death path owns it
            case IDLE_3S -> msSinceDamage >= 60_000;
            case THRESHOLD -> health < threshold;
            case OFF -> false;
        };
    }

    /** No natural regen is approximated by pinning food to 17 (no regen, no starvation). */
    public static int foodLevel(boolean naturalRegen) {
        return naturalRegen ? 20 : 17;
    }
}
