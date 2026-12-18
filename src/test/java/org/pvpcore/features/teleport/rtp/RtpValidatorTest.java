package org.pvpcore.features.teleport.rtp;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pooled spots are revalidated in full (blocks and external verifiers) before being handed out. */
class RtpValidatorTest {

    private ServerMock server;
    private World world;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.createWorld(new WorldCreator("rtp-validator"));
        world.getBlockAt(0, 63, 0).setType(Material.STONE);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void isSafeRejectsWhenAnExternalVerifierDisallows() {
        RtpValidator rejecting = new RtpValidator(Set.of(), Set.of(), List.of(location -> false));

        assertFalse(rejecting.isSafe(world, 0, 64, 0),
                "a spot inside a now-forbidden region must not be handed out");
    }

    @Test
    void isSafeAcceptsAStandableSpotWhenVerifiersAllow() {
        RtpValidator allowing = new RtpValidator(Set.of(), Set.of(), List.of(location -> true));

        assertTrue(allowing.isSafe(world, 0, 64, 0));
    }

    @Test
    void isSafeRejectsWhenTheGroundIsGone() {
        world.getBlockAt(0, 63, 0).setType(Material.AIR);
        RtpValidator allowing = new RtpValidator(Set.of(), Set.of(), List.of(location -> true));

        assertFalse(allowing.isSafe(world, 0, 64, 0));
    }
}
