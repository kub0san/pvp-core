package org.pvpcore.commands.kits;

import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;

import java.lang.reflect.Constructor;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Regression for #75: on Paper 26.3 CommandAPI's Brigadier registration shadows the
 * Bukkit PluginCommand, so {@code plugin.getCommand("pvp-core")} returns null at
 * dispatch time. {@code pvpcoreCommand} must fail soft (dummy token naming
 * "pvp-core") instead of throwing, since executors/completers never call methods
 * on the token.
 */
class KitsCommandsPvpcoreCommandTest {

    private ServerMock server;
    private PvPCorePlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void returnsDummyTokenWhenNoCommandRegistered() {
        assertNull(plugin.getCommand("pvp-core"));

        Command cmd = assertDoesNotThrow(() -> KitsCommands.pvpcoreCommand(plugin));

        assertNotNull(cmd);
        assertEquals("pvp-core", cmd.getName());
    }

    @Test
    void returnsRegisteredPluginCommand() throws Exception {
        PluginCommand registered = registerPluginCommand("pvp-core");

        assertSame(registered, KitsCommands.pvpcoreCommand(plugin));
    }

    @Test
    void fallsBackToAliasWhenPrimaryMissing() throws Exception {
        PluginCommand alias = registerPluginCommand("pvpcore");

        assertSame(alias, KitsCommands.pvpcoreCommand(plugin));
    }

    // PluginCommand's constructor is package-private in org.bukkit.command; reflect so
    // the mock command map holds a real PluginCommand owned by the stub plugin.
    private PluginCommand registerPluginCommand(String name) throws Exception {
        Constructor<PluginCommand> ctor =
                PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
        ctor.setAccessible(true);
        PluginCommand cmd = ctor.newInstance(name, plugin);
        server.getCommandMap().register(name, cmd);
        return cmd;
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
