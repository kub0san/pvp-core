package org.pvpcore.module;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The lifecycle graph is either valid or refused; no silent partial ordering. */
class ModuleLifecycleTest {
    private final Logger logger = Logger.getLogger("test");

    @Test
    void ordersDependenciesBeforeDependents() {
        Stub a = new Stub("a", Set.of());
        Stub b = new Stub("b", Set.of("a"));

        assertEquals(List.of("a", "b"),
                ModuleLifecycle.enableOrder(List.of(b, a), logger).stream()
                        .map(PvPCoreModule::name).toList());
    }

    @Test
    void rejectsCycles() {
        Stub a = new Stub("a", Set.of("b"));
        Stub b = new Stub("b", Set.of("a"));

        assertThrows(IllegalStateException.class,
                () -> ModuleLifecycle.enableOrder(List.of(a, b), logger));
    }

    @Test
    void rejectsUnknownDependency() {
        Stub a = new Stub("a", Set.of("missing"));

        assertThrows(IllegalArgumentException.class,
                () -> ModuleLifecycle.enableOrder(List.of(a), logger));
    }

    private record Stub(String name, Set<String> dependsOn) implements PvPCoreModule {
        @Override
        public void enable(org.pvpcore.PvPCorePlugin plugin) {
        }

        @Override
        public void disable() {
        }

        @Override
        public void reload() {
        }
    }
}
