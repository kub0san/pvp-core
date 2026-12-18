package org.pvpcore.features.teleport.rtp;

import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.pvpcore.features.teleport.TeleportSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Numeric values that would otherwise silently misbehave are clamped or corrected with a warning. */
class RtpSettingsValidationTest {

    @Test
    void giantWarmupIsCappedWithWarning() {
        List<String> warnings = new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("warmup-seconds", 2_000_000_000);

        RtpSettings settings = withCapturedLog(warnings, log -> RtpSettings.from(yaml, log));

        assertEquals(TeleportSettings.MAX_DELAY_SECONDS, settings.warmupSeconds());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("warmup-seconds")), warnings.toString());
    }

    @Test
    void invertedRegionYRangeIsSwappedWithWarning() {
        List<String> warnings = new ArrayList<>();
        MemoryConfiguration section = new MemoryConfiguration();
        section.set("world", "world");
        section.set("min-y", 100);
        section.set("max-y", 50);

        RtpRegion region = withCapturedLog(warnings, log -> RtpRegion.parse("test", section, log));

        assertEquals(50, region.minY());
        assertEquals(100, region.maxY());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("min-y")), warnings.toString());
    }

    private static <T> T withCapturedLog(List<String> warnings, java.util.function.Function<Logger, T> action) {
        Logger log = Logger.getLogger(RtpSettingsValidationTest.class.getName() + "." + System.nanoTime());
        log.setUseParentHandlers(false);
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        log.addHandler(capture);
        try {
            return action.apply(log);
        } finally {
            log.removeHandler(capture);
        }
    }
}
