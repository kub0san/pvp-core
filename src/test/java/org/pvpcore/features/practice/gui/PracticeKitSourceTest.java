package org.pvpcore.features.practice.gui;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.pvpcore.features.kits.PublicKitState;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeKitSourceTest {

    @Test
    void pagesClampAndSlice() {
        List<PracticeKitSource.KitEntry> entries = IntStream.range(1, 100)
                .mapToObj(i -> new PracticeKitSource.KitEntry("k" + i, "k" + i, new ItemStack[41], false))
                .toList();
        assertEquals(45, PracticeKitSource.page(entries, 0, 45).size());
        assertEquals(9, PracticeKitSource.page(entries, 2, 45).size()); // 99 entries, last page
        assertTrue(PracticeKitSource.page(entries, 9, 45).isEmpty());
    }

    @Test
    void aKitWithoutContentsIsUnavailableInEveryState() {
        for (PublicKitState state : PublicKitState.values()) {
            PracticeKitSource.KitEntry entry =
                    new PracticeKitSource.KitEntry("k", "K", null, true, state);
            assertFalse(entry.available(), state.name());
        }
        PracticeKitSource.KitEntry loaded = new PracticeKitSource.KitEntry(
                "k", "K", new ItemStack[41], true, PublicKitState.LOADED);
        assertTrue(loaded.available());
    }
}
