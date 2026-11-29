package org.pvpcore.features.combat;

import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.damage.DamageSourceMock;

import static org.junit.jupiter.api.Assertions.assertFalse;

class BukkitDamageAttributionResolverTest {
    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** COMBAT2-01: an unknown/unavailable damage type must never be read as an explosion. */
    @Test
    void isExplosionDamageFailsClosedForUnknownSources() {
        assertFalse(BukkitDamageAttributionResolver.isExplosionDamage(null));

        DamageSource unknownType = new DamageSourceMock(null, null, null, null);
        assertFalse(BukkitDamageAttributionResolver.isExplosionDamage(unknownType),
                "a source with no resolvable damage type must not be treated as an explosion");

        DamageSource broken = new DamageSourceMock(null, null, null, null) {
            @Override
            public DamageType getDamageType() {
                throw new IllegalStateException("damage type registry unavailable");
            }
        };
        assertFalse(BukkitDamageAttributionResolver.isExplosionDamage(broken),
                "an unavailable damage registry must not be treated as an explosion");
    }
}
