package org.pvpcore.features.practice.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ArenaSlotPoolTest {

    @Test
    void reusesTheLowestReleasedSlotOnce() {
        ArenaSlotPool pool = new ArenaSlotPool();
        assertEquals(0, pool.allocate());
        assertEquals(1, pool.allocate());
        assertEquals(2, pool.allocate());
        pool.release(1);
        pool.release(1);              // duplicate release must not double-add
        assertEquals(1, pool.freeCount());
        assertEquals(1, pool.allocate());
        assertEquals(3, pool.allocate());
    }

    @Test
    void platformXIsSlotTimesSpacing() {
        assertEquals(0, ArenaSlotPool.platformX(0, 2048));
        assertEquals(4096, ArenaSlotPool.platformX(2, 2048));
    }

    @Test
    void cappedPoolRefusesMoreSlots() {
        ArenaSlotPool pool = new ArenaSlotPool(2);
        assertEquals(0, pool.allocate());
        assertEquals(1, pool.allocate());
        assertEquals(-1, pool.allocate());
        pool.release(0);
        assertEquals(0, pool.allocate());
        assertEquals(-1, pool.allocate());
    }

    @Test
    void platformXUsesLongArithmetic() {
        assertEquals(2_000_000_000, ArenaSlotPool.platformX(1_000_000, 2000));
        assertThrows(ArithmeticException.class,
                () -> ArenaSlotPool.platformX(Integer.MAX_VALUE, 2048));
    }
}
