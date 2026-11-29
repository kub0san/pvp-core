package org.pvpcore.features.combat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;

class CombatManagerTest {
    private ServerMock server;
    private CombatManager manager;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        CombatConfig config = new CombatConfig(true, 15_000_000_000L, 3_000_000_000L,
                2.0, PenaltyMode.NONE, true, true, false, 10.0, true);
        manager = new CombatManager(config);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** SEC2-10: a confidently attributed hit with no victim must not tag the attacker. */
    @Test
    void recordPlayerCombatIgnoresNullVictim() {
        UUID attacker = server.addPlayer().getUniqueId();

        manager.recordPlayerCombat(new CombatContext(
                null, attacker, CombatCause.PLAYER_MELEE, Attribution.DIRECT));

        assertFalse(manager.isInCombat(attacker), "a missing victim must not create a session");
    }
}
