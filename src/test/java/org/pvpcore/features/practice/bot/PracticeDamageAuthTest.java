package org.pvpcore.features.practice.bot;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeDamageAuthTest {

    @Test
    void ownerAttributedDamageAllowed() {
        UUID owner = UUID.randomUUID();
        assertTrue(PracticeDamageAuth.isDamageAllowed(owner, owner, null, false, false, false));
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, UUID.randomUUID(), null, false, false, false));
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, null, null, false, false, false));
    }

    @Test
    void explosiveAndBlockExplosionNeedBoundsNotJustCause() {
        UUID owner = UUID.randomUUID();
        assertTrue(PracticeDamageAuth.isDamageAllowed(owner, null, owner, true, false, false)); // own crystal/TNT in bounds
        assertTrue(PracticeDamageAuth.isDamageAllowed(owner, null, null, false, true, false));  // anchor BLOCK_EXPLOSION in bounds
        assertFalse(PracticeDamageAuth.isDamageAllowed(null, null, null, false, false, false));
    }

    @Test
    void explosiveNeedsTheSessionOwnerAndBounds() {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, null, stranger, true, false, false),
                "another player's explosive must not damage session entities");
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, null, null, true, false, false),
                "an unattributed explosive must not damage session entities");
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, null, owner, false, false, false),
                "the owner's explosive outside the bounds is still denied");
    }

    @Test
    void tntMinecartEntityExplosionIsAllowedInBoundsOnly() {
        UUID owner = UUID.randomUUID();
        // A TNT minecart has no player source; the cause+bounds test is what admits it.
        assertTrue(PracticeDamageAuth.isDamageAllowed(owner, null, null, false, false, true));
        assertFalse(PracticeDamageAuth.isDamageAllowed(owner, null, null, false, false, false),
                "an entity explosion outside the bounds is denied");
    }

    @Test
    void inLocalRangeBoundaries() {
        assertTrue(PracticeDamageAuth.inLocalRange(32.0, 32.0));   // equal
        assertTrue(PracticeDamageAuth.inLocalRange(0.0, 32.0));    // within
        assertFalse(PracticeDamageAuth.inLocalRange(32.001, 32.0)); // just over
        assertFalse(PracticeDamageAuth.inLocalRange(0.0, -1.0));   // negative max
    }
}
