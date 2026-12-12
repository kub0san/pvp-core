package org.pvpcore.features.practice.world;

import java.util.TreeSet;

/** Recycles integer arena slots, always handing out the lowest free slot. */
public final class ArenaSlotPool {

    private final TreeSet<Integer> free = new TreeSet<>();
    private int next;

    public int allocate() {
        return free.isEmpty() ? next++ : free.pollFirst();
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

    public static int platformX(int slot, int spacing) {
        return slot * spacing;
    }
}
