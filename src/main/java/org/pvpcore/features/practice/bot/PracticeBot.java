package org.pvpcore.features.practice.bot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.gui.BotInventoryMapping;
import org.pvpcore.features.practice.model.BotHands;
import org.pvpcore.features.practice.model.BotSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wrapper around a {@link PracticeBotBody}. Holds the disjoint reserve plus
 * tracked shield/regen/totem state. Server thread only.
 */
public final class PracticeBot {

    /** Vanilla block-delay ticks before a raised shield blocks. */
    public static final int SHIELD_BLOCK_DELAY_TICKS = 5;

    /** Vanilla shield max use duration in ticks. */
    public static final int SHIELD_MAX_USE_TICKS = 72000;

    /** Spawn-immunity window: 2x the 10-tick kinetic contact period. */
    public static final int SPAWN_IMMUNITY_TICKS = 20;

    private final UUID uuid;
    private final PracticeBotBody body;
    private final Location spawnAnchor;
    private final AtomicBoolean respawning = new AtomicBoolean();
    private UUID lastEntityUuid;
    private ItemStack[] reserve = new ItemStack[BotInventoryMapping.RESERVE_SLOTS];
    private PracticeBotBridge bridge;
    private BotSettings settings;
    private UUID ownerId;
    private Plugin plugin;
    private long shieldDisabledUntilTick;
    private long nextRegenTick;
    private long lastDamageMs;
    private long lastRegearMs;
    private long refillGeneration;
    private long spawnedAtTick = -1;
    private long lastHurtFlashTick = -HurtFlash.HURT_WINDOW_TICKS;
    private long tickFailures;
    private boolean tickFailureLogged;

    public PracticeBot(UUID uuid, PracticeBotBody body, Location spawnAnchor) {
        this.uuid = uuid;
        this.body = body;
        this.spawnAnchor = spawnAnchor == null ? null : spawnAnchor.clone();
        // Epoch 0 would make the IDLE_3S window look elapsed at summon and forever after.
        this.lastDamageMs = System.currentTimeMillis();
    }

    /** Profile/display name truncated to 16 chars; blank/null falls back to "PracticeBot". */
    public static String displayName(String configured) {
        String text = configured == null || configured.isBlank() ? "PracticeBot" : configured;
        return text.length() <= 16 ? text : text.substring(0, 16);
    }

    public UUID uuid() { return uuid; }

    /**
     * Stable identity for an owner's bot: the same owner/slot gets the same UUID
     * on every spawn, for GUI/session bookkeeping only.
     */
    public static UUID uuidFor(UUID ownerId, int gridSlot) {
        String seed = "practice:" + ownerId + ":" + gridSlot;
        return UUID.nameUUIDFromBytes(seed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public int entityId() { return body == null ? -1 : body.entityId(); }

    /**
     * The body's own UUID, resolved live so entity recreation is followed. The
     * last non-null value is kept: a body may already be despawned when the
     * death event is handled, and the death lookup must still find this bot.
     */
    public UUID entityUuid() {
        UUID live = body == null ? null : body.entityUuid();
        if (live != null) {
            lastEntityUuid = live;
        }
        return live;
    }

    /** Last live entity UUID seen; survives a despawned body. */
    public UUID lastKnownEntityUuid() { return lastEntityUuid; }

    public UUID ownerId() { return ownerId; }

    public PracticeBotBody body() { return body; }

    /** Null-safe: null when there is no body. */
    public LivingEntity entity() { return body == null ? null : body.entity(); }

    public Location spawnAnchor() { return spawnAnchor == null ? null : spawnAnchor.clone(); }

    public void setBridge(PracticeBotBridge bridge) { this.bridge = bridge; }

    public void setSettings(BotSettings settings) {
        this.settings = settings;
        // A (re)attached settings object starts a fresh idle window.
        this.lastDamageMs = System.currentTimeMillis();
    }

    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public void setPlugin(Plugin plugin) { this.plugin = plugin; }

    /** Defensive copy of the 35-slot reserve (equipment slots are never stored here). */
    public ItemStack[] reserve() {
        ItemStack[] copy = new ItemStack[reserve.length];
        for (int i = 0; i < reserve.length; i++) {
            copy[i] = reserve[i] == null ? null : reserve[i].clone();
        }
        return copy;
    }

    /** Splits a 41-slot kit template into the reserve plus body equipment. */
    public void applyKit(ItemStack[] template41) {
        refillGeneration++;
        ItemStack[] applied = template41;
        BotHands.Layout layout = null;
        if (settings != null) {
            boolean kitHasShield = template41 != null && template41.length > BotSettings.OFFHAND_SLOT
                    && ((template41[0] != null && template41[0].getType() == Material.SHIELD)
                    || (template41[BotSettings.OFFHAND_SLOT] != null
                    && template41[BotSettings.OFFHAND_SLOT].getType() == Material.SHIELD));
            layout = settings.handLayout(kitHasShield);
            applied = BotHands.applyToTemplate(template41, layout);
        }
        reserve = BotInventoryMapping.reserveOf(applied);
        if (body != null && body.isValid()) {
            BotInventoryMapping.applyToEquipment(body.equipment(), applied);
            if (layout != null) {
                equipTotemsFromReserve(layout);
            }
        }
    }

    /**
     * Proactively equips reserve totems into the resolved totem hand(s). An explicit
     * hand overrides the authored item (displaced to the first free reserve slot);
     * AUTO resolves to no hand, so authored items win. Empty reserve: nothing changes.
     */
    private void equipTotemsFromReserve(BotHands.Layout layout) {
        if (layout.totemBothHands()) {
            equipTotemFromReserve(EquipmentSlot.HAND);
            equipTotemFromReserve(EquipmentSlot.OFF_HAND);
        } else if (layout.totemHand() != null) {
            equipTotemFromReserve(layout.totemHand());
        }
    }

    private void equipTotemFromReserve(EquipmentSlot hand) {
        if (body == null || body.equipment() == null || hand == null) {
            return;
        }
        var equipment = body.equipment();
        ItemStack held = equipment.getItem(hand);
        if (held != null && held.getType() == Material.TOTEM_OF_UNDYING) {
            return;
        }
        ItemStack totem = BotDecisions.takeTotemStack(reserve);
        if (totem == null) {
            return;
        }
        equipment.setItem(hand, totem);
        if (held != null) {
            for (int i = 0; i < reserve.length; i++) {
                if (reserve[i] == null) {
                    reserve[i] = held;
                    break;
                }
            }
        }
    }

    /** No-op: vanilla syncs equipment for a real body. */
    public void refreshEquipment() {
    }

    /** Faces the nearest threat, keeps the shield up and runs the defensive behaviors. */
    public void tick() {
        if (body == null || !body.isValid()) {
            return;
        }
        body.tickBody();
        if (!body.isValid()) {
            return;
        }
        faceNearestThreat();
        boolean desired = settings != null && settings.isAutoShield() && hasShield()
                && !isShieldStunned() && settings.handLayout(true).shieldHand() != null;
        if (desired) {
            if (bridge != null) {
                bridge.nudgeActiveItem(this);
            }
        } else if (hasActiveShield()) {
            lowerShield();
        }
        if (settings != null) {
            applyBodyProperties();
            applyRegen();
            applyKnockback();
            maybeRegear();
        }
    }

    private void faceNearestThreat() {
        Location botLocation = body.location();
        if (botLocation == null || botLocation.getWorld() == null) {
            return;
        }
        Player owner = ownerId == null ? null : Bukkit.getPlayer(ownerId);
        List<Location> threats = new ArrayList<>();
        for (Entity entity : botLocation.getWorld().getNearbyEntities(botLocation, 6, 6, 6)) {
            if (entity instanceof EnderCrystal || entity instanceof TNTPrimed) {
                threats.add(entity.getLocation());
            } else if (entity instanceof Player player) {
                // Any nearby player is a potential attacker; aim at the eyes, not the feet.
                threats.add(player.getEyeLocation());
            }
        }
        Location ownerAim = owner == null ? null : owner.getEyeLocation();
        face(BotFacing.nearestThreat(botLocation, ownerAim, threats, 6.0));
    }

    /** Faces a location through the body; extracted from {@link #faceNearestThreat()} for seam tests. */
    void face(Location threat) {
        if (threat != null && body != null) {
            body.lookAt(threat);
        }
    }

    /**
     * Pushes the gravity/invulnerable toggles to the body entity every tick, so a
     * GUI change takes effect without respawning. Invulnerable blocks ordinary
     * damage (and with it stun/totem/death); /kill bypasses it and still respawns.
     */
    private void applyBodyProperties() {
        LivingEntity entity = body.entity();
        if (entity == null) {
            return;
        }
        entity.setGravity(settings.isGravityEnabled());
        entity.setInvulnerable(settings.isInvulnerable());
    }

    private void applyRegen() {
        long now = Bukkit.getCurrentTick();
        double maxHealth = body.maxHealth();
        body.pinVanillaRegen();
        if (BotDecisions.regenDue(settings.isNaturalRegen(), body.health(),
                maxHealth, now, nextRegenTick)) {
            body.setHealth(Math.min(maxHealth, body.health() + 1));
            nextRegenTick = now + BotDecisions.REGEN_PERIOD_TICKS;
        }
    }

    private void applyKnockback() {
        var attribute = body.attribute(Attribute.KNOCKBACK_RESISTANCE);
        if (attribute != null) {
            attribute.setBaseValue(settings.isKnockbackEnabled() ? 0.0 : 1.0);
        }
    }

    private void maybeRegear() {
        long now = System.currentTimeMillis();
        if (now - lastRegearMs < 1000) {
            return;
        }
        if (BotDecisions.shouldRegear(settings.getRegearMode(), body.health(),
                settings.getRegearHealthThreshold(), now - lastDamageMs)) {
            applyKit(settings.kitContents());
            lastRegearMs = now;
        }
    }

    public long lastHurtFlashTick() { return lastHurtFlashTick; }

    public void markHurtFlash(long tick) { lastHurtFlashTick = tick; }

    /** Records damage for the IDLE_3S regear timer. */
    public void onDamaged() {
        lastDamageMs = System.currentTimeMillis();
    }

    /** Refills the popped hand after a totem pop, delayed by the configured ping (at least 1 tick; see BotDecisions). */
    public void onTotemPop(EquipmentSlot hand) {
        if (settings == null || !settings.isAutoTotem()) {
            return;
        }
        int delay = (int) BotDecisions.totemRefillDelayTicks(settings.getPingMs());
        long capturedGeneration = refillGeneration;
        Plugin owner = plugin;
        if (owner == null) {
            return;
        }
        BotHands.Layout layout = settings.handLayout(equipmentHasShield());
        if (layout.totemBothHands()) {
            Bukkit.getScheduler().runTaskLater(owner,
                    () -> refillTotem(EquipmentSlot.HAND, capturedGeneration), delay);
            Bukkit.getScheduler().runTaskLater(owner,
                    () -> refillTotem(EquipmentSlot.OFF_HAND, capturedGeneration), delay);
        } else {
            EquipmentSlot refill = BotHands.refillHand(layout, hand);
            Bukkit.getScheduler().runTaskLater(owner, () -> refillTotem(refill, capturedGeneration), delay);
        }
    }

    private boolean equipmentHasShield() {
        if (body == null || body.equipment() == null) {
            return false;
        }
        var equipment = body.equipment();
        ItemStack main = equipment.getItemInMainHand();
        ItemStack off = equipment.getItemInOffHand();
        return (main != null && main.getType() == Material.SHIELD)
                || (off != null && off.getType() == Material.SHIELD);
    }

    /**
     * Pulls one totem from the reserve into the popped hand. Vanilla already
     * consumed the popped totem from equipment, so this is the single decrement.
     */
    private boolean refillTotem(EquipmentSlot hand, long capturedGeneration) {
        if (body == null || !body.isValid() || hand == null) {
            return false;
        }
        var equipment = body.equipment();
        if (equipment == null) {
            return false;
        }
        ItemStack held = equipment.getItem(hand);
        boolean handHasTotem = held != null && held.getType() == Material.TOTEM_OF_UNDYING;
        // Re-check auto-totem here: it may have been turned off during the refill delay.
        if (!BotDecisions.shouldRefillTotem(capturedGeneration, refillGeneration, handHasTotem,
                settings != null && settings.isAutoTotem())) {
            return false;
        }
        ItemStack totem = BotDecisions.takeTotemStack(reserve);
        if (totem == null) {
            return false;
        }
        equipment.setItem(hand, totem);
        return true;
    }

    /**
     * The shield hand: OFF_HAND when the offhand holds a shield, else HAND when
     * the mainhand does, else null.
     */
    public EquipmentSlot shieldHand() {
        if (body == null || body.equipment() == null) {
            return null;
        }
        var equipment = body.equipment();
        ItemStack offhand = equipment.getItemInOffHand();
        if (offhand != null && offhand.getType() == Material.SHIELD) {
            return EquipmentSlot.OFF_HAND;
        }
        ItemStack mainhand = equipment.getItemInMainHand();
        if (mainhand != null && mainhand.getType() == Material.SHIELD) {
            return EquipmentSlot.HAND;
        }
        return null;
    }

    /** The body reports an active shield item; shared by both backends. */
    public boolean hasActiveShield() {
        return body != null && body.hasActiveShield();
    }

    /**
     * Starts use on the shield hand when the active item is not a shield.
     */
    public boolean ensureShieldActive() {
        if (body == null) {
            return false;
        }
        if (body.hasActiveShield()) {
            return true;
        }
        EquipmentSlot hand = shieldHand();
        if (hand == null || bridge == null) {
            return false;
        }
        bridge.setUsingShield(this, true);
        return true;
    }

    /** Blocking is read from the body; the tracked raise belief is gone. */
    public boolean isBlockingTracked() {
        return body != null && body.isActivelyBlocking();
    }

    /** Lowers the shield (the body owns the real active-item state now). */
    public void lowerShield() {
        if (bridge != null) {
            bridge.setUsingShield(this, false);
        }
    }

    /**
     * Kept for seam symmetry; internal bodies are never recreated. The tracked
     * raise belief is gone (blocking is read from the body), so there is
     * nothing to reset; the next tick re-raises through the bridge. The stun
     * cooldown is time-based on the bot, not the entity, so it is kept.
     * Package-private: called by the seam tests.
     */
    void onBodyRecreated() {
    }

    /**
     * Called when an axe breaks the shield: lower it and start the configured
     * cooldown. A hit while already stunned never extends the expiry.
     */
    public void onShieldStunned() {
        long now = Bukkit.getCurrentTick();
        if (now < shieldDisabledUntilTick) {
            return;
        }
        lowerShield();
        double seconds = settings == null ? 0 : settings.getShieldCooldownSeconds();
        shieldDisabledUntilTick = BotDecisions.shieldDisabledUntilTick(now, seconds);
    }

    public boolean isShieldStunned() {
        return Bukkit.getCurrentTick() < shieldDisabledUntilTick;
    }

    public long shieldDisabledUntilTick() {
        return shieldDisabledUntilTick;
    }

    public void markSpawned(long tick) {
        spawnedAtTick = tick;
    }

    /** Strictly before {@code spawnedAtTick + SPAWN_IMMUNITY_TICKS}; unmarked bots are never immune. */
    public boolean isSpawnImmune(long nowTick) {
        return spawnedAtTick >= 0 && nowTick - spawnedAtTick < SPAWN_IMMUNITY_TICKS;
    }

    /** Atomic guard: a same-tick burst of lethal damage can never spawn duplicates. */
    public boolean beginRespawn() {
        return respawning.compareAndSet(false, true);
    }

    /**
     * Records one failed tick. Returns true only for the first failure, so the
     * caller logs it once and later failures are only counted (the repo's
     * log-first-then-count pattern, see ProjectileAgeListener#fail).
     */
    public boolean recordTickFailure() {
        tickFailures++;
        if (tickFailureLogged) {
            return false;
        }
        tickFailureLogged = true;
        return true;
    }

    /** Number of failed ticks; for diagnostics and tests. */
    public long tickFailures() {
        return tickFailures;
    }

    public void finishRespawn() {
        respawning.set(false);
    }

    private boolean hasShield() {
        if (body == null || body.equipment() == null) {
            return false;
        }
        var equipment = body.equipment();
        ItemStack offhand = equipment.getItemInOffHand();
        ItemStack mainhand = equipment.getItemInMainHand();
        return (offhand != null && offhand.getType() == Material.SHIELD)
                || (mainhand != null && mainhand.getType() == Material.SHIELD);
    }

    public void destroy() {
        if (bridge != null) {
            bridge.remove(this);
        }
    }
}
