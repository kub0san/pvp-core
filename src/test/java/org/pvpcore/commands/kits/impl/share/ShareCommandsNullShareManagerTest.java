package org.pvpcore.commands.kits.impl.share;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.KitsCommands;
import org.pvpcore.features.kits.KitsContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression: share commands must not NPE while kits has no share manager (reload/early enable). */
class ShareCommandsNullShareManagerTest {

    private ServerMock server;
    private Player player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        KitsCommands.setActiveKits(new KitsContext(plugin)); // isEnabled() true, kitShareManager() null
        player = server.addPlayer("Sender");
        server.addPlayer("Target");
    }

    @AfterEach
    void tearDown() {
        KitsCommands.setActiveKits(null);
        MockBukkit.unmock();
    }

    @Test
    void shareKitCodeDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareKitCommand().onCommand(player, null, "sharekit", new String[]{"1"});
        });
    }

    @Test
    void shareKitDirectDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareKitCommand().onCommand(player, null, "sharekit", new String[]{"1", "Target"});
        });
    }

    @Test
    void shareEcDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareECKitCommand().onCommand(player, null, "shareec", new String[]{"1", "Target"});
        });
    }

    @Test
    void shareAcceptDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareAcceptCommand().onCommand(player, null, "shareaccept", new String[]{"ABC123"});
        });
    }

    @Test
    void shareDeclineDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareDeclineCommand().onCommand(player, null, "sharedecline", new String[]{"ABC123"});
        });
    }

    @Test
    void shareResponseTabCompleteIsEmptyWithoutShareManager() {
        assertEquals(List.of(), new ShareAcceptCommand().onTabComplete(player, null, "shareaccept", new String[]{"A"}));
    }

    @Test
    void transferKitsDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new TransferKitsCommand().onCommand(player, null, "transferkits", new String[]{"Target"});
        });
    }

    @Test
    void copyKitDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new CopyKitCommand().onCommand(player, null, "copykit", new String[]{"ABC123"});
        });
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override
        public void onLoad() {
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }
}
