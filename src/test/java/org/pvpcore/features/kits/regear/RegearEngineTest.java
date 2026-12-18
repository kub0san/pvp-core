package org.pvpcore.features.kits.regear;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.pvpcore.config.kits.KitsSettings;
import org.pvpcore.config.kits.KitsSettingsTestSupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegearEngineTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** #138: non-exact mode must not report success when nothing was restocked. */
    @Test
    void nonExactWithNothingToRestockIsNotApplied() {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItem(0, new ItemStack(Material.STONE));
        ItemStack[] kit = new ItemStack[41];
        kit[0] = new ItemStack(Material.DIAMOND_SWORD);
        KitsSettings settings = KitsSettingsTestSupport.of("""
                regear:
                  restore-exact-positions: false
                  whitelist:
                    - DIAMOND_SWORD
                """);

        RegearEngine.Result result = RegearEngine.apply(player, kit, settings);

        assertFalse(result.applied(), "nothing restocked must not count as applied");
        assertFalse(result.blocked());
    }

    @Test
    void nonExactRestockIsApplied() {
        PlayerMock player = server.addPlayer();
        ItemStack[] kit = new ItemStack[41];
        kit[0] = new ItemStack(Material.DIAMOND_SWORD);
        KitsSettings settings = KitsSettingsTestSupport.of("""
                regear:
                  restore-exact-positions: false
                  whitelist:
                    - DIAMOND_SWORD
                """);

        RegearEngine.Result result = RegearEngine.apply(player, kit, settings);

        assertTrue(result.applied());
        assertTrue(player.getInventory().getItem(0).getType() == Material.DIAMOND_SWORD);
    }
}
