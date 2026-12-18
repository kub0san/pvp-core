package org.pvpcore.mechanic.consistentdurability;

/*
 * Ported from ConsistentDurability (https://github.com/mcpvp-club/ConsistentDurability).
 * Licensed under GPL-3.0.
 */

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

final class DamageCalc {

    private DamageCalc() {
    }

    /**
     * Chance that one durability-damaging hit actually damages the item.
     *
     * <p>Unbreaking is a {@code RemoveBinomial} roll (26.4 {@code Enchantments.java:809-818}):
     * tools keep damage with probability {@code 1/(level+1)}, armour with
     * {@code 0.6 + 0.4/(level+1)}. Shields and elytra use the tool formula.</p>
     */
    static double damageChance(int unbreakingLevel, boolean armorLike) {
        return armorLike
                ? 0.6d + 0.4d / (unbreakingLevel + 1)
                : 1.0d / (unbreakingLevel + 1);
    }

    /**
     * Expected damage of an event Paper only fires when Unbreaking let damage through:
     * {@code E[n - drop | drop < n] = n(1-p) / (1-p^n)}, with {@code drop ~ Binomial(n, p)}.
     *
     * <p>Using the unconditional average {@code n(1-p)} instead would apply Unbreaking a
     * second time and skew durability downwards. For the usual {@code n = 1} the result is
     * exactly 1, so ordinary hits are left untouched.</p>
     */
    static double conditionalAverage(double originalDamage, double damageChance) {
        if (originalDamage <= 0.0) {
            return 0.0;
        }
        double eventChance = 1.0 - Math.pow(damageChance, originalDamage);
        return eventChance <= 0.0
                ? originalDamage
                : originalDamage * (1.0 - damageChance) / eventChance;
    }

    /**
     * Applies the expected Unbreaking damage while keeping modifications another plugin made
     * to the event's final damage (MONITOR runs after them). Without this, recomputing from
     * {@code getOriginalDamage()} would resurrect damage a plugin had reduced.
     */
    static double preservingEventDamage(double expectedDamage, int originalDamage, int eventDamage) {
        if (originalDamage <= 0) {
            return expectedDamage;
        }
        return expectedDamage * ((double) eventDamage / originalDamage);
    }

    /**
     * Reads the fractional durability stored in the PDC, falling back to the
     * integer damage component when the item has never been processed before.
     */
    static double getCurrentDurability(ItemStack item, int maxDurability) {
        Double currentDurability = item.getPersistentDataContainer()
                .get(ConsistentDurabilityMechanic.DURABILITY_KEY, PersistentDataType.DOUBLE);
        if (currentDurability == null) {
            int currentDamage = item.getDataOrDefault(DataComponentTypes.DAMAGE, 0);
            currentDurability = (double) (maxDurability - currentDamage);
        }
        return currentDurability;
    }
}