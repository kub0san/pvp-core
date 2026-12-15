package org.pvpcore.mechanic.consistentipc;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.core.CoreConfig;
import org.pvpcore.mechanic.Mechanic;
import org.pvpcore.mechanic.PacketEventsGate;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Fixes the vanilla inconsistencies with Instant Pearl Catches (IPC) using PacketEvents.
 *
 * <p>Vanilla pearl catches are inconsistent because of two issues:</p>
 * <ul>
 *   <li><b>Early Hits:</b> If a pearl hits a wind charge before tick 5, the catch results in
 *       a weak, useless 1.5-block "hop". (Fixed via {@link ProjectileHitEvent}).</li>
 *   <li><b>Tick-Order Dependency:</b> If a pearl and wind charge are thrown on the exact
 *       same tick, the server may process them in the wrong order, causing the pearl to miss.</li>
 * </ul>
 *
 * <p>This mechanic uses PacketEvents to monitor incoming {@code USE_ITEM} packets on the network
 * thread. If it detects a player rapidly clicking to throw both items in the same tick, it flags
 * the launch and manually resolves the collision on the next tick. This mimics the
 * {@code EntityTickListMixin} from the InstantPearlCatch mod.</p>
 */
public final class InstantPearlCatchMechanic implements Mechanic, Listener {

    private static final int MIN_CATCH_TICKS = 5;
    private static final long IPC_WINDOW_NANOS = 50_000_000L; // 50ms (1 tick)
    /** Wind-charge burst radius and knockback multiplier (WindCharge: RADIUS 1.2F, Optional.of(1.22F)). */
    private static final double BURST_RADIUS = 1.2;
    private static final double BURST_KNOCKBACK_MULTIPLIER = 1.22;

    private PvPCorePlugin plugin;
    private volatile boolean active;

    // Tracks the exact nanoTime of the last USE_ITEM packet per player (Network Thread)
    private final Map<UUID, Long> lastUseItemPacket = new ConcurrentHashMap<>();
    // Tracks active projectiles awaiting manual collision resolution (Main Thread)
    private final Map<UUID, WindCharge> activeWindCharges = new ConcurrentHashMap<>();
    private final Map<UUID, EnderPearl> activePearls = new ConcurrentHashMap<>();
    // Tracks whether an IPC check is already pending for a player (to avoid recursive scheduling)
    private final Map<UUID, Boolean> pendingIpcCheck = new ConcurrentHashMap<>();

    private PacketListenerAbstract packetListener;

    @Override
    public String id() {
        return "consistentipc";
    }

    @Override
    public String displayName() {
        return "Consistent IPC";
    }

    @Override
    public String description() {
        return "Uses PacketEvents to ensure 100% consistent Instant Pearl Catches.";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }


    @Override
    public boolean isEnabled() {
        return active;
    }

    @Override
    public boolean requiresPacketEvents() {
        return true;
    }

    @Override
    public boolean enable(PvPCorePlugin plugin) {
        if (active) {
            return true;
        }
        this.plugin = plugin;

        try {
            Bukkit.getPluginManager().registerEvents(this, plugin);

            packetListener = new PacketListenerAbstract(PacketListenerPriority.MONITOR) {
                @Override
                public void onPacketReceive(PacketReceiveEvent event) {
                    if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
                        if (event.getUser() != null && event.getUser().getUUID() != null) {
                            lastUseItemPacket.put(event.getUser().getUUID(), System.nanoTime());
                        }
                    }
                }
            };
            PacketEvents.getAPI().getEventManager().registerListener(packetListener);

            active = true;
            plugin.getLogger().info("Consistent IPC enabled: network-level tick-order tracking active.");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Consistent IPC could not start", t);
            rollback();
            return false;
        }
    }

    @Override
    public void disable(PvPCorePlugin plugin) {
        if (!active) return;
        active = false;

        HandlerList.unregisterAll(this);

        if (packetListener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Consistent IPC could not unregister packet listener", t);
            }
            packetListener = null;
        }

        lastUseItemPacket.clear();
        activeWindCharges.clear();
        activePearls.clear();
        plugin.getLogger().info("Consistent IPC disabled.");
    }

    @Override
    public String statusNote() {
        return active ? "network tick tracking active" : null;
    }

    // ------------------------------------------------------------------
    // 1. Early Hit Prevention (ProjectileMixin equivalent)
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!active) return;

        // A projectile that hit something is spent and must not pair with a later throw.
        if (event.getEntity().getShooter() instanceof Player shooter) {
            UUID uuid = shooter.getUniqueId();
            if (event.getEntity() instanceof EnderPearl pearl && activePearls.get(uuid) == pearl) {
                activePearls.remove(uuid);
            } else if (event.getEntity() instanceof WindCharge charge && activeWindCharges.get(uuid) == charge) {
                activeWindCharges.remove(uuid);
            }
        }

        if (event.getEntity() instanceof EnderPearl pearl && event.getHitEntity() instanceof WindCharge) {
            if (pearl.getTicksLived() < MIN_CATCH_TICKS) {
                event.setCancelled(true);
                if (CoreConfig.isDebug(plugin)) {
                    plugin.getLogger().info("[debug] Blocked early IPC on tick " + pearl.getTicksLived());
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. Tick-Order Resolution (EntityTickListMixin equivalent)
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!active || !(event.getEntity().getShooter() instanceof Player player)) {
            return;
        }

        UUID uuid = player.getUniqueId();
        Long packetTime = lastUseItemPacket.get(uuid);

        // If the packet was sent in the last tick (50ms), we know this is a rapid IPC attempt.
        boolean isRapidThrow = packetTime != null && (System.nanoTime() - packetTime) <= IPC_WINDOW_NANOS;
        if (isRapidThrow) {
            lastUseItemPacket.remove(uuid); // consume it; a later throw needs a fresh packet
        }

        if (event.getEntity() instanceof WindCharge windCharge) {
            activeWindCharges.put(uuid, windCharge);
            if (isRapidThrow) {
                scheduleIpcCheck(player);
            }
        } else if (event.getEntity() instanceof EnderPearl pearl) {
            activePearls.put(uuid, pearl);
            if (isRapidThrow) {
                scheduleIpcCheck(player);
            }
        }
    }

    private void scheduleIpcCheck(Player player) {
        UUID uuid = player.getUniqueId();
        // Only schedule if a check is not already pending for this player
        if (pendingIpcCheck.putIfAbsent(uuid, true) != null) {
            return; // already pending
        }
        Bukkit.getScheduler().runTask(plugin, () -> resolveIpc(player));
    }

    private void resolveIpc(Player player) {
        UUID uuid = player.getUniqueId();
        // Clear pending check flag so future throws can be tracked
        pendingIpcCheck.remove(uuid);
        if (!active || !player.isOnline() || !player.isAlive()) return;

        EnderPearl pearl = activePearls.get(uuid);
        WindCharge charge = activeWindCharges.get(uuid);

        // distanceSquared is meaningless across worlds, so never compare such a pair.
        if (pearl != null && charge != null && pearl.isValid() && charge.isValid()
                && pearl.getWorld().equals(charge.getWorld())) {
            if (player.isSleeping()) {
                // Vanilla pearls cannot teleport a sleeping owner; leave the pair alone.
                return;
            }

            if (pearl.getTicksLived() < MIN_CATCH_TICKS) {
                // Too young to catch yet: keep the pair and re-check at the eligibility
                // boundary instead of discarding the forced catch (issue #47).
                scheduleIpcCheck(player);
                return;
            }

            // Check if they are overlapping (the "Already Inside" bug fix)
            BoundingBox chargeBox = charge.getBoundingBox().expand(0.3);

            if (chargeBox.overlaps(pearl.getBoundingBox()) ||
                    pearl.getLocation().distanceSquared(charge.getLocation()) < 2.0) {

                activePearls.remove(uuid);
                activeWindCharges.remove(uuid);
                forceCatch(player, pearl, charge);
                return;
            }
        }

        // Pair no longer eligible (flew apart, invalid, or crossed worlds): drop the stale
        // state, but never evict a newer projectile that replaced this one in the map.
        if (pearl != null && activePearls.get(uuid) == pearl) {
            activePearls.remove(uuid);
        }
        if (charge != null && activeWindCharges.get(uuid) == charge) {
            activeWindCharges.remove(uuid);
        }
    }

    /**
     * Completes the catch early.
     *
     * <p>Deliberate deviations from a vanilla pearl teleport: no 5.0 ender-pearl
     * fall damage is dealt, and the destination is the pearl's current position
     * (Bukkit does not expose the {@code oldPosition} vanilla uses), while the
     * player's own view rotation is preserved instead of adopting the pearl's.</p>
     */
    private void forceCatch(Player player, EnderPearl pearl, WindCharge charge) {
        // By using ENDER_PEARL, we trigger your LegacyPearlsMechanic to restore momentum.
        Location destination = pearl.getLocation().clone();
        destination.setYaw(player.getLocation().getYaw());
        destination.setPitch(player.getLocation().getPitch());
        // Only consume the entities once the teleport is known to have succeeded.
        if (!player.teleport(destination, PlayerTeleportEvent.TeleportCause.ENDER_PEARL)) {
            return;
        }

        applyWindBurst(pearl.getLocation());
        charge.remove();
        pearl.remove();

        if (CoreConfig.isDebug(plugin)) {
            plugin.getLogger().info("[debug] Forced IPC catch for " + player.getName());
        }
    }

    /**
     * Knockback-only wind-charge burst. Vanilla wind charges deal no entity damage
     * ({@code SimpleExplosionDamageCalculator} with {@code damagesEntities=false}); a
     * Bukkit {@code createExplosion} would damage the player standing at the burst
     * centre, so the push is reproduced by hand.
     */
    private void applyWindBurst(Location center) {
        for (org.bukkit.entity.Entity nearby : center.getWorld().getNearbyEntities(center, BURST_RADIUS, BURST_RADIUS, BURST_RADIUS)) {
            if (!(nearby instanceof LivingEntity living)) {
                continue;
            }
            double resistance = living.getAttribute(Attribute.EXPLOSION_KNOCKBACK_RESISTANCE) != null
                    ? living.getAttribute(Attribute.EXPLOSION_KNOCKBACK_RESISTANCE).getValue()
                    : 0.0;
            Vector push = burstPush(living.getEyeLocation().toVector(), center.toVector(), resistance);
            if (push.lengthSquared() > 0.0) {
                living.setVelocity(living.getVelocity().add(push));
            }
        }
    }

    /**
     * Vanilla explosion push for one entity: direction away from the centre scaled by
     * {@code (1 - distance/radius) * knockbackMultiplier * (1 - resistance)}. Occlusion
     * (vanilla's exposure ray) is not modelled; there is no Bukkit API for it.
     */
    static Vector burstPush(Vector entityEye, Vector center, double knockbackResistance) {
        double dist = entityEye.distance(center) / BURST_RADIUS;
        if (dist > 1.0) {
            return new Vector();
        }
        Vector direction = entityEye.clone().subtract(center);
        if (direction.lengthSquared() < 1.0E-7) {
            return new Vector();
        }
        direction.normalize();
        double power = (1.0 - dist) * BURST_KNOCKBACK_MULTIPLIER * Math.max(0.0, 1.0 - knockbackResistance);
        return direction.multiply(power);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastUseItemPacket.remove(uuid);
        activeWindCharges.remove(uuid);
        activePearls.remove(uuid);
    }

    private void rollback() {
        active = false;
        try {
            HandlerList.unregisterAll(this);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Consistent IPC could not unregister Bukkit listeners", t);
        }
        if (packetListener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Consistent IPC could not unregister packet listener", t);
            }
            packetListener = null;
        }
    }
}