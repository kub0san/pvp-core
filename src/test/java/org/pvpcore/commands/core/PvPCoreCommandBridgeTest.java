package org.pvpcore.commands.core;

import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;

import java.lang.reflect.Constructor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #81: pins legacy-command bridge dispatch. {@code COMMAND_MAP} maps
 * {@code kit -> kit} (among others) but has no {@code kit1} entry — {@code /kit1}
 * is the single Bukkit {@code k1} PluginCommand (alias {@code kit1} in plugin.yml),
 * so the bridge must not intercept it (no double dispatch), while
 * {@code /kit 1} is bridged exactly once and cancelled so it cannot fall through.
 */
class PvPCoreCommandBridgeTest {

    private ServerMock server;
    private PvPCorePlugin plugin;
    private Player player;
    private final AtomicInteger executions = new AtomicInteger();
    private final AtomicReference<String[]> lastArgs = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
        plugin.getConfig().set("command-bridge.enabled", true);
        assertTrue(plugin.getConfig().getBoolean("command-bridge.enabled", false),
                "precondition: bridge must be enabled in-memory");
        PvPCoreCommandBridge bridge = new PvPCoreCommandBridge(plugin);
        server.getPluginManager().registerEvents(bridge, plugin);
        player = server.addPlayer();
        registerKitCommand();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void kit1ShortcutIsNotInterceptedByBridge() {
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(player, "/kit1");

        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled(), "/kit1 must not be cancelled by the bridge");
        assertEquals(0, executions.get(), "bridge must not execute /kit1 (single Bukkit k1 dispatch only)");
    }

    @Test
    void onlyThisPluginsNamespaceIsStripped() {
        PlayerCommandPreprocessEvent foreign = new PlayerCommandPreprocessEvent(player, "/otherplugin:kit 1");
        server.getPluginManager().callEvent(foreign);
        assertFalse(foreign.isCancelled(), "another plugin's namespaced command must not be hijacked");
        assertEquals(0, executions.get());

        PlayerCommandPreprocessEvent own = new PlayerCommandPreprocessEvent(player, "/pvp-core:kit 1");
        server.getPluginManager().callEvent(own);
        assertTrue(own.isCancelled(), "pvp-core's own namespace must still be bridged");
        assertEquals(1, executions.get());
    }

    @Test
    void kitTokenIsBridgedExactlyOnce() {
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(player, "/kit 1");

        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled(), "/kit must be cancelled by the bridge so it cannot fall through");
        assertEquals(1, executions.get(), "bridge must execute the kit command exactly once");
        assertArrayEquals(new String[]{"1"}, lastArgs.get());
    }

    // PluginCommand's constructor is package-private in org.bukkit.command; reflect so
    // the mock command map holds a real PluginCommand owned by the stub plugin
    // (KitsCommandsPvpcoreCommandTest pattern).
    private void registerKitCommand() throws Exception {
        Constructor<PluginCommand> ctor =
                PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
        ctor.setAccessible(true);
        PluginCommand cmd = ctor.newInstance("kit", plugin);
        cmd.setExecutor((sender, command, label, args) -> {
            executions.incrementAndGet();
            lastArgs.set(args);
            return true;
        });
        server.getCommandMap().register("kit", cmd);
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
