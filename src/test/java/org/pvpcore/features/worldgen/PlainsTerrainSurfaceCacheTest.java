package org.pvpcore.features.worldgen;

import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Epic #13 (F-P2-01): a decoration pass must compute each column's height at most once. */
class PlainsTerrainSurfaceCacheTest {

    private ServerMock server;
    private World world;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("surface-cache");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private static WorldGenSettings.Snapshot snapshot() {
        return new WorldGenSettings.Snapshot(
                Map.of(ArenaBiome.PLAINS, new WorldGenSettings.Terrain(64, 32.0, 0.08, 0.6)),
                10_000, 20_000, Set.of(), false, false, false, false, 6000L);
    }

    @Test
    void repeatedColumnsAreMemoizedAndMatchTheDirectHeight() {
        WorldGenSettings.Snapshot snapshot = snapshot();
        Map<Long, Integer> heights = new HashMap<>();

        int direct = WorldGenSettings.surfaceAt(snapshot, ArenaBiome.PLAINS, world.getSeed(), 5, 7,
                world.getMinHeight(), world.getMaxHeight());

        assertEquals(direct, PlainsTerrain.surface(snapshot, world, heights, 5, 7));
        assertEquals(direct, PlainsTerrain.surface(snapshot, world, heights, 5, 7));
        assertEquals(1, heights.size(), "the same column must be computed once");

        PlainsTerrain.surface(snapshot, world, heights, 6, 7);
        assertEquals(2, heights.size(), "a different column gets its own entry");
    }

    @Test
    void negativeCoordinatesGetDistinctKeys() {
        Map<Long, Integer> heights = new HashMap<>();

        PlainsTerrain.surface(snapshot(), world, heights, -5, 7);
        PlainsTerrain.surface(snapshot(), world, heights, 5, -7);

        assertEquals(2, heights.size(), "packed keys must not collide for mixed-sign columns");
    }
}
