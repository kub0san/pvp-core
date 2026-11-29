package org.pvpcore.gui.kits;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class GUIEditorContextTest {
    private ServerMock server;
    private PluginMock plugin;
    private GUI gui;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        gui = new GUI(plugin, null);
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void flushOpenEditorOnInvalidInventoryKeepsEditorContext() {
        Player player = server.addPlayer();
        Inventory wrongSize = Bukkit.createInventory(null, 9);
        player.openInventory(wrongSize);
        GUI.EditorContext context = new GUI.EditorContext(GUI.EditorType.KIT, 0, null, null, null);
        GUI.setEditorContext(player, context);

        gui.flushOpenEditor(player);

        assertNotNull(GUI.peekEditorContext(player), "invalid flush must not drop the editor context");
    }
}