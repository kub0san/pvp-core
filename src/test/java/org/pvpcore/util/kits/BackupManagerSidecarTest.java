package org.pvpcore.util.kits;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupManagerSidecarTest {
    @TempDir
    Path dataDir;

    private PluginMock plugin;
    private BackupManager manager;

    @BeforeEach
    void setUp() throws Exception {
        MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();

        // Point the plugin data folder at the temp dir so no test leaves backup files behind.
        Field folder = JavaPlugin.class.getDeclaredField("dataFolder");
        folder.setAccessible(true);
        folder.set(plugin, dataDir.toFile());

        for (String name : new String[] { "database.db", "database.db-wal", "database.db-shm" }) {
            Files.writeString(dataDir.resolve(name), "test", StandardCharsets.UTF_8);
        }

        // A null storage manager is not BackupCapable, so the file-copy fallback runs.
        manager = new BackupManager(plugin, null);
        // Backups ship disabled; explicitly opt in for the sidecar logic under test.
        Field enabled = BackupManager.class.getDeclaredField("enabled");
        enabled.setAccessible(true);
        enabled.setBoolean(manager, true);
        Files.createDirectories(dataDir.resolve("backups"));
    }

    @AfterEach
    void tearDown() {
        if (manager != null) {
            manager.shutdown();
        }
        MockBukkit.unmock();
    }

    /** DB2-9: sidecars must be SQLite companions of the main backup and count as one backup. */
    @Test
    void companionsUseMainBackupNameAndCountOnce() {
        manager.performBackup("hourly_");

        File[] files = manager.getBackupDirectory().listFiles();
        assertTrue(files != null && files.length == 3, "one backup should produce a main file and two companions");

        File main = Arrays.stream(files)
                .filter(file -> file.getName().endsWith(".db"))
                .findFirst()
                .orElseThrow();
        assertTrue(main.getName().matches("hourly_database_\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}\\.db"));
        File dir = manager.getBackupDirectory();
        assertTrue(new File(dir, main.getName() + "-wal").isFile(), "WAL must be named after the main backup");
        assertTrue(new File(dir, main.getName() + "-shm").isFile(), "SHM must be named after the main backup");
        assertArrayEquals(new int[] { 1, 0, 0, 0 }, manager.getBackupCounts(),
                "companions are part of one logical backup, not separate backups");
    }

    /** #119: the kits backup must capture kits/config.yml, not the core config.yml. */
    @Test
    void backsUpKitsConfigNotTheCoreConfig() throws Exception {
        Files.createDirectories(dataDir.resolve("kits"));
        Files.writeString(dataDir.resolve("kits/config.yml"), "kits: true", StandardCharsets.UTF_8);
        Files.writeString(dataDir.resolve("config.yml"), "core: true", StandardCharsets.UTF_8);

        manager.performBackup("hourly_");

        String[] names = Arrays.stream(manager.getBackupDirectory().listFiles())
                .map(File::getName)
                .toArray(String[]::new);
        assertTrue(Arrays.stream(names).anyMatch(name -> name.startsWith("hourly_kits-config_")),
                "kits/config.yml must be backed up: " + Arrays.toString(names));
        assertFalse(Arrays.stream(names).anyMatch(name -> name.startsWith("hourly_config_")),
                "the core config.yml is outside this manager's scope: " + Arrays.toString(names));
    }

    /** DB2-9: retention cleanup must not orphan companions when the main backup ages out. */
    @Test
    void agedCleanupDeletesMainAndCompanionsTogether() throws Exception {
        manager.performBackup("hourly_");
        File[] files = manager.getBackupDirectory().listFiles();
        assertTrue(files != null && files.length == 3, "expected a main file and two companions");

        long old = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2); // hourly retention is 24h
        for (File file : files) {
            assertTrue(file.setLastModified(old));
        }

        Method cleanup = BackupManager.class.getDeclaredMethod("cleanupOldBackups");
        cleanup.setAccessible(true);
        cleanup.invoke(manager);

        for (File file : files) {
            assertFalse(file.exists(), "aged backup and its companions must all be deleted: " + file.getName());
        }
        assertEquals(0, manager.getBackupCounts()[0]);
    }
}
