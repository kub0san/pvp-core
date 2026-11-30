package org.pvpcore.commands.kits;

import org.bukkit.event.HandlerList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.commands.kits.impl.admin.AboutCommandListener;
import org.pvpcore.features.kits.KitsContext;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression for X-02: repeated kit command registration must not stack About listeners. */
class AboutCommandListenerLifecycleTest {

    private ServerMock server;
    private PvPCorePlugin plugin;
    private KitsContext ctx;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        server.getPluginManager().enablePlugin(plugin);
        ctx = new KitsContext(plugin);
    }

    @AfterEach
    void tearDown() {
        KitsCommands.setActiveKits(null);
        MockBukkit.unmock();
    }

    @Test
    void repeatedRegisterKeepsOneAboutListenerAndDisableUnregistersIt() {
        KitsCommands.registerAboutListener(plugin, ctx);
        KitsCommands.registerAboutListener(plugin, ctx);
        assertEquals(1, aboutListeners());

        KitsCommands.disableBukkitCommands(plugin, ctx);
        assertEquals(0, aboutListeners());
    }

    private long aboutListeners() {
        return HandlerList.getRegisteredListeners(plugin).stream()
                .filter(entry -> entry.getListener() instanceof AboutCommandListener)
                .count();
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
