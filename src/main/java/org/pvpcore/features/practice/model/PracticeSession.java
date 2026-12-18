package org.pvpcore.features.practice.model;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.pvpcore.features.practice.bot.PracticeBot;
import org.pvpcore.features.practice.bot.RespawnBreaker;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One player's practice session: settings, arena slot, bot and block journal. */
public final class PracticeSession {

    private final UUID ownerId;
    private final BotSettings settings;
    private final Location returnLocation;
    private final Map<Long, BlockState> originalBlocks = new LinkedHashMap<>();
    private final int maxJournaledBlocks;
    private int gridSlot = -1;
    private Location arenaCenter;
    private final RespawnBreaker respawnBreaker = new RespawnBreaker();
    private volatile PracticeBot bot;
    private boolean journalFullWarned;
    private boolean journalOverflowed;

    public PracticeSession(UUID ownerId, BotSettings settings, Location returnLocation) {
        this(ownerId, settings, returnLocation, 65536);
    }

    public PracticeSession(UUID ownerId, BotSettings settings, Location returnLocation,
                           int maxJournaledBlocks) {
        this.ownerId = ownerId;
        this.settings = settings;
        this.returnLocation = returnLocation == null ? null : returnLocation.clone();
        this.maxJournaledBlocks = Math.max(0, maxJournaledBlocks);
    }

    public UUID ownerId() { return ownerId; }

    public BotSettings settings() { return settings; }

    public Location returnLocation() { return returnLocation == null ? null : returnLocation.clone(); }

    public int gridSlot() { return gridSlot; }
    public void setGridSlot(int gridSlot) { this.gridSlot = gridSlot; }

    public Location arenaCenter() { return arenaCenter == null ? null : arenaCenter.clone(); }
    public void setArenaCenter(Location arenaCenter) { this.arenaCenter = arenaCenter == null ? null : arenaCenter.clone(); }

    public RespawnBreaker respawnBreaker() { return respawnBreaker; }

    public PracticeBot bot() { return bot; }
    public void setBot(PracticeBot bot) { this.bot = bot; }

    /**
     * Whether one more position can be journaled, checked before paying for a
     * {@code getState(true)} snapshot. Already-recorded positions always fit.
     */
    public boolean hasJournalCapacity(Block block) {
        if (block == null) {
            return true;
        }
        if (maxJournaledBlocks == 0) {
            return true; // unlimited
        }
        long key = packBlockPos(block.getX(), block.getY(), block.getZ());
        return originalBlocks.containsKey(key) || originalBlocks.size() < maxJournaledBlocks;
    }

    /** Journals the block's previous state; the first recorded state wins.
     * @return false only when the journal is at capacity (null inputs are ignored, not a cap signal) */
    public boolean recordOriginalBlock(Block block, BlockState previous) {
        if (block == null || previous == null) {
            return true; // nothing to journal; reserve false for the cap so callers can warn reliably
        }
        long key = packBlockPos(block.getX(), block.getY(), block.getZ());
        if (originalBlocks.containsKey(key)) {
            return true;
        }
        if (!hasJournalCapacity(block)) {
            return false;
        }
        originalBlocks.put(key, previous);
        return true;
    }

    public boolean journalFullWarned() { return journalFullWarned; }
    public void setJournalFullWarned(boolean journalFullWarned) {
        this.journalFullWarned = journalFullWarned;
    }

    /** True once a change could not be journaled: a reset can no longer claim a full restore. */
    public boolean journalOverflowed() { return journalOverflowed; }
    public void setJournalOverflowed(boolean journalOverflowed) {
        this.journalOverflowed = journalOverflowed;
    }

    public Map<Long, BlockState> originalBlocks() {
        return Collections.unmodifiableMap(originalBlocks);
    }

    public void clearRecordedBlocks() {
        originalBlocks.clear();
        journalFullWarned = false;
        journalOverflowed = false;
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
