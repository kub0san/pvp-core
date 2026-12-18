package org.pvpcore.config.teleport;

import org.pvpcore.config.managed.ConfigCodec;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigValues;
import org.pvpcore.config.managed.ManagedConfig;
import org.pvpcore.features.teleport.TeleportSettings;
import org.spongepowered.configurate.ConfigurationNode;

import java.util.List;

/**
 * Decodes teleport/config.yml from a managed node tree. Version 1; no migrations yet.
 *
 * Rules (batch 3b, clamp-and-warn):
 *  - absent key            -> template default, no warning
 *  - wrong type            -> template default, warning
 *  - fractional number     -> template default, warning
 *  - below documented min  -> the minimum, warning
 */
public final class TeleportConfigCodec implements ConfigCodec<TeleportSettings> {

    public static final String RELATIVE_PATH = "teleport/config.yml";
    public static final int CURRENT_VERSION = 1;

    /** The only handle to teleport/config.yml. Everything else goes through this. */
    public static final ManagedConfig<TeleportSettings> MANAGED = new ManagedConfig<>(
            "teleport", RELATIVE_PATH, CURRENT_VERSION, List.of(), new TeleportConfigCodec());

    @Override
    public TeleportSettings decode(ConfigurationNode root, ConfigDiagnostics d) {
        // enabled defaults to false: same as the old parser and the bundled template.
        boolean enabled = ConfigValues.bool(root, "enabled", false, d);
        int expiry = ConfigValues.intAtLeast(root, "requests.expiry-seconds", 120, 1, d);
        int requestCooldown = ConfigValues.intAtLeast(root, "requests.cooldown-seconds", 5, 0, d);
        int warmup = cappedSeconds(ConfigValues.intAtLeast(root, "warmup.seconds", 3, 0, d), "warmup.seconds", d);
        boolean cancelOnMove = ConfigValues.bool(root, "warmup.cancel-on-move", true, d);
        int cooldown = cappedSeconds(ConfigValues.intAtLeast(root, "cooldown.seconds", 5, 0, d), "cooldown.seconds", d);
        boolean respectBed = ConfigValues.bool(root, "respawn.respect-bed-and-anchor", false, d);
        return new TeleportSettings(enabled, expiry, requestCooldown, warmup,
                cancelOnMove, cooldown, respectBed);
    }

    /** A warmup/cooldown longer than a day is a typo, not a policy; cap it so nobody is locked out for years. */
    private static int cappedSeconds(int value, String path, ConfigDiagnostics d) {
        if (value > TeleportSettings.MAX_DELAY_SECONDS) {
            d.warn(path, "must be at most " + TeleportSettings.MAX_DELAY_SECONDS + " seconds, got "
                    + value + "; using " + TeleportSettings.MAX_DELAY_SECONDS);
            return TeleportSettings.MAX_DELAY_SECONDS;
        }
        return value;
    }
}
