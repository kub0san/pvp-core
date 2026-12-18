package org.pvpcore.features.practice.bot;

import io.papermc.paper.entity.LookAnchor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.UUID;

/**
 * {@link PracticeBotBody} over a CraftPlayer backed by the internal
 * {@code ServerPlayer}. The Bukkit-facing surface is the {@link LivingEntity}
 * the CraftPlayer already is.
 *
 * <p>Lifecycle: the body tracks a dying and a removed state. During the death
 * window the identity getters ({@link #entityId()}, {@link #entityUuid()},
 * {@link #location()}, {@link #health()}, {@link #maxHealth()},
 * {@link #equipment()}) may still read the corpse, because death-event lookup
 * needs the last UUID; every mutator ({@link #setHealth}, {@link #attribute},
 * {@link #lookAt}, {@link #startUsing}, {@link #stopUsing},
 * {@link #pinVanillaRegen}, {@link #tickBody}) refuses once the body is dying
 * or removed. {@link #isValid()} is false in both states.</p>
 *
 * <p>The body owns the manual tick: {@link #tickBody()} advances the real
 * player through {@link ServerPlayerAccess#doTick}, refreshes the equipment and
 * active-item state, and keeps vanilla regen pinned. It never drives the
 * connection tick.</p>
 *
 * <p>Server thread only.</p>
 */
public final class ServerPlayerBotBody implements PracticeBotBody {

    private final Object craftPlayer;
    // Held for the lifetime of the body so the transport pair stays reachable;
    // remove() closes the connection and the bridge owns the rest of teardown.
    private final Object silentConnection;
    private final Object silentListener;
    private final ServerPlayerAccess access;
    private final Plugin plugin;
    private final Object chunkTicketHandle;
    private Runnable removalAction;
    private Object serverPlayerHandle;
    private boolean chunkTicketReleased;
    private boolean dying;
    private boolean removed;

    public ServerPlayerBotBody(Object craftPlayer, Object silentConnection, Object silentListener,
            ServerPlayerAccess access, Plugin plugin, Object chunkTicketHandle) {
        this.craftPlayer = craftPlayer;
        this.silentConnection = silentConnection;
        this.silentListener = silentListener;
        this.access = Objects.requireNonNull(access, "access");
        this.plugin = plugin;
        this.chunkTicketHandle = chunkTicketHandle;
    }

    /** False once dying or removed. */
    private boolean isActive() {
        return !dying && !removed;
    }

    @Override
    public LivingEntity entity() {
        return craftPlayer instanceof LivingEntity living ? living : null;
    }

    @Override
    public int entityId() {
        LivingEntity live = entity();
        return live == null ? -1 : live.getEntityId();
    }

    @Override
    public UUID entityUuid() {
        LivingEntity live = entity();
        return live == null ? null : live.getUniqueId();
    }

    @Override
    public Location location() {
        LivingEntity live = entity();
        return live == null ? null : live.getLocation();
    }

    /** False once the body is dying or removed, even while the corpse entity still exists. */
    @Override
    public boolean isValid() {
        LivingEntity live = entity();
        return isActive() && live != null && live.isValid();
    }

    @Override
    public EntityEquipment equipment() {
        LivingEntity live = entity();
        return live == null ? null : live.getEquipment();
    }

    @Override
    public double health() {
        LivingEntity live = entity();
        return live == null ? 0 : live.getHealth();
    }

    @Override
    public void setHealth(double health) {
        if (!isActive()) {
            return;
        }
        LivingEntity live = entity();
        if (live != null) {
            live.setHealth(health);
        }
    }

    @Override
    public double maxHealth() {
        LivingEntity live = entity();
        return live == null ? 0 : live.getMaxHealth();
    }

    /** Null once dying or removed, so attribute writers on the bot become no-ops. */
    @Override
    public AttributeInstance attribute(Attribute attribute) {
        if (!isActive()) {
            return null;
        }
        LivingEntity live = entity();
        return live == null ? null : live.getAttribute(attribute);
    }

    @Override
    public void lookAt(Location target) {
        if (!isActive()) {
            return;
        }
        LivingEntity live = entity();
        if (live == null || target == null) {
            return;
        }
        // lookAt updates body yaw, pitch and head yaw together; setRotation leaves
        // yHeadRot stale, which the vanilla shield angle reads.
        live.lookAt(target.getX(), target.getY(), target.getZ(), LookAnchor.EYES);
    }

    @Override
    public void startUsing(EquipmentSlot slot) {
        if (!isActive()) {
            return;
        }
        LivingEntity live = entity();
        if (live != null && slot != null) {
            live.startUsingItem(slot);
        }
    }

    @Override
    public void stopUsing() {
        if (!isActive()) {
            return;
        }
        LivingEntity live = entity();
        if (live != null) {
            live.clearActiveItem();
        }
    }

    @Override
    public void pinVanillaRegen() {
        if (!isActive()) {
            return;
        }
        if (entity() instanceof Player player) {
            PracticeBotBody.pinFood(player);
        }
    }

    /** False on the corpse: the inherited default would read a dead active item. */
    @Override
    public boolean hasActiveShield() {
        return isActive() && PracticeBotBody.super.hasActiveShield();
    }

    /** Advances the real player one tick and keeps vanilla regen pinned. */
    @Override
    public void tickBody() {
        if (!isValid()) {
            return;
        }
        Object handle = serverPlayerHandle();
        access.doTick(handle);
        // The full ServerPlayer living tick already runs equipment detection and
        // active-item advancement. Calling refreshEquipmentAndActiveItem here as well
        // measured 2 shield-time decrements per tick on the live 26.3 server, so it is
        // deliberately not called after a full doTick (plan Evidence fact 7 fallback).
        pinVanillaRegen();
    }

    private Object serverPlayerHandle() {
        if (serverPlayerHandle == null) {
            serverPlayerHandle = access.serverPlayerHandle(craftPlayer);
        }
        return serverPlayerHandle;
    }

    @Override
    public void hideFrom(Player viewer) {
        LivingEntity live = entity();
        if (plugin != null && viewer != null && live != null) {
            viewer.hideEntity(plugin, live);
        }
    }

    @Override
    public void showTo(Player viewer) {
        LivingEntity live = entity();
        if (plugin != null && viewer != null && live != null) {
            viewer.showEntity(plugin, live);
        }
    }

    /**
     * Idempotent. Clears the active item, runs the bridge-supplied removal
     * (corpse delay lives there), then always closes the transport and
     * releases the chunk ticket, even when the removal action throws.
     */
    @Override
    public void remove() {
        if (removed) {
            return;
        }
        removed = true;
        LivingEntity live = entity();
        try {
            if (live != null) {
                live.clearActiveItem();
            }
        } catch (RuntimeException ignored) {
            // best-effort: teardown below must still run
        } finally {
            try {
                Runnable action = removalAction;
                if (action != null) {
                    action.run();
                } else if (plugin != null) {
                    plugin.getLogger().warning("practice: ServerPlayer bot removed without a bridge "
                            + "removal action; transport and chunk ticket are torn down here");
                }
            } finally {
                closeTransport();
                releaseChunkTicket();
            }
        }
    }

    /** The bridge installs its corpse-aware removal here before the body escapes. */
    public void setRemovalAction(Runnable removalAction) {
        this.removalAction = removalAction;
    }

    /** Marks the body as dying: no more ticks or mutations, and {@link #isValid()} turns false. */
    public void markDying() {
        this.dying = true;
    }

    public boolean isDying() {
        return dying;
    }

    private void closeTransport() {
        if (silentConnection instanceof SilentConnection connection) {
            connection.closeSilently();
        }
    }

    /** Releases the anchor chunk's plugin ticket; a failed release stays retryable. */
    public void releaseChunkTicket() {
        if (chunkTicketReleased) {
            return;
        }
        if (plugin == null || !(chunkTicketHandle instanceof Chunk chunk)) {
            chunkTicketReleased = true;
            return;
        }
        try {
            chunk.removePluginChunkTicket(plugin);
            chunkTicketReleased = true;
        } catch (RuntimeException failure) {
            plugin.getLogger().warning("practice: could not release the bot chunk ticket: " + failure);
        }
    }
}
