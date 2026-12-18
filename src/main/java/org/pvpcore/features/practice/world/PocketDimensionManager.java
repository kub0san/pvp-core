package org.pvpcore.features.practice.world;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns the single shared practice void world and its slots. One flat platform
 * per slot, spaced along X; every block mutation inside the arena bounds is
 * journaled on the session so a reset restores the original world.
 */
public final class PocketDimensionManager {

    private final Plugin plugin;
    private final PracticeConfig config;
    static final String MARKER = ".pvpcore-practice";

    private final ArenaSlotPool slots;
    private final Map<Integer, Map<Long, BlockState>> platformOriginals = new ConcurrentHashMap<>();
    private World world;

    public PocketDimensionManager(Plugin plugin, PracticeConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.slots = new ArenaSlotPool(config.maxArenas());
    }

    public ArenaSlotPool slots() {
        return slots;
    }

    /** What may be done with the configured world folder/ world. */
    enum Ownership {
        /** Nothing exists yet: create it and mark it as ours. */
        CREATE,
        /** Ours (marker present) and loaded: adopt it. */
        ADOPT,
        /** Ours (marker present) but not loaded: delete the ephemeral folder and recreate it. */
        RECREATE,
        /** Exists but is not marked as ours: never touch it. */
        REFUSE
    }

    /**
     * Ownership is decided by the marker file only. A real world that happens to
     * match {@code world-name} must never be adopted, mutated or unloaded.
     */
    static Ownership ownership(boolean loaded, boolean folderExists, boolean marked) {
        if (marked) {
            return loaded ? Ownership.ADOPT : Ownership.RECREATE;
        }
        return loaded || folderExists ? Ownership.REFUSE : Ownership.CREATE;
    }

    /** Creates or adopts the practice world. Returns false (fail closed) on failure. */
    public boolean initializeWorld() {
        try {
            Path folder = worldFolder();
            boolean loaded = Bukkit.getWorld(config.worldName()) != null;
            boolean folderExists = Files.exists(folder);
            boolean marked = Files.exists(folder.resolve(MARKER));
            switch (ownership(loaded, folderExists, marked)) {
                case REFUSE -> {
                    plugin.getLogger().severe("practice: refusing to manage world '"
                            + config.worldName() + "': it exists but is not marked as a practice world"
                            + " (missing " + MARKER + "). Point void-world.world-name at a dedicated"
                            + " world, or move/rename that world.");
                    world = null;
                    return false;
                }
                case ADOPT -> world = Bukkit.getWorld(config.worldName());
                case RECREATE -> {
                    // Ephemeral path: only a marked (plugin-owned) folder is ever deleted.
                    deleteWorldFolder();
                    world = createWorld();
                    writeMarker(folder); // recreated by us, so keep it ephemeral next startup too
                }
                case CREATE -> {
                    world = createWorld();
                    writeMarker(folder); // created by us: mark it as plugin-owned
                }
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

    private World createWorld() {
        return new WorldCreator(config.worldName())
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

    private Path worldFolder() {
        return Bukkit.getWorldContainer().toPath().resolve(config.worldName()).toAbsolutePath().normalize();
    }

    private void writeMarker(Path folder) {
        try {
            Files.createDirectories(folder);
            Path marker = folder.resolve(MARKER);
            if (!Files.exists(marker)) {
                Files.createFile(marker);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("practice: could not write world marker: " + e.getMessage());
        }
    }

    private void deleteWorldFolder() throws IOException {
        Path folder = worldFolder();
        if (!Files.exists(folder)) {
            return;
        }
        if (!Files.exists(folder.resolve(MARKER))) {
            plugin.getLogger().warning("practice: refusing to delete unmarked world folder " + folder);
            return;
        }
        Path container = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        if (!folder.startsWith(container)) {
            plugin.getLogger().warning("practice: refusing to delete folder outside world container " + folder);
            return;
        }
        plugin.getLogger().info("practice: deleting ephemeral practice world folder " + folder);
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
        // Block-center on both axes: the floor is built around the integer block coordinates.
        return new Location(world, ArenaSlotPool.platformX(slot, config.gridSpacing()) + 0.5,
                config.platformY(), 0.5, 0, 0);
    }

    /** Builds (or rebuilds) the platform floor for a slot: platform layers, then the shield below. */
    public void buildPlatform(int slot) {
        if (world == null) {
            return;
        }
        int centerX = ArenaSlotPool.platformX(slot, config.gridSpacing());
        int topY = config.platformY() - 1;
        int radius = config.platformRadius();
        Map<Long, BlockState> originals = platformOriginals.computeIfAbsent(slot,
                ignored -> new LinkedHashMap<>());
        for (int depth = 0; ; depth++) {
            org.bukkit.Material material = config.platformLayer(depth);
            if (material == null) {
                break;
            }
            int y = topY - depth;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block block = world.getBlockAt(centerX + dx, y, dz);
                    long key = PracticeSession.packBlockPos(block.getX(), block.getY(), block.getZ());
                    if (!originals.containsKey(key)) { // first build only: never re-snapshot on reset-rebuild
                        originals.put(key, block.getState(true));
                    }
                    // Snapshot is taken above; clear a live container so the overwrite
                    // drops nothing (contents survive only in the snapshot).
                    if (block.getState() instanceof org.bukkit.block.Container container) {
                        container.getInventory().clear();
                    }
                    block.setBlockData(material.createBlockData(), false);
                }
            }
        }
    }

    private void removePlatform(int slot) {
        if (world == null) {
            return;
        }
        Map<Long, BlockState> originals = platformOriginals.remove(slot);
        if (originals != null) {
            for (BlockState state : originals.values()) {
                state.update(true, false);
            }
            return;
        }
        int centerX = ArenaSlotPool.platformX(slot, config.gridSpacing());
        int topY = config.platformY() - 1;
        int radius = config.platformRadius();
        for (int depth = 0; ; depth++) {
            org.bukkit.Material material = config.platformLayer(depth);
            if (material == null) {
                break;
            }
            int y = topY - depth;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block block = world.getBlockAt(centerX + dx, y, dz);
                    if (block.getType() == material) {
                        block.setType(org.bukkit.Material.AIR, false);
                    }
                }
            }
        }
    }

    /** Restores journaled blocks, clears non-player entities and rebuilds the platform. */
    public void resetArena(PracticeSession session) {
        if (world == null || session == null) {
            return;
        }
        // Contents of containers built in the arena are not part of the block journal:
        // take them out before the block is restored, or they are destroyed with it.
        List<ItemStack> salvaged = new ArrayList<>();
        for (Map.Entry<Long, BlockState> entry : session.originalBlocks().entrySet()) {
            Block block = entry.getValue().getLocation().getBlock();
            if (block.getState() instanceof Container container) {
                for (ItemStack item : container.getInventory().getContents()) {
                    if (item != null) {
                        salvaged.add(item.clone());
                    }
                }
                container.getInventory().clear();
            }
            if (!entry.getValue().update(true, false)) {
                plugin.getLogger().warning("practice: could not restore journaled block at "
                        + entry.getValue().getLocation());
            }
        }
        session.clearRecordedBlocks();
        Location center = session.arenaCenter();
        if (center != null && config.clearEntities()) {
            UUID botEntityUuid = session.bot() == null ? null : session.bot().entityUuid();
            int radius = config.arenaBuildRadius();
            for (Entity entity : world.getNearbyEntities(center, radius, radius, radius)) {
                if (!(entity instanceof Player)
                        && (botEntityUuid == null || !botEntityUuid.equals(entity.getUniqueId()))) {
                    // Item drops (from broken containers etc.) are contents too: keep them.
                    if (entity instanceof Item item) {
                        salvaged.add(item.getItemStack().clone());
                    }
                    entity.remove();
                }
            }
        }
        if (session.gridSlot() >= 0) {
            buildPlatform(session.gridSlot());
        }
        deliverSalvaged(session, salvaged);
    }

    /** Returns salvaged items to the owner, or drops them outside the arena when offline. */
    private void deliverSalvaged(PracticeSession session, List<ItemStack> items) {
        if (items.isEmpty()) {
            return;
        }
        Player owner = Bukkit.getPlayer(session.ownerId());
        if (owner != null && owner.isOnline()) {
            for (ItemStack leftover : owner.getInventory().addItem(
                    items.toArray(new ItemStack[0])).values()) {
                owner.getWorld().dropItemNaturally(owner.getLocation(), leftover);
            }
            return;
        }
        Location target = session.returnLocation();
        World dropWorld = target != null && target.getWorld() != null ? target.getWorld() : world;
        Location dropAt = target != null && target.getWorld() != null
                ? target : dropWorld.getSpawnLocation();
        for (ItemStack item : items) {
            dropWorld.dropItemNaturally(dropAt, item);
        }
    }

    /** Resets, removes the platform and returns the slot to the pool; the slot is released even on failure. */
    public void destroyArena(PracticeSession session) {
        if (session == null) {
            return;
        }
        try {
            resetArena(session);
        } finally {
            int slot = session.gridSlot();
            if (slot >= 0) {
                try {
                    removePlatform(slot);
                } finally {
                    slots.release(slot);
                    session.setGridSlot(-1);
                }
            }
            session.setArenaCenter(null);
        }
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
            if (!Bukkit.unloadWorld(world, false)) {
                // Not silent: a failed unload means the next enable adopts this world again.
                plugin.getLogger().severe("practice: could not unload world " + config.worldName()
                        + " (players or chunks still in use); it will be adopted again on next enable"
                        + " instead of being recreated");
            }
            world = null;
        }
    }
}
