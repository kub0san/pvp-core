package org.pvpcore.features.practice.model;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.pvpcore.features.practice.bot.PracticeBot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One player's practice session: settings, arena slot, bot and block journal. */
public final class PracticeSession {

    private final UUID ownerId;
    private final BotSettings settings;
    private final Location returnLocation;
    private final Map<Long, BlockData> originalBlocks = new LinkedHashMap<>();
    private int gridSlot = -1;
    private Location arenaCenter;
    private PracticeBot bot;

    public PracticeSession(UUID ownerId, BotSettings settings, Location returnLocation) {
        this.ownerId = ownerId;
        this.settings = settings;
        this.returnLocation = returnLocation == null ? null : returnLocation.clone();
    }

    public UUID ownerId() { return ownerId; }

    public BotSettings settings() { return settings; }

    public Location returnLocation() { return returnLocation == null ? null : returnLocation.clone(); }

    public int gridSlot() { return gridSlot; }
    public void setGridSlot(int gridSlot) { this.gridSlot = gridSlot; }

    public Location arenaCenter() { return arenaCenter == null ? null : arenaCenter.clone(); }
    public void setArenaCenter(Location arenaCenter) { this.arenaCenter = arenaCenter == null ? null : arenaCenter.clone(); }

    public PracticeBot bot() { return bot; }
    public void setBot(PracticeBot bot) { this.bot = bot; }

    /** Journals the block's previous data; the first recorded data wins. */
    public void recordOriginalBlock(Block block, BlockData previous) {
        if (block == null || previous == null) {
            return;
        }
        originalBlocks.putIfAbsent(
                packBlockPos(block.getX(), block.getY(), block.getZ()), previous);
    }

    public Map<Long, BlockData> originalBlocks() {
        return Collections.unmodifiableMap(originalBlocks);
    }

    public void clearRecordedBlocks() {
        originalBlocks.clear();
    }

    public static long packBlockPos(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (z & 0x3FFFFFF) << 12)
                | (y & 0xFFF);
    }

    public static int unpackX(long packed) {
        return (int) (packed >> 38);
    }

    public static int unpackY(long packed) {
        return (int) (packed << 52 >> 52);
    }

    public static int unpackZ(long packed) {
        return (int) (packed << 26 >> 38);
    }
}
