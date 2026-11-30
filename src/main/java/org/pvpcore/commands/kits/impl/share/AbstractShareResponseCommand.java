package org.pvpcore.commands.kits.impl.share;

import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.commands.kits.impl.core.CommandGuards;
import org.pvpcore.util.kits.LocationFeature;
import org.pvpcore.util.kits.Lang;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public abstract class AbstractShareResponseCommand implements CommandExecutor, TabCompleter {

    private final boolean accept;

    protected AbstractShareResponseCommand(boolean accept) {
        this.accept = accept;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (org.pvpcore.commands.kits.KitsCommands.disabled(sender)) {
            return true;
        }

        Player player = accept ? CommandGuards.requirePlayerAtLocation(sender, LocationFeature.SHARING) : CommandGuards.requirePlayer(sender);
        if (player == null) {
            return true;
        }

        KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
        if (kits == null || kits.kitShareManager() == null) {
            Lang lang = org.pvpcore.commands.kits.KitsCommands.lang();
            if (lang != null) lang.sendNoPrefix(player, "error.module-disabled");
            else player.sendMessage("Kits are currently disabled.");
            return true;
        }
        String id = args.length > 0 ? args[0] : null;
        if (accept) {
            kits.kitShareManager().acceptRequest(player, id);
        } else {
            kits.kitShareManager().declineRequest(player, id);
        }
        return true;
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
        if (kits == null || !kits.isEnabled() || kits.kitShareManager() == null) {
            return List.of();
        }

        if (!(sender instanceof Player player) || args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase();
        return kits.kitShareManager().getPendingRequestIds(player).stream()
                .filter(id -> id.toLowerCase().startsWith(prefix))
                .toList();
    }
}
