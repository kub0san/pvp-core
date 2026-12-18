package org.pvpcore.commands.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Permission requirements for the {@code /pvp-core} subcommand router.
 *
 * <p>Both dispatch paths (CommandAPI registration and the Bukkit fallback
 * router) consult this single map so neither can be left ungated. Each entry
 * names the <em>unified</em> {@code pvpcore.*} node; {@link #granted(String, org.bukkit.command.CommandSender)}
 * also accepts the legacy {@code perplayerkit.*} / {@code perplayerkit.admin}
 * nodes because {@code plugin.yml} child aliasing is one-way (legacy -> new).</p>
 *
 * <p>Public subcommands ({@code help}, {@code kit}, {@code ec}, {@code publickit},
 * the player teleport commands) intentionally map to {@code null} and stay
 * reachable without an explicit grant, matching the player-default
 * {@code plugin.yml} permissions.</p>
 */
public final class PvpcorePermissions {

    /** Legacy admin node kept as an accepted grant for staff/admin subcommands. */
    public static final String LEGACY_ADMIN = "perplayerkit.admin";
    /** Legacy staff node kept as an accepted grant for inspect subcommands. */
    public static final String LEGACY_STAFF = "perplayerkit.staff";

    private static final Map<String, String> SUBCOMMAND_PERMISSIONS = new HashMap<>();

    static {
        // Kits: player-facing subcommands use player-default (default: true) plugin.yml
        // nodes, so they stay public here and are not gated at the router.
        // Kits: staff/admin (op-gated)
        SUBCOMMAND_PERMISSIONS.put("inspectkit", "pvpcore.kits.staff");
        SUBCOMMAND_PERMISSIONS.put("inspectec", "pvpcore.kits.staff");
        SUBCOMMAND_PERMISSIONS.put("transferkits", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("savepublickit", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("purgeitem", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("kitdata", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("perplayerkit", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("kitroom", "pvpcore.kits.admin");
        SUBCOMMAND_PERMISSIONS.put("aboutperplayerkit", "pvpcore.kits.staff");
        SUBCOMMAND_PERMISSIONS.put("heal", "pvpcore.kits.heal");
        SUBCOMMAND_PERMISSIONS.put("repair", "pvpcore.kits.repair");
        // Teleportation: tphere/setspawn are op-gated; the rest are player-default (public).
        SUBCOMMAND_PERMISSIONS.put("profile", "pvpcore.toggle");
        SUBCOMMAND_PERMISSIONS.put("features", "pvpcore.use");
        SUBCOMMAND_PERMISSIONS.put("tphere", "pvpcore.teleportation.tphere");
        SUBCOMMAND_PERMISSIONS.put("setspawn", "pvpcore.teleportation.setspawn");
    }

    private PvpcorePermissions() {
    }

    /** Unified permission node required for a subcommand, or {@code null} if public. */
    public static String required(String sub) {
        if (sub == null) return null;
        return SUBCOMMAND_PERMISSIONS.get(sub.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether the sender satisfies a subcommand's permission requirement, accepting
     * the unified node or its legacy alias. Public subcommands always pass.
     */
    public static boolean granted(String sub, org.bukkit.command.CommandSender sender) {
        String node = required(sub);
        if (node == null) return true;
        if (sender.hasPermission(node)) return true;
        String legacy = legacyAlias(node);
        return legacy != null && sender.hasPermission(legacy);
    }

    private static String legacyAlias(String unified) {
        if (!unified.startsWith("pvpcore.kits.")) return null;
        String leaf = unified.substring("pvpcore.kits.".length());
        // Only these unified nodes have a legacy perplayerkit.* parent in plugin.yml.
        return switch (leaf) {
            case "admin" -> "perplayerkit.admin";
            case "staff" -> "perplayerkit.staff";
            case "editkitroom" -> "perplayerkit.editkitroom";
            case "notify" -> "perplayerkit.kitnotify";
            case "heal" -> "perplayerkit.heal";
            case "repair" -> "perplayerkit.repair";
            default -> null;
        };
    }
}