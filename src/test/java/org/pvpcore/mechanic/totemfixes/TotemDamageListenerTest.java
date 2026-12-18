package org.pvpcore.mechanic.totemfixes;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for COMBAT2-14: overflow and failed replays must not bypass the grace window. */
class TotemDamageListenerTest {
    private ServerMock server;
    private TotemSwapTracker tracker;
    private PluginMock plugin;
    private FlakyPlayer player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        tracker = new TotemSwapTracker();
        player = new FlakyPlayer(server);
        server.addPlayer(player);
        player.setHealth(1.0);
        player.setAbsorptionAmount(0.0);
        player.getInventory().setItem(5, new ItemStack(Material.TOTEM_OF_UNDYING));
        Bukkit.getPluginManager().registerEvents(new TotemDamageListener(plugin, tracker), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void overflowHitsAreCancelledAndFailedReplayRetriesOnlyTheBoundedTail() {
        tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
        DamageSource source = DamageSource.builder(DamageType.GENERIC).build();
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING && record.getMessage().contains("queue full")) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger logger = plugin.getLogger();
        logger.addHandler(handler);
        try {
            // One hit starts the grace window, fifteen fill the bounded replay queue and
            // four more would previously pass through as uncancelled lethal damage.
            for (int i = 0; i < 20; i++) {
                EntityDamageEvent event = new EntityDamageEvent(player,
                        EntityDamageEvent.DamageCause.CUSTOM, source, 100.0);
                Bukkit.getPluginManager().callEvent(event);
                assertTrue(event.isCancelled(), "hit " + i + " must not land before the pending packet");
            }

            server.getScheduler().performTicks(8);
            assertEquals(17, player.damageCalls,
                    "the third replay call fails after two hits were applied, so only the 14 unapplied"
                            + " tail hits must be retried (a from-zero replay would make 19 calls)");

            // A second burst in quick succession must not log another warning.
            tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
            for (int i = 0; i < 20; i++) {
                EntityDamageEvent event = new EntityDamageEvent(player,
                        EntityDamageEvent.DamageCause.CUSTOM, source, 100.0);
                Bukkit.getPluginManager().callEvent(event);
                assertTrue(event.isCancelled(), "second burst hit " + i + " must stay cancelled");
            }

            assertEquals(1, warnings.size(),
                    () -> "expected exactly one rate-limited overflow warning, got " + warnings);
            assertTrue(warnings.get(0).contains("hits dropped"),
                    () -> "warning must name dropped hits, got " + warnings.get(0));
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    void permanentlyFailingReplayStopsAfterThreeAttemptsAndDropsTheHit() {
        tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
        DamageSource source = DamageSource.builder(DamageType.GENERIC).build();
        player.failEveryDamageCall();

        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.CUSTOM, source, 100.0);
        Bukkit.getPluginManager().callEvent(event);

        server.getScheduler().performTicks(20);
        assertEquals(3, player.damageCalls,
                "every replay attempt fails on its only hit, so no more than three attempts may run");
        server.getScheduler().performTicks(20);
        assertEquals(3, player.damageCalls, "a hit dropped after the cap must not be retried again");
    }

    @Test
    void lethalityComparesFinalDamageAgainstHealthOnly() {
        // getFinalDamage() already has absorption consumed from it: health - finalDamage.
        assertTrue(TotemDamageListener.isLethal(1.0, 2.0), "1 health vs 2 final damage is lethal");
        assertTrue(TotemDamageListener.isLethal(20.0, 20.0), "exactly lethal at zero health");
        assertFalse(TotemDamageListener.isLethal(1.0, 0.5), "1 health survives half a heart");
        assertFalse(TotemDamageListener.isLethal(20.0, 19.0), "1 health left is not lethal");
        assertFalse(TotemDamageListener.isLethal(20.0, 0.0), "no damage is never lethal");
    }

    @Test
    void absorptionDoesNotMakeLethalHitNonLethal() {
        // getFinalDamage() (2.0) already accounts for absorption, so health 1 minus 2 is
        // lethal even though absorption would cover it in a naive health+absorption check.
        player.setAbsorptionAmount(4.0);
        tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
        DamageSource source = DamageSource.builder(DamageType.GENERIC).build();

        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.CUSTOM, source, 2.0);
        Bukkit.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled(), "hit lethal after absorption must be deferred for the pending packet");
        server.getScheduler().performTicks(8);
        assertEquals(1, player.damageCalls, "deferred hit must be replayed once");
    }

    @Test
    void uncancelledHitIsNotReplayed() {
        // A later listener overrides the grace cancel. The original event then applies,
        // so replaying the held copy would deal the same hit twice (#52).
        Bukkit.getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.HIGHEST)
            public void onDamage(EntityDamageEvent event) {
                event.setCancelled(false);
            }
        }, plugin);

        tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
        DamageSource source = DamageSource.builder(DamageType.GENERIC).build();
        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.CUSTOM, source, 100.0);
        Bukkit.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled(), "the later listener un-cancelled the hit");
        server.getScheduler().performTicks(8);
        assertEquals(0, player.damageCalls,
                "an un-cancelled hit already applies, so the grace replay must be dropped");
    }

    @Test
    void laterMitigationIsAppliedOnceBecauseReplayKeepsTheRawAmount() {
        // The replay re-enters this listener chain. Replaying the already-mitigated
        // MONITOR damage would halve it a second time, so the raw amount is kept.
        Bukkit.getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.NORMAL)
            public void onDamage(EntityDamageEvent event) {
                event.setDamage(event.getDamage() * 0.5);
            }
        }, plugin);

        tracker.packetReceived(player.getUniqueId(), TotemSwapTracker.Action.HOTBAR_CHANGE);
        DamageSource source = DamageSource.builder(DamageType.GENERIC).build();
        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.CUSTOM, source, 100.0);
        Bukkit.getPluginManager().callEvent(event);

        assertEquals(50.0, event.getDamage(), "the later listener mitigated the original event");
        assertTrue(event.isCancelled(), "the hit is still deferred");
        server.getScheduler().performTicks(8);
        assertEquals(List.of(100.0), player.damageAmounts,
                "the replay must start from the raw amount so the listener mitigates it exactly once");
    }

    /** MockBukkit's damage() is unimplemented, so the third call stands in for a mid-replay failure. */
    private static final class FlakyPlayer extends PlayerMock {
        private final List<Double> damageAmounts = new ArrayList<>();
        private int damageCalls;
        private boolean alwaysFail;

        private FlakyPlayer(ServerMock server) {
            super(server, "TotemTest");
        }

        private void failEveryDamageCall() {
            alwaysFail = true;
        }

        @Override
        public void damage(double amount, DamageSource source) {
            damageCalls++;
            damageAmounts.add(amount);
            if (alwaysFail || damageCalls == 3) {
                throw new IllegalStateException("replay unavailable");
            }
        }
    }
}
