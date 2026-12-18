package org.pvpcore.commands.core;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Permission matrix for the /pvp-core subcommand router (issues #44/#58).
 *
 * <p>Verifies that admin/staff subcommands are gated, that public subcommands
 * stay reachable, and that an op (holding every node, both unified and legacy)
 * satisfies the gate. Denial uses a plain player who holds no nodes.</p>
 */
class PvpcorePermissionsTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void adminSubcommandsDeniedWithoutGrant() {
        Player player = server.addPlayer("Plain");
        for (String sub : new String[]{"kitdata", "savepublickit", "purgeitem", "perplayerkit", "kitroom",
                "heal", "repair"}) {
            assertFalse(PvpcorePermissions.granted(sub, player), sub + " must be denied without a grant");
        }
    }

    @Test
    void opSatisfiesAdminGate() {
        Player op = server.addPlayer("Op");
        op.setOp(true);
        for (String sub : new String[]{"kitdata", "savepublickit", "purgeitem", "inspectkit", "tphere", "setspawn",
                "heal", "repair"}) {
            assertTrue(PvpcorePermissions.granted(sub, op), sub + " must be allowed for op");
        }
    }

    @Test
    void opGatedTeleportDeniedWithoutGrant() {
        Player player = server.addPlayer("Player");
        assertFalse(PvpcorePermissions.granted("tphere", player));
        assertFalse(PvpcorePermissions.granted("setspawn", player));
    }

    @Test
    void legacyHealAndRepairNodesAreAccepted() {
        Player player = server.addPlayer("Legacy");
        var plugin = MockBukkit.createMockPlugin();
        player.addAttachment(plugin, "perplayerkit.heal", true);
        player.addAttachment(plugin, "perplayerkit.repair", true);
        assertTrue(PvpcorePermissions.granted("heal", player));
        assertTrue(PvpcorePermissions.granted("repair", player));
    }

    @Test
    void publicSubcommandsAreAlwaysGranted() {
        Player player = server.addPlayer("Player");
        for (String sub : new String[]{"help", "kit", "ec", "publickit", "list"}) {
            assertNull(PvpcorePermissions.required(sub), sub + " must be public (no required node)");
            assertTrue(PvpcorePermissions.granted(sub, player), sub + " must be reachable");
        }
    }

    @Test
    void transferKitsMatchesThePlayerDefaultLegacyCommand() {
        Player player = server.addPlayer("Player");
        assertNull(PvpcorePermissions.required("transferkits"));
        assertTrue(PvpcorePermissions.granted("transferkits", player));
    }

    @Test
    void teleportPlayerNodesArePublicByDefault() {
        Player player = server.addPlayer("Player");
        for (String sub : new String[]{"tpa", "back", "spawn", "rtp"}) {
            assertTrue(PvpcorePermissions.granted(sub, player), sub + " must be reachable by default");
        }
    }

    @Test
    void unknownSubcommandIsPublic() {
        Player player = server.addPlayer("Player");
        assertNull(PvpcorePermissions.required("doesnotexist"));
        assertTrue(PvpcorePermissions.granted("doesnotexist", player));
    }
}