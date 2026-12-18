package org.pvpcore.util;

import java.io.File;
import java.util.logging.Logger;

/**
 * One migration path for the legacy data folders the plugin has renamed over time
 * ({@code PvPCore -> pvp-core}, {@code Kits -> kits}, {@code teleportation -> teleport}).
 */
public final class LegacyFolderMigration {

    private LegacyFolderMigration() {
    }

    /**
     * Moves {@code legacy} to {@code current} when only the legacy folder exists and returns the
     * folder to use. The current folder always wins when both exist; a failed move keeps the
     * legacy folder in use so no data is lost.
     */
    public static File migrate(File legacy, File current, Logger logger) {
        if (legacy == null || current == null || legacy.equals(current)
                || !legacy.exists() || current.exists()) {
            return current;
        }
        if (legacy.renameTo(current)) {
            logger.info("Migrated data folder: " + legacy.getName() + " -> " + current.getName());
            return current;
        }
        logger.warning("Found legacy data folder '" + legacy.getName() + "' but could not rename it to '"
                + current.getName() + "'. Please migrate it manually to preserve existing data.");
        return legacy;
    }
}
