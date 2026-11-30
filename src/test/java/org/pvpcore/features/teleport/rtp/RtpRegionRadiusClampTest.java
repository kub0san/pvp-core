package org.pvpcore.features.teleport.rtp;

import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtpRegionRadiusClampTest {
    @Test
    void configuredAboveCapIsHardClampedAndWarns() {
        List<String> warnings = new ArrayList<>();

        RtpRegion region = parse(100, 40_000, warnings);

        assertEquals(100, region.minRadius());
        assertEquals(30_000, region.maxRadius());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("30000")), warnings.toString());
    }

    @Test
    void minAboveCapIsHardClamped() {
        List<String> warnings = new ArrayList<>();

        RtpRegion region = parse(40_000, 0, warnings);

        assertEquals(30_000, region.minRadius());
        assertEquals(0, region.maxRadius());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("30000")), warnings.toString());
    }

    @Test
    void negativeRadiiStillClampToZero() {
        RtpRegion region = parse(-5, -10, List.of());

        assertEquals(0, region.minRadius());
        assertEquals(0, region.maxRadius());
    }

    @Test
    void minGreaterThanMaxStillWarnsAndResetsMin() {
        List<String> warnings = new ArrayList<>();

        RtpRegion region = parse(100, 50, warnings);

        assertEquals(0, region.minRadius());
        assertEquals(50, region.maxRadius());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("min-radius must be smaller")),
                warnings.toString());
    }

    private static RtpRegion parse(int min, int max, List<String> warnings) {
        MemoryConfiguration section = new MemoryConfiguration();
        section.set("world", "world");
        section.set("min-radius", min);
        section.set("max-radius", max);

        Logger log = Logger.getLogger(RtpRegionRadiusClampTest.class.getName());
        log.setUseParentHandlers(false);
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        log.addHandler(capture);
        try {
            return RtpRegion.parse("test", section, log);
        } finally {
            log.removeHandler(capture);
        }
    }
}
