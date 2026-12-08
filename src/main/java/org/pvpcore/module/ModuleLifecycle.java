package org.pvpcore.module;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Derives a deterministic module order from {@link PvPCoreModule#dependsOn()}.
 */
public final class ModuleLifecycle {

    private ModuleLifecycle() {
    }

    public static List<PvPCoreModule> enableOrder(Collection<PvPCoreModule> modules, Logger logger) {
        Map<String, PvPCoreModule> byName = new HashMap<>();
        for (PvPCoreModule module : modules) {
            if (byName.put(module.name(), module) != null) {
                throw new IllegalArgumentException("Duplicate module name '" + module.name() + "'");
            }
        }

        // Validate the whole graph before ordering anything: an uncertain order is worse
        // than refusing to start, because it only shows up as lifecycle bugs later.
        for (PvPCoreModule module : modules) {
            for (String dependency : module.dependsOn()) {
                if (!byName.containsKey(dependency)) {
                    throw new IllegalArgumentException("Module '" + module.name()
                            + "' depends on unknown module '" + dependency + "'");
                }
            }
        }

        Set<String> visiting = new LinkedHashSet<>();
        Set<String> visited = new LinkedHashSet<>();
        List<PvPCoreModule> ordered = new ArrayList<>(modules.size());

        for (PvPCoreModule module : modules) {
            visit(module, byName, visiting, visited, ordered, new ArrayDeque<>());
        }
        return ordered;
    }

    public static List<PvPCoreModule> disableOrder(Collection<PvPCoreModule> modules, Logger logger) {
        List<PvPCoreModule> enable = enableOrder(modules, logger);
        Deque<PvPCoreModule> reverse = new ArrayDeque<>(enable.size());
        for (PvPCoreModule module : enable) {
            reverse.addFirst(module);
        }
        return new ArrayList<>(reverse);
    }

    private static void visit(PvPCoreModule module, Map<String, PvPCoreModule> byName,
                              Set<String> visiting, Set<String> visited, List<PvPCoreModule> ordered,
                              Deque<String> path) {
        String name = module.name();
        if (visited.contains(name)) {
            return;
        }
        if (!visiting.add(name)) {
            throw new IllegalStateException("Module dependency cycle: "
                    + String.join(" -> ", path) + " -> " + name);
        }
        path.addLast(name);
        for (String depName : module.dependsOn()) {
            visit(byName.get(depName), byName, visiting, visited, ordered, path);
        }
        path.removeLast();
        visiting.remove(name);
        visited.add(name);
        ordered.add(module);
    }
}
