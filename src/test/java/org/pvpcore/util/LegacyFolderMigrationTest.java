package org.pvpcore.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** B-P1-03: the shared legacy data-folder migration. */
class LegacyFolderMigrationTest {

    private static final Logger LOGGER = Logger.getLogger("LegacyFolderMigrationTest");

    @Test
    void movesLegacyWhenCurrentMissing(@TempDir Path root) throws Exception {
        File legacy = root.resolve("PvPCore").toFile();
        File current = root.resolve("pvp-core").toFile();
        Files.createDirectories(legacy.toPath());
        Files.writeString(legacy.toPath().resolve("config.yml"), "x: 1");

        assertEquals(current, LegacyFolderMigration.migrate(legacy, current, LOGGER));
        assertTrue(current.isDirectory());
        assertFalse(legacy.exists());
    }

    @Test
    void currentWinsWhenBothExist(@TempDir Path root) throws Exception {
        File legacy = root.resolve("Kits").toFile();
        File current = root.resolve("kits").toFile();
        Files.createDirectories(legacy.toPath());
        Files.createDirectories(current.toPath());

        assertEquals(current, LegacyFolderMigration.migrate(legacy, current, LOGGER));
        assertTrue(legacy.isDirectory(), "the legacy folder is left untouched");
    }

    @Test
    void returnsCurrentWhenNothingToMigrate(@TempDir Path root) {
        File legacy = root.resolve("teleportation").toFile();
        File current = root.resolve("teleport").toFile();

        assertEquals(current, LegacyFolderMigration.migrate(legacy, current, LOGGER));
        assertFalse(current.exists());
    }
}
