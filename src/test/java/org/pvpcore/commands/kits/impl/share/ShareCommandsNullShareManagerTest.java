package org.pvpcore.commands.kits.impl.share;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.KitsCommands;
import org.pvpcore.features.kits.KitShareManager;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.util.kits.Lang;

import java.lang.reflect.Constructor;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Regression: share commands must not NPE while kits has no share manager (reload/early enable). */
class ShareCommandsNullShareManagerTest {

    private ServerMock server;
    private Player player;
    private KitsContext kits;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        kits = new KitsContext(plugin); // isEnabled() true via explicit opt-in, kitShareManager() null
        YamlConfiguration kitsConfig = new YamlConfiguration();
        kitsConfig.set("enabled", true);
        kits.setConfig(kitsConfig);
        KitsCommands.setActiveKits(kits);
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
        assertDisabledFeedback();
    }

    @Test
    void shareKitDirectDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareKitCommand().onCommand(player, null, "sharekit", new String[]{"1", "Target"});
        });
        assertDisabledFeedback();
    }

    @Test
    void shareEcCodeDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareECKitCommand().onCommand(player, null, "shareec", new String[]{"1"});
        });
        assertDisabledFeedback();
    }

    @Test
    void shareEcDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareECKitCommand().onCommand(player, null, "shareec", new String[]{"1", "Target"});
        });
        assertDisabledFeedback();
    }

    @Test
    void shareAcceptDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareAcceptCommand().onCommand(player, null, "shareaccept", new String[]{"ABC123"});
        });
        assertDisabledFeedback();
    }

    @Test
    void shareDeclineDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new ShareDeclineCommand().onCommand(player, null, "sharedecline", new String[]{"ABC123"});
        });
        assertDisabledFeedback();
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
        assertDisabledFeedback();
    }

    @Test
    void copyKitDoesNotThrowWithoutShareManager() {
        assertDoesNotThrow(() -> {
            new CopyKitCommand().onCommand(player, null, "copykit", new String[]{"ABC123"});
        });
        assertDisabledFeedback();
    }

    @Test
    void noCooldownIsConsumedWhenShareManagerIsNull() {
        ShareKitCommand kit = new ShareKitCommand();
        kit.onCommand(player, null, "sharekit", new String[]{"1"});
        assertDisabledFeedback();
        kit.onCommand(player, null, "sharekit", new String[]{"1"});
        assertDisabledFeedback();

        ShareECKitCommand ec = new ShareECKitCommand();
        ec.onCommand(player, null, "shareec", new String[]{"1"});
        assertDisabledFeedback();
        ec.onCommand(player, null, "shareec", new String[]{"1"});
        assertDisabledFeedback();
    }

    @Test
    void successfulShareRunsActionAndSetsCooldown() throws Exception {
        RecordingShareManager manager = new RecordingShareManager(kits);
        kits.setKitShareManager(manager);
        Constructor<Lang> langConstructor = Lang.class.getDeclaredConstructor(YamlConfiguration.class);
        langConstructor.setAccessible(true);
        kits.setLang(langConstructor.newInstance(new YamlConfiguration()));

        ShareKitCommand command = new ShareKitCommand();
        command.onCommand(player, null, "sharekit", new String[]{"1"});
        assertEquals(1, manager.shareCalls, "a live share manager must receive the share");
        command.onCommand(player, null, "sharekit", new String[]{"1"});
        assertEquals(1, manager.shareCalls, "a successful share must put the command on cooldown");
    }

    private void assertDisabledFeedback() {
        PlayerMock mock = (PlayerMock) player;
        Component message = mock.nextComponentMessage();
        assertNotNull(message, "a null share manager must tell the player why nothing happened");
        assertEquals("Kits are currently disabled.", PlainTextComponentSerializer.plainText().serialize(message));
        assertNull(mock.nextComponentMessage(), "feedback must be sent once");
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

    private static final class RecordingShareManager extends KitShareManager {
        int shareCalls;

        RecordingShareManager(KitsContext context) {
            super(context);
        }

        @Override
        public void shareKit(Player player, int slot) {
            shareCalls++;
        }
    }
}
