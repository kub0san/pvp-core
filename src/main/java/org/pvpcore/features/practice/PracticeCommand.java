package org.pvpcore.features.practice;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/** {@code /practice [local|void|reset|leave]} Bukkit executor and tab completer. */
public final class PracticeCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of("local", "void", "reset", "leave");

    private final PracticeModule module;

    public PracticeCommand(PracticeModule module) {
        this.module = module;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            module.messages().notReady(sender);
            return true;
        }
        if (!player.hasPermission("pvpcore.practice.use")) {
            module.messages().noPermission(player);
            return true;
        }
        PracticeSubcommand sub = PracticeSubcommand.parse(args);
        module.handle(player, sub);
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                     @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return SUBS.stream().filter(s -> s.startsWith(prefix)).toList();
    }
}
