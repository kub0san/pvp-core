package org.pvpcore.commands.kits.impl.share;

import org.pvpcore.features.kits.KitsContext;

public class ShareECKitCommand extends AbstractShareSlotCommand {

    public ShareECKitCommand() {
        super("error.missing-ec-slot-share",
                (player, slot) -> {
                    KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
                    if (kits == null || kits.kitShareManager() == null) return;
                    kits.kitShareManager().shareEC(player, slot);
                },
                (player, slot, target) -> {
                    KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
                    if (kits == null || kits.kitShareManager() == null) return;
                    kits.kitShareManager().sendECShareRequest(player, slot, target);
                });
    }
}
