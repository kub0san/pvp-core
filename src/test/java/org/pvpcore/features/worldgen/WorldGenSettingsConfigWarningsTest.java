package org.pvpcore.features.worldgen;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Server-free checks for config warning prefixes and tier-height bounds. */
class WorldGenSettingsConfigWarningsTest {

    private static final long SEED = 12345L;

    private static Logger capturingLogger(String name, List<String> warnings) {
        Logger logger = Logger.getLogger(name);
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        return logger;
    }

    /** Warnings for biome keys must name the config root that actually exists (biomes:). */
    @Test
    void warningPrefixUsesBiomesRoot() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("biomes.desert.surface-y", 20);
        List<String> warnings = new ArrayList<>();

        new WorldGenSettings().load(capturingLogger("worldgen-prefix-test", warnings), cfg);

        assertTrue(warnings.stream().anyMatch(w -> w.startsWith("biomes.desert: surface-y=20")),
                () -> "expected biomes.desert prefix, got " + warnings);
    }

    /** A tier-height below 4 is warned about and used as 4, matching both terrain profiles. */
    @Test
    void tierHeightBelowFourWarnsAndMatchesExplicitFour() {
        YamlConfiguration low = new YamlConfiguration();
        for (ArenaBiome biome : ArenaBiome.values()) {
            low.set("biomes." + biome.configPath() + ".tier-height", 2);
        }
        List<String> warnings = new ArrayList<>();
        WorldGenSettings settings = new WorldGenSettings();
        settings.load(capturingLogger("worldgen-tier-height-test", warnings), low);

        assertTrue(warnings.stream().anyMatch(w -> w.startsWith("biomes.plains: tier-height=")
                        && w.contains("is below 4")),
                () -> "expected a below-4 warning for plains, got " + warnings);
        assertEquals(4.0, settings.terrainFor(ArenaBiome.PLAINS).tierHeight());
        assertEquals(4.0, settings.terrainFor(ArenaBiome.DESERT).tierHeight());

        YamlConfiguration floor = new YamlConfiguration();
        for (ArenaBiome biome : ArenaBiome.values()) {
            floor.set("biomes." + biome.configPath() + ".tier-height", 4);
        }
        WorldGenSettings reference = new WorldGenSettings();
        reference.load(Logger.getLogger("worldgen-tier-height-reference"), floor);

        for (ArenaBiome biome : ArenaBiome.values()) {
            for (int x = -64; x <= 64; x += 8) {
                int expected = WorldGenSettings.surfaceAt(reference.snapshot(), biome, SEED, x, x / 2, -64, 320);
                int actual = WorldGenSettings.surfaceAt(settings.snapshot(), biome, SEED, x, x / 2, -64, 320);
                assertEquals(expected, actual, biome + " surface differs at x=" + x);
            }
        }
    }
}
