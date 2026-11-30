package org.pvpcore.gui.base;

import com.github.stefvanschie.inventoryframework.pane.StaticPane;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.util.kits.LocationFeature;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiSettingsSupportGuardTest {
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
        MockBukkit.unmock();
    }

    @Test
    void pluginOnlySessionFailsFast() {
        GuiScreen screen = new ProbeScreen(GuiSession.ofPlugin(plugin));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> GuiSettingsSupport.returnOf(screen));

        assertTrue(error.getMessage().contains("GUI session"), error.getMessage());
    }

    @Test
    void guiBackedSessionStillResolves() {
        KitsContext ctx = new KitsContext(plugin);
        ctx.setConfig(new YamlConfiguration());
        GUI gui = GUI.getOrCreate(plugin, ctx);

        GuiSettingsSupport.Return result =
                GuiSettingsSupport.returnOf(new ProbeScreen(gui));

        assertSame(gui, result.gui());
    }

    private static final class ProbeScreen extends GuiScreen {
        private ProbeScreen(GuiSession session) {
            super(session, null, 3, GuiFrame.Density.BORDER, "", LocationFeature.GLOBAL);
        }

        @Override protected String title() { return "probe"; }
        @Override protected void renderContent(StaticPane content) { }
        @Override protected void renderChrome(StaticPane chrome) { }
    }

    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
    }
}
