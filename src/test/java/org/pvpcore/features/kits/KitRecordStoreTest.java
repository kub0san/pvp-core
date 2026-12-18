package org.pvpcore.features.kits;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.storage.StorageWorkQueue;
import org.pvpcore.storage.kits.StorageManager;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitRecordStoreTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Regression for #7: "error" is valid stored data, not a missing-kit marker. */
    @Test
    void errorStringIsValidStoredData() {
        assertTrue(KitRecordStore.isStoredData("error"));
        assertTrue(KitRecordStore.isStoredData("whatever"));
        assertFalse(KitRecordStore.isStoredData(null));
        assertFalse(KitRecordStore.isStoredData(KitRecordStore.DELETED));
    }

    /** #128: a truncated blob must not be cached as a complete 41-slot kit. */
    @Test
    void truncatedKitIsRejectedInsteadOfDecodedPartially() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(out)) {
            data.writeInt(41);   // declares a full inventory
            data.writeInt(64);   // first item claims 64 bytes...
            data.write(new byte[4]); // ...but only 4 follow
        }
        String blob = Base64.getEncoder().encodeToString(out.toByteArray());

        assertThrows(IOException.class, () -> KitRecordStore.decodeKit(blob, 41));
    }

    /**
     * DB2-5: a read from outside the worker is ordered on it, while a read already running on
     * the worker runs directly instead of queueing behind itself (which would deadlock).
     */
    @Test
    void readsAreOrderedOnTheStorageWorkerWithoutDeadlockingReentrantOnes() throws Exception {
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        KitsContext context = new KitsContext(plugin);
        StorageWorkQueue queue = new StorageWorkQueue(plugin.getLogger());
        context.setStorageWork(queue);
        WorkerRecordingStorage storage = new WorkerRecordingStorage(queue);
        context.setStorageManager(storage);
        KitRecordStore store = new KitRecordStore(context, new KitCache());
        try {
            assertEquals("value-of-a", store.readStoredData("a"));
            assertTrue(storage.readRanOnWorker,
                    "a read outside the worker must be executed by the storage worker");

            assertEquals("value-of-b",
                    queue.supply(() -> store.readStoredData("b")).get(5, TimeUnit.SECONDS),
                    "a reentrant read must not wait for the queue it is running on");
        } finally {
            queue.close();
        }
    }

    private static final class WorkerRecordingStorage implements StorageManager {
        private final StorageWorkQueue queue;
        private volatile boolean readRanOnWorker;

        private WorkerRecordingStorage(StorageWorkQueue queue) {
            this.queue = queue;
        }

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public void connect() {
        }

        @Override
        public void init() {
        }

        @Override
        public void close() {
        }

        @Override
        public void keepAlive() {
        }

        @Override
        public void saveKitDataByID(String kitID, String data) {
        }

        @Override
        public String getKitDataByID(String kitID) {
            readRanOnWorker = queue.isWorkerThread();
            return "value-of-" + kitID;
        }

        @Override
        public boolean doesKitExistByID(String kitID) {
            return false;
        }

        @Override
        public void deleteKitByID(String kitID) {
        }

        @Override
        public Set<String> getAllKitIDs() {
            return Set.of();
        }

        @Override
        public void forEachKitData(BiConsumer<String, String> consumer) {
        }
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override
        public void onLoad() {
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }
}
