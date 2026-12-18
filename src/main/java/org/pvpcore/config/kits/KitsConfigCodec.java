package org.pvpcore.config.kits;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.pvpcore.config.managed.ConfigCodec;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigDocumentIO;
import org.pvpcore.config.managed.ConfigMigration;
import org.pvpcore.config.managed.ConfigValues;
import org.pvpcore.config.managed.ManagedConfig;
import org.pvpcore.config.store.YamlTransaction;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.features.kits.data.KitRoomDataManager;
import org.pvpcore.util.kits.LocationFeature;
import org.pvpcore.util.kits.LocationRules;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Managed schema for kits/config.yml (version 4) and the only writer of that file.
 *
 * <p>Validators keep their old contract: {@link ItemFilterRules}, {@link LocationRules} and the
 * rekit mappings throw, which fails the load and keeps the file, while {@link CustomizeRules}
 * only warns.</p>
 */
public final class KitsConfigCodec implements ConfigCodec<KitsSettings> {

    public static final String RELATIVE_PATH = "kits/config.yml";
    public static final int CURRENT_VERSION = KitsConfigMigrations.CURRENT_VERSION;

    private static final String MESSAGES_RESOURCE = "messages.yml";

    /** Keys the v1 migration moved into messages.yml and then removed from this file. */
    private static final List<String> MOVED_MESSAGE_KEYS =
            List.of("prefix", "disabled-command-message", "motd.message", "scheduled-broadcast.messages");

    /** The only handle to kits/config.yml. Everything else goes through this. */
    public static final ManagedConfig<KitsSettings> MANAGED = new ManagedConfig<>(
            "kits", RELATIVE_PATH, CURRENT_VERSION, KitsConfigMigrations.all(), new KitsConfigCodec());

    @Override
    public KitsSettings decode(ConfigurationNode root, ConfigDiagnostics d) {
        ConfigurationNode copy = root.copy();
        ConfigurationSection section = toSection(copy);

        // Same order as the old loader, so the first refusal reports the same problem.
        int kitRoomPages = kitRoomPages(copy);
        ItemFilterRules.Settings itemFilter = ItemFilterRules.parse(section);
        Map<LocationFeature, LocationRules.Rule> locations = LocationRules.parse(section);
        KitsSettings.RekitMappings rekitRespawn = rekitMappings(copy, "rekit.respawn.kits");
        KitsSettings.RekitMappings rekitKill = rekitMappings(copy, "rekit.kill.kits");
        CustomizeRules customize = CustomizeRules.parse(
                section.getConfigurationSection("customize"), d::warn);

        Object maxKitsRaw = ConfigValues.raw(copy, "kits.max-slots");
        int maxKits = clamp(maxKitsRaw instanceof Number number ? number.intValue() : 9, 1, 99);
        Object enabledRaw = ConfigValues.raw(copy, "enabled");
        boolean enabled = enabledRaw instanceof Boolean value && value;
        Map<String, KitsSettings.PublicKitEntry> publicKits = publicKits(copy);

        return new KitsSettings(copy, enabled, maxKits, kitRoomPages, itemFilter, locations,
                customize, publicKits, rekitRespawn, rekitKill);
    }

    // ------------------------------------------------------------------ load

    /**
     * Loads kits/config.yml for the runtime: the v1 messages pre-step (transactional with the
     * config migration), then the managed load, then one info line per bundled public kit the
     * template merge re-added. Throws when the file cannot be read or migrated; the caller
     * makes kits unavailable.
     */
    public static ManagedConfig.Loaded<KitsSettings> load(Plugin plugin) throws IOException {
        Path file = file(plugin);
        String templateText = ConfigDocumentIO.readBundledText(plugin, RELATIVE_PATH);
        if (!Files.exists(file)) {
            plugin.saveResource(RELATIVE_PATH, false);
        }
        String beforeText = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        ConfigurationNode before = parse(beforeText);
        if (storedVersion(before) == 1) {
            migrateV1Messages(plugin, file, before, beforeText, templateText);
        }
        ManagedConfig.Loaded<KitsSettings> loaded = MANAGED.loadFrom(file, templateText);
        ConfigurationNode after = parse(Files.readString(file, StandardCharsets.UTF_8));
        logReaddedPublicKits(plugin.getLogger(), before, after);
        return loaded;
    }

    /** The file this build reads and writes, migrating the legacy "Kits" folder once. */
    public static Path file(Plugin plugin) {
        Path current = plugin.getDataFolder().toPath().resolve("kits");
        Path legacy = plugin.getDataFolder().toPath().resolve("Kits");
        if (!Files.exists(current) && Files.exists(legacy)) {
            try {
                Files.move(legacy, current);
                plugin.getLogger().info("Migrated data folder: Kits -> kits");
            } catch (Exception e) {
                plugin.getLogger().warning("Found legacy data folder 'Kits' but could not rename it to 'kits': "
                        + e.getMessage() + ". Using legacy folder for compatibility.");
                return legacy.resolve("config.yml");
            }
        }
        return current.resolve("config.yml");
    }

    /**
     * v1 moved kit messages into messages.yml and deleted them from kits/config.yml. Both files
     * are committed in one transaction: a failure leaves both untouched and aborts kits enable.
     */
    private static void migrateV1Messages(Plugin plugin, Path kitsFile, ConfigurationNode stored,
                                          String kitsText, String templateText) throws IOException {
        Map<String, Object> messages = LegacyKitMessages.extract(stored);
        if (messages.isEmpty()) {
            return;
        }
        ConfigurationNode working = stored.copy();
        try {
            // The old migrator removed the moved keys before the schema upgrade.
            for (String path : MOVED_MESSAGE_KEYS) {
                working.node((Object[]) path.split("\\.")).set(null);
            }
            for (String action : LegacyKitMessages.actions()) {
                working.node("messages", action, "message").set(null);
            }
            for (ConfigMigration migration : KitsConfigMigrations.all()) {
                migration.step().apply(working);
            }
            ConfigDocumentIO.mergeMissing(working, ConfigDocumentIO.parseText(templateText));
            working.node(ManagedConfig.VERSION_KEY).set(CURRENT_VERSION);
        } catch (Exception e) {
            throw new IOException("Kits config migration failed: " + e.getMessage(), e);
        }
        // Validate the migrated tree before any file changes; the validators can still refuse.
        new KitsConfigCodec().decode(working, new ConfigDiagnostics());

        String migratedKits = ManagedConfig.patchText(kitsText, stored, working, templateText);
        Path messagesFile = plugin.getDataFolder().toPath().resolve(MESSAGES_RESOURCE);
        String messagesTemplate = ConfigDocumentIO.readBundledText(plugin, MESSAGES_RESOURCE);

        try {
            new YamlTransaction()
                    .editText(kitsFile, current -> {
                        if (!current.equals(kitsText)) {
                            throw new IOException("kits/config.yml changed while it was migrated; nothing was written");
                        }
                        return migratedKits;
                    })
                    .editText(messagesFile, current -> {
                        // Comments are kept: the messages template is the base when the file is new.
                        String base = current.isBlank() ? messagesTemplate : current;
                        ConfigurationNode tree = ConfigDocumentIO.parseText(base);
                        ConfigurationNode edited = tree.copy();
                        // Legacy kit messages are kits-scoped: keep them out of the global
                        // root keys (prefix) when the unified file has a module section.
                        String section = moduleSection(tree);
                        messages.forEach((key, value) -> ConfigDocumentIO.put(edited,
                                section == null ? key : section + "." + key, value));
                        return ManagedConfig.patchText(base, tree, edited, messagesTemplate);
                    })
                    .commit();
        } catch (IOException | RuntimeException e) {
            throw new IOException("Config migration failed. Original files retained. " + e.getMessage(), e);
        }
    }

    private static String moduleSection(ConfigurationNode messagesTree) {
        for (String name : List.of("pvpcore", "kits")) {
            if (messagesTree.node(name).isMap()) {
                return name;
            }
        }
        return null;
    }

    /**
     * One info line per public kit id that appeared during the load (the template merge re-adds
     * bundled definitions the upgrade used to drop). Package-private so a test can pin the lines.
     */
    static void logReaddedPublicKits(Logger logger, ConfigurationNode before, ConfigurationNode after) {
        Set<String> oldIds = publicKitIds(before);
        for (String id : publicKitIds(after)) {
            if (!oldIds.contains(id)) {
                logger.info("kits: re-added bundled public kit '" + id + "' on upgrade");
            }
        }
    }

    private static Set<String> publicKitIds(ConfigurationNode root) {
        ConfigurationNode node = root.node("publickits");
        Set<String> ids = new HashSet<>();
        if (node.isMap()) {
            for (Object key : node.childrenMap().keySet()) {
                ids.add(String.valueOf(key));
            }
        }
        return ids;
    }

    private static ConfigurationNode parse(String text) throws IOException {
        return text.isBlank() ? ConfigDocumentIO.emptyNode() : ConfigDocumentIO.parseText(text);
    }

    /** Same rules as ManagedConfig: a missing key is version 1, an invalid one is -1 (no migration). */
    private static int storedVersion(ConfigurationNode root) {
        Object raw = root.node(ManagedConfig.VERSION_KEY).raw();
        if (raw == null) {
            return 1;
        }
        if (raw instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue())
                && number.longValue() >= 1 && number.longValue() <= Integer.MAX_VALUE) {
            return number.intValue();
        }
        return -1;
    }

    // ------------------------------------------------------------------ write-back

    /** Sets (or creates) one public kit declaration. Returns false and logs when nothing was written. */
    public static boolean setPublicKit(Plugin plugin, String id, String name, String icon) {
        return patch(plugin, root -> {
            ConfigDocumentIO.put(root, "publickits." + id + ".name", name);
            ConfigDocumentIO.put(root, "publickits." + id + ".icon", icon);
        });
    }

    /** Changes only the display name of a public kit. */
    public static boolean setPublicKitName(Plugin plugin, String id, String name) {
        return patch(plugin, root -> ConfigDocumentIO.put(root, "publickits." + id + ".name", name));
    }

    /** Changes only the icon of a public kit. */
    public static boolean setPublicKitIcon(Plugin plugin, String id, String icon) {
        return patch(plugin, root -> ConfigDocumentIO.put(root, "publickits." + id + ".icon", icon));
    }

    /** Sets several public kit declarations in one write. */
    public static boolean setPublicKits(Plugin plugin, Map<String, KitsSettings.PublicKitEntry> entries) {
        if (entries.isEmpty()) {
            return true;
        }
        return patch(plugin, root -> entries.forEach((id, entry) -> {
            ConfigDocumentIO.put(root, "publickits." + id + ".name", entry.name());
            ConfigDocumentIO.put(root, "publickits." + id + ".icon", entry.icon());
        }));
    }

    /** Removes one public kit declaration. Returns false and logs when nothing was written. */
    public static boolean removePublicKit(Plugin plugin, String id) {
        return patch(plugin, root -> ConfigDocumentIO.put(root, "publickits." + id, null));
    }

    /**
     * Writes staged settings-GUI values by dotted path. The candidate is decoded before the
     * write, so a value the validators refuse leaves the file untouched. Enum values are
     * stored by name.
     */
    public static boolean patchSettings(Plugin plugin, Map<String, Object> values) {
        if (values.isEmpty()) {
            return true;
        }
        return patch(plugin, root -> values.forEach((path, value) ->
                ConfigDocumentIO.put(root, path, value instanceof Enum<?> e ? e.name() : value)));
    }

    /**
     * One structured edit: patch the text (comments kept), decode the candidate (a throwing
     * validator aborts), write atomically, then refresh the live settings.
     */
    private static boolean patch(Plugin plugin, Consumer<ConfigurationNode> edit) {
        try {
            Path file = file(plugin);
            String templateText = ConfigDocumentIO.readBundledText(plugin, RELATIVE_PATH);
            if (!Files.exists(file)) {
                plugin.saveResource(RELATIVE_PATH, false);
            }
            String original = Files.readString(file, StandardCharsets.UTF_8);
            String patched = MANAGED.patchText(original, edit, templateText);
            KitsSettings candidate = new KitsConfigCodec()
                    .decode(ConfigDocumentIO.parseText(patched), new ConfigDiagnostics());
            ConfigDocumentIO.writeAtomically(file, patched);
            refresh(plugin, candidate);
            return true;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "kits: could not save kits/config.yml: " + e.getMessage(), e);
            return false;
        }
    }

    /** Keeps the typed snapshot and the file in agreement after a write-back. */
    private static void refresh(Plugin plugin, KitsSettings candidate) {
        if (plugin instanceof org.pvpcore.PvPCorePlugin pvp) {
            KitsContext context = pvp.kitsContext();
            if (context != null) {
                context.setSettings(candidate);
            }
        }
    }

    // ------------------------------------------------------------------ decode helpers

    /** The old validators take Bukkit sections; render the tree and read it with Bukkit. */
    private static ConfigurationSection toSection(ConfigurationNode root) {
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            // An empty tree (missing or corrupt file fallback) is simply an empty section;
            // a scalar tree cannot hold settings either.
            if (!root.isMap()) {
                return yaml;
            }
            yaml.loadFromString(ConfigDocumentIO.toText(root));
            return yaml;
        } catch (Exception e) {
            throw new IllegalStateException("could not read the kits config tree: " + e.getMessage(), e);
        }
    }

    /** Same contract as the old KitRoomDataManager.configuredPages: default 5, invalid throws. */
    private static int kitRoomPages(ConfigurationNode root) {
        Object raw = ConfigValues.raw(root, "kitroom.pages");
        if (raw == null) {
            return KitRoomDataManager.DEFAULT_PAGE_COUNT;
        }
        // isInt() accepted only real integers, so a fractional or textual value still throws.
        if (!(raw instanceof Integer value) || value < 1 || value > KitRoomDataManager.MAX_PAGE_COUNT) {
            throw new IllegalArgumentException("kitroom.pages must be a whole number from 1 to "
                    + KitRoomDataManager.MAX_PAGE_COUNT);
        }
        return value;
    }

    private static Map<String, KitsSettings.PublicKitEntry> publicKits(ConfigurationNode root) {
        ConfigurationNode node = root.node("publickits");
        if (!node.isMap()) {
            return Map.of();
        }
        Map<String, KitsSettings.PublicKitEntry> out = new LinkedHashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.childrenMap().entrySet()) {
            String id = String.valueOf(entry.getKey());
            String name = text(entry.getValue().node("name"));
            String icon = text(entry.getValue().node("icon"));
            out.put(id, new KitsSettings.PublicKitEntry(name != null ? name : id, icon != null ? icon : ""));
        }
        return out;
    }

    private static String text(ConfigurationNode node) {
        Object raw = node.raw();
        return raw == null ? null : String.valueOf(raw);
    }

    private static KitsSettings.RekitMappings rekitMappings(ConfigurationNode root, String path) {
        ConfigurationNode node = root.node((Object[]) path.split("\\."));
        if (node.virtual()) {
            return KitsSettings.RekitMappings.empty();
        }
        if (!node.isMap()) {
            throw new IllegalArgumentException(path + " must map locations to public kit IDs");
        }
        Set<LocationRules.Selector> seen = new HashSet<>();
        List<KitsSettings.RekitEntry> entries = new ArrayList<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> child : node.childrenMap().entrySet()) {
            String key = String.valueOf(child.getKey());
            LocationRules.Selector selector;
            try {
                selector = LocationRules.Selector.parse(key);
                if (!seen.add(selector)) {
                    throw new IllegalArgumentException("Duplicate location '" + key + "'");
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(path + ": " + e.getMessage());
            }
            String kit = kitName(child.getValue());
            if (kit == null) {
                throw new IllegalArgumentException(path + ": Missing public kit ID for '" + key + "'");
            }
            entries.add(new KitsSettings.RekitEntry(selector, kit));
        }
        return new KitsSettings.RekitMappings(entries);
    }

    /** A plain kit id or a section with a {@code kit} key; blank and non-scalar values are missing. */
    private static String kitName(ConfigurationNode node) {
        Object raw = node.isMap() ? node.node("kit").raw() : node.raw();
        if (raw == null || raw instanceof Map || raw instanceof List) {
            return null;
        }
        String kit = String.valueOf(raw).trim();
        return kit.isEmpty() ? null : kit;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
