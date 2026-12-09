package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarterKitsTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void crystalStarterKitIsFullInventoryWithCrystalsAndBlastArmour() {
        ItemStack[] kit = StarterKits.starterKit("crystal");
        assertNotNull(kit);
        assertEquals(41, kit.length);
        assertTrue(Arrays.stream(kit).anyMatch(i -> i != null && i.getType() == Material.END_CRYSTAL));
        assertEquals(Material.NETHERITE_CHESTPLATE, kit[38].getType());
        Enchantment blast = Enchantment.getByKey(NamespacedKey.minecraft("blast_protection"));
        assertNotNull(blast);
        assertEquals(4, kit[38].getItemMeta().getEnchantLevel(blast));
    }

    @Test
    void swordStarterKitHasSharpDiamondSword() {
        ItemStack[] kit = StarterKits.starterKit("sword");
        assertNotNull(kit);
        Enchantment sharpness = Enchantment.getByKey(NamespacedKey.minecraft("sharpness"));
        assertNotNull(sharpness);
        assertTrue(Arrays.stream(kit).anyMatch(i -> i != null
                && i.getType() == Material.DIAMOND_SWORD
                && i.getItemMeta().getEnchantLevel(sharpness) >= 5));
    }

    @Test
    void unknownKitIdReturnsNull() {
        assertNull(StarterKits.starterKit("does-not-exist"));
    }
}
