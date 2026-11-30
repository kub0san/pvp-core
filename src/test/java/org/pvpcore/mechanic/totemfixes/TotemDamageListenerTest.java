package org.pvpcore.mechanic.totemfixes;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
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

    /** MockBukkit's damage() is unimplemented, so the third call stands in for a mid-replay failure. */
    private static final class FlakyPlayer extends PlayerMock {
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
            if (alwaysFail || damageCalls == 3) {
                throw new IllegalStateException("replay unavailable");
            }
        }
    }
}
