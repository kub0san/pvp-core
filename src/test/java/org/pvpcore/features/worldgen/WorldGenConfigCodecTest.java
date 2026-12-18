package org.pvpcore.features.worldgen;

import org.junit.jupiter.api.Test;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigDocumentIO;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class WorldGenConfigCodecTest {

    private static final WorldGenConfigCodec CODEC = new WorldGenConfigCodec();

    private static ConfigurationNode parse(String yaml) throws IOException {
        return ConfigDocumentIO.parseText(yaml);
    }

    private static String template() throws IOException {
        try (InputStream in = WorldGenConfigCodecTest.class.getResourceAsStream("/worldgen/config.yml")) {
            assertNotNull(in, "worldgen/config.yml is not on the test classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static WorldGenConfigCodec.Loaded decode(String yaml, ConfigDiagnostics d) throws IOException {
        return CODEC.decode(parse(yaml), d);
    }

    @Test
    void templateDecodesToCurrentDefaults() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenConfigCodec.Loaded loaded = CODEC.decode(parse(template()), d);

        assertFalse(loaded.enabled());
        WorldGenSettings.Snapshot s = loaded.snapshot();
        assertEquals(10000, s.maxRadiusBlocks());
        assertEquals(20000, s.worldBorderDiameter());
        assertFalse(s.allowMobSpawning());
        assertFalse(s.allowWeatherCycle());
        assertFalse(s.allowLocatorBar());
        assertFalse(s.allowDayCycle());
        assertEquals(6000L, s.dayTime());
        assertTrue(s.expectedWorlds().isEmpty());
        assertEquals(new WorldGenSettings.Terrain(64, 16.0, 0.4, 0.3), s.terrain().get(ArenaBiome.DESERT));
        assertEquals(new WorldGenSettings.Terrain(64, 24.0, 0.4, 0.3), s.terrain().get(ArenaBiome.PLAINS));
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }

    @Test
    void missingEnabledIsFalse() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        assertFalse(decode("", d).enabled());
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }

    @Test
    void corruptEnabledIsFalseWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        // Quoted on purpose: unquoted "yes" is a YAML 1.1 boolean, i.e. a valid value. Do not "fix" this.
        assertFalse(decode("enabled: \"yes\"\n", d).enabled());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("enabled")));
    }

    @Test
    void maxRadiusBelowSixteenClampsWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        assertEquals(16, decode("max-radius-blocks: 4\n", d).snapshot().maxRadiusBlocks());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("max-radius-blocks")));
    }

    @Test
    void tierHeightBelowFourClampsToFour() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Terrain desert = decode("biomes:\n  desert:\n    tier-height: 2\n", d)
                .snapshot().terrain().get(ArenaBiome.DESERT);
        assertEquals(4.0, desert.tierHeight());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("biomes.desert tier-height=")));
    }

    @Test
    void tierHeightAboveFortyFallsBackToBiomeDefault() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Terrain desert = decode("biomes:\n  desert:\n    tier-height: 50\n", d)
                .snapshot().terrain().get(ArenaBiome.DESERT);
        assertEquals(WorldGenSettings.defaultTerrain(ArenaBiome.DESERT).tierHeight(), desert.tierHeight());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("biomes.desert tier-height=")));
    }

    @Test
    void slopeSmoothnessPlainsAllowsZeroPointZeroOne() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Terrain plains = decode("biomes:\n  plains:\n    slope-smoothness: 0.01\n", d)
                .snapshot().terrain().get(ArenaBiome.PLAINS);
        assertEquals(0.01, plains.slopeSmoothness());
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }

    @Test
    void slopeSmoothnessDesertRejectsBelowZeroPointZeroThree() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Terrain desert = decode("biomes:\n  desert:\n    slope-smoothness: 0.01\n", d)
                .snapshot().terrain().get(ArenaBiome.DESERT);
        assertEquals(WorldGenSettings.defaultTerrain(ArenaBiome.DESERT).slopeSmoothness(),
                desert.slopeSmoothness());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("biomes.desert slope-smoothness=")));
    }

    @Test
    void codecConstantsMatchTheTemplate() throws IOException {
        // Build guard: a CORRUPT file decodes an empty tree, so codec defaults must not
        // drift from the bundled template values (review finding 5).
        ConfigDiagnostics fromTemplate = new ConfigDiagnostics();
        WorldGenConfigCodec.Loaded template = CODEC.decode(parse(template()), fromTemplate);
        ConfigDiagnostics fromEmpty = new ConfigDiagnostics();
        WorldGenConfigCodec.Loaded empty = CODEC.decode(parse(""), fromEmpty);

        assertEquals(10000, template.snapshot().maxRadiusBlocks());
        assertEquals(10000, empty.snapshot().maxRadiusBlocks(),
                "codec fallback for max-radius-blocks must match the template");

        assertEquals(20000, template.snapshot().worldBorderDiameter());
        assertEquals(20000, empty.snapshot().worldBorderDiameter(),
                "codec fallback for world-border-diameter must match the template");
    }

    @Test
    void borderWiderThanGeneratedSquareIsClampedWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Snapshot s = decode("max-radius-blocks: 100\nworld-border-diameter: 500\n", d).snapshot();
        assertEquals(100, s.maxRadiusBlocks());
        assertEquals(200, s.worldBorderDiameter(),
                "an over-wide border leaves reachable void, so it is clamped to the generated square");
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("world-border-diameter")),
                d.warnings().toString());
    }

    @Test
    void borderNarrowerThanGeneratedSquareIsLeftAlone() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        WorldGenSettings.Snapshot s = decode("max-radius-blocks: 500\nworld-border-diameter: 200\n", d).snapshot();
        assertEquals(500, s.maxRadiusBlocks());
        assertEquals(200, s.worldBorderDiameter(),
                "generation beyond the border is harmless and stays as configured");
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }

    @Test
    void nonStringExpectedWorldsAreSkippedWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        assertEquals(java.util.Set.of("arena-a"),
                decode("expected-worlds: [arena-a, 123, true]\n", d).snapshot().expectedWorlds());
        assertEquals(2, d.warnings().stream()
                .filter(w -> w.startsWith("expected-worlds")).count(), d.warnings().toString());
    }

    @Test
    void fractionalDayTimeFallsBackWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        assertEquals(6000L, decode("day-time: 6000.75\n", d).snapshot().dayTime());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("day-time")), d.warnings().toString());
    }

    @Test
    void expectedWorldsBlanksDropped() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        assertEquals(java.util.Set.of("arena-a", "arena-b"),
                decode("expected-worlds: [arena-a, '', arena-b]\n", d).snapshot().expectedWorlds());
    }
}
