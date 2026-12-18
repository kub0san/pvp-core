package org.pvpcore.features.kits.kitdata;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.kits.kitdata.KitDataSnapshot.PublicKitEntry;
import org.pvpcore.storage.kits.sql.SQLite;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Serializer;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitDataServiceTest {
    private PluginMock plugin;

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** DB2-1: a failure partway through an import must not leave earlier entries behind. */    @Test
    void failedImportRollsBackEveryWrite() {
        FailingSQLite storage = new FailingSQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);

        KitDataSnapshot snapshot = new KitDataSnapshot();
        snapshot.getKitRoomPages().put(0, "page-data");
        snapshot.getPublicKits().put("testkit", new PublicKitEntry("testkit", "Test", "CHEST", "public-data"));
        String playerId = IDUtil.getPlayerKitId(UUID.fromString("befc5d95-fd63-4cae-b0f5-7c2fb271c699"), 1);
        snapshot.getPlayerKits().put(playerId, "player-data");

        try {
            KitDataService service = new KitDataService(storage, null);
            assertThrows(IllegalStateException.class, () -> service.applyToStorage(snapshot));
        } finally {
            assertDoesNotThrow(storage::close);
        }

        // Fresh pool: proves nothing from the failed import survived, including the entry
        // written before the injected failure.
        SQLite reopened = new SQLite(plugin);
        assertDoesNotThrow(reopened::connect);
        assertDoesNotThrow(reopened::init);
        try {
            assertNull(reopened.getKitDataByID(IDUtil.getKitRoomId(0)));
            assertNull(reopened.getKitDataByID(IDUtil.getPublicKitId("testkit")));
            assertNull(reopened.getKitDataByID(playerId));
        } finally {
            assertDoesNotThrow(reopened::close);
        }
    }

    @Test
    void itemValidationRunsInBoundedBatches() {
        java.util.List<Runnable> scheduled = new java.util.ArrayList<>();
        KitDataService service = new KitDataService(null, null, id -> { }, scheduled::add);
        KitDataSnapshot snapshot = new KitDataSnapshot();
        String blob = Serializer.itemStackArrayToBase64(new ItemStack[41]);
        for (int i = 0; i < 250; i++) {
            snapshot.getPublicKits().put("k" + i, new PublicKitEntry("k" + i, "K", "CHEST", blob));
        }

        CompletableFuture<Void> done = service.validateItemDataOnMainThread(snapshot);
        int batches = 0;
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
            batches++;
        }

        assertTrue(done.isDone());
        assertFalse(done.isCompletedExceptionally());
        assertEquals(3, batches, "250 records at 100 per batch");
    }

    @Test
    void itemValidationRejectsCorruptData() {
        java.util.List<Runnable> scheduled = new java.util.ArrayList<>();
        KitDataService service = new KitDataService(null, null, id -> { }, scheduled::add);
        KitDataSnapshot snapshot = new KitDataSnapshot();
        snapshot.getPublicKits().put("good", new PublicKitEntry("good", "K", "CHEST",
                Serializer.itemStackArrayToBase64(new ItemStack[41])));
        snapshot.getPublicKits().put("bad", new PublicKitEntry("bad", "K", "CHEST",
                Serializer.itemStackArrayToBase64(new ItemStack[30])));

        CompletableFuture<Void> done = service.validateItemDataOnMainThread(snapshot);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }

        assertTrue(done.isCompletedExceptionally());
    }

    @Test
    void joiningImportValidationOnThePrimaryThreadIsRefused() {
        assertThrows(IllegalStateException.class,
                () -> KitDataService.joinOffMainThread(CompletableFuture.completedFuture(null)));
    }

    @Test
    void structuralValidationRejectsWrongSizedRecordsPerCategory() {
        KitDataService service = new KitDataService(new SQLite(plugin), null);
        UUID uuid = UUID.fromString("befc5d95-fd63-4cae-b0f5-7c2fb271c699");

        KitDataSnapshot playerKit = new KitDataSnapshot();
        playerKit.getPlayerKits().put(IDUtil.getPlayerKitId(uuid, 1),
                Serializer.itemStackArrayToBase64(new ItemStack[30]));
        assertThrows(InvalidKitDataException.class, () -> service.validateItemDataStructure(playerKit));

        KitDataSnapshot enderchest = new KitDataSnapshot();
        enderchest.getPlayerKits().put(IDUtil.getECId(uuid, 1),
                Serializer.itemStackArrayToBase64(new ItemStack[30]));
        assertThrows(InvalidKitDataException.class, () -> service.validateItemDataStructure(enderchest));

        KitDataSnapshot publicKit = new KitDataSnapshot();
        publicKit.getPublicKits().put("testkit", new PublicKitEntry("testkit", "Test", "CHEST",
                Serializer.itemStackArrayToBase64(new ItemStack[30])));
        assertThrows(InvalidKitDataException.class, () -> service.validateItemDataStructure(publicKit));

        KitDataSnapshot room = new KitDataSnapshot();
        room.getKitRoomPages().put(0, Serializer.itemStackArrayToBase64(new ItemStack[30]));
        assertThrows(InvalidKitDataException.class, () -> service.validateItemDataStructure(room));

        KitDataSnapshot valid = new KitDataSnapshot();
        valid.getPlayerKits().put(IDUtil.getPlayerKitId(uuid, 1),
                Serializer.itemStackArrayToBase64(new ItemStack[41]));
        valid.getPlayerKits().put(IDUtil.getECId(uuid, 1),
                Serializer.itemStackArrayToBase64(new ItemStack[27]));
        valid.getPublicKits().put("testkit", new PublicKitEntry("testkit", "Test", "CHEST",
                Serializer.itemStackArrayToBase64(new ItemStack[41])));
        valid.getKitRoomPages().put(0, Serializer.itemStackArrayToBase64(new ItemStack[45]));
        assertDoesNotThrow(() -> service.validateItemDataStructure(valid));
    }

    /** An import must mark every key it writes as stale so an in-flight load cannot republish. */
    @Test
    void importInvalidatesEveryWrittenKey() {        SQLite storage = new SQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);

        KitDataSnapshot snapshot = new KitDataSnapshot();
        snapshot.getKitRoomPages().put(0, "page-data");
        snapshot.getPublicKits().put("testkit", new PublicKitEntry("testkit", "Test", "CHEST", "public-data"));
        String playerId = IDUtil.getPlayerKitId(UUID.fromString("befc5d95-fd63-4cae-b0f5-7c2fb271c699"), 1);
        snapshot.getPlayerKits().put(playerId, "player-data");
        java.util.List<String> invalidated = new java.util.ArrayList<>();

        try {
            KitDataService service = new KitDataService(storage, null, invalidated::add);
            service.applyToStorage(snapshot);
        } finally {
            assertDoesNotThrow(storage::close);
        }

        assertEquals(java.util.List.of(IDUtil.getKitRoomId(0), IDUtil.getPublicKitId("testkit"), playerId),
                invalidated);
    }

    @Test
    void exportUsesOneTraversalAndKeepsCategoriesDistinct() {
        CountingSQLite storage = new CountingSQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);
        UUID uuid = UUID.fromString("befc5d95-fd63-4cae-b0f5-7c2fb271c699");
        String playerId = IDUtil.getPlayerKitId(uuid, 1);
        String ecId = IDUtil.getECId(uuid, 1);
        try {
            storage.saveKitDataByID(IDUtil.getKitRoomId(0), "room");
            storage.saveKitDataByID(IDUtil.getKitRoomId(1), "!delete");
            storage.saveKitDataByID(IDUtil.getPublicKitId("testkit"), "public");
            storage.saveKitDataByID(playerId, "player");
            storage.saveKitDataByID(ecId, "ec");

            KitDataService service = new KitDataService(storage, null);
            KitDataSnapshot snapshot = service.buildSnapshot(KitDataService.Scope.ALL);

            assertEquals(1, storage.traversals, "one traversal regardless of record count");
            assertEquals("room", snapshot.getKitRoomPages().get(0));
            assertFalse(snapshot.getKitRoomPages().containsKey(1), "tombstones are not exported");
            assertEquals("player", snapshot.getPlayerKits().get(playerId));
            assertEquals("ec", snapshot.getPlayerKits().get(ecId));
        } finally {
            assertDoesNotThrow(storage::close);
        }
    }

    /** A record whose id only partly matches a kit-room id must not enter the snapshot. */
    @Test
    void exportIgnoresOutOfRangeKitRoomIds() {
        SQLite storage = new SQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);
        try {
            storage.saveKitDataByID(IDUtil.getKitRoomId(-1), "negative-page");
            storage.saveKitDataByID(IDUtil.getKitRoomId(0), "room");

            KitDataSnapshot snapshot = new KitDataService(storage, null).buildSnapshot(KitDataService.Scope.KITROOM);

            assertFalse(snapshot.getKitRoomPages().containsKey(-1));
            assertEquals("room", snapshot.getKitRoomPages().get(0));
        } finally {
            assertDoesNotThrow(storage::close);
        }
    }

    /** Counts storage traversals without changing behaviour. */
    private static final class CountingSQLite extends SQLite {
        private int traversals;

        CountingSQLite(PluginMock plugin) {
            super(plugin);
        }

        @Override
        public void forEachKitData(java.util.function.BiConsumer<String, String> consumer) {
            traversals++;
            super.forEachKitData(consumer);
        }
    }

    /** Delegates the first save, then fails the second so a partial import is observable. */
    private static final class FailingSQLite extends SQLite {
        private int saves;

        FailingSQLite(PluginMock plugin) {
            super(plugin);
        }

        @Override
        public void saveKitDataByID(String kitID, String data) {
            super.saveKitDataByID(kitID, data);
            if (++saves == 2) {
                throw new IllegalStateException("simulated failure on second save");
            }
        }
    }
}
