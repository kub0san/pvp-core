package org.pvpcore.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins the version comparison behind version gating and the supported range. */
class VersionSupportTest {

    @Test
    void supportedRangeIncludesTheCurrentPaperLine() {
        assertTrue(VersionSupport.isSupported("1.21.11"));
        assertTrue(VersionSupport.isSupported("1.21.11-R0.1-SNAPSHOT"));
        assertTrue(VersionSupport.isSupported("26.3"));
        assertTrue(VersionSupport.isSupported("26.4"));
        assertTrue(VersionSupport.isSupported("26.4.1"));
        assertTrue(VersionSupport.isSupported("26.4.1-R0.1-SNAPSHOT"));
    }

    @Test
    void supportedRangeRejectsVersionsOutsideTheFloorAndCeiling() {
        assertFalse(VersionSupport.isSupported("1.21.10"));
        assertFalse(VersionSupport.isSupported("26.4.2"));
        assertFalse(VersionSupport.isSupported("26.5"));
        assertFalse(VersionSupport.isSupported("unknown"));
        assertFalse(VersionSupport.isSupported(null));
    }

    @Test
    void compareOrdersByNumericSegments() {
        assertTrue(VersionSupport.compare("26.4.1", "26.4") > 0);
        assertTrue(VersionSupport.compare("26.4", "26.4.1") < 0);
        assertEquals(0, VersionSupport.compare("26.4", "26.4.0"));
        assertEquals(0, VersionSupport.compare("26.4.1", "26.4.1-pre-2"));
        assertTrue(VersionSupport.compare("1.21.11", "26.4") < 0);
    }

    @Test
    void comparesSegmentsNumericallyNotLexically() {
        assertTrue(VersionSupport.compare("26.10", "26.4") > 0);
        assertTrue(VersionSupport.compare("26.2", "26.10") < 0);
        assertEquals(0, VersionSupport.compare("26.2", "26.2.0"));
        assertEquals(1, VersionSupport.compare("26.4.1", "26.4"));
    }

    @Test
    void ignoresSuffixesAndMissingSegments() {
        assertEquals(0, VersionSupport.compare("1.21.11-R0.1-SNAPSHOT", "1.21.11"));
        assertEquals(0, VersionSupport.compare("26.2", "26.2.0.0"));
    }

    @Test
    void saturatesOverflowingSegmentsInsteadOfFailing() {
        assertTrue(VersionSupport.compare("999999999999", "26.4") > 0);
        assertTrue(VersionSupport.compare("1.21.11", "999999999999") < 0);
    }
}
