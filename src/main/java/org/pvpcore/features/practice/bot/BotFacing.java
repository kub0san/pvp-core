package org.pvpcore.features.practice.bot;

import org.bukkit.Location;

import java.util.List;

/** Pure threat selection for the bot's facing. */
public final class BotFacing {

    private BotFacing() {
    }

    /**
     * Closest explosive within {@code maxDistance}, else the owner location.
     * The owner is the fallback even when nothing else is in range.
     */
    public static Location nearestThreat(Location bot, Location owner, List<Location> explosives,
                                         double maxDistance) {
        if (bot == null) {
            return owner;
        }
        Location best = null;
        double bestDistance = maxDistance * maxDistance;
        if (explosives != null) {
            for (Location explosive : explosives) {
                if (explosive == null) {
                    continue;
                }
                if (bot.getWorld() != null && explosive.getWorld() != null
                        && explosive.getWorld() != bot.getWorld()) {
                    continue;
                }
                double dx = explosive.getX() - bot.getX();
                double dy = explosive.getY() - bot.getY();
                double dz = explosive.getZ() - bot.getZ();
                double distance = dx * dx + dy * dy + dz * dz;
                if (distance <= bestDistance) {
                    bestDistance = distance;
                    best = explosive;
                }
            }
        }
        return best != null || owner == null ? best : owner;
    }
}
