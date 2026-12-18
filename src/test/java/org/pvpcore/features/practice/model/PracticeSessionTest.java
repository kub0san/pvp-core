package org.pvpcore.features.practice.model;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.pvpcore.features.practice.config.PracticeConfig;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        block.setType(Material.STONE);
        BlockState first = block.getState(true);
        block.setType(Material.DIRT);
        BlockState second = block.getState(true);
        assertTrue(session.recordOriginalBlock(block, first));
        assertTrue(session.recordOriginalBlock(block, second));
        assertEquals(1, session.originalBlocks().size());
        assertSame(first, session.originalBlocks().get(
                PracticeSession.packBlockPos(3, 64, -2)));
    }

    @Test
    void recordOriginalBlockRefusesNewPositionsAtCap() {
        WorldMock world = server.addSimpleWorld("practice-test-cap");
        PracticeSession session = new PracticeSession(UUID.randomUUID(),
                new BotSettings(PracticeConfig.from(new org.bukkit.configuration.file.YamlConfiguration())),
                world.getSpawnLocation(), 1);
        Block first = world.getBlockAt(0, 64, 0);
        Block second = world.getBlockAt(1, 64, 0);
        assertTrue(session.recordOriginalBlock(first, first.getState(true)));
        assertFalse(session.recordOriginalBlock(second, second.getState(true)));
        // Already-present positions still succeed (idempotent first-wins).
        assertTrue(session.recordOriginalBlock(first, first.getState(true)));
        assertEquals(1, session.originalBlocks().size());
    }

    @Test
    void journalCapBoundaryAtCapMinusOneCapAndCapPlusOne() {
        WorldMock world = server.addSimpleWorld("practice-test-boundary");
        PracticeSession session = new PracticeSession(UUID.randomUUID(),
                new BotSettings(PracticeConfig.from(new org.bukkit.configuration.file.YamlConfiguration())),
                world.getSpawnLocation(), 2);
        Block atCapMinusOne = world.getBlockAt(0, 64, 0);
        Block atCap = world.getBlockAt(1, 64, 0);
        Block atCapPlusOne = world.getBlockAt(2, 64, 0);
        assertTrue(session.hasJournalCapacity(atCapMinusOne));
        assertTrue(session.recordOriginalBlock(atCapMinusOne, atCapMinusOne.getState(true)));
        assertTrue(session.hasJournalCapacity(atCap));
        assertTrue(session.recordOriginalBlock(atCap, atCap.getState(true)));
        assertFalse(session.hasJournalCapacity(atCapPlusOne), "no capacity past the cap");
        assertFalse(session.recordOriginalBlock(atCapPlusOne, atCapPlusOne.getState(true)));
        // An already-recorded position never needs a new slot.
        assertTrue(session.hasJournalCapacity(atCapMinusOne));
        assertEquals(2, session.originalBlocks().size());
    }

    @Test
    void zeroJournalCapMeansUnlimited() {
        WorldMock world = server.addSimpleWorld("practice-test-unlimited");
        PracticeSession session = new PracticeSession(UUID.randomUUID(),
                new BotSettings(PracticeConfig.from(new org.bukkit.configuration.file.YamlConfiguration())),
                world.getSpawnLocation(), 0);
        for (int x = 0; x < 10; x++) {
            Block block = world.getBlockAt(x, 64, 0);
            assertTrue(session.hasJournalCapacity(block));
            assertTrue(session.recordOriginalBlock(block, block.getState(true)));
        }
        assertEquals(10, session.originalBlocks().size());
    }

    // Note: a container-snapshot test (chest contents restored via BlockState.update) is not
    // possible with MockBukkit: its ChestMock does not carry inventory contents through
    // getState(true)/update, so the restore assertion fails with a null item. Needs a real
    // server smoke test.
}
