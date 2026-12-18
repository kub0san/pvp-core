package org.pvpcore.features.practice.bot;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.practice.model.RegearMode;

/** Pure defensive decisions for the practice bot. */
public final class BotDecisions {

    /** No totem anywhere. */
    public static final int NO_TOTEM = -1;

    /** Ticks between passive regen heals (1 HP per period while enabled and hurt). */
    public static final long REGEN_PERIOD_TICKS = 80;

    private BotDecisions() {
    }

    /** First reserve index holding a totem of undying, else {@link #NO_TOTEM}. */
    public static int totemSourceInReserve(ItemStack[] reserve35) {
        if (reserve35 == null) {
            return NO_TOTEM;
        }
        for (int i = 0; i < reserve35.length; i++) {
            ItemStack stack = reserve35[i];
            if (stack != null && stack.getType() == Material.TOTEM_OF_UNDYING) {
                return i;
            }
        }
        return NO_TOTEM;
    }

    /**
     * Removes exactly one totem from the first reserve stack holding one
     * (nulling the slot at 0) and returns that index, else {@link #NO_TOTEM}.
     */
    public static int takeTotemFromReserve(ItemStack[] reserve35) {
        int index = totemSourceInReserve(reserve35);
        if (index == NO_TOTEM) {
            return NO_TOTEM;
        }
        ItemStack stack = reserve35[index];
        if (stack.getAmount() <= 1) {
            reserve35[index] = null;
        } else {
            stack.setAmount(stack.getAmount() - 1);
        }
        return index;
    }

    /**
     * Removes one totem from the first reserve stack holding one and returns it
     * (amount 1, metadata preserved), or null when the reserve has none.
     */
    public static ItemStack takeTotemStack(ItemStack[] reserve35) {
        int index = totemSourceInReserve(reserve35);
        if (index == NO_TOTEM) {
            return null;
        }
        ItemStack stack = reserve35[index];
        ItemStack taken = stack.clone();
        taken.setAmount(1);
        if (stack.getAmount() <= 1) {
            reserve35[index] = null;
        } else {
            stack.setAmount(stack.getAmount() - 1);
        }
        return taken;
    }

    /**
     * Delay before a popped-hand totem refill runs. Never 0: inside the live
     * EntityResurrectEvent the mannequin is at 0 HP and reports invalid, so a
     * synchronous refill is dropped before vanilla finishes the pop.
     */
    public static long totemRefillDelayTicks(int pingMs) {
        return Math.max(1, BotReactionScheduler.delayTicks(pingMs));
    }

    /** Tick at which the shield becomes usable again after a stun. */
    public static long shieldDisabledUntilTick(long nowTick, double cooldownSeconds) {
        return nowTick + Math.round(cooldownSeconds * 20);
    }

    /**
     * True iff an axe hit should stun the shield now: the hit was actually
     * blocked and the bot is not already stunned (a stun never refreshes while
     * stunned). A fully absorbed non-blocked hit also reports zero final damage;
     * accepted, see PracticeListener.
     */
    public static boolean shieldStunApplies(boolean actuallyBlocked, long nowTick,
                                            long shieldDisabledUntilTick) {
        return actuallyBlocked && nowTick >= shieldDisabledUntilTick;
    }

    /** True iff a passive regen heal is due this tick. */
    public static boolean regenDue(boolean naturalRegen, double health, double maxHealth,
                                   long nowTick, long nextRegenTick) {
        return naturalRegen && health > 0 && health < maxHealth && nowTick >= nextRegenTick;
    }

    public static boolean shouldRegear(RegearMode mode, double health, double threshold,
                                       long msSinceDamage) {
        if (mode == null) {
            return false;
        }
        return switch (mode) {
            case ON_DEATH -> false; // the death path owns it
            case IDLE_3S -> msSinceDamage >= 3_000;
            case THRESHOLD -> health < threshold;
            case OFF -> false;
        };
    }

    /**
     * True iff a delayed totem refill may run: no kit was applied since the pop
     * (generation unchanged) and the target hand does not already hold a totem.
     */
    public static boolean shouldRefillTotem(long capturedGeneration, long currentGeneration,
                                            boolean handHasTotem) {
        return shouldRefillTotem(capturedGeneration, currentGeneration, handHasTotem, true);
    }

    /** As above, and never when auto-totem was turned off during the delay. */
    public static boolean shouldRefillTotem(long capturedGeneration, long currentGeneration,
                                            boolean handHasTotem, boolean autoTotem) {
        return autoTotem && capturedGeneration == currentGeneration && !handHasTotem;
    }
}
