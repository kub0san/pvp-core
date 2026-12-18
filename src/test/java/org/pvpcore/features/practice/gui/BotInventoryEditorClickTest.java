package org.pvpcore.features.practice.gui;

import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.pvpcore.features.practice.model.BotSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotInventoryEditorClickTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private static InventoryClickEvent click(InventoryView view, int rawSlot,
                                             ClickType click, InventoryAction action) {
        return new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER,
                rawSlot, click, action);
    }

    @Test
    void repeatedClicksOnAnEmptiedSlotNeverExtractTheStaleItem() {
        PlayerMock player = server.addPlayer();
        InventoryView view = player.getOpenInventory();
        ItemStack[] template = new ItemStack[BotSettings.KIT_SLOTS];
        template[0] = new ItemStack(Material.DIAMOND_SWORD);

        InventoryClickEvent first = click(view, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        assertTrue(BotInventoryEditorGui.applyTemplateClick(template, first));
        assertTrue(first.isCancelled());
        assertNull(template[0]);

        // Same tick, before refresh(): the slot still shows the old item, so the
        // second click must be cancelled too or vanilla hands the item to the cursor.
        InventoryClickEvent second = click(view, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        assertFalse(BotInventoryEditorGui.applyTemplateClick(template, second));
        assertTrue(second.isCancelled());
        assertEquals(Material.AIR, player.getItemOnCursor().getType());
    }

    @Test
    void placingFromTheCursorClonesIntoTheTemplateAndKeepsTheCursor() {
        PlayerMock player = server.addPlayer();
        InventoryView view = player.getOpenInventory();
        ItemStack[] template = new ItemStack[BotSettings.KIT_SLOTS];
        player.setItemOnCursor(new ItemStack(Material.SHIELD));

        InventoryClickEvent place = click(view, 40, ClickType.LEFT, InventoryAction.PLACE_ALL);
        assertTrue(BotInventoryEditorGui.applyTemplateClick(template, place));
        assertTrue(place.isCancelled());
        assertEquals(Material.SHIELD, template[40].getType());
        assertEquals(Material.SHIELD, player.getItemOnCursor().getType());
    }

    @Test
    void forbiddenActionsAreCancelledWithoutChangingTheTemplate() {
        PlayerMock player = server.addPlayer();
        InventoryView view = player.getOpenInventory();
        ItemStack[] template = new ItemStack[BotSettings.KIT_SLOTS];
        template[0] = new ItemStack(Material.DIAMOND_SWORD);

        InventoryClickEvent shiftMove = click(view, 0, ClickType.SHIFT_LEFT,
                InventoryAction.MOVE_TO_OTHER_INVENTORY);
        assertFalse(BotInventoryEditorGui.applyTemplateClick(template, shiftMove));
        assertTrue(shiftMove.isCancelled());
        assertEquals(Material.DIAMOND_SWORD, template[0].getType());
    }

    @Test
    void clicksOutsideTheTemplateSlotsAreLeftAlone() {
        PlayerMock player = server.addPlayer();
        InventoryView view = player.getOpenInventory();
        ItemStack[] template = new ItemStack[BotSettings.KIT_SLOTS];

        InventoryClickEvent outside = click(view, BotSettings.KIT_SLOTS, ClickType.LEFT,
                InventoryAction.PICKUP_ALL);
        assertFalse(BotInventoryEditorGui.applyTemplateClick(template, outside));
        assertFalse(outside.isCancelled());
    }
}
