package org.pvpcore.gui.kits.editor;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.gui.base.GuiLayouts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Issue #93: a cursor stack must never leave the kit-room editor as a mintable clone. */
class KitRoomEditorReclaimCursorTest {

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
    void parksCursorInFirstFreeContentSlotAndClearsIt() {
        Player player = server.addPlayer();
        Inventory top = server.createInventory(null, GuiLayouts.MENU_SIZE);
        top.setItem(0, new ItemStack(Material.STONE));
        player.setItemOnCursor(new ItemStack(Material.DIAMOND));

        KitRoomEditorPage.reclaimCursor(player, top);

        assertTrue(player.getItemOnCursor() == null || player.getItemOnCursor().getType().isAir(),
                "cursor must be cleared so the clone cannot follow the player out");
        assertEquals(Material.DIAMOND, top.getItem(1).getType());
    }

    @Test
    void clearsCursorWhenPageIsFull() {
        Player player = server.addPlayer();
        Inventory top = server.createInventory(null, GuiLayouts.MENU_SIZE);
        for (int i = 0; i < GuiLayouts.KIT_ROOM_CONTENT_END; i++) {
            top.setItem(i, new ItemStack(Material.STONE));
        }
        player.setItemOnCursor(new ItemStack(Material.DIAMOND));

        KitRoomEditorPage.reclaimCursor(player, top);

        assertTrue(player.getItemOnCursor() == null || player.getItemOnCursor().getType().isAir(),
                "a full page must still not leave the clone on the cursor");
    }
}
