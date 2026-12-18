package org.pvpcore.features.teleport.rtp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RtpBackoffTest {

    @Test
    void backoffGrowsExponentiallyAndIsCapped() {
        assertEquals(10_000L, RtpService.backoffMillis(1));
        assertEquals(20_000L, RtpService.backoffMillis(2));
        assertEquals(40_000L, RtpService.backoffMillis(3));
        assertEquals(300_000L, RtpService.backoffMillis(6));
        assertEquals(300_000L, RtpService.backoffMillis(100));
    }
}
