package org.pvpcore.gui.base;

import com.github.stefvanschie.inventoryframework.gui.GuiItem;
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

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #82: a permission-denied click must not run the button action. */
class GuiGuardDeniedClickTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private InventoryClickEvent click(PlayerMock player) {
        InventoryView view = player.openInventory(server.createInventory(null, 9));
        return new InventoryClickEvent(
                view, InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    void deniedClickDoesNotInvokeTheButton() {
        PlayerMock player = server.addPlayer();
        InventoryClickEvent event = click(player);
        AtomicBoolean invoked = new AtomicBoolean();
        GuiItem item = GuiScreen.wrap(MockBukkit.createMockPlugin(), new ItemStack(Material.STONE),
                (clicker, click) -> invoked.set(true), player);

        GuiGuard.deny(event, player);
        item.callAction(event);

        assertTrue(event.isCancelled(), "the denied click stays cancelled");
        assertFalse(invoked.get(), "the button action must not run after a permission denial");
    }

    @Test
    void allowedClickStillInvokesTheButton() {
        PlayerMock player = server.addPlayer();
        InventoryClickEvent event = click(player);
        AtomicBoolean invoked = new AtomicBoolean();
        GuiItem item = GuiScreen.wrap(MockBukkit.createMockPlugin(), new ItemStack(Material.STONE),
                (clicker, click) -> invoked.set(true), player);

        item.callAction(event);

        assertTrue(invoked.get());
    }
}
