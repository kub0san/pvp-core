package org.pvpcore.features.practice.bot;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NmsServerPlayerGateTest {

    @Test
    void supportsOnlyVerifiedRange() {
        assertTrue(NmsServerPlayerGate.supportsServer("26.3"));
        assertTrue(NmsServerPlayerGate.supportsServer("26.4"));
        assertTrue(NmsServerPlayerGate.supportsServer("26.4.1"));
        assertFalse(NmsServerPlayerGate.supportsServer("1.21.11"));
        assertFalse(NmsServerPlayerGate.supportsServer("26.2"));
        assertFalse(NmsServerPlayerGate.supportsServer("26.5"));
        assertFalse(NmsServerPlayerGate.supportsServer("unknown"));
        assertFalse(NmsServerPlayerGate.supportsServer(null));
    }

    @Test
    void statusUnderMockBukkitIsIneligibleWithTheComposedReason() {
        MockBukkit.mock();
        try {
            NmsServerPlayerGate.Status status = NmsServerPlayerGate.status();
            assertFalse(status.eligible());
            assertNotNull(status.unavailableDetail());
            assertTrue(status.unavailableDetail().startsWith("ServerPlayer backend unavailable on"),
                    () -> status.unavailableDetail());
        } finally {
            MockBukkit.unmock();
        }
    }

    @Test
    void resolverFailureIsContainedAndReported() {
        NmsServerPlayerGate.Status status = NmsServerPlayerGate.status("26.3", () -> {
            throw new ExceptionInInitializerError("boom");
        });

        assertFalse(status.eligible());
        assertTrue(status.unavailableDetail().contains("resolver failed"),
                () -> status.unavailableDetail());
        assertTrue(status.unavailableDetail().contains("ExceptionInInitializerError"),
                () -> status.unavailableDetail());
    }

    @Test
    void missingHandlesAreReportedAsIneligible() {
        NmsServerPlayerGate.Status status = NmsServerPlayerGate.status("26.4",
                () -> new ServerPlayerAccess.Availability(false, "missing handle 'ServerPlayer#ctor'"));

        assertFalse(status.eligible());
        assertTrue(status.unavailableDetail().contains("missing handle 'ServerPlayer#ctor'"),
                () -> status.unavailableDetail());
    }

    @Test
    void resolverIsNotInvokedOutsideTheVerifiedRange() {
        AtomicInteger calls = new AtomicInteger();
        NmsServerPlayerGate.Status status = NmsServerPlayerGate.status("1.21.11", () -> {
            calls.incrementAndGet();
            return new ServerPlayerAccess.Availability(true, "");
        });

        assertFalse(status.eligible());
        assertEquals(0, calls.get(), "the version check runs before the resolver");
        assertTrue(status.unavailableDetail().contains("outside 26.3-26.4.1"),
                () -> status.unavailableDetail());
    }

    @Test
    void eligibleResolverProducesAnEligibleStatus() {
        NmsServerPlayerGate.Status status = NmsServerPlayerGate.status("26.3",
                () -> new ServerPlayerAccess.Availability(true, ""));

        assertTrue(status.eligible());
        assertTrue(status.unavailableDetail().contains("handles resolved"),
                () -> status.unavailableDetail());
    }
}
