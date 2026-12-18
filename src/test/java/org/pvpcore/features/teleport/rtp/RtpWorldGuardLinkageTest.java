package org.pvpcore.features.teleport.rtp;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.block.BlockMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for issue #144: a runtime linkage error against the WorldGuard API must refuse
 * RTP spots (fail closed) instead of letting the search fail open or hang until timeout.
 */
class RtpWorldGuardLinkageTest {

    private ServerMock server;
    private PluginMock plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** WorldMock's BlockMock.isPassable() is unimplemented, so use the material's air check. */
    private static final class PassableWorld extends WorldMock {
        PassableWorld(WorldCreator creator) {
            super(creator);
        }

        @Override
        public CompletableFuture<Chunk> getChunkAtAsync(int x, int z, boolean gen) {
            return CompletableFuture.completedFuture(getChunkAt(x, z));
        }

        @Override
        public BlockMock getBlockAt(int x, int y, int z) {
            Material type = super.getBlockAt(x, y, z).getType();
            return new BlockMock(type, new Location(this, x, y, z)) {
                @Override
                public boolean isPassable() {
                    return type.isAir();
                }

                @Override
                public boolean isLiquid() {
                    return false;
                }
            };
        }
    }

    @Test
    void worldGuardVerifierDeniesSpotWhenApiLinkageFails() {
        World world = server.createWorld(new WorldCreator("wg-linkage"));
        WorldGuardRegionVerifier verifier = new WorldGuardRegionVerifier();

        // WorldGuard is not on the test classpath, so allows() hits a NoClassDefFoundError,
        // which is a LinkageError. It must be treated as "not allowed", never escape.
        assertFalse(verifier.allows(new Location(world, 0.5, 101, 0.5)),
                "a linkage error against the WorldGuard API must refuse the spot");
    }

    @Test
    void moduleInstallsDenyAllVerifierWhenWorldGuardLinkageFails() {
        World world = server.createWorld(new WorldCreator("wg-module"));
        Logger logger = Logger.getLogger("rtp-worldguard-linkage-test");
        RtpSettings avoidanceOn = new RtpSettings(true, "r", 0, 0, 3, 1, 0, 1, 3,
                false, false, 0, 900, 10, Set.of(), Set.of(), true, Map.of());
        RtpSettings avoidanceOff = new RtpSettings(true, "r", 0, 0, 3, 1, 0, 1, 3,
                false, false, 0, 900, 10, Set.of(), Set.of(), false, Map.of());

        List<LocationVerifier> fallback = RtpModule.buildVerifiers(avoidanceOn, true, logger, () -> {
            throw new NoClassDefFoundError("com/sk89q/worldguard/WorldGuard");
        });
        assertEquals(1, fallback.size(),
                "avoidance on plus a WorldGuard linkage failure must install a verifier");
        assertFalse(fallback.get(0).allows(new Location(world, 0.5, 101, 0.5)),
                "the verifier installed after a linkage failure must deny every spot");

        LocationVerifier real = location -> true;
        List<LocationVerifier> installed = RtpModule.buildVerifiers(avoidanceOn, true, logger, () -> real);
        assertEquals(1, installed.size());
        assertSame(real, installed.get(0));

        assertTrue(RtpModule.buildVerifiers(avoidanceOff, true, logger, () -> {
            throw new NoClassDefFoundError("com/sk89q/worldguard/WorldGuard");
        }).isEmpty(), "avoidance off must not install a verifier");
        assertTrue(RtpModule.buildVerifiers(avoidanceOn, false, logger, () -> {
            throw new NoClassDefFoundError("com/sk89q/worldguard/WorldGuard");
        }).isEmpty(), "WorldGuard not enabled must not install a verifier");
    }

    @Test
    void locatorKeepsSearchingWhenVerifierThrowsLinkageError() throws Exception {
        PassableWorld world = new PassableWorld(new WorldCreator("rtp-linkage"));
        server.addWorld(world);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                world.getBlockAt(x, 100, z).setType(Material.STONE);
                world.getBlockAt(x, 101, z).setType(Material.AIR);
                world.getBlockAt(x, 102, z).setType(Material.AIR);
            }
        }
        RtpRegion region = new RtpRegion("linkage", world.getName(), RtpRegion.Shape.CIRCLE,
                false, 0, 0, 1, 2, RtpRegion.Vertical.SURFACE,
                Integer.MIN_VALUE, Integer.MAX_VALUE, "");
        RtpSettings settings = new RtpSettings(true, "linkage", 0, 0, 3, 1, 0, 1, 3,
                false, false, 0, 900, 10, Set.of(), Set.of(), false, Map.of("linkage", region));
        LocationVerifier failing = location -> {
            throw new NoSuchMethodError("com.sk89q.worldguard.WorldGuard.getRegionContainer()");
        };
        RtpValidator validator = new RtpValidator(Set.of(), Set.of(), List.of(failing));
        RtpLocator locator = new RtpLocator(plugin, settings, validator);

        CompletableFuture<RtpSpot> future = locator.find(region);

        // Search continuations are deferred to the next main-thread tick (#210), so pump the
        // scheduler while the search runs instead of expecting synchronous completion.
        for (int tick = 0; tick < 200 && !future.isDone(); tick++) {
            server.getScheduler().performTicks(1);
        }

        assertNull(future.get(2, TimeUnit.SECONDS),
                "a LinkageError from a verifier must not escape or burn the search timeout");
    }
}
