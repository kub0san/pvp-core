package org.pvpcore.config.teleport;

import org.junit.jupiter.api.Test;
import org.pvpcore.config.managed.ConfigDiagnostics;
import org.pvpcore.config.managed.ConfigDocumentIO;
import org.pvpcore.features.teleport.TeleportSettings;
import org.spongepowered.configurate.ConfigurationNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class TeleportConfigCodecTest {

    private static final TeleportConfigCodec CODEC = new TeleportConfigCodec();

    private static ConfigurationNode parse(String yaml) throws IOException {
        return ConfigDocumentIO.parseText(yaml);
    }

    private static String template() throws IOException {
        try (InputStream in = TeleportConfigCodecTest.class.getResourceAsStream("/teleport/config.yml")) {
            assertNotNull(in, "teleport/config.yml is not on the test classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void defaultsFromTemplateMatchCurrentBehaviour() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse(template()), d);

        // The template ships enabled: false, and the old parser defaulted to false as well.
        assertFalse(s.enabled());
        assertEquals(120, s.requestExpirySeconds());
        assertEquals(5, s.requestCooldownSeconds());
        assertEquals(3, s.warmupSeconds());
        assertTrue(s.cancelWarmupOnMove());
        assertEquals(5, s.cooldownSeconds());
        assertFalse(s.respectBedAndAnchor());
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }

    @Test
    void expiryZeroClampsToOneWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("requests:\n  expiry-seconds: 0\n"), d);

        assertEquals(1, s.requestExpirySeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("requests.expiry-seconds")),
                d.warnings().toString());
    }

    @Test
    void negativeCooldownClampsToZeroWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("requests:\n  cooldown-seconds: -5\n"), d);

        assertEquals(0, s.requestCooldownSeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("requests.cooldown-seconds")));
    }

    @Test
    void warmupStringFallsBackToDefaultWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("warmup:\n  seconds: abc\n"), d);

        assertEquals(3, s.warmupSeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("warmup.seconds")));
    }

    @Test
    void fractionalWarmupFallsBackToDefaultWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("warmup:\n  seconds: 2.5\n"), d);

        assertEquals(3, s.warmupSeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("warmup.seconds")));
    }

    @Test
    void hugeWarmupClampsToTheMaximumWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("warmup:\n  seconds: 2000000000\n"), d);

        assertEquals(TeleportSettings.MAX_DELAY_SECONDS, s.warmupSeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("warmup.seconds")),
                d.warnings().toString());
    }

    @Test
    void hugeCooldownClampsToTheMaximumWithWarning() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("cooldown:\n  seconds: 2000000000\n"), d);

        assertEquals(TeleportSettings.MAX_DELAY_SECONDS, s.cooldownSeconds());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("cooldown.seconds")),
                d.warnings().toString());
    }

    @Test
    void respectBedWrongTypeFallsBackToFalse() throws IOException {        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse("respawn:\n  respect-bed-and-anchor: maybe\n"), d);

        assertFalse(s.respectBedAndAnchor());
        assertTrue(d.warnings().stream().anyMatch(w -> w.startsWith("respawn.respect-bed-and-anchor")));
    }

    @Test
    void missingKeysUseDefaultsWithoutWarnings() throws IOException {
        ConfigDiagnostics d = new ConfigDiagnostics();
        TeleportSettings s = CODEC.decode(parse(""), d);

        assertFalse(s.enabled());
        assertEquals(120, s.requestExpirySeconds());
        assertEquals(5, s.requestCooldownSeconds());
        assertEquals(3, s.warmupSeconds());
        assertTrue(s.cancelWarmupOnMove());
        assertEquals(5, s.cooldownSeconds());
        assertFalse(s.respectBedAndAnchor());
        assertTrue(d.warnings().isEmpty(), d.warnings().toString());
    }
}
