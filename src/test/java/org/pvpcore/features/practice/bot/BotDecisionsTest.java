package org.pvpcore.features.practice.bot;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.features.practice.model.RegearMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotDecisionsTest {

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
    void regearModesDecideIndependently() {
        assertFalse(BotDecisions.shouldRegear(RegearMode.ON_DEATH, 20, 6, 999_999)); // death path owns it
        assertFalse(BotDecisions.shouldRegear(RegearMode.IDLE_3S, 20, 6, 59_000));
        assertTrue(BotDecisions.shouldRegear(RegearMode.IDLE_3S, 20, 6, 60_000));
        assertTrue(BotDecisions.shouldRegear(RegearMode.THRESHOLD, 5.9, 6, 0));
        assertFalse(BotDecisions.shouldRegear(RegearMode.THRESHOLD, 6.0, 6, 0));
        assertFalse(BotDecisions.shouldRegear(RegearMode.OFF, 1, 6, 999_999));
    }

    @Test
    void shieldOwnsTheOffhandSoTotemsUseTheMainHand() {
        Player player = server.addPlayer();
        player.getInventory().setItemInOffHand(new ItemStack(Material.SHIELD));
        player.getInventory().setItem(3, new ItemStack(Material.TOTEM_OF_UNDYING));
        assertEquals(3, BotDecisions.totemSourceSlot(player.getInventory()));
        assertFalse(BotDecisions.totemGoesToOffhand(true));
        assertTrue(BotDecisions.totemGoesToOffhand(false));
    }
}
