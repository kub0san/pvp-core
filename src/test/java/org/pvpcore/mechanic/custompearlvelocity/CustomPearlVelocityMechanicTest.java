package org.pvpcore.mechanic.custompearlvelocity;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.EnderPearlMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for COMBAT2-11: a cancelled pearl hit must not stop the configured gravity nudge. */
class CustomPearlVelocityMechanicTest {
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

    /** Regression: the velocity boost must run after NoSpread's HIGH direction snap. */
    @Test
    void launchHandlerRunsAfterDirectionSnapping() throws Exception {
        EventHandler handler = CustomPearlVelocityMechanic.class
                .getMethod("onProjectileLaunch", org.bukkit.event.entity.ProjectileLaunchEvent.class)
                .getAnnotation(EventHandler.class);
        org.junit.jupiter.api.Assertions.assertEquals(EventPriority.HIGHEST, handler.priority(),
                "pearl velocity must be applied after the NoSpread snap at HIGH");
    }

    @Test
    void cancelledHitDoesNotCancelGravityTask() throws Exception {
        CustomPearlVelocityMechanic mechanic = new CustomPearlVelocityMechanic();
        Field active = CustomPearlVelocityMechanic.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(mechanic, true);

        Field tasksField = CustomPearlVelocityMechanic.class.getDeclaredField("activeTasks");
        tasksField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, BukkitTask> tasks = (Map<UUID, BukkitTask>) tasksField.get(mechanic);

        UUID pearlId = UUID.randomUUID();
        tasks.put(pearlId, Bukkit.getScheduler().runTaskTimer(plugin, () -> { }, 1L, 1L));

        Bukkit.getPluginManager().registerEvents(mechanic, plugin);
        Bukkit.getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.HIGHEST)
            public void cancel(ProjectileHitEvent event) {
                event.setCancelled(true);
            }
        }, plugin);

        ProjectileHitEvent event = new ProjectileHitEvent(new EnderPearlMock(server, pearlId));
        Bukkit.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled(), "precondition: a HIGHEST listener cancels the hit");
        assertTrue(tasks.containsKey(pearlId),
                "a cancelled hit must not cancel the configured gravity nudge");
    }
}
