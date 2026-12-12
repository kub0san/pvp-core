package org.pvpcore.features.practice.bot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.gui.BotInventoryMapping;
import org.pvpcore.features.practice.model.BotSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wrapper around the NMS fake player. The NMS handle stays an {@code Object};
 * every NMS access goes through {@link BotNmsBridge}. Server thread only.
 */
public final class PracticeBot {

    private final UUID uuid;
    private final int entityId;
    private final Player bukkit;
    private final Location spawnAnchor;
    private final AtomicBoolean respawning = new AtomicBoolean();
    private Object handle;
    private BotNmsBridge bridge;
    private BotSettings settings;
    private UUID ownerId;
    private Plugin plugin;
    private long stunnedUntilTick;
    private long lastDamageMs;
    private long lastRegearMs;

    public PracticeBot(UUID uuid, int entityId, Player bukkit, Location spawnAnchor) {
        this.uuid = uuid;
        this.entityId = entityId;
        this.bukkit = bukkit;
        this.spawnAnchor = spawnAnchor == null ? null : spawnAnchor.clone();
    }

    public UUID uuid() { return uuid; }

    /**
     * Stable identity for an owner's bot: the same owner/slot gets the same UUID
     * on every spawn, so auth plugins and player-list bookkeeping see one player,
     * not a new one each time.
     */
    public static UUID uuidFor(UUID ownerId, int gridSlot) {
        String seed = "practice:" + ownerId + ":" + gridSlot;
        return UUID.nameUUIDFromBytes(seed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public int entityId() { return entityId; }

    public Player bukkit() { return bukkit; }

    public Location spawnAnchor() { return spawnAnchor == null ? null : spawnAnchor.clone(); }

    /** The NMS {@code ServerPlayer}; typed as Object so no NMS type leaks out. */
    public Object handle() { return handle; }

    public void setHandle(Object handle) { this.handle = handle; }

    public void setBridge(BotNmsBridge bridge) { this.bridge = bridge; }

    public void setSettings(BotSettings settings) { this.settings = settings; }

    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    public void setPlugin(Plugin plugin) { this.plugin = plugin; }

    /** Faces the nearest threat, keeps the shield up and runs the defensive behaviors. */
    public void tick() {
        if (bukkit == null || !bukkit.isValid() || bridge == null || !bridge.isAvailable()) {
            return;
        }
        faceNearestThreat();
        boolean stunned = Bukkit.getCurrentTick() < stunnedUntilTick;
        boolean shield = settings != null && settings.isAutoShield() && hasShield();
        bridge.setUsingShield(this, shield && !stunned);
        if (settings != null) {
            applyRegen();
            applyKnockback();
            maybeRegear();
        }
    }

    private void faceNearestThreat() {
        Location botLocation = bukkit.getLocation();
        Player owner = ownerId == null ? null : Bukkit.getPlayer(ownerId);
        List<Location> explosives = new ArrayList<>();
        for (Entity entity : botLocation.getWorld().getNearbyEntities(botLocation, 6, 6, 6)) {
            if (entity instanceof EnderCrystal || entity instanceof TNTPrimed) {
                explosives.add(entity.getLocation());
            }
        }
        Location threat = BotFacing.nearestThreat(botLocation,
                owner == null ? null : owner.getLocation(), explosives, 6.0);
        if (threat != null) {
            double dx = threat.getX() - botLocation.getX();
            double dz = threat.getZ() - botLocation.getZ();
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            bukkit.setRotation(yaw, 0f);
            bridge.setHeadRotation(this, yaw);
        }
    }

    private void applyRegen() {
        int food = BotDecisions.foodLevel(settings.isNaturalRegen());
        bukkit.setFoodLevel(food);
        bukkit.setSaturation(settings.isNaturalRegen() ? 20f : 0f);
    }

    private void applyKnockback() {
        var attribute = bukkit.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (attribute != null) {
            attribute.setBaseValue(settings.isKnockbackEnabled() ? 0.0 : 1.0);
        }
    }

    private void maybeRegear() {
        long now = System.currentTimeMillis();
        if (now - lastRegearMs < 1000) {
            return;
        }
        if (BotDecisions.shouldRegear(settings.getRegearMode(), bukkit.getHealth(),
                settings.getRegearHealthThreshold(), now - lastDamageMs)) {
            BotInventoryMapping.applyKit(bukkit.getInventory(), settings.kitContents());
            lastRegearMs = now;
        }
    }

    /** Records damage for the IDLE_3S regear timer. */
    public void onDamaged() {
        lastDamageMs = System.currentTimeMillis();
    }

    /** Refills a totem after a pop, delayed by the configured ping. */
    public void onTotemPop() {
        if (settings == null || !settings.isAutoTotem()) {
            return;
        }
        int delay = (int) BotReactionScheduler.delayTicks(settings.getPingMs());
        if (delay <= 0) {
            refillTotem();
            return;
        }
        Plugin owner = plugin;
        if (owner != null) {
            Bukkit.getScheduler().runTaskLater(owner, this::refillTotem, delay);
        }
    }

    private void refillTotem() {
        if (bukkit == null || !bukkit.isValid()) {
            return;
        }
        PlayerInventory inventory = bukkit.getInventory();
        int source = BotDecisions.totemSourceSlot(inventory);
        if (source == BotDecisions.NO_TOTEM) {
            return;
        }
        ItemStack stack = inventory.getItem(source);
        if (stack == null || stack.getType() != Material.TOTEM_OF_UNDYING) {
            return;
        }
        ItemStack one = stack.clone();
        one.setAmount(1);
        if (BotDecisions.totemGoesToOffhand(settings.isAutoShield())) {
            inventory.setItemInOffHand(one);
        } else {
            inventory.setItemInMainHand(one);
        }
        stack.setAmount(stack.getAmount() - 1);
        if (stack.getAmount() <= 0) {
            inventory.setItem(source, null);
        } else {
            inventory.setItem(source, stack);
        }
    }

    /** Called when an axe breaks the shield: lower it and start the configured cooldown. */
    public void onShieldStunned() {
        if (bridge != null) {
            bridge.setUsingShield(this, false);
        }
        double seconds = settings == null ? 0 : settings.getShieldCooldownSeconds();
        stunnedUntilTick = Bukkit.getCurrentTick() + Math.round(seconds * 20);
    }

    public boolean isShieldStunned() {
        return Bukkit.getCurrentTick() < stunnedUntilTick;
    }

    /** Atomic guard: a same-tick burst of lethal damage can never spawn duplicates. */
    public boolean beginRespawn() {
        return respawning.compareAndSet(false, true);
    }

    public void finishRespawn() {
        respawning.set(false);
    }

    private boolean hasShield() {
        if (bukkit == null) {
            return false;
        }
        return bukkit.getInventory().getItemInOffHand().getType() == Material.SHIELD
                || bukkit.getInventory().getItemInMainHand().getType() == Material.SHIELD;
    }

    public void destroy() {
        if (bridge != null) {
            bridge.remove(this);
        }
    }
}
