package org.pvpcore.mechanic.fastercrystals;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EnderCrystal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression for the per-swing full-map purge: size() must stay O(1). */
class CrystalTrackerTest {

    private ServerMock server;
    private World world;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("tracker");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void expiredEntriesArePurgedOnAddNotOnSizeRead() {
        CrystalTracker tracker = new CrystalTracker();
        EnderCrystal first = world.spawn(new Location(world, 0, 64, 0), EnderCrystal.class);
        tracker.add(first);
        tracker.retain(first.getEntityId(), 0L); // expires immediately

        assertEquals(1, tracker.size(),
                "size() is read on every swing packet and must not scan the map");

        EnderCrystal second = world.spawn(new Location(world, 1, 64, 0), EnderCrystal.class);
        tracker.add(second);

        assertEquals(1, tracker.size(), "add() purges the expired entry");
    }
}
