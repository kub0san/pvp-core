package org.pvpcore.features.practice.bot;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Wrapper around the NMS fake player. The NMS handle stays an {@code Object};
 * every NMS access goes through {@link BotNmsBridge}.
 */
public final class PracticeBot {

    private final UUID uuid;
    private final int entityId;
    private final Player bukkit;
    private final Location spawnAnchor;
    private Object handle;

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

    public void tick() {
        // Behavior is added in Task 8.
    }

    public void destroy() {
        // Removal is driven by BotNmsBridge in Task 7.
    }
}
