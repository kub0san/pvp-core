package org.pvpcore.util.kits.importutil;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regressions for DB2-2/DB2-4 and I2-11: the metadata ResultSet must be closed, and a failed
 * metadata lookup must log its cause instead of being silently swallowed.
 *
 * <p>The importer's target is a private method and its logger is the class-named JUL logger, so
 * a reflective harness with JDK dynamic proxies is the lightest way to drive it without booting
 * a plugin/server. No new mocking dependency is needed.</p>
 */
class LegacyDatabaseImporterTest {

    private static final String LOGGER_NAME = LegacyDatabaseImporter.class.getName();

    /** #132: only known id namespaces with their real dimensions may be imported. */
    @Test
    void expectedSizeAcceptsKnownIdsAndRejectsGarbage() {
        String uuid = "befc5d95-fd63-4cae-b0f5-7c2fb271c699";
        assertEquals(41, LegacyDatabaseImporter.expectedSize(uuid + "1"));
        assertEquals(27, LegacyDatabaseImporter.expectedSize(uuid + "ec1"));
        assertEquals(41, LegacyDatabaseImporter.expectedSize("publictestkit"));
        assertEquals(45, LegacyDatabaseImporter.expectedSize("kitroom0"));
        assertEquals(-1, LegacyDatabaseImporter.expectedSize("kitroom99"));
        assertEquals(-1, LegacyDatabaseImporter.expectedSize("!!!not-an-id!!!"));
        assertEquals(-1, LegacyDatabaseImporter.expectedSize(null));
    }

    @Test
    void metadataResultSetIsClosed() throws Exception {
        AtomicBoolean closed = new AtomicBoolean();
        ResultSet rs = proxy(ResultSet.class, (p, method, args) -> {
            if (method.getName().equals("next")) return false;
            if (method.getName().equals("close")) {
                closed.set(true);
                return null;
            }
            return defaultValue(method);
        });
        DatabaseMetaData metaData = proxy(DatabaseMetaData.class, (p, method, args) ->
                method.getName().equals("getTables") ? rs : defaultValue(method));
        Connection conn = proxy(Connection.class, (p, method, args) ->
                method.getName().equals("getMetaData") ? metaData : defaultValue(method));

        assertEquals("kits", findTableName(conn), "no matching table keeps the existing fallback");
        assertTrue(closed.get(), "metadata ResultSet must be closed even when no table matches");
    }

    @Test
    void metadataFailureLogsWarningWithCauseAndReturnsFallback() throws Exception {
        SQLException boom = new SQLException("metadata unavailable");
        Connection conn = proxy(Connection.class, (p, method, args) -> {
            if (method.getName().equals("getMetaData")) throw boom;
            return defaultValue(method);
        });

        Logger logger = Logger.getLogger(LOGGER_NAME);
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override public void publish(LogRecord record) { records.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        logger.addHandler(handler);
        try {
            assertEquals("kits", findTableName(conn), "failure keeps the existing fallback");
            LogRecord warning = records.stream()
                    .filter(record -> record.getLevel() == Level.WARNING)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("expected a WARNING log record"));
            assertSame(boom, warning.getThrown(), "the caught exception must be logged as the cause");
        } finally {
            logger.removeHandler(handler);
        }
    }

    private static String findTableName(Connection conn) throws Exception {
        Method method = LegacyDatabaseImporter.class.getDeclaredMethod("findTableName", Connection.class);
        method.setAccessible(true);
        LegacyDatabaseImporter importer = new LegacyDatabaseImporter(new File("unused.db"), null);
        return (String) method.invoke(importer, conn);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static Object defaultValue(Method method) {
        Class<?> type = method.getReturnType();
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        return 0d;
    }
}
