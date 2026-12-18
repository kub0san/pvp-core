package org.pvpcore.util.kits;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins selector parsing and the allow/deny matching, including lazy WorldGuard lookups. */
class LocationRulesTest {

    @Test
    void parsesWorldAndWorldRegion() {
        LocationRules.Selector world = LocationRules.Selector.parse(" World ");
        assertEquals("world", world.world());
        assertNull(world.region());

        LocationRules.Selector region = LocationRules.Selector.parse("World:Region");
        assertEquals("world", region.world());
        assertEquals("region", region.region());
    }

    @Test
    void rejectsMalformedSelectors() {
        assertThrows(IllegalArgumentException.class, () -> LocationRules.Selector.parse(""));
        assertThrows(IllegalArgumentException.class, () -> LocationRules.Selector.parse(":region"));
        assertThrows(IllegalArgumentException.class, () -> LocationRules.Selector.parse("world:"));
        assertThrows(IllegalArgumentException.class, () -> LocationRules.Selector.parse("a:b:c"));
        assertThrows(IllegalArgumentException.class, () -> LocationRules.Selector.parse("world:__global__"));
    }

    @Test
    void wholeWorldDecisionDoesNotAskForRegions() {
        Supplier<List<String>> mustNotRun = () -> {
            throw new AssertionError("WorldGuard lookup should not run for whole-world entries");
        };
        LocationRules.Rule deny = new LocationRules.Rule(false, List.of(new LocationRules.Selector("world", null)));
        assertFalse(deny.permits("world", mustNotRun));

        LocationRules.Rule allow = new LocationRules.Rule(true, List.of(new LocationRules.Selector("world", null)));
        assertTrue(allow.permits("world", mustNotRun));
    }

    @Test
    void denyRuleBlocksOnlyMatchingRegions() {
        LocationRules.Rule deny = new LocationRules.Rule(false,
                List.of(new LocationRules.Selector("world", "arena")));
        assertFalse(deny.permits("world", () -> List.of("ARENA")));
        assertTrue(deny.permits("world", () -> List.of("spawn")));
        assertTrue(deny.permits("other", () -> List.of("arena")));
    }

    @Test
    void allowRuleNeedsAMatchingRegion() {
        LocationRules.Rule allow = new LocationRules.Rule(true,
                List.of(new LocationRules.Selector("world", "arena")));
        assertTrue(allow.permits("world", () -> List.of("arena")));
        assertFalse(allow.permits("world", () -> List.of("spawn")));
        assertFalse(allow.permits("world", List::of));
    }
}
