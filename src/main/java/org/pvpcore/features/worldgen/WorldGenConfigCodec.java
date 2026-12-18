package org.pvpcore.features.worldgen;

import org.pvpcore.config.managed.ConfigCodec;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigMigration;
import org.pvpcore.config.managed.ConfigValues;
import org.pvpcore.config.managed.ManagedConfig;
import org.spongepowered.configurate.ConfigurationNode;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Decodes worldgen/config.yml from a managed node tree (version 2).
 *
 * <p>Rules for numeric keys keep each key's pre-managed behaviour: some clamp to a bound,
 * others fall back to the biome default. Wrong types and unreadable numbers fall back with a
 * warning, and the warning path is always the full dotted key.</p>
 */
public final class WorldGenConfigCodec implements ConfigCodec<WorldGenConfigCodec.Loaded> {

    public static final String RELATIVE_PATH = "worldgen/config.yml";
    public static final int CURRENT_VERSION = 2;

    /** Migration log channel; JUL output reaches the server console. */
    static final Logger LOG = Logger.getLogger("PvPCore");

    /** The only handle to worldgen/config.yml. Everything else goes through this. */
    public static final ManagedConfig<Loaded> MANAGED = new ManagedConfig<>(
            "worldgen", RELATIVE_PATH, CURRENT_VERSION,
            List.of(desertAndDayCycleMigration()), new WorldGenConfigCodec());

    /** The master switch plus one immutable settings generation. */
    public record Loaded(boolean enabled, WorldGenSettings.Snapshot snapshot) {
    }

    @Override
    public Loaded decode(ConfigurationNode root, ConfigDiagnostics d) {
        // A missing or corrupt master switch must never turn world rules on.
        boolean enabled = ConfigValues.bool(root, "enabled", false, d);

        Map<ArenaBiome, WorldGenSettings.Terrain> terrain = new EnumMap<>(ArenaBiome.class);
        for (ArenaBiome biome : ArenaBiome.values()) {
            terrain.put(biome, readTerrain(root, biome, d));
        }

        int maxRadius = Math.max(0, intValue(root, "max-radius-blocks", "max-radius-blocks", 10000, d));
        if (maxRadius < 16) {
            d.warn("max-radius-blocks", maxRadius + " is smaller than one chunk; using 16");
            maxRadius = 16;
        }
        int border = Math.max(1, intValue(root, "world-border-diameter", "world-border-diameter", 20000, d));
        // Outside max-radius-blocks is void, so a wider border would let players walk into it.
        if (border > maxRadius * 2L) {
            int clamped = (int) Math.min(Integer.MAX_VALUE, maxRadius * 2L);
            d.warn("world-border-diameter", border + " is wider than 2 * max-radius-blocks=" + maxRadius
                    + "; the area beyond the generated square is void, using " + clamped);
            border = clamped;
        }

        boolean mobSpawning = ConfigValues.bool(root, "allow-mob-spawning", false, d);
        boolean weatherCycle = ConfigValues.bool(root, "allow-weather-cycle", false, d);
        boolean locatorBar = ConfigValues.bool(root, "allow-locator-bar", false, d);
        boolean dayCycle = ConfigValues.bool(root, "allow-day-cycle", false, d);
        long dayTime = longValue(root, "day-time", 6000L, d);
        Set<String> expectedWorlds = expectedWorlds(root, d);

        return new Loaded(enabled, new WorldGenSettings.Snapshot(Map.copyOf(terrain), maxRadius, border,
                expectedWorlds, mobSpawning, weatherCycle, locatorBar, dayCycle, dayTime));
    }

    private static WorldGenSettings.Terrain readTerrain(ConfigurationNode root, ArenaBiome biome,
                                                        ConfigDiagnostics d) {
        WorldGenSettings.Terrain defaults = WorldGenSettings.defaultTerrain(biome);
        String path = "biomes." + biome.configPath();
        ConfigurationNode values = root.node("biomes", biome.configPath());

        int surfaceY = intValue(values, path, "surface-y", defaults.surfaceY(), d);
        double tierHeight = doubleValue(values, path, "tier-height", defaults.tierHeight(), d);
        double smoothness = doubleValue(values, path, "slope-smoothness", defaults.slopeSmoothness(), d);
        double roughness = doubleValue(values, path, "roughness", defaults.roughness(), d);

        if (surfaceY < 40) {
            d.warn(path, "surface-y=" + surfaceY + " is below 40; using 40");
            surfaceY = 40;
        } else if (surfaceY > 200) {
            d.warn(path, "surface-y=" + surfaceY + " is above 200; using 200");
            surfaceY = 200;
        }
        if (!Double.isFinite(tierHeight) || tierHeight > 40) {
            d.warn(path, "tier-height=" + tierHeight + " is outside 4..40; using " + defaults.tierHeight());
            tierHeight = defaults.tierHeight();
        } else if (tierHeight < 4) {
            d.warn(path, "tier-height=" + tierHeight + " is below 4; using 4");
            tierHeight = 4.0;
        }
        // Plains deliberately supports narrower blend bands for steeper PvP terrain.
        double minSmoothness = biome == ArenaBiome.PLAINS ? 0.01 : 0.03;
        if (!Double.isFinite(smoothness) || smoothness < minSmoothness || smoothness > 0.5) {
            d.warn(path, "slope-smoothness=" + smoothness + " is outside " + minSmoothness + "..0.5; using "
                    + defaults.slopeSmoothness());
            smoothness = defaults.slopeSmoothness();
        }
        if (!Double.isFinite(roughness) || roughness < 0 || roughness > 3) {
            d.warn(path, "roughness=" + roughness + " is outside 0..3; using " + defaults.roughness());
            roughness = defaults.roughness();
        }
        return new WorldGenSettings.Terrain(surfaceY, tierHeight, smoothness, roughness);
    }

    private static int intValue(ConfigurationNode node, String path, String key, int fallback,
                                ConfigDiagnostics d) {
        Object raw = ConfigValues.raw(node, key);
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Number number) {
            double asDouble = number.doubleValue();
            long value = number.longValue();
            if (Double.isFinite(asDouble) && asDouble == Math.rint(asDouble)
                    && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
                return (int) value;
            }
        }
        d.warn(path + "." + key, "must be a whole number, got " + raw + "; using " + fallback);
        return fallback;
    }

    private static double doubleValue(ConfigurationNode node, String path, String key, double fallback,
                                      ConfigDiagnostics d) {
        Object raw = ConfigValues.raw(node, key);
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        d.warn(path + "." + key, "must be a number, got " + raw + "; using " + fallback);
        return fallback;
    }

    private static long longValue(ConfigurationNode root, String path, long fallback, ConfigDiagnostics d) {
        Object raw = ConfigValues.raw(root, path);
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Number number && Double.isFinite(number.doubleValue())
                && number.doubleValue() == Math.rint(number.doubleValue())) {
            return number.longValue();
        }
        d.warn(path, "must be a whole number, got " + raw + "; using " + fallback);
        return fallback;
    }

    private static Set<String> expectedWorlds(ConfigurationNode root, ConfigDiagnostics d) {
        Object raw = ConfigValues.raw(root, "expected-worlds");
        if (raw == null) {
            return Set.of();
        }
        if (!(raw instanceof List<?> list)) {
            d.warn("expected-worlds", "must be a list of world names, got " + raw + "; using none");
            return Set.of();
        }
        Set<String> out = new HashSet<>();
        for (Object item : list) {
            if (item instanceof String text) {
                if (!text.isEmpty()) {
                    out.add(text);
                }
            } else {
                d.warn("expected-worlds", "entries must be world names, got " + item + "; skipped");
            }
        }
        return Set.copyOf(out);
    }

    // ------------------------------------------------------------------ migration 1 -> 2

    /** Moves the legacy root desert keys under biomes.desert and maps the day-cycle aliases. */
    static ConfigMigration desertAndDayCycleMigration() {
        return new ConfigMigration(1, root -> {
            migrateDesertKeys(root);
            mapAliasGroup(root, "allow-day-cycle", List.of(
                    new Alias("allow-daylight-cycle", node -> node.getBoolean(false)),
                    new Alias("disable-day-cycle", node -> !node.getBoolean(true)),
                    new Alias("disable-daylight-cycle", node -> !node.getBoolean(true))));
            mapAliasGroup(root, "day-time", List.of(
                    new Alias("daylight-cycle-time", node -> node.getLong(6000L)),
                    new Alias("time", node -> node.getLong(6000L)),
                    new Alias("day-time-ticks", node -> node.getLong(6000L))));
            root.node(ManagedConfig.VERSION_KEY).set(CURRENT_VERSION);
        });
    }

    private static void migrateDesertKeys(ConfigurationNode root) throws Exception {
        ConfigurationNode desert = root.node("biomes", "desert");
        boolean desertExists = !desert.virtual();
        List<String> moved = new ArrayList<>();
        for (String key : List.of("surface-y", "tier-height", "slope-smoothness", "roughness")) {
            ConfigurationNode legacy = root.node(key);
            if (legacy.virtual()) {
                continue;
            }
            if (desertExists) {
                legacy.set(null);
                LOG.warning("worldgen: legacy root key '" + key
                        + "' ignored because biomes.desert already exists.");
            } else {
                desert.node(key).set(legacy.raw());
                legacy.set(null);
                moved.add(key);
            }
        }
        if (!moved.isEmpty()) {
            LOG.info("worldgen: moved legacy desert keys under biomes.desert: " + moved);
        }
    }

    private record Alias(String legacy, Function<ConfigurationNode, Object> read) {
    }

    private static void mapAliasGroup(ConfigurationNode root, String canonical, List<Alias> aliases) throws Exception {
        ConfigurationNode target = root.node(canonical);
        List<Alias> present = aliases.stream()
                .filter(alias -> !root.node(alias.legacy()).virtual())
                .toList();
        if (present.isEmpty()) {
            return;
        }
        if (!target.virtual()) {
            for (Alias alias : present) {
                root.node(alias.legacy()).set(null);
                LOG.warning("worldgen: '" + alias.legacy() + "' ignored because '"
                        + canonical + "' is already set.");
            }
            return;
        }
        Alias winner = present.get(0);
        target.set(winner.read().apply(root.node(winner.legacy())));
        root.node(winner.legacy()).set(null);
        for (Alias alias : present.subList(1, present.size())) {
            root.node(alias.legacy()).set(null);
            LOG.warning("worldgen: '" + alias.legacy() + "' ignored because '"
                    + winner.legacy() + "' was used.");
        }
    }
}
