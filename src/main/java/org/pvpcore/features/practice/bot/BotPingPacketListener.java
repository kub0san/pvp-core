package org.pvpcore.features.practice.bot;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.PracticeManager;
import org.pvpcore.features.practice.model.PracticeSession;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Delays cosmetic packets about the bot to its owner by the simulated ping.
 * Only registered when PacketEvents is enabled; every path is fail-closed.
 *
 * <p>Never retains the event's ByteBuf: the typed wrapper values are read during
 * the event and a fresh wrapper is constructed for the delayed send. Delivery is
 * monotonic per owner and silent sends stop the re-send from being delayed again.</p>
 */
public final class BotPingPacketListener extends PacketListenerAbstract {

    private final PracticeManager manager;
    private final Map<UUID, Long> lastTargetTick = new ConcurrentHashMap<>();
    private final Map<UUID, PingBacklog> pendingByOwner = new ConcurrentHashMap<>();

    public BotPingPacketListener(PracticeManager manager) {
        super(PacketListenerPriority.NORMAL);
        this.manager = manager;
    }

    /** Loaded only when PacketEvents is present. */
    public static Object start(PracticeManager manager) {
        BotPingPacketListener listener = new BotPingPacketListener(manager);
        PacketEvents.getAPI().getEventManager().registerListener(listener);
        return listener;
    }

    public static void stop(Object listener) {
        if (listener instanceof BotPingPacketListener ping) {
            PacketEvents.getAPI().getEventManager().unregisterListener(ping);
        }
    }

    /** Forgets a session's ordering state when it ends. */
    public void clearOwner(UUID ownerId) {
        lastTargetTick.remove(ownerId);
        pendingByOwner.remove(ownerId);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled() || event.getUser() == null) {
            return;
        }
        User user = event.getUser();
        UUID ownerId = user.getUUID();
        if (ownerId == null) {
            return;
        }
        PracticeSession session = manager.session(ownerId);
        // Capture the bot once: it can despawn between reads on the packet thread.
        PracticeBot bot = session == null ? null : session.bot();
        if (bot == null) {
            return;
        }
        int botId = bot.entityId();
        Runnable resend = capture(event, user, ownerId, botId);
        if (resend == null) {
            return;
        }
        // The backlog instance belongs to this session; a stale resend after a
        // restart releases this instance, never the new session's counter.
        PingBacklog backlog = pendingByOwner.computeIfAbsent(ownerId, ignored -> new PingBacklog());
        if (!backlog.tryReserve()) {
            event.setCancelled(true); // at cap: drop, never deliver out of order
            return;
        }
        event.setCancelled(true);
        long now = Bukkit.getCurrentTick();
        long target = BotReactionScheduler.nextDeliveryTick(
                lastTargetTick.getOrDefault(ownerId, 0L), now, session.settings().getPingMs());
        lastTargetTick.put(ownerId, target);
        Plugin plugin = manager.plugin();
        long delay = Math.max(0, target - now);
        Runnable delivery = () -> {
            try {
                resend.run();
            } finally {
                backlog.release();
            }
        };
        try {
            if (delay == 0) {
                Bukkit.getScheduler().runTask(plugin, delivery);
            } else {
                Bukkit.getScheduler().runTaskLater(plugin, delivery, delay);
            }
        } catch (RuntimeException failure) {
            backlog.release();
            lastTargetTick.remove(ownerId, target);
            event.setCancelled(false);
            throw failure;
        }
    }

    private Runnable capture(PacketSendEvent event, User user, UUID ownerId, int botId) {
        var type = event.getPacketType();
        if (type == PacketType.Play.Server.ENTITY_VELOCITY) {
            WrapperPlayServerEntityVelocity wrapper = new WrapperPlayServerEntityVelocity(event);
            if (wrapper.getEntityId() != botId) return null;
            var velocity = wrapper.getVelocity();
            return () -> deliver(user, ownerId, botId, new WrapperPlayServerEntityVelocity(botId, velocity));
        }
        if (type == PacketType.Play.Server.ENTITY_EQUIPMENT) {
            WrapperPlayServerEntityEquipment wrapper = new WrapperPlayServerEntityEquipment(event);
            if (wrapper.getEntityId() != botId) return null;
            var equipment = wrapper.getEquipment();
            return () -> deliver(user, ownerId, botId, new WrapperPlayServerEntityEquipment(botId, equipment));
        }
        if (type == PacketType.Play.Server.ENTITY_METADATA) {
            WrapperPlayServerEntityMetadata wrapper = new WrapperPlayServerEntityMetadata(event);
            if (wrapper.getEntityId() != botId) return null;
            var metadata = wrapper.getEntityMetadata();
            return () -> deliver(user, ownerId, botId, new WrapperPlayServerEntityMetadata(botId, metadata));
        }
        if (type == PacketType.Play.Server.ENTITY_STATUS) {
            WrapperPlayServerEntityStatus wrapper = new WrapperPlayServerEntityStatus(event);
            if (wrapper.getEntityId() != botId) return null;
            int status = wrapper.getStatus();
            return () -> deliver(user, ownerId, botId, new WrapperPlayServerEntityStatus(botId, status));
        }
        if (type == PacketType.Play.Server.ENTITY_ANIMATION) {
            WrapperPlayServerEntityAnimation wrapper = new WrapperPlayServerEntityAnimation(event);
            if (wrapper.getEntityId() != botId) return null;
            var animation = wrapper.getType();
            return () -> deliver(user, ownerId, botId, new WrapperPlayServerEntityAnimation(botId, animation));
        }
        return null;
    }

    private void deliver(User user, UUID ownerId, int botId, Object packet) {
        PracticeSession session = manager.session(ownerId);
        PracticeBot bot = session == null ? null : session.bot();
        if (bot == null || bot.entityId() != botId) {
            return; // despawned or respawned: drop the stale packet
        }
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner == null || !owner.isOnline()) {
            return;
        }
        try {
            user.sendPacketSilently(packet);
        } catch (Throwable ignored) {
            // A disconnected owner must never break packet processing.
        }
    }
}
