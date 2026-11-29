package org.pvpcore.mechanic.consistentipc;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.EnderPearlMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.entity.WindChargeMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.pvpcore.PvPCorePlugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regressions for COMBAT2-04, COMBAT2-10 and I2-10. */
class InstantPearlCatchMechanicTest {
    private ServerMock server;
    private PvPCorePlugin plugin;
    private InstantPearlCatchMechanic mechanic;
    private PlayerMock player;

    @BeforeEach
    void setUp() throws Exception {
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        mechanic = new InstantPearlCatchMechanic();
        player = server.addPlayer("Thrower");
        setField("plugin", plugin);
        setField("active", true);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void crossWorldPairIsNotConsumed() throws Exception {
        CountingWorld counting = new CountingWorld();
        World other = server.addSimpleWorld("ipc-other");
        Location before = player.getLocation();
        EnderPearlMock pearl = pearl(new Location(other, 1, 64, 1));
        WindChargeMock charge = charge(new Location(counting, 1, 64, 1));
        map("activePearls").put(player.getUniqueId(), pearl);
        map("activeWindCharges").put(player.getUniqueId(), charge);

        resolve();

        assertTrue(pearl.isValid(), "cross-world pearl must survive");
        assertTrue(charge.isValid(), "cross-world charge must survive");
        assertEquals(0, counting.explosions, "no explosion for a cross-world pair");
        assertEquals(before, player.getLocation(), "no teleport for a cross-world pair");
    }

    @Test
    void deadPlayerPairIsNotConsumed() throws Exception {
        CountingWorld world = new CountingWorld();
        Location spot = new Location(world, 2, 64, 2);
        EnderPearlMock pearl = pearl(spot);
        WindChargeMock charge = charge(spot);
        Map<UUID, EnderPearl> pearls = map("activePearls");
        pearls.put(player.getUniqueId(), pearl);
        map("activeWindCharges").put(player.getUniqueId(), charge);
        player.setHealth(0);
        Location before = player.getLocation();

        resolve();

        assertTrue(pearl.isValid());
        assertTrue(charge.isValid());
        assertSame(pearl, pearls.get(player.getUniqueId()), "a dead player's pair stays queued");
        assertEquals(0, world.explosions);
        assertEquals(before, player.getLocation());
    }

    @Test
    void failedTeleportRetainsBothEntities() throws Exception {
        CountingWorld world = new CountingWorld();
        Location spot = new Location(world, 3, 64, 3);
        EnderPearlMock pearl = pearl(spot);
        WindChargeMock charge = charge(spot);
        map("activePearls").put(player.getUniqueId(), pearl);
        map("activeWindCharges").put(player.getUniqueId(), charge);
        PluginMock canceller = MockBukkit.createMockPlugin();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.HIGHEST)
            public void cancel(PlayerTeleportEvent event) {
                event.setCancelled(true);
            }
        }, canceller);
        Location before = player.getLocation();

        resolve();

        assertTrue(pearl.isValid(), "pearl must survive a failed teleport");
        assertTrue(charge.isValid(), "charge must survive a failed teleport");
        assertEquals(0, world.explosions);
        assertEquals(before, player.getLocation());
    }

    @Test
    void hitPearlDoesNotPairWithLaterCharge() throws Exception {
        CountingWorld world = new CountingWorld();
        Location spot = new Location(world, 4, 64, 4);
        EnderPearlMock pearl = pearl(spot);
        WindChargeMock charge = charge(spot);
        Map<UUID, EnderPearl> pearls = map("activePearls");
        pearls.put(player.getUniqueId(), pearl);
        Location before = player.getLocation();

        mechanic.onProjectileHit(new ProjectileHitEvent(pearl));
        assertFalse(pearls.containsKey(player.getUniqueId()), "a hit pearl leaves the pending map");

        Map<UUID, Long> packets = map("lastUseItemPacket");
        packets.put(player.getUniqueId(), System.nanoTime());
        mechanic.onProjectileLaunch(new ProjectileLaunchEvent(charge));
        assertFalse(packets.containsKey(player.getUniqueId()), "the rapid window is consumed by a launch");
        server.getScheduler().performTicks(1);

        assertTrue(pearl.isValid());
        assertTrue(charge.isValid());
        assertEquals(0, world.explosions);
        assertEquals(before, player.getLocation());
    }

    @Test
    void disableStillClearsState() throws Exception {
        Map<UUID, Long> packets = map("lastUseItemPacket");
        packets.put(player.getUniqueId(), System.nanoTime());
        map("activePearls").put(player.getUniqueId(), pearl(new Location(player.getWorld(), 5, 64, 5)));
        mechanic.disable(plugin);

        assertFalse(mechanic.isEnabled());
        assertTrue(packets.isEmpty());
        assertTrue(map("activePearls").isEmpty());
        assertTrue(map("activeWindCharges").isEmpty());
    }

    private void resolve() throws Exception {
        Method method = InstantPearlCatchMechanic.class.getDeclaredMethod("resolveIpc", Player.class);
        method.setAccessible(true);
        method.invoke(mechanic, player);
    }

    private EnderPearlMock pearl(Location location) {
        EnderPearlMock pearl = new EnderPearlMock(server, UUID.randomUUID());
        pearl.setShooter(player);
        pearl.setLocation(location);
        pearl.setTicksLived(10);
        return pearl;
    }

    private WindChargeMock charge(Location location) {
        WindChargeMock charge = new WindChargeMock(server, UUID.randomUUID());
        charge.setShooter(player);
        charge.setLocation(location);
        charge.setTicksLived(10);
        return charge;
    }

    private void setField(String name, Object value) throws Exception {
        Field field = InstantPearlCatchMechanic.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mechanic, value);
    }

    @SuppressWarnings("unchecked")
    private <T> Map<UUID, T> map(String name) throws Exception {
        Field field = InstantPearlCatchMechanic.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<UUID, T>) field.get(mechanic);
    }

    /** Loaded by MockBukkit so the mechanic has a real plugin instance, without full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override
        public void onLoad() {
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }

    /** Records createExplosion calls so a bad catch cannot silently explode across worlds. */
    private static final class CountingWorld extends WorldMock {
        int explosions;

        @Override
        public boolean createExplosion(Location location, float power, boolean setFire, boolean breakBlocks,
                                       Entity source) {
            explosions++;
            return true;
        }
    }
}
