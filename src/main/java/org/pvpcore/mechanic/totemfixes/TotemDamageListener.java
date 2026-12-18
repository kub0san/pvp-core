package org.pvpcore.mechanic.totemfixes;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.concurrent.TimeUnit;

/**
 * Gives a just-received inventory action one server tick to reach Bukkit before a
 * potentially lethal hit is applied. Damage is re-submitted with its original Paper
 * DamageSource so vanilla still performs armor, absorption and totem handling.
 *
 * <p>This is deliberately conservative: it only activates for lethal damage, only when
 * the server has a real totem somewhere in the player's accessible inventory, and only
 * while a matching inventory packet is still awaiting its Bukkit event.</p>
 *
 * <h3>Interoperability contract (#52)</h3>
 * A held hit's cancellation outcome is re-read at {@code MONITOR}. If a later listener
 * un-cancels the event, the original hit applies on its own and the held copy is dropped
 * instead of replayed, which would otherwise deal the damage twice. The replayed amount
 * stays the raw {@code LOWEST} damage rather than the modified {@code MONITOR} damage: the
 * replay re-enters the same listener chain, so replaying already-modified damage would apply
 * those modifiers a second time. Listeners that cancel an event we already cancelled, or
 * that only act at {@code MONITOR}, cannot be told apart from our own cancel and remain a
 * documented limitation.
 */
final class TotemDamageListener implements Listener {

    private static final long PENDING_PACKET_WINDOW_NANOS = TimeUnit.MILLISECONDS.toNanos(250L);
    private static final long GRACE_TICKS = 1L;
    private static final int MAX_QUEUED_HITS = 16;
    private static final int MAX_REPLAY_ATTEMPTS = 3;

    /**
     * One held hit. The amount stays the raw damage seen at {@code LOWEST} so the replay
     * pipeline applies listener mitigation exactly once; {@code replay} is cleared at
     * {@code MONITOR} when the event ended uncancelled.
     */
    private static final class DamageSnapshot {
        private final double amount;
        private final DamageSource source;
        private boolean replay = true;

        private DamageSnapshot(double amount, DamageSource source) {
            this.amount = amount;
            this.source = source;
        }

        private double amount() {
            return amount;
        }

        private DamageSource source() {
            return source;
        }
    }

    private static final class PendingDamage {
        private final List<DamageSnapshot> hits = new ArrayList<>();
        private BukkitTask task;
        private int attempts;
    }

    private final Plugin plugin;
    private final TotemSwapTracker tracker;
    private final Map<UUID, PendingDamage> pending = new HashMap<>();
    private final Set<UUID> replaying = new HashSet<>();
    /** Held events, keyed by identity, so {@code MONITOR} can read their final outcome. */
    private final Map<EntityDamageEvent, DamageSnapshot> held = new IdentityHashMap<>();
    private final long overflowWarnIntervalNanos = TimeUnit.SECONDS.toNanos(30L);
    private long lastOverflowWarnNanos = Long.MIN_VALUE;

    TotemDamageListener(Plugin plugin, TotemSwapTracker tracker) {
        this.plugin = plugin;
        this.tracker = tracker;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return;
        }

        UUID playerId = player.getUniqueId();
        if (replaying.contains(playerId)) {
            return;
        }

        DamageSnapshot snapshot = new DamageSnapshot(event.getDamage(), event.getDamageSource());

        // Once a grace window has started, hold every additional hit for that same
        // single tick. Otherwise a second hit could kill the player before the pending
        // inventory packet gets processed.
        PendingDamage existing = pending.get(playerId);
        if (existing != null) {
            // Keep the replay queue bounded, but never let a hit land outside the guarded
            // replay path just because the queue is full. Excess hits stay cancelled.
            event.setCancelled(true);
            if (existing.hits.size() >= MAX_QUEUED_HITS) {
                long now = System.nanoTime();
                if (lastOverflowWarnNanos == Long.MIN_VALUE
                        || now - lastOverflowWarnNanos >= overflowWarnIntervalNanos) {
                    lastOverflowWarnNanos = now;
                    plugin.getLogger().log(Level.WARNING, "Anti Totem Ghost dropped hit(s): "
                            + "replay queue full (" + MAX_QUEUED_HITS + " hits), hits dropped "
                            + "while the grace window is open");
                }
                return;
            }
            existing.hits.add(snapshot);
            held.put(event, snapshot);
            return;
        }

        if (!isLethal(player, event)) {
            return;
        }

        long now = System.nanoTime();
        if (!tracker.hasRecentUnprocessedAction(playerId, now, PENDING_PACKET_WINDOW_NANOS)) {
            return;
        }

        // If the server already sees a totem in either hand, leave vanilla completely alone.
        if (hasTotemInEitherHand(player) || !hasAccessibleTotem(player)) {
            return;
        }

        event.setCancelled(true);

        PendingDamage delayed = new PendingDamage();
        delayed.hits.add(snapshot);
        held.put(event, snapshot);
        delayed.attempts = 1;
        pending.put(playerId, delayed);
        delayed.task = Bukkit.getScheduler().runTaskLater(plugin, () -> replay(player), GRACE_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamageOutcome(EntityDamageEvent event) {
        DamageSnapshot snapshot = held.remove(event);
        if (snapshot != null && !event.isCancelled()) {
            // A later listener un-cancelled the hit, so the original event applies on its
            // own. Replaying it as well would deal the damage twice (#52).
            snapshot.replay = false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        PendingDamage delayed = pending.remove(playerId);
        if (delayed != null) {
            if (delayed.task != null) {
                delayed.task.cancel();
            }
            // Flush the held lethal hit instead of dropping it, so quitting during the grace
            // window cannot escape the pending damage outcome (issue #51). The player is still
            // online during PlayerQuitEvent, so the guarded replay path applies.
            replaying.add(playerId);
            try {
                for (DamageSnapshot hit : delayed.hits) {
                    if (player.isDead()) {
                        break;
                    }
                    if (!hit.replay) {
                        continue;
                    }
                    player.damage(hit.amount(), hit.source());
                }
            } catch (Throwable failure) {
                plugin.getLogger().log(Level.SEVERE,
                        "Anti Totem Ghost could not flush delayed damage on quit for " + player.getName(), failure);
            } finally {
                replaying.remove(playerId);
            }
        }
        tracker.remove(playerId);
    }

    private void replay(Player player) {
        UUID playerId = player.getUniqueId();
        PendingDamage delayed = pending.remove(playerId);
        if (delayed == null || !player.isOnline() || player.isDead()) {
            return;
        }

        replaying.add(playerId);
        int applied = 0;
        try {
            for (DamageSnapshot hit : delayed.hits) {
                if (!player.isOnline() || player.isDead()) {
                    break;
                }
                if (!hit.replay) {
                    // The original event ended uncancelled and already applied.
                    applied++;
                    continue;
                }
                // Paper's Damageable API keeps the original damage source attribution.
                // The amount is the raw event damage captured before other event listeners,
                // allowing the ordinary damage pipeline to calculate mitigation once.
                player.damage(hit.amount(), hit.source());
                applied++;
            }
        } catch (Throwable failure) {
            plugin.getLogger().log(Level.SEVERE,
                    "Anti Totem Ghost could not replay delayed damage for " + player.getName(), failure);
        } finally {
            replaying.remove(playerId);
        }

        // A failed replay must not silently swallow hits that were already cancelled.
        // Retry only the unreplayed tail, on the next tick, and cap the attempts so a
        // permanently failing API cannot keep rescheduling forever. Hits left over after
        // the cap stay cancelled rather than being applied outside the guarded path.
        if (applied == delayed.hits.size() || !player.isOnline()) {
            return;
        }
        if (player.isDead()) {
            plugin.getLogger().log(Level.WARNING, "Anti Totem Ghost dropped "
                    + (delayed.hits.size() - applied) + " delayed hit(s) for " + player.getName()
                    + " because the player died during replay");
            return;
        }
        if (delayed.attempts >= MAX_REPLAY_ATTEMPTS) {
            plugin.getLogger().log(Level.SEVERE, "Anti Totem Ghost dropped "
                    + (delayed.hits.size() - applied) + " delayed hit(s) for " + player.getName()
                    + " after " + delayed.attempts + " replay attempts");
            return;
        }

        PendingDamage retry = new PendingDamage();
        retry.hits.addAll(delayed.hits.subList(applied, delayed.hits.size()));
        retry.attempts = delayed.attempts + 1;
        pending.put(playerId, retry);
        retry.task = Bukkit.getScheduler().runTaskLater(plugin, () -> replay(player), GRACE_TICKS);
    }

    private boolean isLethal(Player player, EntityDamageEvent event) {
        return isLethal(player.getHealth(), event.getFinalDamage());
    }

    /**
     * {@code getFinalDamage()} already includes the {@code ABSORPTION} damage modifier
     * (absorption has been consumed from it), so it is compared against health alone;
     * adding {@code getAbsorptionAmount()} would count absorption twice.
     */
    static boolean isLethal(double health, double finalDamage) {
        return finalDamage > 0.0 && health - finalDamage <= 0.0;
    }

    private boolean hasTotemInEitherHand(Player player) {
        return isTotem(player.getInventory().getItemInMainHand())
                || isTotem(player.getInventory().getItemInOffHand());
    }

    private boolean hasAccessibleTotem(Player player) {
        if (player.getInventory().contains(Material.TOTEM_OF_UNDYING)) {
            return true;
        }

        if (isTotem(player.getItemOnCursor())) {
            return true;
        }

        Inventory top = player.getOpenInventory().getTopInventory();
        return top != null && top.contains(Material.TOTEM_OF_UNDYING);
    }

    private static boolean isTotem(ItemStack item) {
        return item != null && item.getType() == Material.TOTEM_OF_UNDYING && item.getAmount() > 0;
    }

    /**
     * Flushes held hits when the mechanic is toggled off. This prevents cancelled damage
     * from being silently lost if the mechanic is disabled during its one-tick window.
     */
    void flushPending() {
        if (pending.isEmpty()) {
            return;
        }

        List<Map.Entry<UUID, PendingDamage>> entries = new ArrayList<>(pending.entrySet());
        pending.clear();

        for (Map.Entry<UUID, PendingDamage> entry : entries) {
            PendingDamage delayed = entry.getValue();
            if (delayed.task != null) {
                delayed.task.cancel();
            }

            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || player.isDead()) {
                continue;
            }

            replaying.add(entry.getKey());
            try {
                for (DamageSnapshot hit : delayed.hits) {
                    if (!player.isOnline() || player.isDead()) {
                        break;
                    }
                    if (!hit.replay) {
                        continue;
                    }
                    player.damage(hit.amount(), hit.source());
                }
            } catch (Throwable failure) {
                plugin.getLogger().log(Level.SEVERE,
                        "Anti Totem Ghost could not flush delayed damage for " + player.getName(), failure);
            } finally {
                replaying.remove(entry.getKey());
            }
        }
    }
}
