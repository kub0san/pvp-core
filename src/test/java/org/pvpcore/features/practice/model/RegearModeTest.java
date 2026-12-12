package org.pvpcore.features.practice.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RegearModeTest {

    @Test
    void parsesCaseInsensitivelyWithFallback() {
        assertEquals(RegearMode.ON_DEATH, RegearMode.parse("on-death", RegearMode.OFF));
        assertEquals(RegearMode.IDLE_3S, RegearMode.parse("IDLE_3S", RegearMode.OFF));
        assertEquals(RegearMode.THRESHOLD, RegearMode.parse("threshold", RegearMode.OFF));
        assertEquals(RegearMode.OFF, RegearMode.parse("nonsense", RegearMode.OFF));
        assertEquals(RegearMode.OFF, RegearMode.parse(null, RegearMode.OFF));
    }
}
