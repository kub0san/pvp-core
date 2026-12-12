package org.pvpcore.features.practice;

import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.Messages;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.module.PvPCoreModule;

import java.io.File;
import java.util.Set;

/** Practice bot feature: sessions, void arena, fake-player bot and its GUIs. */
public final class PracticeModule implements PvPCoreModule {

    private final PvPCorePlugin plugin;
    private PracticeConfig config;
    private PracticeMessages messages;
    private PracticeCommand command;

    public PracticeModule(PvPCorePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "practice";
    }

    @Override
    public Set<String> dependsOn() {
        return Set.of("kits", "combat");
    }

    @Override
    public void enable(PvPCorePlugin plugin) {
        config = PracticeConfig.load(plugin);
        messages = new PracticeMessages(Messages.load(plugin,
                new File(plugin.getDataFolder(), "messages.yml"), "messages.yml", "practice"));
        command = new PracticeCommand(this);
        PluginCommand bukkit = plugin.getCommand("practice");
        if (bukkit == null) {
            plugin.getLogger().warning("practice: command 'practice' is missing from plugin.yml.");
        } else {
            bukkit.setExecutor(command);
            bukkit.setTabCompleter(command);
        }
        plugin.getLogger().info("practice: " + (available() ? "enabled" : "disabled in config") + ".");
    }

    @Override
    public void disable() {
    }

    @Override
    public void reload() {
        config = PracticeConfig.load(plugin);
    }

    /** True when the feature is enabled and its dependencies resolved. */
    public boolean available() {
        return config != null && config.enabled();
    }

    public PracticeConfig config() {
        return config;
    }

    public PracticeMessages messages() {
        return messages;
    }

    void handle(Player player, PracticeSubcommand sub) {
        if (messages == null) {
            return;
        }
        if (!available()) {
            messages.unavailable(player, "disabled in practice/config.yml");
            return;
        }
        messages.notReady(player);
    }
}
