package org.pvpcore.listeners.kits;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginManagerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.KitsContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for L-02: a kits shutdown must cancel delayed rekit respawns. */
class AutoRekitListenerShutdownTest {
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Loaded without booting the real plugin: CommandAPI/onEnable are irrelevant to this listener. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
        @Override public void onDisable() { }
    }

    @Test
    void shutdownCancelsPendingRespawnTask() {
        PvPCorePlugin plugin = (PvPCorePlugin) ((PluginManagerMock) server.getPluginManager())
                .loadPlugin(TestPlugin.class);
        KitsContext kits = new KitsContext(plugin);
        YamlConfiguration config = new YamlConfiguration();
        config.set("enabled", true);
        config.set("rekit.respawn.enabled", true);
        config.set("rekit.respawn.delay-ticks", 5);
        kits.setConfig(config);

        AutoRekitListener listener = new AutoRekitListener(plugin, kits);
        Player player = server.addPlayer();
        player.setOp(true);
        listener.onRespawn(new PlayerRespawnEvent(player, player.getLocation(), false, false));

        assertEquals(1, server.getScheduler().getPendingTasks().size());
        BukkitTask task = server.getScheduler().getPendingTasks().get(0);

        listener.shutdown();

        assertTrue(task.isCancelled(), "shutdown must cancel the delayed respawn task");
        server.getScheduler().performTicks(10);
        assertTrue(server.getScheduler().getPendingTasks().isEmpty());
    }
}
