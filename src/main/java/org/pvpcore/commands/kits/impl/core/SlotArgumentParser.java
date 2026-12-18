package org.pvpcore.commands.kits.impl.core;

import org.jetbrains.annotations.Nullable;

public final class SlotArgumentParser {
    private SlotArgumentParser() {
    }

    public static @Nullable Integer parseSlot(String slotArgument) {
        if (slotArgument == null) {
            return null;
        }
        try {
            return Integer.parseInt(slotArgument);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    public static @Nullable Integer parseSlotInRange(String slotArgument, int min, int max) {
        Integer slot = parseSlot(slotArgument);
        if (slot == null || slot < min || slot > max) {
            return null;
        }
        return slot;
    }
}
