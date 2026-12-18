package org.pvpcore.features.kits;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginManagerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.storage.kits.StorageManager;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** #129: a direct write must retire the failed-write record it supersedes. */
class KitRecordStoreForgetTest {

    private ServerMock server;
    private KitsContext context;
    private FakeStorage storage;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) ((PluginManagerMock) server.getPluginManager())
                .loadPlugin(TestPlugin.class);
        context = new KitsContext(plugin);
        storage = new FakeStorage();
        context.setStorageManager(storage);
    }

    @AfterEach
    void tearDown() {
        if (context.storageWork() != null) {
            context.storageWork().close();
        }
        MockBukkit.unmock();
    }

    @Test
    void forgetFailedWritesDropsASupersededFailure() {
        KitRecordStore store = new KitRecordStore(context, new KitCache());
        storage.fail = true;
        assertThrows(CompletionException.class, () -> store.queueWrite("kit-id", "old").join());
        assertEquals(Map.of("kit-id", "old"), store.pendingWritesSnapshot());

        storage.fail = false;
        store.forgetFailedWrites(List.of("kit-id"));

        assertTrue(store.pendingWritesSnapshot().isEmpty());
        store.retryFailedWrites().join();
        assertEquals(0, storage.saves, "the stale failure must not be replayed");
    }

    /** Records saves and can fail them, like a transient database error. */
    private static final class FakeStorage implements StorageManager {
        boolean fail;
        int saves;

        @Override public boolean isConnected() { return true; }
        @Override public void connect() { }
        @Override public void init() { }
        @Override public void close() { }
        @Override public void keepAlive() { }
        @Override public String getKitDataByID(String kitID) { return null; }
        @Override public boolean doesKitExistByID(String kitID) { return false; }
        @Override public void deleteKitByID(String kitID) { }
        @Override public Set<String> getAllKitIDs() { return Set.of(); }
        @Override public void forEachKitData(java.util.function.BiConsumer<String, String> consumer) { }

        @Override
        public void saveKitDataByID(String kitID, String data) {
            if (fail) {
                throw new IllegalStateException("simulated storage failure");
            }
            saves++;
        }
    }

    public static class TestPlugin extends PvPCorePlugin {
        @Override public void onLoad() { }
        @Override public void onEnable() { }
        @Override public void onDisable() { }
    }
}
