package org.pvpcore.features.kits;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Loud kit-load policy from {@code kits/config.yml}: {@code kits.load-cooldown-seconds}
 * (default 5, clamped 0..3600) and {@code kits.load-overflow}
 * ({@code drop} keeps the player's current items by dropping them at their feet
 * with a 60-tick pickup delay, {@code destroy} is the legacy wipe).
 */
record KitLoadPolicy(int cooldownSeconds, boolean overflowDrop) {

    static KitLoadPolicy from(FileConfiguration config) {
        if (config == null) {
            return new KitLoadPolicy(5, true);
        }
        int cooldown = config.getInt("kits.load-cooldown-seconds", 5);
        cooldown = Math.max(0, Math.min(3600, cooldown));
        boolean overflowDrop = !"destroy".equalsIgnoreCase(config.getString("kits.load-overflow", "drop"));
        return new KitLoadPolicy(cooldown, overflowDrop);
    }
}
