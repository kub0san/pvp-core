package org.pvpcore.features.worldgen;

import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator.ChunkData;

/**
 * Surface material helpers shared by all grass/dirt biomes.
 *
 * <p>Vanilla's surface generation works by computing a per-column dirt depth driven
 * by a noise value, then applying a priority-ordered list of surface rules.
 * {@link #applyVanilla} reproduces vanilla's own rule: a grass block on every
 * column's top and a noise-driven number of dirt blocks below it, so stone shows
 * only where soil is thin or where a drop is taller than the soil.</p>
 */
final class SurfaceMaterials {

    private SurfaceMaterials() {}

    // -------------------------------------------------------------------------
    // Vanilla soil rule
    // -------------------------------------------------------------------------

    /**
     * Vanilla's soil thickness is {@code floor(surface * 2.75 + 3.0 + rand * 0.25)} dirt blocks
     * under the grass, where {@code surface} is a smooth noise with ~16-64 block features.
     * Vanilla's noise has a wider spread than {@link NoiseHelper#fbm}, so it is scaled up
     * to give the same spread of thicknesses.
     */
    static final double SOIL_NOISE_FREQ  = 1.0 / 64.0;
    static final double SOIL_NOISE_SCALE = 1.5;
    static final double SOIL_DEPTH_MEAN  = 3.0;
    static final double SOIL_DEPTH_SWING = 2.75;
    static final int    SOIL_DEPTH_MAX   = 8;

    /** Number of dirt blocks under the grass at a column (0 = grass sits directly on stone). */
    static int soilDepth(int worldX, int worldZ, long seed) {
        double n = NoiseHelper.fbm(worldX * SOIL_NOISE_FREQ, worldZ * SOIL_NOISE_FREQ, seed + 701L, 3)
                * SOIL_NOISE_SCALE;
        double jitter = NoiseHelper.positionHash01(worldX, 0, worldZ, seed + 702L) * 0.25;
        int depth = (int) Math.floor(n * SOIL_DEPTH_SWING + SOIL_DEPTH_MEAN + jitter);
        return Math.max(0, Math.min(SOIL_DEPTH_MAX, depth));
    }

    /**
     * Vanilla plains surface for one column: {@code GRASS_BLOCK} on top, then
     * {@link #soilDepth} dirt blocks, then whatever the caller already placed (stone).
     *
     * <p>Slope is deliberately not an input. Because every column carries its own cap,
     * a staircase slope reads as green ledges and brown risers, and a cliff taller than
     * the cap shows grey stone below it. Where the noise makes the cap thin, stone patches
     * show on slopes.</p>
     */
    static void applyVanilla(ChunkData data, int lx, int lz, int surface,
                             int worldX, int worldZ, long seed) {
        data.setBlock(lx, surface, lz, Material.GRASS_BLOCK);
        int depth = soilDepth(worldX, worldZ, seed);
        for (int d = 1; d <= depth; d++) {
            data.setBlock(lx, surface - d, lz, Material.DIRT);
        }
    }

}
