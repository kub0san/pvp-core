package org.pvpcore.features.practice.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.pvpcore.features.practice.model.RegearMode;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeConfigTest {

    @Test
    void bundledDefaultsMatchTheDesign() throws Exception {
        var stream = PracticeConfig.class.getResourceAsStream("/practice/config.yml");
        var yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        PracticeConfig cfg = PracticeConfig.from(yaml);
        assertEquals(2048, cfg.gridSpacing());
        assertEquals(100, cfg.platformY());
        assertEquals(7, cfg.platformRadius());
        assertEquals(24, cfg.arenaBuildRadius());
        assertEquals(60, cfg.voidFallY());
        assertTrue(cfg.voidDefaultEnabled());
        assertTrue(cfg.defaultAutoShield());
        assertEquals(0, cfg.defaultPingMs());
        assertEquals(RegearMode.ON_DEATH, cfg.defaultRegearMode());
        assertEquals(1, cfg.maxBotsPerPlayer());
    }

    @Test
    void outOfRangeValuesAreClamped() {
        var yaml = new YamlConfiguration();
        yaml.set("bot-defaults.ping-ms", 9000);
        yaml.set("limits.max-bots-per-player", 5);
        yaml.set("bot-defaults.shield-cooldown-seconds", -2);
        PracticeConfig cfg = PracticeConfig.from(yaml);
        assertEquals(500, cfg.defaultPingMs());
        assertEquals(1, cfg.maxBotsPerPlayer());
        assertEquals(0.0, cfg.defaultShieldCooldownSeconds(), 1e-9);
    }
}
