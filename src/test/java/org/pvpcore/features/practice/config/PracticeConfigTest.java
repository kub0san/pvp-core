package org.pvpcore.features.practice.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.pvpcore.features.practice.bot.BotBackend;
import org.pvpcore.features.practice.model.BotHand;
import org.pvpcore.features.practice.model.RegearMode;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        assertEquals(Material.STONE, cfg.platformMaterial());
        assertEquals(2, cfg.platformThickness());
        assertEquals(Material.OBSIDIAN, cfg.platformShieldMaterial());
        assertEquals(1, cfg.platformShieldThickness());
        assertEquals(Material.STONE, cfg.platformLayer(0));
        assertEquals(Material.STONE, cfg.platformLayer(1));
        assertEquals(Material.OBSIDIAN, cfg.platformLayer(2));
        assertNull(cfg.platformLayer(3));
        assertEquals(24, cfg.arenaBuildRadius());
        assertEquals(60, cfg.voidFallY());
        assertEquals(65536, cfg.maxJournaledBlocks());
        assertEquals("pvpcore_practice", cfg.worldName());
        assertTrue(cfg.voidDefaultEnabled());
        assertTrue(cfg.defaultAutoShield());
        assertEquals(0, cfg.defaultPingMs());
        assertEquals(RegearMode.ON_DEATH, cfg.defaultRegearMode());
        assertEquals(1, cfg.maxBotsPerPlayer());
        assertEquals(BotBackend.AUTO, cfg.defaultBotBackend()); // bundled default
        assertEquals(BotHand.AUTO, cfg.defaultTotemHand());
        assertEquals(BotHand.AUTO, cfg.defaultShieldHand());
        assertEquals(false, cfg.defaultDoubleTotem());
        assertTrue(cfg.defaultGravity());
        assertFalse(cfg.defaultInvulnerable());
    }

    @Test
    void handDefaultsParseAndFallBackToAuto() {
        assertEquals(BotHand.MAINHAND,
                PracticeConfig.from(yamlWith("bot-defaults.shield-hand", "mainhand")).defaultShieldHand());
        assertEquals(BotHand.AUTO,
                PracticeConfig.from(yamlWith("bot-defaults.totem-hand", "nonsense")).defaultTotemHand());
    }

    @Test
    void botBackendDefaultsToAutoAndParsesValues() {
        assertEquals(BotBackend.AUTO,
                PracticeConfig.from(new YamlConfiguration()).defaultBotBackend());
        assertEquals(BotBackend.SERVERPLAYER,
                PracticeConfig.from(yamlWith("bot-defaults.bot-backend", "serverplayer")).defaultBotBackend());
        assertEquals(BotBackend.SERVERPLAYER,
                PracticeConfig.from(yamlWith("bot-defaults.bot-backend", "citizens")).defaultBotBackend());
        assertEquals(BotBackend.MANNEQUIN,
                PracticeConfig.from(yamlWith("bot-defaults.bot-backend", "mannequin")).defaultBotBackend());
        assertEquals(BotBackend.AUTO,
                PracticeConfig.from(yamlWith("bot-defaults.bot-backend", "nonsense")).defaultBotBackend());
    }

    @Test
    void gravityAndInvulnerableDefaultsParse() {
        var empty = PracticeConfig.from(new YamlConfiguration());
        assertTrue(empty.defaultGravity());
        assertFalse(empty.defaultInvulnerable());
        assertFalse(PracticeConfig.from(yamlWith("bot-defaults.gravity", false)).defaultGravity());
        assertTrue(PracticeConfig.from(yamlWith("bot-defaults.invulnerable", true)).defaultInvulnerable());
    }

    private static YamlConfiguration yamlWith(String path, Object value) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set(path, value);
        return yaml;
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

    @Test
    void invalidWorldNameFallsBackAndJournalCapClamps() {
        var yaml = new YamlConfiguration();
        yaml.set("void-world.world-name", "../evil world!");
        yaml.set("void-world.max-journaled-blocks", -5);
        PracticeConfig cfg = PracticeConfig.from(yaml);
        assertEquals("pvpcore_practice", cfg.worldName());
        assertEquals(0, cfg.maxJournaledBlocks(), "negative caps clamp to 0 (unlimited)");

        var zero = new YamlConfiguration();
        zero.set("void-world.max-journaled-blocks", 0);
        assertEquals(0, PracticeConfig.from(zero).maxJournaledBlocks(), "0 means unlimited");
    }

    @Test
    void platformRadiusAndBuildRadiusAreBounded() {
        var yaml = new YamlConfiguration();
        yaml.set("void-world.platform-radius", 1000);
        yaml.set("void-world.arena-build-radius", 5000);
        PracticeConfig cfg = PracticeConfig.from(yaml);
        assertEquals(64, cfg.platformRadius());
        // grid-spacing / 2 - 1 keeps neighbouring arenas from sharing blocks.
        assertEquals(1023, cfg.arenaBuildRadius());
    }

    @Test
    void voidFallYCannotDropBelowTheWorldFloor() {
        var yaml = new YamlConfiguration();
        yaml.set("void-world.void-fall-y", -500);
        assertEquals(-63, PracticeConfig.from(yaml).voidFallY());
    }

    @Test
    void platformLayersDefaultToTheOldSingleStoneLayer() {
        PracticeConfig cfg = PracticeConfig.from(new YamlConfiguration());
        assertEquals(1, cfg.platformThickness());
        assertNull(cfg.platformShieldMaterial());
        assertEquals(0, cfg.platformShieldThickness());
        assertEquals(Material.STONE, cfg.platformLayer(0));
        assertNull(cfg.platformLayer(1), "no new layers when the new keys are absent");
    }

    @Test
    void invalidShieldMaterialDisablesTheShield() {
        PracticeConfig cfg = PracticeConfig.from(
                yamlWith("void-world.platform-shield-material", "AIR"));
        assertNull(cfg.platformShieldMaterial());
        assertEquals(0, cfg.platformShieldThickness());
    }

    @Test
    void nonSolidPlatformMaterialFallsBackToStone() {
        for (String bad : new String[]{"AIR", "WATER", "FIRE"}) {
            assertEquals(Material.STONE,
                    PracticeConfig.from(yamlWith("void-world.platform-material", bad)).platformMaterial(),
                    bad + " must not be accepted as a platform material");
        }
    }

    @Test
    void nonFiniteMaxDistanceFallsBack() {
        var yaml = new YamlConfiguration();
        yaml.set("local-spawn.max-distance", Double.NaN);
        assertEquals(32.0, PracticeConfig.from(yaml).localMaxDistance(), 1e-9);
    }

    @Test
    void maxArenasIsAtLeastOne() {
        assertEquals(1, PracticeConfig.from(yamlWith("limits.max-arenas", 0)).maxArenas());
        assertEquals(64, PracticeConfig.from(new YamlConfiguration()).maxArenas());
    }

    @Test
    void voidFallYIsClampedBelowPlatformY() {
        var yaml = new YamlConfiguration();
        yaml.set("void-world.platform-y", 100);
        yaml.set("void-world.void-fall-y", 150);
        PracticeConfig cfg = PracticeConfig.from(yaml);
        assertEquals(99, cfg.voidFallY());

        var high = new YamlConfiguration();
        high.set("void-world.platform-y", 9999);
        high.set("void-world.void-fall-y", 9999);
        PracticeConfig clamped = PracticeConfig.from(high);
        assertEquals(300, clamped.platformY());
        assertEquals(299, clamped.voidFallY());
    }
}
