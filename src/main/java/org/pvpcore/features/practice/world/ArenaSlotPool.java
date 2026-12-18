package org.pvpcore.features.practice.world;

import java.util.TreeSet;

/** Recycles integer arena slots, always handing out the lowest free slot. */
public final class ArenaSlotPool {

    private final TreeSet<Integer> free = new TreeSet<>();
    private final int maxSlots;
    private int next;

    /** Unbounded pool; use {@link #ArenaSlotPool(int)} to cap slot allocation. */
    public ArenaSlotPool() {
        this(Integer.MAX_VALUE);
    }

    public ArenaSlotPool(int maxSlots) {
        this.maxSlots = Math.max(1, maxSlots);
    }

    /** Lowest free slot, or -1 when every slot up to the cap is in use. */
    public int allocate() {
        if (!free.isEmpty()) {
            return free.pollFirst();
        }
        return next < maxSlots ? next++ : -1;
    }

    public void release(int slot) {
        if (slot < 0 || slot >= next) {
            return;
        }
        free.add(slot);
    }

    public int freeCount() {
        return free.size();
    }

    /** Platform X for a slot; long arithmetic so a high slot cannot wrap into a negative coordinate. */
    public static int platformX(int slot, int spacing) {
        return Math.toIntExact((long) slot * spacing);
    }
}
