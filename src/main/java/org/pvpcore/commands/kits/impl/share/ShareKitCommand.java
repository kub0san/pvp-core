package org.pvpcore.commands.kits.impl.share;

import org.pvpcore.features.kits.KitsContext;

public class ShareKitCommand extends AbstractShareSlotCommand {

    public ShareKitCommand() {
        super("error.missing-kit-slot-share",
                (player, slot) -> {
                    KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
                    if (kits == null || kits.kitShareManager() == null) return;
                    kits.kitShareManager().shareKit(player, slot);
                },
                (player, slot, target) -> {
                    KitsContext kits = org.pvpcore.commands.kits.KitsCommands.activeKits();
                    if (kits == null || kits.kitShareManager() == null) return;
                    kits.kitShareManager().sendKitShareRequest(player, slot, target);
                });
    }
}
