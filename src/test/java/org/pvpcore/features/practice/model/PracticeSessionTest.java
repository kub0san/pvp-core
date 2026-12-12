package org.pvpcore.features.practice.model;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.pvpcore.features.practice.config.PracticeConfig;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class PracticeSessionTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void packedBlockCoordinatesRoundTripIncludingNegatives() {
        for (int x : new int[]{0, 1, -1, 123456, -123456}) {
            for (int z : new int[]{0, 7, -7, -99999}) {
                for (int y : new int[]{0, 62, 319, -64}) {
                    long packed = PracticeSession.packBlockPos(x, y, z);
                    assertEquals(x, PracticeSession.unpackX(packed));
                    assertEquals(y, PracticeSession.unpackY(packed));
                    assertEquals(z, PracticeSession.unpackZ(packed));
                }
            }
        }
    }

    @Test
    void recordOriginalBlockKeepsTheFirstData() {
        WorldMock world = server.addSimpleWorld("practice-test");
        PracticeSession session = new PracticeSession(UUID.randomUUID(),
                new BotSettings(PracticeConfig.from(new org.bukkit.configuration.file.YamlConfiguration())),
                world.getSpawnLocation());
        Block block = world.getBlockAt(3, 64, -2);
        BlockData first = Material.STONE.createBlockData();
        BlockData second = Material.DIRT.createBlockData();
        session.recordOriginalBlock(block, first);
        session.recordOriginalBlock(block, second);
        assertEquals(1, session.originalBlocks().size());
        assertSame(first, session.originalBlocks().get(
                PracticeSession.packBlockPos(3, 64, -2)));
    }
}
