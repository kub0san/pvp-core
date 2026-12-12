package org.pvpcore.features.practice.bot;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BotFacingTest {

    @Test
    void picksTheNearestThreatAndFallsBackToTheOwner() {
        Location bot = new Location(null, 0, 100, 0);
        Location owner = new Location(null, 5, 100, 0);
        Location crystal = new Location(null, 2, 100, 0);
        Location farTnt = new Location(null, 50, 100, 0);
        assertEquals(crystal, BotFacing.nearestThreat(bot, owner, List.of(farTnt, crystal), 6.0));
        assertEquals(owner, BotFacing.nearestThreat(bot, owner, List.of(farTnt), 6.0));
    }
}
