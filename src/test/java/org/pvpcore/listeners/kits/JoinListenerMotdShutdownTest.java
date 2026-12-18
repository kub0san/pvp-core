package org.pvpcore.listeners.kits;

import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginManagerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.util.kits.BroadcastManager;
import org.pvpcore.util.kits.Lang;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for L-03: a kits shutdown must cancel delayed join MOTD messages. */
class JoinListenerMotdShutdownTest {
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        BroadcastManager.shutdown();
        Lang.shutdown();
        MockBukkit.unmock();
    }

    /** Loaded without booting the real plugin: CommandAPI/onEnable are irrelevant to this listener. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
        @Override public void onDisable() { }
    }

    private static final class MotdLang extends Lang {
        MotdLang(Plugin plugin) {
            super(plugin);
        }

        @Override public List<String> rawList(String key) {
            return List.of("motd line");
        }
    }

    private static final class RecordingBroadcastManager extends BroadcastManager {
        int sent;

        RecordingBroadcastManager(KitsContext context) {
            super(context);
        }

        @Override public void sendComponentMessage(Player player, Component message) {
            sent++;
        }
    }

    @Test
    void shutdownCancelsPendingMotdTask() {
        PvPCorePlugin plugin = (PvPCorePlugin) ((PluginManagerMock) server.getPluginManager())
                .loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
        KitsContext kits = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("enabled", true);
        config.set("motd.enabled", true);
        config.set("motd.delay-seconds", 1);
        kits.setSettings(org.pvpcore.config.kits.KitsSettingsTestSupport.of(config));
        kits.setLang(new MotdLang(plugin));
        RecordingBroadcastManager broadcasts = new RecordingBroadcastManager(kits);
        kits.setBroadcastManager(broadcasts);

        JoinListener listener = new JoinListener(plugin, kits);
        Player player = server.addPlayer();
        listener.onJoin(new PlayerJoinEvent(player, "joined"));

        assertEquals(1, server.getScheduler().getPendingTasks().size());
        BukkitTask task = server.getScheduler().getPendingTasks().get(0);

        listener.shutdown();

        assertTrue(task.isCancelled(), "shutdown must cancel the delayed MOTD task");
        server.getScheduler().performTicks(40);
        assertTrue(server.getScheduler().getPendingTasks().isEmpty());
        assertEquals(0, broadcasts.sent, "no MOTD may be delivered after shutdown");
    }
}
