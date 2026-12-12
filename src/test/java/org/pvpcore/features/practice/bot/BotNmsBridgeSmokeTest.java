package org.pvpcore.features.practice.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class BotNmsBridgeSmokeTest {

    @Test
    void missingClassesFailClosedWithAReason() {
        BotNmsBridge bridge = new BotNmsBridge(null, name -> {
            throw new ClassNotFoundException(name);
        });
        assertFalse(bridge.resolve());
        assertFalse(bridge.isAvailable());
        assertNotNull(bridge.unavailableReason());
    }

    @Test
    void classesThatLackTheExpectedMembersAlsoFailClosed() {
        // Every lookup resolves to a real but wrong class, so member binding must fail.
        BotNmsBridge bridge = new BotNmsBridge(null, name -> String.class);
        assertFalse(bridge.resolve());
        assertNotNull(bridge.unavailableReason());
    }
}
