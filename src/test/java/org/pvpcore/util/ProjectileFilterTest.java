package org.pvpcore.util;

import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins the blacklist/whitelist semantics, including the empty-set meaning. */
class ProjectileFilterTest {

    @Test
    void emptyWhitelistAcceptsNothing() {
        ProjectileFilter filter = new ProjectileFilter(true, Set.of());
        assertFalse(filter.accepts(EntityType.ARROW));
        assertTrue(filter.isEmptyWhitelist());
    }

    @Test
    void emptyBlacklistAcceptsEverything() {
        assertTrue(ProjectileFilter.ALL.accepts(EntityType.ARROW));
        assertFalse(ProjectileFilter.ALL.isEmptyWhitelist());
    }

    @Test
    void whitelistAcceptsOnlyListedTypes() {
        ProjectileFilter filter = new ProjectileFilter(true, Set.of(EntityType.ARROW));
        assertTrue(filter.accepts(EntityType.ARROW));
        assertFalse(filter.accepts(EntityType.SNOWBALL));
    }

    @Test
    void blacklistRejectsOnlyListedTypes() {
        ProjectileFilter filter = new ProjectileFilter(false, Set.of(EntityType.ARROW));
        assertFalse(filter.accepts(EntityType.ARROW));
        assertTrue(filter.accepts(EntityType.SNOWBALL));
    }

    @Test
    void copiesTheTypeSet() {
        Set<EntityType> types = new HashSet<>(Set.of(EntityType.ARROW));
        ProjectileFilter filter = new ProjectileFilter(true, types);
        types.add(EntityType.SNOWBALL);
        assertEquals(1, filter.size());
    }

    @Test
    void sameAsComparesModeAndTypes() {
        assertTrue(ProjectileFilter.ALL.sameAs(new ProjectileFilter(false, Set.of())));
        assertFalse(ProjectileFilter.ALL.sameAs(new ProjectileFilter(true, Set.of())));
        assertFalse(ProjectileFilter.ALL.sameAs(null));
    }

    @Test
    void detectsNonProjectileEntityTypes() {
        ProjectileFilter filter = ProjectileFilter.ALL;
        assertFalse(filter.containsNonProjectile(EntityType.ARROW));
        assertTrue(filter.containsNonProjectile(EntityType.ZOMBIE));
    }
}
