package org.pvpcore.gui.base;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.util.kits.StyleManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Mechanism test for #34: RTP screens resolve {@link GuiSessions#currentOr} and, before any kits
 * GUI is opened, get a plugin-only session whose null kits context makes {@link GuiScreen} fall
 * back to {@link GuiTheme#DEFAULT_GLASS}. This verifies that once a kits-backed session is
 * registered, its StyleManager supplies the configured pane instead.
 *
 * <p>Scope: this does not invoke {@code KitsLifecycle.enable()} — a full enable needs config,
 * SQLite and schedulers. It uses a synthetic context to exercise the session-to-style mechanism,
 * so removing the registration call from {@code enable()} would NOT fail this test.
 */
class StyledGuiSessionTest {
    private ServerMock server;
    private PvPCorePlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        GUI.shutdown();
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        StyleManager.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void registeredKitsSessionYieldsConfiguredGlass() {
        // No session yet (the pre-fix state): the fallback carries no kits context, so screens
        // get the light-blue theme glass.
        GuiSession before = GuiSessions.currentOr(plugin);
        assertNull(before.kits(), "no kits GUI has been opened yet");
        assertEquals(GuiTheme.DEFAULT_GLASS, GuiTheme.filler(before.kits()).getType());

        KitsContext ctx = new KitsContext(plugin);
        FileConfiguration cfg = new YamlConfiguration();
        cfg.set("interface.glass-material", "RED_STAINED_GLASS_PANE");
        ctx.setConfig(cfg);
        ctx.setStyleManager(new StyleManager(ctx));

        // Mirrors the one-line registration in KitsLifecycle.enable(); this checks the
        // mechanism it enables, not the enable path.
        GUI.getOrCreate(plugin, ctx);

        GuiSession after = GuiSessions.currentOr(plugin);
        assertSame(ctx, after.kits(), "the registered session must carry the kits context");
        assertEquals(Material.RED_STAINED_GLASS_PANE, GuiTheme.filler(after.kits()).getType(),
                "screens must use the configured pane, not the light-blue fallback");
    }

    /** Loaded by MockBukkit for a real classloader, but skips the heavy full startup. */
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
