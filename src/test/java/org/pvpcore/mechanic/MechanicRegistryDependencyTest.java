package org.pvpcore.mechanic;

import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.core.CoreConfig;
import org.pvpcore.mechanic.consistentipc.InstantPearlCatchMechanic;
import org.pvpcore.mechanic.fastercrystals.FasterCrystalsMechanic;
import org.pvpcore.mechanic.legacypearls.LegacyPearlsMechanic;
import org.pvpcore.mechanic.shieldfixes.ShieldFixesMechanic;
import org.pvpcore.mechanic.shieldsync.ShieldSyncMechanic;
import org.pvpcore.mechanic.totemfixes.AntiTotemGhostMechanic;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for SEC2-06: declared dependencies must fail closed. */
class MechanicRegistryDependencyTest {

    private ServerMock server;
    private MechanicRegistry registry;
    private PvPCorePlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        registry = new MechanicRegistry(plugin, new CoreConfig(plugin));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void rejectsMissingRequiredPlugin() {
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        MechanicStatus status = registry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    @Test
    void rejectsInstalledButDisabledRequiredPlugin() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        server.getPluginManager().disablePlugin(dep);
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        MechanicStatus status = registry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    @Test
    void acceptsEnabledRequiredPlugin() {
        MockBukkit.createMockPlugin("requireddep");
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        assertNull(registry.checkRequirements(mechanic, server.getPluginManager(), false));
    }

    @Test
    void deferredCheckCanInstallLateStartHookButFinalCheckCannot() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        server.getPluginManager().disablePlugin(dep);
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        assertNull(registry.checkRequirements(mechanic, server.getPluginManager(), true),
                "late-start hooks must be allowed to register before the dependency enables");
        assertNotNull(registry.checkRequirements(mechanic, server.getPluginManager(), false),
                "a mechanic must not stay active while a required plugin is disabled");
    }

    @Test
    void declaredPacketEventsRequirementCannotPassWithoutThePlugin() {
        Mechanic mechanic = new StubMechanic(Set.of(), true);

        MechanicStatus status = registry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    /** Hard PacketEvents consumers must declare it; opportunistic ones must not. */
    @Test
    void packetEventsConsumersDeclareTheirRequirement() {
        for (Mechanic mechanic : new Mechanic[] {
                new FasterCrystalsMechanic(), new ShieldFixesMechanic(),
                new InstantPearlCatchMechanic(), new AntiTotemGhostMechanic() }) {
            assertTrue(mechanic.requiresPacketEvents(),
                    mechanic.id() + " cannot run without PacketEvents and must declare it");
        }
        assertFalse(new LegacyPearlsMechanic().requiresPacketEvents(),
                "Legacy Pearls has a working degraded path");
        assertFalse(new ShieldSyncMechanic().requiresPacketEvents(),
                "Shield Sync falls back to Bukkit ping");
    }

    /** Drives enableSafely() through set(), including the post-enable dependency check. */
    @Test
    void enablePathRefusesMechanicWhoseDependencyDisablesDuringEnable() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        LateFailureMechanic mechanic = new LateFailureMechanic(dep);
        registry.register(mechanic);

        MechanicRegistry.Result result = registry.set("stub", true);

        assertEquals(MechanicRegistry.Status.FAILED, result.status());
        assertTrue(mechanic.disableCalled, "a refused mechanic must be cleaned up");
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, registry.status("stub").state());
    }

    /** #107: losing a declared dependency at runtime must stop the mechanic, not leave it running. */
    @Test
    void runtimeDependencyLossDisablesTheMechanicAndUpdatesStatus() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        StubMechanic mechanic = new StubMechanic(Set.of("requireddep"), false);
        registry.register(mechanic);
        server.getPluginManager().enablePlugin(plugin);
        server.getPluginManager().registerEvents(registry, plugin);
        assertEquals(MechanicRegistry.Status.APPLIED, registry.set("stub", true).status());
        assertTrue(mechanic.isEnabled());

        server.getPluginManager().disablePlugin(dep);

        assertFalse(mechanic.isEnabled(), "a mechanic must not keep running without its dependency");
        assertTrue(mechanic.disableCalled, "the lost dependency must trigger cleanup");
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, registry.status("stub").state());
    }

    /** Loaded by MockBukkit so it has a real plugin classloader, but skips the full startup. */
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

    private static class StubMechanic implements Mechanic {
        private final Set<String> requiredPlugins;
        private final boolean requiresPacketEvents;
        private boolean enabled;
        protected boolean disableCalled;

        private StubMechanic(Set<String> requiredPlugins, boolean requiresPacketEvents) {
            this.requiredPlugins = requiredPlugins;
            this.requiresPacketEvents = requiresPacketEvents;
        }

        @Override
        public String id() {
            return "stub";
        }

        @Override
        public String displayName() {
            return "Stub";
        }

        @Override
        public String description() {
            return "Dependency gate test double.";
        }

        @Override
        public boolean defaultEnabled() {
            return false;
        }

        @Override
        public boolean enable(PvPCorePlugin plugin) {
            enabled = true;
            return true;
        }

        @Override
        public void disable(PvPCorePlugin plugin) {
            disableCalled = true;
            enabled = false;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public Set<String> requiredPlugins() {
            return requiredPlugins;
        }

        @Override
        public boolean requiresPacketEvents() {
            return requiresPacketEvents;
        }
    }

    private static final class LateFailureMechanic extends StubMechanic {
        private final Plugin dependency;

        private LateFailureMechanic(Plugin dependency) {
            super(Set.of("requireddep"), false);
            this.dependency = dependency;
        }

        @Override
        public boolean enable(PvPCorePlugin plugin) {
            dependency.getServer().getPluginManager().disablePlugin(dependency);
            return super.enable(plugin);
        }
    }
}
