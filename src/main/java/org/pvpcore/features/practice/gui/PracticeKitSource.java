package org.pvpcore.features.practice.gui;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.PublicKit;
import org.pvpcore.util.kits.KitSlots;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads personal and public kits through the public KitManager seam only. */
public final class PracticeKitSource {

    private PracticeKitSource() {
    }

    public record KitEntry(String id, String label, ItemStack[] contents, boolean publicKit) {
    }

    public static List<KitEntry> personal(KitManager kits, UUID playerId, int maxSlots) {
        List<KitEntry> entries = new ArrayList<>();
        if (kits == null || playerId == null) {
            return entries;
        }
        for (int slot = 1; slot <= maxSlots; slot++) {
            ItemStack[] contents = kits.getPlayerKit(playerId, slot);
            if (contents != null) {
                entries.add(new KitEntry(String.valueOf(slot), "Kit " + slot, contents, false));
            }
        }
        return entries;
    }

    public static List<KitEntry> publicKits(KitManager kits) {
        List<KitEntry> entries = new ArrayList<>();
        if (kits == null) {
            return entries;
        }
        for (PublicKit kit : kits.getPublicKitList()) {
            if (kit == null) {
                continue;
            }
            entries.add(new KitEntry(kit.id, kit.name == null ? kit.id : kit.name,
                    kits.getPublicKit(kit.id), true));
        }
        return entries;
    }

    public static List<KitEntry> page(List<KitEntry> entries, int page, int pageSize) {
        if (entries == null || pageSize <= 0) {
            return List.of();
        }
        int from = Math.max(0, page) * pageSize;
        if (from >= entries.size()) {
            return List.of();
        }
        return entries.subList(from, Math.min(entries.size(), from + pageSize));
    }

    /** Reads {@code kits.max-slots}; the kits context config is the only source. */
    public static int maxSlots(FileConfiguration kitsConfig) {
        int configured = kitsConfig == null
                ? KitSlots.DEFAULT_LIMIT
                : kitsConfig.getInt("kits.max-slots", KitSlots.DEFAULT_LIMIT);
        return Math.max(KitSlots.MIN_LIMIT, Math.min(KitSlots.MAX_LIMIT, configured));
    }
}
