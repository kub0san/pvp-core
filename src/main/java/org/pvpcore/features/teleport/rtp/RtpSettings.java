package org.pvpcore.features.teleport.rtp;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.pvpcore.features.teleport.TeleportSettings;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/** Typed, clamped view of teleport/rtp.yml. Immutable, so reads never race a reload. */
public record RtpSettings(
        boolean enabled,
        String defaultRegion,
        int warmupSeconds,
        int cooldownSeconds,
        int maxAttempts,
        int columnsPerChunk,
        int borderMargin,
        int maxConcurrentSearches,
        int searchTimeoutSeconds,
        boolean debug,
        boolean poolEnabled,
        int poolSize,
        int poolMaxAgeSeconds,
        int poolRefillIntervalSeconds,
        Set<Material> unsafeBlocks,
        Set<String> blockedBiomes,
        boolean avoidWorldGuardRegions,
        Map<String, RtpRegion> regions,
        boolean queueEnabled) {

    /** Backwards-compatible constructor: the 1v1 queue defaults to disabled. */
    public RtpSettings(
            boolean enabled,
            String defaultRegion,
            int warmupSeconds,
            int cooldownSeconds,
            int maxAttempts,
            int columnsPerChunk,
            int borderMargin,
            int maxConcurrentSearches,
            int searchTimeoutSeconds,
            boolean debug,
            boolean poolEnabled,
            int poolSize,
            int poolMaxAgeSeconds,
            int poolRefillIntervalSeconds,
            Set<Material> unsafeBlocks,
            Set<String> blockedBiomes,
            boolean avoidWorldGuardRegions,
            Map<String, RtpRegion> regions) {
        this(enabled, defaultRegion, warmupSeconds, cooldownSeconds, maxAttempts, columnsPerChunk,
                borderMargin, maxConcurrentSearches, searchTimeoutSeconds, debug, poolEnabled,
                poolSize, poolMaxAgeSeconds, poolRefillIntervalSeconds, unsafeBlocks, blockedBiomes,
                avoidWorldGuardRegions, regions, false);
    }

    public static RtpSettings from(FileConfiguration yaml, Logger log) {
        Set<Material> unsafe = EnumSet.noneOf(Material.class);
        for (String name : yaml.getStringList("safety.unsafe-blocks")) {
            Material material = Material.matchMaterial(name.trim());
            if (material == null) {
                log.warning("rtp: unknown material '" + name + "' in safety.unsafe-blocks; skipped.");
            } else {
                unsafe.add(material);
            }
        }

        Set<String> biomes = new HashSet<>();
        for (String name : yaml.getStringList("safety.blocked-biomes")) {
            String key = name.trim().toLowerCase(Locale.ROOT);
            if (key.isEmpty()) {
                continue;
            }
            biomes.add(key.contains(":") ? key : "minecraft:" + key);
        }

        Map<String, RtpRegion> regions = new LinkedHashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("regions");
        if (section != null) {
            for (String rawId : section.getKeys(false)) {
                ConfigurationSection regionSection = section.getConfigurationSection(rawId);
                if (regionSection == null) {
                    continue;
                }
                String id = rawId.toLowerCase(Locale.ROOT);
                regions.put(id, RtpRegion.parse(id, regionSection, log));
            }
        }

        return new RtpSettings(
                yaml.getBoolean("enabled", false),
                yaml.getString("default-region", "").trim().toLowerCase(Locale.ROOT),
                clampSeconds(yaml.getInt("warmup-seconds", -1), "warmup-seconds", log),
                clampSeconds(yaml.getInt("cooldown-seconds", -1), "cooldown-seconds", log),
                clamp(yaml.getInt("search.max-attempts", 12), 1, 100),
                clamp(yaml.getInt("search.columns-per-chunk", 6), 1, 16),
                clamp(yaml.getInt("search.border-margin", 16), 0, 1000),
                clamp(yaml.getInt("search.max-concurrent-searches", 2), 1, 8),
                clamp(yaml.getInt("search.timeout-seconds", 15), 3, 120),
                yaml.getBoolean("search.debug", false),
                yaml.getBoolean("pool.enabled", false),
                clamp(yaml.getInt("pool.size", 4), 0, 32),
                clamp(yaml.getInt("pool.max-age-seconds", 900), 30, 86_400),
                clamp(yaml.getInt("pool.refill-interval-seconds", 10), 2, 300),
                Collections.unmodifiableSet(unsafe),
                Collections.unmodifiableSet(biomes),
                yaml.getBoolean("safety.avoid-worldguard-regions", true),
                Collections.unmodifiableMap(regions),
                yaml.getBoolean("queue.enabled", false));
    }

    /** The region with this id (any case), or null. */
    public RtpRegion region(String id) {
        return id == null ? null : regions.get(id.toLowerCase(Locale.ROOT));
    }

    /** The first region configured for this world, else the default region, else null. */
    public RtpRegion regionFor(String worldName) {
        for (RtpRegion region : regions.values()) {
            if (region.worldName().equalsIgnoreCase(worldName)) {
                return region;
            }
        }
        return defaultRegion.isEmpty() ? null : regions.get(defaultRegion);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** -1 keeps the teleport default; anything else is capped so a typo cannot lock players out for years. */
    private static int clampSeconds(int value, String key, Logger log) {
        int bounded = Math.max(-1, Math.min(TeleportSettings.MAX_DELAY_SECONDS, value));
        if (bounded != value) {
            log.warning("rtp: " + key + " must be between -1 and "
                    + TeleportSettings.MAX_DELAY_SECONDS
                    + " seconds, got " + value + "; using " + bounded + ".");
        }
        return bounded;
    }
}
