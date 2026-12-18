package org.pvpcore.features.practice.gui;

import org.bukkit.inventory.ItemStack;
import org.pvpcore.config.kits.KitsSettings;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.PublicKit;
import org.pvpcore.features.kits.PublicKitState;
import org.pvpcore.util.kits.KitSlots;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads personal and public kits through the public KitManager seam only. */
public final class PracticeKitSource {

    private PracticeKitSource() {
    }

    /**
     * One selectable kit. {@code state} is only meaningful for public kits: the
     * registry lists a kit before its contents are loaded, so a null
     * {@code contents} entry must be shown as unavailable instead of being applied.
     */
    public record KitEntry(String id, String label, ItemStack[] contents, boolean publicKit,
                           PublicKitState state) {

        public KitEntry(String id, String label, ItemStack[] contents, boolean publicKit) {
            this(id, label, contents, publicKit, PublicKitState.LOADED);
        }

        /** False for a public kit whose contents are unloaded, loading, missing or failed. */
        public boolean available() {
            return contents != null;
        }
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
            ItemStack[] contents = kits.getPublicKit(kit.id);
            PublicKitState state = contents != null ? PublicKitState.LOADED : kits.publicKitState(kit.id);
            entries.add(new KitEntry(kit.id, kit.name == null ? kit.id : kit.name,
                    contents, true, state == null ? PublicKitState.UNLOADED : state));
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

    /** Reads {@code kits.max-slots} through the typed kits settings; the kits context is the only source. */
    public static int maxSlots(KitsSettings kitsSettings) {
        return kitsSettings == null ? KitSlots.DEFAULT_LIMIT : kitsSettings.maxKits();
    }
}
