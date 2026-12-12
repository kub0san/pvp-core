package org.pvpcore.features.practice.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BotReactionSchedulerTest {

    @Test
    void convertsMsToTicksAndKeepsDeliveryMonotonic() {
        assertEquals(0, BotReactionScheduler.delayTicks(0));
        assertEquals(1, BotReactionScheduler.delayTicks(1));
        assertEquals(1, BotReactionScheduler.delayTicks(50));
        assertEquals(2, BotReactionScheduler.delayTicks(51));
        assertEquals(3, BotReactionScheduler.delayTicks(150));

        assertEquals(10, BotReactionScheduler.nextDeliveryTick(0, 7, 150));
        assertEquals(10, BotReactionScheduler.nextDeliveryTick(10, 8, 0));   // ping lowered: no reorder
        assertEquals(11, BotReactionScheduler.nextDeliveryTick(10, 9, 100));
    }
}
