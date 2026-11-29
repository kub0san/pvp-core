package org.pvpcore.storage.kits.sql;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SQLiteTest {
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

    @Test
    void connectsAndReturnsNullForMissingRow() {
        SQLite storage = new SQLite(plugin);
        assertDoesNotThrow(storage::connect, "the bundled SQLite backend must be able to open its database");
        assertDoesNotThrow(storage::init);
        try {
            assertNull(storage.getKitDataByID("definitely-missing"),
                    "a missing row is a null result, not a magic error string");
        } finally {
            assertDoesNotThrow(storage::close);
        }
    }

    /** Regression for #7: a legitimate stored value must not be mistaken for an error sentinel. */
    @Test
    void literalErrorBlobRoundTrips() {
        SQLite storage = new SQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);
        try {
            storage.saveKitDataByID("weird-data", "error");
            assertEquals("error", storage.getKitDataByID("weird-data"));
        } finally {
            assertDoesNotThrow(storage::close);
        }
    }

    /** DB2-1: a failed batch rolls back every write and leaves the pooled connection usable. */
    @Test
    void batchCommitAndRollback() {
        SQLite storage = new SQLite(plugin);
        assertDoesNotThrow(storage::connect);
        assertDoesNotThrow(storage::init);
        try {
            storage.runInTransaction(() -> {
                storage.saveKitDataByID("tx-committed", "one");
                storage.saveKitDataByID("tx-committed-2", "two");
            });
            assertThrows(IllegalStateException.class, () -> storage.runInTransaction(() -> {
                storage.saveKitDataByID("tx-rolled-back", "three");
                storage.saveKitDataByID("tx-rolled-back-2", "four");
                throw new IllegalStateException("simulated failure");
            }));
        } finally {
            assertDoesNotThrow(storage::close);
        }

        // Fresh pool: proves the commit was durable, the rollback happened, and autoCommit
        // was restored before the connection was returned.
        SQLite reopened = new SQLite(plugin);
        assertDoesNotThrow(reopened::connect);
        assertDoesNotThrow(reopened::init);
        try {
            assertEquals("one", reopened.getKitDataByID("tx-committed"));
            assertEquals("two", reopened.getKitDataByID("tx-committed-2"));
            assertNull(reopened.getKitDataByID("tx-rolled-back"));
            assertNull(reopened.getKitDataByID("tx-rolled-back-2"));
        } finally {
            assertDoesNotThrow(reopened::close);
        }
    }
}
