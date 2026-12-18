package org.pvpcore.mechanic.nospread;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.pvpcore.util.ProjectileFilter;

import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** #98: an explicitly empty entities list must keep the ProjectileFilter contract. */
class NoSpreadMechanicFilterTest {

    private final Logger logger = Logger.getLogger("nospread-test");

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private static YamlConfiguration config(String mode, List<String> entities) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("mechanics.nospread.mode", mode);
        if (entities != null) {
            yaml.set("mechanics.nospread.entities", entities);
        }
        return yaml;
    }

    @Test
    void emptyBlacklistAffectsEveryProjectile() {
        ProjectileFilter filter = NoSpreadMechanic.filterFrom(config("blacklist", List.of()), logger);
        assertTrue(filter.accepts(EntityType.ARROW));
        assertTrue(filter.accepts(EntityType.SNOWBALL));
    }

    @Test
    void emptyWhitelistAffectsNothing() {
        ProjectileFilter filter = NoSpreadMechanic.filterFrom(config("whitelist", List.of()), logger);
        assertFalse(filter.accepts(EntityType.ARROW));
        assertFalse(filter.accepts(EntityType.SNOWBALL));
    }

    @Test
    void listedTypesRespectTheMode() {
        ProjectileFilter blacklist =
                NoSpreadMechanic.filterFrom(config("blacklist", List.of("ARROW")), logger);
        assertFalse(blacklist.accepts(EntityType.ARROW));
        assertTrue(blacklist.accepts(EntityType.SNOWBALL));

        ProjectileFilter whitelist =
                NoSpreadMechanic.filterFrom(config("whitelist", List.of("ARROW")), logger);
        assertTrue(whitelist.accepts(EntityType.ARROW));
        assertFalse(whitelist.accepts(EntityType.SNOWBALL));
    }
}
