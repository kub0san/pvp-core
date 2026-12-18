package org.pvpcore.features.practice.config;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.pvpcore.features.practice.bot.BotBackend;
import org.pvpcore.features.practice.model.BotHand;
import org.pvpcore.features.practice.model.RegearMode;

import java.io.File;

/** Typed, clamped view of {@code practice/config.yml}. */
public final class PracticeConfig {

    public static final String FOLDER = "practice";
    public static final String FILE = "config.yml";

    private final boolean enabled;
    private final boolean voidDefaultEnabled;
    private final String worldName;
    private final int maxJournaledBlocks;
    private final int gridSpacing;
    private final int platformY;
    private final int platformRadius;
    private final Material platformMaterial;
    private final int arenaBuildRadius;
    private final boolean allowBlockChanges;
    private final int voidFallY;
    private final boolean localSpawnEnabled;
    private final boolean blockWhenCombatTagged;
    private final double localMaxDistance;
    private final boolean localAllowExplosions;
    private final String botName;
    private final int defaultPingMs;
    private final boolean defaultAutoTotem;
    private final boolean defaultAutoShield;
    private final BotHand defaultTotemHand;
    private final BotHand defaultShieldHand;
    private final boolean defaultDoubleTotem;
    private final double defaultShieldCooldownSeconds;
    private final RegearMode defaultRegearMode;
    private final double defaultRegearHealthThreshold;
    private final boolean defaultKnockback;
    private final boolean defaultNaturalRegen;
    private final BotBackend defaultBotBackend;
    private final int maxBotsPerPlayer;

    private PracticeConfig(FileConfiguration yaml) {
        this.enabled = yaml.getBoolean("enabled", true);
        this.voidDefaultEnabled = yaml.getBoolean("void-world.default-enabled", true);
        this.worldName = validatedWorldName(yaml.getString("void-world.world-name", "pvpcore_practice"));
        // 0 = unlimited.
        this.maxJournaledBlocks = Math.max(0, yaml.getInt("void-world.max-journaled-blocks", 65536));
        this.gridSpacing = Math.max(512, yaml.getInt("void-world.grid-spacing", 2048));
        this.platformY = clamp(yaml.getInt("void-world.platform-y", 100), 1, 300);
        this.platformRadius = Math.max(1, yaml.getInt("void-world.platform-radius", 7));
        this.platformMaterial = material(yaml.getString("void-world.platform-material", "STONE"));
        this.arenaBuildRadius = Math.max(platformRadius,
                yaml.getInt("void-world.arena-build-radius", 24));
        this.allowBlockChanges = yaml.getBoolean("void-world.allow-block-changes", true);
        this.voidFallY = Math.min(yaml.getInt("void-world.void-fall-y", 60), this.platformY - 1);
        this.localSpawnEnabled = yaml.getBoolean("local-spawn.enabled", true);
        this.blockWhenCombatTagged = yaml.getBoolean("block-when-combat-tagged", true);
        this.localMaxDistance = Math.max(1.0, yaml.getDouble("local-spawn.max-distance", 32.0));
        this.localAllowExplosions = yaml.getBoolean("local-spawn.allow-explosions", false);
        this.botName = yaml.getString("bot-defaults.name", "PracticeBot");
        this.defaultPingMs = clamp(yaml.getInt("bot-defaults.ping-ms", 0), 0, 500);
        this.defaultAutoTotem = yaml.getBoolean("bot-defaults.auto-totem", true);
        this.defaultAutoShield = yaml.getBoolean("bot-defaults.auto-shield", true);
        this.defaultTotemHand = BotHand.parse(yaml.getString("bot-defaults.totem-hand"));
        this.defaultShieldHand = BotHand.parse(yaml.getString("bot-defaults.shield-hand"));
        this.defaultDoubleTotem = yaml.getBoolean("bot-defaults.double-totem", false);
        this.defaultShieldCooldownSeconds = Math.max(0.0,
                yaml.getDouble("bot-defaults.shield-cooldown-seconds", 5.0));
        this.defaultRegearMode = RegearMode.parse(
                yaml.getString("bot-defaults.regear-mode"), RegearMode.ON_DEATH);
        this.defaultRegearHealthThreshold = Math.max(0.0,
                yaml.getDouble("bot-defaults.regear-health-threshold", 6.0));
        this.defaultKnockback = yaml.getBoolean("bot-defaults.knockback", true);
        this.defaultNaturalRegen = yaml.getBoolean("bot-defaults.natural-regen", true);
        String rawBotBackend = yaml.getString("bot-defaults.bot-backend");
        if (rawBotBackend != null && rawBotBackend.trim().equalsIgnoreCase("citizens")) {
            warn("practice: bot-backend 'citizens' is deprecated, use 'serverplayer'");
        }
        this.defaultBotBackend = BotBackend.parse(rawBotBackend, BotBackend.AUTO);
        // shortcut: one bot per player, raise when multi-bot sessions are implemented
        this.maxBotsPerPlayer = 1;
    }

    public static PracticeConfig load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), FOLDER + "/" + FILE);
        if (!file.exists()) {
            plugin.saveResource(FOLDER + "/" + FILE, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        return new PracticeConfig(yaml);
    }

    public static PracticeConfig from(FileConfiguration yaml) {
        return new PracticeConfig(yaml);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void warn(String message) {
        try {
            var logger = Bukkit.getLogger();
            if (logger != null) {
                logger.warning(message);
            }
        } catch (Throwable ignored) {
            // No server running (unit tests); the value still parses.
        }
    }

    private static String validatedWorldName(String raw) {
        if (raw != null && raw.matches("[A-Za-z0-9_-]+")) {
            return raw;
        }
        try {
            var logger = Bukkit.getLogger();
            if (logger != null) {
                logger.warning("practice: invalid void-world.world-name '" + raw
                        + "', falling back to pvpcore_practice");
            }
        } catch (Throwable ignored) {
            // No server running (unit tests); fallback still applies.
        }
        return "pvpcore_practice";
    }

    private static Material material(String name) {
        Material material = Material.matchMaterial(name == null ? "STONE" : name);
        return material == null || !material.isBlock() ? Material.STONE : material;
    }

    public boolean enabled() { return enabled; }
    public boolean voidDefaultEnabled() { return voidDefaultEnabled; }
    public String worldName() { return worldName; }
    public int maxJournaledBlocks() { return maxJournaledBlocks; }
    public int gridSpacing() { return gridSpacing; }
    public int platformY() { return platformY; }
    public int platformRadius() { return platformRadius; }
    public Material platformMaterial() { return platformMaterial; }
    public int arenaBuildRadius() { return arenaBuildRadius; }
    public boolean allowBlockChanges() { return allowBlockChanges; }
    public int voidFallY() { return voidFallY; }
    public boolean localSpawnEnabled() { return localSpawnEnabled; }
    public boolean blockWhenCombatTagged() { return blockWhenCombatTagged; }
    public double localMaxDistance() { return localMaxDistance; }
    public boolean localAllowExplosions() { return localAllowExplosions; }
    public String botName() { return botName; }
    public int defaultPingMs() { return defaultPingMs; }
    public boolean defaultAutoTotem() { return defaultAutoTotem; }
    public boolean defaultAutoShield() { return defaultAutoShield; }
    public BotHand defaultTotemHand() { return defaultTotemHand; }
    public BotHand defaultShieldHand() { return defaultShieldHand; }
    public boolean defaultDoubleTotem() { return defaultDoubleTotem; }
    public double defaultShieldCooldownSeconds() { return defaultShieldCooldownSeconds; }
    public RegearMode defaultRegearMode() { return defaultRegearMode; }
    public double defaultRegearHealthThreshold() { return defaultRegearHealthThreshold; }
    public boolean defaultKnockback() { return defaultKnockback; }
    public boolean defaultNaturalRegen() { return defaultNaturalRegen; }
    public BotBackend defaultBotBackend() { return defaultBotBackend; }
    public int maxBotsPerPlayer() { return maxBotsPerPlayer; }
}
