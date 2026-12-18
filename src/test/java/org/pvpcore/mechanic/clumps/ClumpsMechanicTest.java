package org.pvpcore.mechanic.clumps;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Merging must respect ExperienceOrb count, or the merged XP is multiplied. */
class ClumpsMechanicTest {

    private ServerMock server;
    private ClumpsMechanic mechanic;
    private World world;

    @BeforeEach
    void setUp() throws Exception {
        server = MockBukkit.mock();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        mechanic = new ClumpsMechanic();
        world = server.addSimpleWorld("clumps");
        setField("plugin", plugin);
        setField("active", true);
        setField("debug", false);
        setField("mergeRadius", 8.0);
        setField("instantCollectRadius", 1.5);
        setField("enableInstantCollect", false);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void mergeAccountsForExistingOrbCount() {
        ExperienceOrb target = spawnOrb(3, 2);
        ExperienceOrb incoming = spawnOrb(5, 1);

        EntitySpawnEvent event = new EntitySpawnEvent(incoming);
        mechanic.onOrbSpawn(event);

        assertTrue(event.isCancelled(), "merged orb must not spawn");
        assertEquals(11, target.getExperience(), "3*2 + 5 must be represented once");
        assertEquals(1, target.getCount(), "the merged orb collapses to a single value");
    }

    @Test
    void overflowKeepsTheTotalXp() {
        ExperienceOrb target = spawnOrb(32760, 2); // 65520 represented
        ExperienceOrb incoming = spawnOrb(5, 1);

        EntitySpawnEvent event = new EntitySpawnEvent(incoming);
        mechanic.onOrbSpawn(event);

        assertEquals(Short.MAX_VALUE, target.getExperience());
        assertEquals(1, target.getCount());
        assertEquals(32758, incoming.getExperience(), "65525 - 32767 must stay in the new orb");
        assertEquals(1, incoming.getCount());
    }

    @Test
    void nearbyPlayerStillInstantlyCollects() throws Exception {
        setField("enableInstantCollect", true);
        Player player = server.addPlayer();
        player.teleport(new Location(world, 0, 64, 0));

        ExperienceOrb orb = spawnOrb(5, 1);
        EntitySpawnEvent event = new EntitySpawnEvent(orb);
        mechanic.onOrbSpawn(event);

        assertTrue(event.isCancelled(), "a nearby player must still collect the orb");
        assertEquals(5, player.getTotalExperience(), "the orb's XP must reach the player");
    }

    @Test
    void creativePlayerDoesNotInstantlyCollect() throws Exception {
        setField("enableInstantCollect", true);
        Player player = server.addPlayer();
        player.setGameMode(org.bukkit.GameMode.CREATIVE);
        player.teleport(new Location(world, 0, 64, 0));

        ExperienceOrb orb = spawnOrb(5, 1);
        EntitySpawnEvent event = new EntitySpawnEvent(orb);
        mechanic.onOrbSpawn(event);

        assertFalse(event.isCancelled(), "creative players must not drive instant collect/Mending");
        assertEquals(0, player.getTotalExperience(), "no XP may be granted to a creative player");
    }

    private ExperienceOrb spawnOrb(int value, int count) {
        ExperienceOrb orb = world.spawn(new Location(world, 0, 64, 0), ExperienceOrb.class);
        orb.setExperience(value);
        orb.setCount(count);
        return orb;
    }

    private void setField(String name, Object value) throws Exception {
        Field field = ClumpsMechanic.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mechanic, value);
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
}
