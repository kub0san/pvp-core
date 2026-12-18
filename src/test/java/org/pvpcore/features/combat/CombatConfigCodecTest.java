package org.pvpcore.features.combat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigDocumentIO;
import org.pvpcore.config.managed.ManagedConfig;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CombatConfigCodecTest {

    private static final long SECOND = 1_000_000_000L;

    private static ConfigurationNode parse(String yaml) throws IOException {
        return ConfigDocumentIO.parseText(yaml);
    }

    @Test
    void emptyFileGivesDefaults() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        CombatConfig c = new CombatConfigCodec().decode(parse("config-version: 1\n"), d);

        assertFalse(c.enabled());
        assertEquals(15 * SECOND, c.tagDurationNanos());
        assertEquals(PenaltyMode.DROP, c.penaltyMode());
        assertTrue(c.triggerExplosions());
        assertFalse(c.triggerCombatZone());
        assertTrue(d.warnings().isEmpty());
    }

    @Test
    void missingPenaltyKeyDefaultsToDrop() throws IOException {
        // B19 decision: a missing key means DROP. The file itself is also given "drop" by the managed layer.
        CombatConfig c = new CombatConfigCodec().decode(parse("enabled: true\n"), new ConfigDiagnostics());
        assertEquals(PenaltyMode.DROP, c.penaltyMode());
    }

    @Test
    void outOfRangeTagDurationFallsBackWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        CombatConfig c = new CombatConfigCodec().decode(parse("tag-duration-seconds: 99999\n"), d);

        assertEquals(15 * SECOND, c.tagDurationNanos());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("tag-duration-seconds")));
    }

    @Test
    void zeroAndFractionalWholeNumbersAreRejected() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        CombatConfig c = new CombatConfigCodec().decode(
                parse("tag-duration-seconds: 0\nanchor-attribution-window-seconds: 2.5\n"), d);

        assertEquals(15 * SECOND, c.tagDurationNanos());
        assertEquals(3 * SECOND, c.anchorAttributionWindowNanos());
        assertEquals(2, d.warnings().size());
    }

    @Test
    void nanRadiusFallsBack() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        CombatConfig c = new CombatConfigCodec().decode(
                parse("anchor-attribution-radius-blocks: .nan\n"), d);

        assertEquals(CombatConfig.DEFAULT_ANCHOR_RADIUS_BLOCKS, c.anchorAttributionRadiusBlocks());
    }

    @Test
    void penaltyModeIsCaseInsensitiveAndUnknownFallsBack() throws IOException {
        ConfigDiagnostics ok = new ConfigDiagnostics();
        assertEquals(PenaltyMode.DROP, new CombatConfigCodec()
                .decode(parse("penalty:\n  mode: Drop\n"), ok).penaltyMode());
        assertTrue(ok.warnings().isEmpty());

        ConfigDiagnostics bad = new ConfigDiagnostics();
        assertEquals(PenaltyMode.DROP, new CombatConfigCodec()
                .decode(parse("penalty:\n  mode: bogus\n"), bad).penaltyMode());
        assertEquals(1, bad.warnings().size());
    }

    @Test
    void malformedFileKeepsPreviousSettings(@TempDir Path dir) throws IOException {
        // #86: a syntax error on reload must not silently swap in bundled defaults.
        Path file = dir.resolve("combat.yml");
        String broken = "enabled: [unclosed\n";
        Files.writeString(file, broken);

        ManagedConfig.Loaded<CombatConfig> loaded =
                CombatConfigCodec.MANAGED.loadFrom(file, "config-version: 1\nenabled: true\n");

        assertEquals(ManagedConfig.Status.CORRUPT, loaded.status());
        assertTrue(loaded.keepPrevious(), "reload must keep the running config");
        assertEquals(broken, Files.readString(file), "the malformed file must be left untouched");
    }

    @Test
    void wrongTypeForBooleanFallsBack() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        CombatConfig c = new CombatConfigCodec().decode(parse("enabled: \"yes\"\n"), d);

        assertFalse(c.enabled());
        assertEquals(1, d.warnings().size());
    }
}
