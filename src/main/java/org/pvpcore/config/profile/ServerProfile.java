package org.pvpcore.config.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure-data server-type presets. A profile is a bag of toggle values that
 * {@code /pvpcore profile <name>} writes into the existing per-module config
 * files; it never overrides admin edits on its own. Fresh-install bundled
 * templates ship every feature disabled; profiles are explicit opt-in only.
 */
public enum ServerProfile {
    SURVIVAL(
            mechanics("clumps", "consistentdurability"),
            false, true, true, false, true, "drop",
            true, true, true,
            true, 15, true, 5, 5, true, false),
    PRACTICE(
            mechanics("fastercrystals", "shieldfixes", "shieldstun", "shieldsync",
                    "antitotemghost", "consistentipc", "legacypearls", "nospread",
                    "legacyprojectiles", "consistentdurability", "clumps"),
            true, true, true, true, true, "none",
            true, false, false,
            false, 0, false, 0, 0, true, true),
    CRYSTAL(
            mechanics("fastercrystals", "shieldfixes", "shieldstun", "shieldsync",
                    "antitotemghost", "consistentipc", "legacypearls",
                    "consistentdurability", "clumps"),
            true, true, true, true, true, "drop",
            true, true, true,
            false, 5, true, 3, 5, true, true);

    private final Map<String, Boolean> mechanics;
    private final boolean kitsEnabled;
    private final boolean teleportEnabled;
    private final boolean rtpEnabled;
    private final boolean rtpqEnabled;
    private final boolean combatEnabled;
    private final String penaltyMode;
    private final boolean enforcementActionBar;
    private final boolean enforcementBlockTeleports;
    private final boolean enforcementBlockKitActions;
    private final boolean respectBedAndAnchor;
    private final int kitLoadCooldownSeconds;
    private final boolean kitOverflowDrop;
    private final int regearCommandCooldownSeconds;
    private final int regearDamageCooldownSeconds;
    private final boolean worldgenEnabled;
    private final boolean practiceEnabled;

    ServerProfile(
            Map<String, Boolean> mechanics,
            boolean kitsEnabled,
            boolean teleportEnabled,
            boolean rtpEnabled,
            boolean rtpqEnabled,
            boolean combatEnabled,
            String penaltyMode,
            boolean enforcementActionBar,
            boolean enforcementBlockTeleports,
            boolean enforcementBlockKitActions,
            boolean respectBedAndAnchor,
            int kitLoadCooldownSeconds,
            boolean kitOverflowDrop,
            int regearCommandCooldownSeconds,
            int regearDamageCooldownSeconds,
            boolean worldgenEnabled,
            boolean practiceEnabled) {
        this.mechanics = mechanics;
        this.kitsEnabled = kitsEnabled;
        this.teleportEnabled = teleportEnabled;
        this.rtpEnabled = rtpEnabled;
        this.rtpqEnabled = rtpqEnabled;
        this.combatEnabled = combatEnabled;
        this.penaltyMode = penaltyMode;
        this.enforcementActionBar = enforcementActionBar;
        this.enforcementBlockTeleports = enforcementBlockTeleports;
        this.enforcementBlockKitActions = enforcementBlockKitActions;
        this.respectBedAndAnchor = respectBedAndAnchor;
        this.kitLoadCooldownSeconds = kitLoadCooldownSeconds;
        this.kitOverflowDrop = kitOverflowDrop;
        this.regearCommandCooldownSeconds = regearCommandCooldownSeconds;
        this.regearDamageCooldownSeconds = regearDamageCooldownSeconds;
        this.worldgenEnabled = worldgenEnabled;
        this.practiceEnabled = practiceEnabled;
    }

    /** Every mechanic id mapped to on/off; ids not listed as on are off. */
    public Map<String, Boolean> mechanics() {
        return mechanics;
    }

    public boolean kitsEnabled() {
        return kitsEnabled;
    }

    public boolean teleportEnabled() {
        return teleportEnabled;
    }

    public boolean rtpEnabled() {
        return rtpEnabled;
    }

    public boolean rtpqEnabled() {
        return rtpqEnabled;
    }

    public boolean combatEnabled() {
        return combatEnabled;
    }

    public String penaltyMode() {
        return penaltyMode;
    }

    public boolean enforcementActionBar() {
        return enforcementActionBar;
    }

    public boolean enforcementBlockTeleports() {
        return enforcementBlockTeleports;
    }

    public boolean enforcementBlockKitActions() {
        return enforcementBlockKitActions;
    }

    public boolean respectBedAndAnchor() {
        return respectBedAndAnchor;
    }

    public int kitLoadCooldownSeconds() {
        return kitLoadCooldownSeconds;
    }

    public boolean kitOverflowDrop() {
        return kitOverflowDrop;
    }

    public int regearCommandCooldownSeconds() {
        return regearCommandCooldownSeconds;
    }

    public int regearDamageCooldownSeconds() {
        return regearDamageCooldownSeconds;
    }

    public boolean worldgenEnabled() {
        return worldgenEnabled;
    }

    public boolean practiceEnabled() {
        return practiceEnabled;
    }

    public static Optional<ServerProfile> parse(String name) {
        if (name == null) return Optional.empty();
        for (ServerProfile profile : values()) {
            if (profile.name().equalsIgnoreCase(name.trim())) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    private static Map<String, Boolean> mechanics(String... enabledIds) {
        // Local (not a static field): enum constants run before static fields initialize.
        Set<String> allIds = Set.of(
                "attributeswap", "fastercrystals", "shieldfixes", "shieldstun", "shieldsync",
                "antitotemghost", "custompearlvelocity", "legacyprojectiles", "legacyknockback",
                "nospread", "knockbacksync", "consistentdurability", "clumps", "legacypearls",
                "consistentipc");
        Set<String> on = Set.of(enabledIds);
        Map<String, Boolean> map = new LinkedHashMap<>();
        for (String id : allIds) {
            map.put(id, on.contains(id));
        }
        return Collections.unmodifiableMap(map);
    }
}
