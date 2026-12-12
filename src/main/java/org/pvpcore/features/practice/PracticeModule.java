package org.pvpcore.features.practice;

import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.Messages;
import org.pvpcore.features.practice.bot.BotNmsBridge;
import org.pvpcore.features.practice.bot.BotPingPacketListener;
import org.pvpcore.features.practice.bot.NmsClassResolver;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.world.PocketDimensionManager;
import org.pvpcore.module.PvPCoreModule;

import java.io.File;
import java.util.Set;

/** Practice bot feature: sessions, void arena, fake-player bot and its GUIs. */
public final class PracticeModule implements PvPCoreModule {

    /**
     * Bukkit metadata key set on every practice bot's player. Other plugins
     * (e.g. an auth plugin) can check {@code player.hasMetadata(BOT_METADATA)}
     * to skip bots without depending on pvp-core.
     */
    public static final String BOT_METADATA = "pvpcore_practice_bot";

    private final PvPCorePlugin plugin;
    private PracticeConfig config;
    private PracticeMessages messages;
    private PracticeCommand command;
    private PocketDimensionManager dimension;
    private PracticeManager manager;
    private PracticeListener listener;
    private org.bukkit.scheduler.BukkitTask botTickTask;
    private Object pingListener;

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
                new File(plugin.getDataFolder(), "messages.yml"), "messages.yml"));
        command = new PracticeCommand(this);
        PluginCommand bukkit = plugin.getCommand("practice");
        if (bukkit == null) {
            plugin.getLogger().warning("practice: command 'practice' is missing from plugin.yml.");
        } else {
            bukkit.setExecutor(command);
            bukkit.setTabCompleter(command);
        }
        if (config.enabled()) {
            dimension = new PocketDimensionManager(plugin, config);
            manager = new PracticeManager(plugin, config, dimension);
            BotNmsBridge bridge = new BotNmsBridge(manager,
                    NmsClassResolver.defaultResolver(getClass().getClassLoader()));
            manager.setBridge(bridge);
            bridge.resolve();
            listener = new PracticeListener(manager, config, dimension);
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
            botTickTask = plugin.getServer().getScheduler().runTaskTimer(plugin,
                    () -> manager.tickBots(), 1L, 1L);
            var combatManager = plugin.combat() == null ? null
                    : plugin.combat().getCombatManager();
            if (combatManager != null) {
                combatManager.setTagVeto((a, b) -> manager.isBot(a) || manager.isBot(b));
            }
            if (plugin.getServer().getPluginManager().isPluginEnabled("PacketEvents")) {
                try {
                    pingListener = BotPingPacketListener.start(manager);
                    manager.setSessionEndHook(ownerId -> {
                        if (pingListener instanceof BotPingPacketListener ping) {
                            ping.clearOwner(ownerId);
                        }
                    });
                } catch (Throwable failure) {
                    plugin.getLogger().warning("practice: packet-delay listener unavailable: "
                            + failure.getMessage());
                }
            }
        }
        plugin.getLogger().info("practice: " + (available() ? "enabled" : "disabled in config") + ".");
    }

    @Override
    public void disable() {
        if (pingListener != null) {
            BotPingPacketListener.stop(pingListener);
            pingListener = null;
        }
        if (botTickTask != null) {
            botTickTask.cancel();
            botTickTask = null;
        }
        if (manager != null) {
            manager.endAll(EndReason.DISABLE);
            manager = null;
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        if (dimension != null) {
            dimension.shutdown();
            dimension = null;
        }
        var combatManager = plugin.combat() == null ? null : plugin.combat().getCombatManager();
        if (combatManager != null) {
            combatManager.setTagVeto(null);
        }
    }

    @Override
    public void reload() {
        PracticeConfig reloaded = PracticeConfig.load(plugin);
        boolean wasEnabled = config != null && config.enabled();
        config = reloaded;
        if (wasEnabled && !reloaded.enabled() && manager != null) {
            manager.endAll(EndReason.RELOAD);
        }
        if (manager != null) {
            messages = new PracticeMessages(Messages.load(plugin,
                    new File(plugin.getDataFolder(), "messages.yml"), "messages.yml"));
        }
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

    public PvPCorePlugin plugin() {
        return plugin;
    }

    public PracticeManager manager() {
        return manager;
    }

    public PocketDimensionManager dimension() {
        return dimension;
    }

    void handle(Player player, PracticeSubcommand sub) {
        if (messages == null) {
            return;
        }
        if (!available() || manager == null) {
            messages.unavailable(player, "disabled in practice/config.yml");
            return;
        }
        switch (sub) {
            case LOCAL -> manager.start(player, PracticeMode.LOCAL);
            case VOID -> manager.start(player, PracticeMode.VOID);
            case RESET -> manager.resetArena(player);
            case LEAVE -> manager.leave(player);
            case OPEN -> {
                if (manager.session(player.getUniqueId()) != null) {
                    manager.openGui(player);
                } else {
                    manager.start(player, config.voidDefaultEnabled()
                            ? PracticeMode.VOID : PracticeMode.LOCAL);
                }
            }
        }
    }
}
