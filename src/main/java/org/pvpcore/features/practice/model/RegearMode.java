package org.pvpcore.features.practice.model;

import java.util.Locale;

/** What the bot does after it takes damage or dies. */
public enum RegearMode {
    ON_DEATH,
    IDLE_3S,
    THRESHOLD,
    OFF;

    public static RegearMode parse(String raw, RegearMode fallback) {
        if (raw == null) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (RegearMode mode : values()) {
            if (mode.name().equals(normalized)) {
                return mode;
            }
        }
        return fallback;
    }
}
