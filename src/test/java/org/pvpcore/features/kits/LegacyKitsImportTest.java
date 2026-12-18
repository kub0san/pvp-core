package org.pvpcore.features.kits;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.config.ConfigFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SEC2-04: a legacy kits import must be all-or-nothing. */
class LegacyKitsImportTest {

    private Path dataFolder;

    @AfterEach
    void tearDown() throws IOException {
        if (dataFolder != null) {
            deleteRecursively(dataFolder.resolve("kits"));
            deleteRecursively(dataFolder.resolve("backups"));
            deleteRecursively(dataFolder.getParent().resolve("PerPlayerKit"));
            Files.deleteIfExists(dataFolder.resolve("database.db"));
            Files.deleteIfExists(dataFolder.resolve("please-use-a-real-database.yml"));
            for (Path staging : stagingDirs(dataFolder)) {
                deleteRecursively(staging);
            }
        }
        MockBukkit.unmock();
    }

    @Test
    void importsAllFilesWhenNothingBlocksThem() throws Exception {
        PluginMock plugin = mockPluginWithLegacyInstall();
        Path dataFolder = plugin.getDataFolder().toPath();

        assertTrue(LegacyKitsImport.importIfNeeded(plugin));

        assertTrue(Files.exists(dataFolder.resolve("kits/config.yml")));
        assertTrue(Files.exists(dataFolder.resolve("kits/messages.yml")));
        assertTrue(Files.exists(dataFolder.resolve("kits/defaults/starter.yml")));
        assertTrue(Files.exists(dataFolder.resolve("database.db")));
        assertTrue(Files.exists(dataFolder.resolve("backups/old.yml")));
        assertEquals("legacy messages", Files.readString(
                dataFolder.resolve("kits/messages.yml"), StandardCharsets.UTF_8));

        var config = ConfigFiles.read(dataFolder.resolve("kits/config.yml"));
        assertFalse(config.getBoolean("enabled"));
        assertFalse(config.contains("language"));
        assertEquals(0, stagingDirs(dataFolder).size());
    }

    @Test
    void rollsBackEverythingWhenALaterCopyFails() throws Exception {
        PluginMock plugin = mockPluginWithLegacyInstall();
        Path dataFolder = plugin.getDataFolder().toPath();
        // A file where the staged defaults directory needs to land makes the defaults
        // transfer fail, after config and messages have already been moved into place.
        Files.createDirectories(dataFolder.resolve("kits"));
        Files.writeString(dataFolder.resolve("kits/defaults"), "blocker", StandardCharsets.UTF_8);

        assertFalse(LegacyKitsImport.importIfNeeded(plugin));

        assertFalse(Files.exists(dataFolder.resolve("kits/config.yml")));
        assertFalse(Files.exists(dataFolder.resolve("kits/messages.yml")));
        assertFalse(Files.exists(dataFolder.resolve("database.db")));
        assertTrue(Files.exists(dataFolder.resolve("kits/defaults")));
        assertEquals(0, stagingDirs(dataFolder).size());
    }

    /** #131: YAML-backed data cannot be converted to SQLite, so it must not be silently dropped. */
    @Test
    void yamlStorageKeepsItsFileAndIsNeverMarkedComplete() throws Exception {
        PluginMock plugin = mockPluginWithLegacyInstall();
        Path dataFolder = plugin.getDataFolder().toPath();
        Path legacy = dataFolder.getParent().resolve("PerPlayerKit");
        Files.writeString(legacy.resolve("config.yml"), "storage.type: yml\n", StandardCharsets.UTF_8);
        Files.writeString(legacy.resolve("please-use-a-real-database.yml"),
                "kit-id: c29tZS1ibG9i\n", StandardCharsets.UTF_8);

        assertTrue(LegacyKitsImport.importIfNeeded(plugin));

        assertEquals("kit-id: c29tZS1ibG9i\n", Files.readString(
                dataFolder.resolve("please-use-a-real-database.yml"), StandardCharsets.UTF_8),
                "the legacy YAML data must be preserved for manual migration");
        assertFalse(Files.exists(dataFolder.resolve("kits/.import-complete")),
                "an unconverted YAML install must not be marked complete");
        assertTrue(Files.exists(dataFolder.resolve("kits/.import-in-progress")),
                "the in-progress marker keeps warning on every start");
    }

    @Test
    void existingModernInstallIsNeverTouched() throws Exception {
        PluginMock plugin = mockPluginWithLegacyInstall();
        Path dataFolder = plugin.getDataFolder().toPath();
        Files.createDirectories(dataFolder.resolve("kits"));
        Files.writeString(dataFolder.resolve("kits/config.yml"), "enabled: true\n", StandardCharsets.UTF_8);

        assertFalse(LegacyKitsImport.importIfNeeded(plugin),
                "a config without any import marker is a genuine modern install");

        assertFalse(Files.exists(dataFolder.resolve("database.db")),
                "the legacy database must never be copied into a live install");
    }

    /** A process kill between file moves leaves a config but no complete marker: resume. */
    @Test
    void resumesAHalfCommittedImport() throws Exception {
        PluginMock plugin = mockPluginWithLegacyInstall();
        Path dataFolder = plugin.getDataFolder().toPath();
        Files.createDirectories(dataFolder.resolve("kits"));
        Files.writeString(dataFolder.resolve("kits/config.yml"), "enabled: true\n", StandardCharsets.UTF_8);
        Files.writeString(dataFolder.resolve("kits/.import-in-progress"), "0", StandardCharsets.UTF_8);

        assertTrue(LegacyKitsImport.importIfNeeded(plugin));

        assertTrue(Files.exists(dataFolder.resolve("kits/messages.yml")));
        assertTrue(Files.exists(dataFolder.resolve("kits/defaults/starter.yml")));
        assertTrue(Files.exists(dataFolder.resolve("database.db")));
        assertTrue(Files.exists(dataFolder.resolve("kits/.import-complete")));
        assertFalse(Files.exists(dataFolder.resolve("kits/.import-in-progress")));
    }

    private PluginMock mockPluginWithLegacyInstall() throws IOException {
        MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        dataFolder = plugin.getDataFolder().toPath();
        Path legacy = dataFolder.getParent().resolve("PerPlayerKit");
        Files.createDirectories(legacy);
        Files.writeString(legacy.resolve("config.yml"), "storage.type: sqlite\n", StandardCharsets.UTF_8);
        Files.createDirectories(legacy.resolve("lang"));
        Files.writeString(legacy.resolve("lang/en.yml"), "legacy messages", StandardCharsets.UTF_8);
        Files.createDirectories(legacy.resolve("defaults"));
        Files.writeString(legacy.resolve("defaults/starter.yml"), "starter: true\n", StandardCharsets.UTF_8);
        Files.writeString(legacy.resolve("database.db"), "legacy-db", StandardCharsets.UTF_8);
        Files.createDirectories(legacy.resolve("backups"));
        Files.writeString(legacy.resolve("backups/old.yml"), "backup: true\n", StandardCharsets.UTF_8);
        return plugin;
    }

    private static List<Path> stagingDirs(Path dataFolder) throws IOException {
        try (Stream<Path> entries = Files.list(dataFolder)) {
            return entries.filter(path -> path.getFileName().toString().startsWith(".kits-import-")).toList();
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
