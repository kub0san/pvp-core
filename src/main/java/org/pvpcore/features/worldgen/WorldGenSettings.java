package org.pvpcore.features.worldgen;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** Immutable-per-reload worldgen settings, with independent terrain values for each biome. */
final class WorldGenSettings {

    record Terrain(int surfaceY, double tierHeight, double slopeSmoothness, double roughness) {}

    private static final Map<ArenaBiome, Terrain> DEFAULTS = Map.of(
            ArenaBiome.DESERT, new Terrain(64, 12.0, 0.14, 1.0),
            ArenaBiome.PLAINS, new Terrain(64, 32.0, 0.08, 0.6)
    );

    /**
     * One immutable generation of settings. A single volatile reference publishes all values at
     * once, so a reader that captured a snapshot can never observe a half-reloaded state.
     * The terrain map and expected-world set are immutable copies.
     */
    record Snapshot(Map<ArenaBiome, Terrain> terrain,
                    int maxRadiusBlocks,
                    int worldBorderDiameter,
                    Set<String> expectedWorlds,
                    boolean allowMobSpawning,
                    boolean allowWeatherCycle,
                    boolean allowLocatorBar,
                    boolean allowDayCycle,
                    long dayTime) {}

    private volatile Snapshot snapshot = new Snapshot(
            DEFAULTS, 10000, 20000, Set.of(), false, false, false, false, 6000L);

    /** Publishes one decoded generation with a single volatile write. */
    void apply(Snapshot next) {
        this.snapshot = next;
    }

    /** Code default for one biome, used when a key is absent. */
    static Terrain defaultTerrain(ArenaBiome biome) {
        return DEFAULTS.get(biome);
    }

    /** The current published generation, read with a single volatile access. */
    Snapshot snapshot() {
        return snapshot;
    }

    int maxRadiusBlocks() {
        return snapshot.maxRadiusBlocks();
    }

    int worldBorderDiameter() {
        return snapshot.worldBorderDiameter();
    }

    boolean allowMobSpawning() {
        return snapshot.allowMobSpawning();
    }

    boolean allowWeatherCycle() {
        return snapshot.allowWeatherCycle();
    }

    boolean allowLocatorBar() {
        return snapshot.allowLocatorBar();
    }

    boolean allowDayCycle() {
        return snapshot.allowDayCycle();
    }

    long dayTime() {
        return snapshot.dayTime();
    }

    /** Height of the top surface block, shared by the generator and its decorator. */
    int surfaceAt(ArenaBiome biome, long seed, int x, int z, int minY, int maxY) {
        return surfaceAt(snapshot(), biome, seed, x, z, minY, maxY);
    }

    /** Snapshot-aware variant: uses the captured generation, not the current one. */
    static int surfaceAt(Snapshot snapshot, ArenaBiome biome, long seed,
                         int x, int z, int minY, int maxY) {
        ArenaBiome effective = (biome == null) ? ArenaBiome.PLAINS : biome;
        Terrain cfg = snapshot.terrain().getOrDefault(effective,
                DEFAULTS.getOrDefault(effective, DEFAULTS.get(ArenaBiome.PLAINS)));
        return effective.terrain().surfaceY(cfg, seed, x, z, minY, maxY);
    }

    /** The current terrain settings for one biome. */
    Terrain terrainFor(ArenaBiome biome) {
        return snapshot.terrain().get(biome);
    }

    /** True if any part of the chunk is inside the generated square. */
    boolean insideRadius(int chunkX, int chunkZ) {
        return insideRadius(snapshot(), chunkX, chunkZ);
    }

    /** Snapshot-aware variant: uses the captured generation's radius. */
    boolean insideRadius(Snapshot snapshot, int chunkX, int chunkZ) {
        int radius = snapshot.maxRadiusBlocks();
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int maxX = minX + 15;
        int maxZ = minZ + 15;
        return !(maxX < -radius || minX > radius || maxZ < -radius || minZ > radius);
    }
}
