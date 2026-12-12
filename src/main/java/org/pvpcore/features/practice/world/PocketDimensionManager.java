package org.pvpcore.features.practice.world;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;

/**
 * Owns the single shared practice void world and its slots. One flat platform
 * per slot, spaced along X; every block mutation inside the arena bounds is
 * journaled on the session so a reset restores the original world.
 */
public final class PocketDimensionManager {

    private final Plugin plugin;
    private final PracticeConfig config;
    private final ArenaSlotPool slots = new ArenaSlotPool();
    private World world;

    public PocketDimensionManager(Plugin plugin, PracticeConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public ArenaSlotPool slots() {
        return slots;
    }

    /** Creates or adopts the practice world. Returns false (fail closed) on failure. */
    public boolean initializeWorld() {
        try {
            world = Bukkit.getWorld(config.worldName());
            if (world == null) {
                deleteWorldFolder();
                world = new WorldCreator(config.worldName())
                        .generator(new org.bukkit.generator.ChunkGenerator() {
                            @Override
                            public org.bukkit.generator.ChunkGenerator.ChunkData generateChunkData(
                                    World world, java.util.Random random, int chunkX, int chunkZ,
                                    org.bukkit.generator.ChunkGenerator.BiomeGrid biome) {
                                return createChunkData(world);
                            }
                        })
                        .createWorld();
            }
            if (world == null) {
                plugin.getLogger().warning("practice: could not create world " + config.worldName());
                return false;
            }
            world.setAutoSave(false);
            world.setKeepSpawnInMemory(false);
            world.setSpawnFlags(false, false);
            world.setGameRule(GameRule.KEEP_INVENTORY, true);
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            return true;
        } catch (RuntimeException | IOException e) {
            plugin.getLogger().warning("practice: void world unavailable: " + e.getMessage());
            world = null;
            return false;
        }
    }

    private void deleteWorldFolder() throws IOException {
        Path folder = Bukkit.getWorldContainer().toPath().resolve(config.worldName());
        if (!Files.exists(folder)) {
            return;
        }
        try (var walk = Files.walk(folder)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    public World world() {
        return world;
    }

    public Location platformCenter(int slot) {
        if (world == null) {
            return null;
        }
        return new Location(world, ArenaSlotPool.platformX(slot, config.gridSpacing()),
                config.platformY(), 0.5, 0, 0);
    }

    /** Builds (or rebuilds) the platform floor for a slot. */
    public void buildPlatform(int slot) {
        if (world == null) {
            return;
        }
        int centerX = ArenaSlotPool.platformX(slot, config.gridSpacing());
        int y = config.platformY() - 1;
        int radius = config.platformRadius();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                world.getBlockAt(centerX + dx, y, dz).setBlockData(
                        config.platformMaterial().createBlockData(), false);
            }
        }
    }

    private void removePlatform(int slot) {
        if (world == null) {
            return;
        }
        int centerX = ArenaSlotPool.platformX(slot, config.gridSpacing());
        int y = config.platformY() - 1;
        int radius = config.platformRadius();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                Block block = world.getBlockAt(centerX + dx, y, dz);
                if (block.getType() == config.platformMaterial()) {
                    block.setType(org.bukkit.Material.AIR, false);
                }
            }
        }
    }

    /** Restores journaled blocks, clears non-player entities and rebuilds the platform. */
    public void resetArena(PracticeSession session) {
        if (world == null || session == null) {
            return;
        }
        for (Map.Entry<Long, BlockData> entry : session.originalBlocks().entrySet()) {
            long packed = entry.getKey();
            world.getBlockAt(PracticeSession.unpackX(packed), PracticeSession.unpackY(packed),
                    PracticeSession.unpackZ(packed)).setBlockData(entry.getValue(), false);
        }
        session.clearRecordedBlocks();
        Location center = session.arenaCenter();
        if (center != null) {
            int radius = config.arenaBuildRadius();
            for (Entity entity : world.getNearbyEntities(center, radius, radius, radius)) {
                if (!(entity instanceof Player)) {
                    entity.remove();
                }
            }
        }
        if (session.gridSlot() >= 0) {
            buildPlatform(session.gridSlot());
        }
    }

    /** Resets, removes the platform and returns the slot to the pool. */
    public void destroyArena(PracticeSession session) {
        if (session == null) {
            return;
        }
        resetArena(session);
        if (session.gridSlot() >= 0) {
            removePlatform(session.gridSlot());
            slots.release(session.gridSlot());
            session.setGridSlot(-1);
        }
        session.setArenaCenter(null);
    }

    public boolean isWithinArenaBounds(PracticeSession session, Location location) {
        if (world == null || session == null || location == null
                || location.getWorld() != world || session.arenaCenter() == null) {
            return false;
        }
        Location center = session.arenaCenter();
        int radius = config.arenaBuildRadius();
        return Math.abs(location.getBlockX() - center.getBlockX()) <= radius
                && Math.abs(location.getBlockZ() - center.getBlockZ()) <= radius
                && location.getBlockY() >= world.getMinHeight()
                && location.getBlockY() <= world.getMaxHeight();
    }

    public void shutdown() {
        if (world != null) {
            Bukkit.unloadWorld(world, false);
            world = null;
        }
    }
}
