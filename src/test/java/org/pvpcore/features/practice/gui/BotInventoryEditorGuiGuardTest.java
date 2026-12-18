package org.pvpcore.features.practice.gui;

import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotInventoryEditorGuiGuardTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void templateActionsThatCouldDuplicateItemsAreForbidden() {
        assertTrue(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.HOTBAR_MOVE_AND_READD, ClickType.LEFT));
        assertTrue(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.COLLECT_TO_CURSOR, ClickType.LEFT));
        assertTrue(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.MOVE_TO_OTHER_INVENTORY, ClickType.SHIFT_LEFT));
        assertTrue(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.HOTBAR_SWAP, ClickType.NUMBER_KEY));
        assertTrue(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.SWAP_WITH_CURSOR, ClickType.SWAP_OFFHAND));
        assertFalse(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.PLACE_ALL, ClickType.LEFT));
        assertFalse(BotInventoryEditorGui.isForbiddenTemplateAction(
                InventoryAction.PICKUP_ALL, ClickType.LEFT));
    }

    @Test
    void armorSlotsOnlyAcceptMatchingArmor() {
        assertTrue(BotInventoryEditorGui.acceptsArmor(36, new ItemStack(Material.NETHERITE_BOOTS)));
        assertTrue(BotInventoryEditorGui.acceptsArmor(39, new ItemStack(Material.NETHERITE_HELMET)));
        assertFalse(BotInventoryEditorGui.acceptsArmor(36, new ItemStack(Material.NETHERITE_HELMET)));
        assertFalse(BotInventoryEditorGui.acceptsArmor(39, new ItemStack(Material.SHIELD)));
        assertTrue(BotInventoryEditorGui.acceptsArmor(36, null), "empty clears the slot");
        assertTrue(BotInventoryEditorGui.acceptsArmor(0, new ItemStack(Material.DIAMOND_SWORD)),
                "non-armor slots keep their usual rules");
    }
}
