package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertNull;

class KitContentsTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void wrongArmorSlotIsRejectedInsteadOfSilentlyRemoved() {
        ItemStack[] items = new ItemStack[KitContents.INVENTORY_SIZE];
        items[0] = new ItemStack(Material.STONE);
        items[36] = new ItemStack(Material.DIAMOND_HELMET); // HEAD item in FEET slot

        assertNull(KitContents.prepare(items, false));
    }

    @Test
    void invalidSizeReturnsNull() {
        assertNull(KitContents.prepare(new ItemStack[5], false));
    }

    @Test
    void emptyKitReturnsNull() {
        assertNull(KitContents.prepare(new ItemStack[KitContents.INVENTORY_SIZE], false));
    }
}