package org.pvpcore.features.kits;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** A missing share target is a normal command outcome, never an NPE. */
class KitShareManagerTargetTest {

    private ServerMock server;
    private KitShareManager manager;
    private Player sender;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        manager = new KitShareManager(new KitsContext(plugin));
        sender = server.addPlayer("Sender");
    }

    @AfterEach
    void tearDown() {
        KitShareManager.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void nullTargetIsRejectedWithoutThrowing() {
        assertDoesNotThrow(() -> manager.sendKitShareRequest(sender, 1, null));
        assertDoesNotThrow(() -> manager.sendECShareRequest(sender, 1, null));
        assertDoesNotThrow(() -> manager.sendTransferRequest(sender, null));
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
        @Override public void onDisable() { }
    }
}
