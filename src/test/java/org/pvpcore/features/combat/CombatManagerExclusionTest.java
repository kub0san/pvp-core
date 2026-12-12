package org.pvpcore.features.combat;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatManagerExclusionTest {

    @Test
    void vetoedParticipantsAreNeverTagged() {
        CombatConfig config = new CombatConfig(true, TimeUnit.SECONDS.toNanos(15),
                TimeUnit.SECONDS.toNanos(3), 2.0, PenaltyMode.NONE, true, true, false, 10.0, true);
        CombatManager manager = new CombatManager(config);
        UUID attacker = UUID.randomUUID();
        UUID bot = UUID.randomUUID();
        manager.setTagVeto((a, b) -> bot.equals(a) || bot.equals(b));

        manager.recordPlayerCombat(new CombatContext(bot, attacker, CombatCause.PLAYER_MELEE, Attribution.DIRECT));
        assertFalse(manager.isInCombat(attacker));
        assertFalse(manager.isInCombat(bot));

        manager.recordPlayerCombat(new CombatContext(UUID.randomUUID(), attacker, CombatCause.PLAYER_MELEE, Attribution.DIRECT));
        assertTrue(manager.isInCombat(attacker));
    }
}
