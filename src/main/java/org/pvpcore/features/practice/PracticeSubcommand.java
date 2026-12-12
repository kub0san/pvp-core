package org.pvpcore.features.practice;

import java.util.Locale;

/** The {@code /practice} subcommand forms. Unknown input opens the main GUI. */
public enum PracticeSubcommand {
    OPEN,
    LOCAL,
    VOID,
    RESET,
    LEAVE;

    public static PracticeSubcommand parse(String[] args) {
        if (args == null || args.length == 0 || args[0] == null) {
            return OPEN;
        }
        String raw = args[0].trim().toUpperCase(Locale.ROOT);
        for (PracticeSubcommand sub : values()) {
            if (sub != OPEN && sub.name().equals(raw)) {
                return sub;
            }
        }
        return OPEN;
    }
}
