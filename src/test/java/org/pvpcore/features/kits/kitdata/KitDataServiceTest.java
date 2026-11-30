package org.pvpcore.features.kits.kitdata;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.features.kits.kitdata.KitDataSnapshot.PublicKitEntry;
import org.pvpcore.storage.kits.sql.SQLite;
import org.pvpcore.util.kits.IDUtil;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

    /** DB2-1: a failure partway through an import must not leave earlier entries behind. */
    @Test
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
