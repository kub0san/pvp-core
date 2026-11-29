package org.pvpcore.mechanic;

import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.PvPCorePlugin;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Regression for SEC2-06: declared dependencies must fail closed. */
class MechanicRegistryDependencyTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void rejectsMissingRequiredPlugin() {
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        MechanicStatus status = MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    @Test
    void rejectsInstalledButDisabledRequiredPlugin() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        server.getPluginManager().disablePlugin(dep);
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        MechanicStatus status = MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    @Test
    void acceptsEnabledRequiredPlugin() {
        MockBukkit.createMockPlugin("requireddep");
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        assertNull(MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), false));
    }

    @Test
    void deferredCheckCanInstallLateStartHookButFinalCheckCannot() {
        Plugin dep = MockBukkit.createMockPlugin("requireddep");
        server.getPluginManager().disablePlugin(dep);
        Mechanic mechanic = new StubMechanic(Set.of("requireddep"), false);

        assertNull(MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), true),
                "late-start hooks must be allowed to register before the dependency enables");
        assertNotNull(MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), false),
                "a mechanic must not stay active while a required plugin is disabled");
    }

    @Test
    void declaredPacketEventsRequirementCannotPassWithoutThePlugin() {
        Mechanic mechanic = new StubMechanic(Set.of(), true);

        MechanicStatus status = MechanicRegistry.checkRequirements(mechanic, server.getPluginManager(), false);

        assertNotNull(status);
        assertEquals(MechanicStatus.State.MISSING_DEPENDENCY, status.state());
    }

    private static final class StubMechanic implements Mechanic {
        private final Set<String> requiredPlugins;
        private final boolean requiresPacketEvents;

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
            return false;
        }

        @Override
        public void disable(PvPCorePlugin plugin) {
        }

        @Override
        public boolean isEnabled() {
            return false;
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
}
