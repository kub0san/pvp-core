package org.pvpcore.features.kits;

import org.pvpcore.config.ConfigFiles;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * One-time import of a pre-merge PerPlayerKit installation.
 *
 * <p>The old plugin stored its files in {@code plugins/PerPlayerKit/}. The merged Kits module
 * reads {@code plugins/PvPCore/Kits/config.yml} instead, so an operator upgrading in place would
 * otherwise start with a fresh, empty configuration. This copies the old config (and the files
 * that belong to it: the English message file, starter defaults, the SQLite/YAML database and
 * backups) into the new layout only when the new config does not exist yet. Existing new-style
 * configs are never touched.
 */

public final class LegacyKitsImport {

    private static final String LEGACY_FOLDER = "PerPlayerKit";
    private static final String SQLITE_FILE = "database.db";
    private static final String YAML_FILE = "please-use-a-real-database.yml";

    private LegacyKitsImport() {
    }

    /** Returns true when a legacy installation was imported. */

    public static boolean importIfNeeded(Plugin plugin) {
        Path dataFolder = plugin.getDataFolder().toPath();
        Path kitsFolder = dataFolder.resolve("kits");
        Path legacyKitsFolder = dataFolder.resolve("Kits");
        Path newConfig = kitsFolder.resolve("config.yml");
        Path legacyNewConfig = legacyKitsFolder.resolve("config.yml");
        if (Files.exists(newConfig) || Files.exists(legacyNewConfig)) {
            return false;
        }

        Path legacyFolder = dataFolder.getParent() == null
                ? dataFolder.resolve(LEGACY_FOLDER)
                : dataFolder.getParent().resolve(LEGACY_FOLDER);
        Path legacyConfig = legacyFolder.resolve("config.yml");
        if (!Files.isRegularFile(legacyConfig)) {
            return false;
        }

        Path staging = null;
        try {
            // Nothing reaches its final path until every file has been staged successfully.
            staging = Files.createTempDirectory(dataFolder, ".kits-import-");
            List<Transfer> transfers = new ArrayList<>();

            YamlConfiguration config = ConfigFiles.read(legacyConfig);
            // The merged plugin has a master switch that the standalone plugin did not have,
            // and messages now live in Kits/messages.yml instead of a selectable language file.
            if (!config.contains("enabled")) {
                config.set("enabled", true);
            }
            config.set("language", null);
            Path stagedConfig = stagedPath(staging, dataFolder, newConfig);
            ConfigFiles.write(config, stagedConfig);
            transfers.add(new Transfer(stagedConfig, newConfig));

            copyMessages(legacyFolder, dataFolder, staging, transfers);
            copyDefaults(legacyFolder, dataFolder, staging, transfers);
            copyStorageFiles(legacyFolder, dataFolder, config, staging, transfers);

            commit(transfers);

            plugin.getLogger().info("Imported legacy PerPlayerKit configuration from "
                    + legacyConfig + " to " + newConfig + ".");
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not import the legacy PerPlayerKit configuration: "
                    + e.getMessage() + ". A fresh Kits/config.yml will be created instead.");
            return false;
        } finally {
            if (staging != null) {
                deleteRecursively(staging);
            }
        }
    }

    private record Transfer(Path staged, Path target) {
    }

    private static Path stagedPath(Path staging, Path dataFolder, Path target) throws IOException {
        Path staged = staging.resolve(dataFolder.relativize(target).toString());
        Files.createDirectories(staged.getParent());
        return staged;
    }

    private static void copyMessages(Path legacyFolder, Path dataFolder, Path staging,
            List<Transfer> transfers) throws IOException {
        Path legacyEnglish = legacyFolder.resolve("lang").resolve("en.yml");
        copyIfMissing(legacyEnglish, dataFolder.resolve("kits").resolve("messages.yml"),
                staging, dataFolder, transfers);
    }

    private static void copyDefaults(Path legacyFolder, Path dataFolder, Path staging,
            List<Transfer> transfers) throws IOException {
        Path legacyDefaults = legacyFolder.resolve("defaults");
        if (!Files.isDirectory(legacyDefaults)) {
            return;
        }
        try (Stream<Path> files = Files.list(legacyDefaults)) {
            for (Path file : files.toList()) {
                if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(".yml")) {
                    continue;
                }
                Path target = dataFolder.resolve("kits").resolve("defaults")
                        .resolve(file.getFileName().toString());
                copyIfMissing(file, target, staging, dataFolder, transfers);
            }
        }
    }

    private static void copyStorageFiles(Path legacyFolder, Path dataFolder, YamlConfiguration config,
            Path staging, List<Transfer> transfers) throws IOException {
        String storageType = config.getString("storage.type", "sqlite");
        if (storageType == null) {
            storageType = "sqlite";
        }

        switch (storageType.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "sqlite" -> copyIfMissing(legacyFolder.resolve(SQLITE_FILE),
                    dataFolder.resolve(SQLITE_FILE), staging, dataFolder, transfers);
            case "yml", "yaml" -> copyIfMissing(legacyFolder.resolve(YAML_FILE),
                    dataFolder.resolve(YAML_FILE), staging, dataFolder, transfers);
            default -> {
                // Remote databases keep their data on the database server, so there is nothing to copy.
            }
        }

        Path legacyBackups = legacyFolder.resolve("backups");
        if (Files.isDirectory(legacyBackups)) {
            copyDirectoryIfMissing(legacyBackups, dataFolder.resolve("backups"), staging,
                    dataFolder, transfers);
        }
    }

    private static void copyIfMissing(Path source, Path target, Path staging, Path dataFolder,
            List<Transfer> transfers) throws IOException {
        if (Files.isRegularFile(source) && !Files.exists(target)) {
            Path staged = stagedPath(staging, dataFolder, target);
            Files.copy(source, staged, StandardCopyOption.COPY_ATTRIBUTES);
            transfers.add(new Transfer(staged, target));
        }
    }

    private static void copyDirectoryIfMissing(Path source, Path target, Path staging, Path dataFolder,
            List<Transfer> transfers) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                Path relative = source.relativize(file);
                copyIfMissing(file, target.resolve(relative.toString()), staging, dataFolder, transfers);
            }
        }
    }

    private static void commit(List<Transfer> transfers) throws IOException {
        List<Path> committed = new ArrayList<>();
        try {
            for (Transfer transfer : transfers) {
                if (Files.exists(transfer.target())) {
                    continue;
                }
                Files.createDirectories(transfer.target().getParent());
                Files.move(transfer.staged(), transfer.target());
                committed.add(transfer.target());
            }
        } catch (IOException failure) {
            for (Path target : committed) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    private static void deleteRecursively(Path root) {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup of the staging area.
                }
            }
        } catch (IOException ignored) {
            // Best-effort cleanup of the staging area.
        }
    }
}
