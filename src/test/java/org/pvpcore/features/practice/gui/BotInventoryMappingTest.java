package org.pvpcore.features.practice.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BotInventoryMappingTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void mapsThe41SlotsToPlayerInventory() {
        Player player = server.addPlayer();
        ItemStack[] kit = new ItemStack[41];
        kit[0] = new ItemStack(Material.DIAMOND_SWORD);
        kit[36] = new ItemStack(Material.IRON_BOOTS);
        kit[37] = new ItemStack(Material.IRON_LEGGINGS);
        kit[38] = new ItemStack(Material.IRON_CHESTPLATE);
        kit[39] = new ItemStack(Material.IRON_HELMET);
        kit[40] = new ItemStack(Material.SHIELD);
        BotInventoryMapping.applyKit(player.getInventory(), kit);
        assertEquals(Material.DIAMOND_SWORD, player.getInventory().getItem(0).getType());
        assertEquals(Material.IRON_BOOTS, player.getInventory().getBoots().getType());
        assertEquals(Material.SHIELD, player.getInventory().getItemInOffHand().getType());
    }
}
