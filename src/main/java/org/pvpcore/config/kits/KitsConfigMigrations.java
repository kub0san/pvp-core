package org.pvpcore.config.kits;

import org.pvpcore.config.managed.ConfigMigration;
import org.spongepowered.configurate.ConfigurationNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tree-transform migrations for kits/config.yml, equivalent to the old
 * upgrade path plus the old version handling. The bundled
 * template is merged by ManagedConfig after the steps run, so a step never needs it.
 *
 * <p>Steps run once each, in index order, so non-idempotent logic lives in exactly one step:
 * 1-&gt;2 is the v1-only storage rule, 2-&gt;3 is the whole version-agnostic upgrade, and
 * 3-&gt;4 re-runs the idempotent legacy-key upgrades that development v3 builds may need.</p>
 */
public final class KitsConfigMigrations {

    public static final int CURRENT_VERSION = 4;

    /** The v2-to-v3 path map; also the migration's complete list of renamed settings. */
    static final Map<String, String> RENAMED = Map.ofEntries(
            Map.entry("max-kits", "kits.max-slots"),
            Map.entry("disabled-command-worlds", "restrictions.disabled-worlds"),
            Map.entry("motd.delay", "motd.delay-seconds"),
            Map.entry("use-display-name", "broadcasts.use-display-name"),
            Map.entry("backup.enabled", "storage.backup.enabled"),
            Map.entry("feature.set-health-on-kit-load", "kits.load.heal"),
            Map.entry("feature.set-hunger-on-kit-load", "kits.load.feed"),
            Map.entry("feature.set-saturation-on-kit-load", "kits.load.saturate"),
            Map.entry("feature.remove-potion-effects-on-kit-load", "kits.load.clear-effects"),
            Map.entry("feature.heal-on-enderchest-load", "enderchests.load.heal"),
            Map.entry("feature.feed-on-enderchest-load", "enderchests.load.feed"),
            Map.entry("feature.set-saturation-on-enderchest-load", "enderchests.load.saturate"),
            Map.entry("feature.remove-potion-effects-on-enderchest-load", "enderchests.load.clear-effects"),
            Map.entry("feature.heal-remove-effects", "heal.clear-effects"),
            Map.entry("feature.rekit-on-respawn", "rekit.respawn.enabled"),
            Map.entry("feature.rekit-on-respawn-delay", "rekit.respawn.delay-ticks"),
            Map.entry("feature.old-death-drops", "death.condensed-drops"),
            Map.entry("regear.rg-mode", "regear.modes.rg"),
            Map.entry("regear.regear-mode", "regear.modes.regear"),
            Map.entry("regear.command-cooldown", "regear.command-cooldown-seconds"),
            Map.entry("regear.damage-timer", "regear.damage-cooldown-seconds"),
            Map.entry("scheduled-broadcast.enabled", "broadcasts.scheduled.enabled"),
            Map.entry("scheduled-broadcast.period", "broadcasts.scheduled.period-seconds"),
            Map.entry("sounds.open_gui", "sounds.open-gui"),
            Map.entry("sounds.close_gui", "sounds.close-gui"),
            Map.entry("mysql.host", "storage.mysql.host"),
            Map.entry("mysql.port", "storage.mysql.port"),
            Map.entry("mysql.dbname", "storage.mysql.dbname"),
            Map.entry("mysql.username", "storage.mysql.username"),
            Map.entry("mysql.password", "storage.mysql.password"),
            Map.entry("mysql.useSSL", "storage.mysql.use-ssl"),
            Map.entry("mysql.maximumPoolSize", "storage.mysql.maximum-pool-size"),
            Map.entry("postgresql.host", "storage.postgresql.host"),
            Map.entry("postgresql.port", "storage.postgresql.port"),
            Map.entry("postgresql.dbname", "storage.postgresql.dbname"),
            Map.entry("postgresql.username", "storage.postgresql.username"),
            Map.entry("postgresql.password", "storage.postgresql.password"),
            Map.entry("postgresql.useSSL", "storage.postgresql.use-ssl"),
            Map.entry("postgresql.maximumPoolSize", "storage.postgresql.maximum-pool-size"),
            Map.entry("redis.host", "storage.redis.host"),
            Map.entry("redis.port", "storage.redis.port"),
            Map.entry("redis.password", "storage.redis.password")
    );

    /** v1 mapped "postgres" to sqlite; from v2 on it means postgresql. */
    static String legacyStorageType(String configured, int version) {
        if (configured == null) return "sqlite";
        return switch (configured) {
            case "sqlite", "mysql", "redis" -> configured;
            case "yml", "yaml" -> "yaml";
            case "postgres", "postgresql" -> version >= 2 ? "postgresql" : "sqlite";
            default -> "sqlite";
        };
    }

    private static final Set<String> COMBINED = Set.of("feature.broadcast-on-player-action",
            "feature.broadcast-kit-messages", "messages.disable-kit-messages");

    private static final List<String> BROADCAST_ACTIONS =
            List.of("player-loaded-private-kit", "player-loaded-public-kit", "player-loaded-enderchest");

    private KitsConfigMigrations() {
    }

    public static List<ConfigMigration> all() {
        return List.of(
                new ConfigMigration(1, KitsConfigMigrations::storageRuleFromV1),
                new ConfigMigration(2, KitsConfigMigrations::upgradeFromV2),
                new ConfigMigration(3, KitsConfigMigrations::legacyDevelopmentKeys));
    }

    /** 1 -> 2: the v1-only storage rule, so the v2 step cannot change its result. */
    static void storageRuleFromV1(ConfigurationNode root) throws Exception {
        Object raw = root.node("storage", "type").raw();
        root.node("storage", "type").set(
                legacyStorageType(raw == null ? null : String.valueOf(raw), 1));
    }

    /** 2 -> 3: the whole version-agnostic upgrade. Non-idempotent parts live only here. */
    static void upgradeFromV2(ConfigurationNode root) throws Exception {
        Map<String, Object> leaves = leaves(root);
        List<String> moved = new ArrayList<>();
        for (Map.Entry<String, Object> leaf : leaves.entrySet()) {
            String key = leaf.getKey();
            if (key.equals("config-version") || COMBINED.contains(key)
                    || key.equals("publickits") || key.startsWith("publickits.")) {
                continue;
            }
            String target = targetOf(key);
            setPath(root, target, leaf.getValue());
            if (!target.equals(key)) {
                moved.add(key);
            }
        }

        boolean broadcastsEnabled = root.node("feature", "broadcast-on-player-action").virtual()
                ? root.node("broadcasts", "enabled").getBoolean(false)
                : root.node("feature", "broadcast-on-player-action").getBoolean(false)
                        && !root.node("messages", "disable-kit-messages").getBoolean(false);
        root.node("broadcasts", "enabled").set(broadcastsEnabled);
        if (!root.node("feature", "broadcast-kit-messages").virtual()
                && !root.node("feature", "broadcast-kit-messages").getBoolean(false)) {
            for (String action : BROADCAST_ACTIONS) {
                root.node("broadcasts", "actions", action, "enabled").set(false);
            }
        }

        for (String source : moved) {
            removePath(root, source);
        }
        for (String combined : COMBINED) {
            removePath(root, combined);
        }

        Object storage = root.node("storage", "type").raw();
        root.node("storage", "type").set(
                legacyStorageType(storage == null ? null : String.valueOf(storage), 2));

        upgradeLocations(root);
        upgradeItemFilter(root);
    }

    /** 3 -> 4: development v3 builds may still carry the legacy keys. Both upgrades are idempotent. */
    static void legacyDevelopmentKeys(ConfigurationNode root) throws Exception {
        upgradeLocations(root);
        upgradeItemFilter(root);
    }

    private static String targetOf(String key) {
        String target = RENAMED.getOrDefault(key, key);
        if (key.equals("feature.rekit-on-kill")) {
            return "rekit.kill.enabled";
        }
        if (key.startsWith("feature.rekit-on-kill.")) {
            return key.replace("feature.rekit-on-kill.", "rekit.kill.");
        }
        if (key.startsWith("messages.")) {
            return "broadcasts.actions." + key.substring("messages.".length());
        }
        return target;
    }

    // ------------------------------------------------------------------ node helpers

    private static Map<String, Object> leaves(ConfigurationNode root) {
        Map<String, Object> out = new LinkedHashMap<>();
        collect(root, new ArrayList<>(), out);
        return out;
    }

    private static void collect(ConfigurationNode node, List<String> path, Map<String, Object> out) {
        if (node.isMap()) {
            for (Map.Entry<Object, ? extends ConfigurationNode> child : node.childrenMap().entrySet()) {
                path.add(String.valueOf(child.getKey()));
                collect(child.getValue(), path, out);
                path.remove(path.size() - 1);
            }
            return;
        }
        if (!path.isEmpty()) {
            out.put(String.join(".", path), node.raw());
        }
    }

    private static void setPath(ConfigurationNode root, String dotted, Object value) throws Exception {
        root.node((Object[]) dotted.split("\\.")).set(value);
    }

    /** Removes a key and any ancestor section it leaves empty. */
    private static void removePath(ConfigurationNode root, String dotted) throws Exception {
        String[] parts = dotted.split("\\.");
        root.node((Object[]) parts).set(null);
        for (int depth = parts.length - 1; depth >= 1; depth--) {
            ConfigurationNode parent = root.node((Object[]) Arrays.copyOf(parts, depth));
            if (!parent.isMap() || !parent.childrenMap().isEmpty()) {
                break;
            }
            parent.set(null);
        }
    }

    private static List<String> stringList(ConfigurationNode node) {
        Object raw = node.raw();
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) {
            out.add(String.valueOf(item));
        }
        return out;
    }

    // ------------------------------------------------------------------ legacy upgrades

    private static void upgradeLocations(ConfigurationNode root) throws Exception {
        if (!root.node("restrictions", "disabled-worlds").virtual()) {
            setLocationRule(root, "global", "deny", stringList(root.node("restrictions", "disabled-worlds")));
            root.node("restrictions", "disabled-worlds").set(null);
            ConfigurationNode restrictions = root.node("restrictions");
            if (restrictions.isMap() && restrictions.childrenMap().isEmpty()) {
                restrictions.set(null);
            }
        }
        ConfigurationNode whitelist = root.node("rekit", "kill", "world-whitelist");
        ConfigurationNode blacklist = root.node("rekit", "kill", "world-blacklist");
        if (!whitelist.virtual() || !blacklist.virtual()) {
            List<String> allow = stringList(whitelist);
            List<String> deny = stringList(blacklist);
            setLocationRule(root, "rekit-kill", allow.isEmpty() ? "deny" : "allow",
                    allow.isEmpty() ? deny : allow);
            whitelist.set(null);
            blacklist.set(null);
        }
    }

    private static void setLocationRule(ConfigurationNode root, String feature, String mode,
                                        List<String> entries) throws Exception {
        ConfigurationNode rule = root.node("locations", feature);
        if (!rule.virtual()) {
            throw new IllegalArgumentException("Both legacy world settings and locations." + feature
                    + " are configured. Remove one before restarting; neither rule has been overwritten.");
        }
        rule.node("mode").set(mode);
        rule.node("entries").set(entries);
    }

    private static void upgradeItemFilter(ConfigurationNode root) throws Exception {
        boolean hasLegacy = !root.node("anti-exploit", "only-allow-kitroom-items").virtual()
                || !root.node("anti-exploit", "import-filter").virtual();
        if (!hasLegacy) {
            return;
        }
        if (!root.node("item-filter").virtual()) {
            throw new IllegalArgumentException("Both legacy anti-exploit filter settings and item-filter"
                    + " are configured. Remove one before restarting.");
        }
        boolean enabled = root.node("anti-exploit", "only-allow-kitroom-items").getBoolean(false);
        root.node("item-filter", "enabled").set(enabled);
        root.node("item-filter", "kit-room-only").set(enabled);
        root.node("item-filter", "filter-imports").set(root.node("anti-exploit", "import-filter").getBoolean(false));
        root.node("item-filter", "filter-saves").set(false);
        root.node("item-filter", "allow-unbreakable").set(true);
        root.node("item-filter", "allow-custom-attributes").set(false);
        root.node("item-filter", "allow-item-flags").set(false);
        root.node("item-filter", "enchantments", "allow-over-levelled").set(false);
        root.node("item-filter", "enchantments", "allow-incompatible").set(true);
        root.node("anti-exploit", "only-allow-kitroom-items").set(null);
        root.node("anti-exploit", "import-filter").set(null);
    }
}
