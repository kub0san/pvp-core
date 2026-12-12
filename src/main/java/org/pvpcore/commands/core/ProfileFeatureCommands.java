package org.pvpcore.commands.core;

import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import dev.jorel.commandapi.executors.CommandExecutor;
import dev.jorel.commandapi.executors.ConsoleCommandExecutor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.profile.ServerProfile;
import org.pvpcore.features.combat.CombatConfig;
import org.pvpcore.features.teleport.TeleportSettings;
import org.pvpcore.features.teleport.rtp.RtpSettings;
import org.pvpcore.mechanic.Mechanic;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /pvpcore profile <survival|practice|crystal>} applies a server-type
 * preset by writing the existing per-module config values and running the
 * normal reload; {@code /pvpcore features} lists the current toggle state of
 * every module. Profiles never re-apply on their own — admin toggles made
 * afterwards stand until the next explicit apply.
 */
final class ProfileFeatureCommands {

    private ProfileFeatureCommands() {
    }

    static CommandAPICommand profile(PvPCorePlugin plugin) {
        StringArgument name = new StringArgument("profile");
        name.replaceSuggestions(ArgumentSuggestions.strings(info -> new String[]{"survival", "practice", "crystal"}));
        CommandAPICommand command = new CommandAPICommand("profile").withArguments(name);
        command.executes((CommandExecutor) (sender, args) -> handleProfile(plugin, sender, args));
        command.executesConsole((ConsoleCommandExecutor) (sender, args) -> handleProfile(plugin, sender, args));
        return command;
    }

    static CommandAPICommand features(PvPCorePlugin plugin) {
        CommandAPICommand command = new CommandAPICommand("features");
        command.executes((CommandExecutor) (sender, args) -> handleFeatures(plugin, sender));
        command.executesConsole((ConsoleCommandExecutor) (sender, args) -> handleFeatures(plugin, sender));
        return command;
    }

    private static void handleProfile(PvPCorePlugin plugin, CommandSender sender, CommandArguments args) {
        if (!sender.hasPermission("pvpcore.toggle") || !sender.hasPermission("pvpcore.reload")) {
            sender.sendMessage(plugin.messages().get("no-permission"));
            return;
        }
        String raw = (String) args.getOptional("profile").orElse(null);
        var profile = ServerProfile.parse(raw);
        if (profile.isEmpty()) {
            sender.sendMessage(plugin.messages().get("prefix").append(Component.text(
                    "Usage: /pvp-core profile <survival|practice|crystal>", NamedTextColor.RED)));
            return;
        }
        ServerProfile chosen = profile.get();
        List<String> failures = new ArrayList<>();

        for (Map.Entry<String, Boolean> entry : chosen.mechanics().entrySet()) {
            plugin.coreConfig().setEnabled(entry.getKey(), entry.getValue());
        }

        writeYaml(plugin, "kits/config.yml", "kits", yaml -> {
            yaml.set("enabled", chosen.kitsEnabled());
            yaml.set("kits.load-cooldown-seconds", chosen.kitLoadCooldownSeconds());
            yaml.set("kits.load-overflow", chosen.kitOverflowDrop() ? "drop" : "destroy");
            yaml.set("regear.command-cooldown-seconds", chosen.regearCommandCooldownSeconds());
            yaml.set("regear.damage-cooldown-seconds", chosen.regearDamageCooldownSeconds());
        }, failures);

        writeYaml(plugin, "teleport/config.yml", "teleportation", yaml -> {
            yaml.set("enabled", chosen.teleportEnabled());
            yaml.set("respawn.respect-bed-and-anchor", chosen.respectBedAndAnchor());
        }, failures);

        writeYaml(plugin, "teleport/rtp.yml", "random teleport", yaml -> {
            yaml.set("enabled", chosen.rtpEnabled());
            yaml.set("queue.enabled", chosen.rtpqEnabled());
        }, failures);

        writeYaml(plugin, CombatConfig.RELATIVE_PATH, "combat tag", yaml -> {
            yaml.set("enabled", chosen.combatEnabled());
            yaml.set("penalty.mode", chosen.penaltyMode());
            yaml.set("enforcement.action-bar", chosen.enforcementActionBar());
            yaml.set("enforcement.block-teleports", chosen.enforcementBlockTeleports());
            yaml.set("enforcement.block-kit-actions", chosen.enforcementBlockKitActions());
        }, failures);

        writeYaml(plugin, "worldgen/config.yml", "world generation", yaml -> {
            yaml.set("enabled", chosen.worldgenEnabled());
        }, failures);

        writeYaml(plugin, "practice/config.yml", "practice", yaml -> yaml.set(
                "enabled", chosen.practiceEnabled()), failures);

        CoreCommands.handleReload(plugin, sender);
        Component line = Component.text("Profile '" + chosen.name().toLowerCase(Locale.ROOT) + "' applied"
                + (failures.isEmpty() ? "." : " with failures writing: " + String.join(", ", failures) + ".")
                + " Fine-tune anytime with /pvpcore toggle and the module config files; check /pvpcore list for mechanics that could not start.",
                failures.isEmpty() ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
        sender.sendMessage(plugin.messages().get("prefix").append(line));
    }

    private static void handleFeatures(PvPCorePlugin plugin, CommandSender sender) {
        if (!sender.hasPermission("pvpcore.use")) {
            sender.sendMessage(plugin.messages().get("no-permission"));
            return;
        }
        sender.sendMessage(Component.text("Feature states:", NamedTextColor.AQUA));

        int total = 0;
        int on = 0;
        if (plugin.mechanics() != null) {
            for (Mechanic mechanic : plugin.mechanics().all()) {
                total++;
                if (mechanic.isEnabled()) on++;
            }
        }
        featureLine(sender, "Mechanics (see /pvpcore list)", on + "/" + total + " on");

        var kitsContext = plugin.kitsContext();
        featureLine(sender, "Kits", kitsContext == null ? "unavailable"
                : kitsContext.isEnabled() ? "enabled" : "disabled in kits/config.yml");

        TeleportSettings teleport = plugin.teleportation() != null ? plugin.teleportation().settings() : null;
        featureLine(sender, "Teleportation", teleport == null ? "unavailable"
                : teleport.enabled() ? "enabled" : "disabled in teleport/config.yml");
        RtpSettings rtp = plugin.teleportation() != null && plugin.teleportation().rtp() != null
                ? plugin.teleportation().rtp().settings() : null;
        featureLine(sender, "Random teleport (/rtp)", rtp == null ? "unavailable"
                : rtp.enabled() ? "enabled" : "disabled in teleport/rtp.yml");
        featureLine(sender, "RTP queue (/rtpq)", rtp == null ? "unavailable"
                : rtp.queueEnabled() ? "enabled" : "disabled (queue.enabled in teleport/rtp.yml)");

        CombatConfig combat = plugin.combat() != null ? plugin.combat().getCombatConfig() : null;
        featureLine(sender, "Combat tag", combat == null ? "unavailable"
                : !combat.enabled() ? "disabled in combat/config.yml"
                : "enabled (penalty=" + combat.penaltyMode().name().toLowerCase(Locale.ROOT)
                        + ", teleports blocked=" + combat.enforcementBlockTeleports()
                        + ", kit actions blocked=" + combat.enforcementBlockKitActions() + ")");

        featureLine(sender, "World generator", plugin.generation() == null ? "unavailable"
                : plugin.generation().isEnabled() ? "enabled (pvp-core:DESERT, pvp-core:PLAINS)"
                        : "disabled in worldgen/config.yml");
    }

    private static void featureLine(CommandSender sender, String label, String state) {
        sender.sendMessage(Component.text("  " + label + ": ", NamedTextColor.AQUA)
                .append(Component.text(state, NamedTextColor.WHITE)));
    }

    private interface YamlEdits {
        void apply(YamlConfiguration yaml);
    }

    private static void writeYaml(PvPCorePlugin plugin, String relativePath, String step,
                                    YamlEdits edits, List<String> failures) {
        File file = new File(plugin.getDataFolder(), relativePath);
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            YamlConfiguration yaml = file.exists()
                    ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
            edits.apply(yaml);
            yaml.save(file);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,
                    "profile: could not write " + relativePath, e);
            failures.add(step);
        }
    }
}
