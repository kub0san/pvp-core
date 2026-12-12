package org.pvpcore.features.practice.bot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.pvpcore.features.practice.model.BotSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Wrapper around the NMS fake player. The NMS handle stays an {@code Object};
 * every NMS access goes through {@link BotNmsBridge}. Server thread only.
 */
public final class PracticeBot {

    private final UUID uuid;
    private final int entityId;
    private final Player bukkit;
    private final Location spawnAnchor;
    private Object handle;
    private BotNmsBridge bridge;
    private BotSettings settings;
    private UUID ownerId;
    private long stunnedUntilTick;

    public PracticeBot(UUID uuid, int entityId, Player bukkit, Location spawnAnchor) {
        this.uuid = uuid;
        this.entityId = entityId;
        this.bukkit = bukkit;
        this.spawnAnchor = spawnAnchor == null ? null : spawnAnchor.clone();
    }

    public UUID uuid() { return uuid; }

    public int entityId() { return entityId; }

    public Player bukkit() { return bukkit; }

    public Location spawnAnchor() { return spawnAnchor == null ? null : spawnAnchor.clone(); }

    /** The NMS {@code ServerPlayer}; typed as Object so no NMS type leaks out. */
    public Object handle() { return handle; }

    public void setHandle(Object handle) { this.handle = handle; }

    public void setBridge(BotNmsBridge bridge) { this.bridge = bridge; }

    public void setSettings(BotSettings settings) { this.settings = settings; }

    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }

    /** Faces the nearest threat and keeps the shield up while not stunned. */
    public void tick() {
        if (bukkit == null || !bukkit.isValid() || bridge == null || !bridge.isAvailable()) {
            return;
        }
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
        boolean stunned = Bukkit.getCurrentTick() < stunnedUntilTick;
        boolean shield = settings != null && settings.isAutoShield() && hasShield();
        bridge.setUsingShield(this, shield && !stunned);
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
