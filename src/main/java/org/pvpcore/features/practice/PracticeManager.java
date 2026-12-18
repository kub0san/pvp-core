package org.pvpcore.features.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.combat.CombatTagFeature;
import org.pvpcore.features.practice.bot.HurtFlashSink;
import org.pvpcore.features.practice.bot.PracticeBot;
import org.pvpcore.features.practice.bot.PracticeBotBridge;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.gui.BotInventoryMapping;
import org.pvpcore.features.practice.model.BotSettings;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.world.PocketDimensionManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Owns practice sessions, the bot registry and entry/exit flows. Session/bot maps are concurrent (packet-thread reads). */
public final class PracticeManager {

    private final Plugin plugin;
    private final PracticeConfig config;
    private final PocketDimensionManager dimension;
    private final Map<UUID, PracticeSession> sessions = new ConcurrentHashMap<>();
    private final Map<Integer, PracticeSession> bySlot = new ConcurrentHashMap<>();
    private final Map<UUID, PracticeBot> bots = new ConcurrentHashMap<>();
    private final Set<UUID> returning = new HashSet<>();
    /** Return targets captured when a player dies in practice; applied on respawn or rejoin. */
    private final Map<UUID, Location> pendingReturns = new ConcurrentHashMap<>();
    private PracticeBotBridge bridge;
    private HurtFlashSink hurtFlashSink;
    private java.util.function.Consumer<UUID> sessionEndHook = id -> { };

    public PracticeManager(Plugin plugin, PracticeConfig config, PocketDimensionManager dimension) {
        this.plugin = plugin;
        this.config = config;
        this.dimension = dimension;
    }

    public PracticeConfig config() {
        return config;
    }

    public Plugin plugin() {
        return plugin;
    }

    public PracticeBotBridge bridge() {
        return bridge;
    }

    public void setBridge(PracticeBotBridge bridge) {
        this.bridge = bridge;
    }

    public void setHurtFlashSink(HurtFlashSink sink) {
        this.hurtFlashSink = sink;
    }

    /** Relays a hurt flash to the bot's owner; false without a sink, session or delivery. */
    public boolean flashHurt(PracticeBot bot, float yaw) {
        if (hurtFlashSink == null || bot == null || sessionOfBot(bot.uuid()) == null) {
            return false;
        }
        return hurtFlashSink.flash(bot, yaw);
    }

    public void setSessionEndHook(java.util.function.Consumer<UUID> hook) {
        this.sessionEndHook = hook == null ? id -> { } : hook;
    }

    public PocketDimensionManager dimension() {
        return dimension;
    }

    public PracticeSession session(UUID ownerId) {
        return sessions.get(ownerId);
    }

    public Collection<PracticeSession> sessions() {
        return List.copyOf(sessions.values());
    }

    public boolean start(Player owner, PracticeMode mode) {
        return start(owner, mode, owner.getLocation());
    }

    /** Ends any existing session (no return teleport) and starts a VOID session at the old return location. */
    public boolean switchToVoid(Player owner) {
        PracticeSession old = sessions.get(owner.getUniqueId());
        Location returnLocation = old != null && old.returnLocation() != null
                ? old.returnLocation() : owner.getLocation();
        if (old != null) {
            endSession(owner.getUniqueId(), EndReason.SWITCH);
        }
        if (!start(owner, PracticeMode.VOID, returnLocation)) {
            if (old != null) {
                // The old session (and its arena) is gone: never leave the player on the restored-to-air arena.
                Location safe = safeReturnLocation(returnLocation);
                if (safe != null) {
                    owner.teleportAsync(safe).whenComplete((ok, ex) -> {
                        if (ex != null || !Boolean.TRUE.equals(ok)) {
                            plugin.getLogger().warning("practice: could not move " + owner.getUniqueId()
                                    + " out of the destroyed arena"
                                    + (ex != null ? ": " + ex.getMessage() : ""));
                        }
                    });
                }
            }
            return false;
        }
        return true;
    }

    /** A return target outside the practice world, else the primary world spawn. */
    private Location safeReturnLocation(Location preferred) {
        if (preferred != null
                && (dimension == null || dimension.world() == null || preferred.getWorld() != dimension.world())) {
            return preferred;
        }
        var worlds = Bukkit.getWorlds();
        return worlds.isEmpty() ? null : worlds.get(0).getSpawnLocation();
    }

    private boolean start(Player owner, PracticeMode mode, Location returnLocation) {
        PracticeSession existing = sessions.get(owner.getUniqueId());
        if (existing != null) {
            messages(owner, "already-in-session");
            openGui(owner);
            return true;
        }
        if (!owner.hasPermission("pvpcore.practice.use")) {
            messages(owner, "no-permission");
            return false;
        }
        if (!PracticeAccess.canEnter(isTagged(owner), owner.hasPermission("pvpcore.combat.bypass"),
                config.blockWhenCombatTagged())) {
            messages(owner, "combat-tagged");
            return false;
        }
        if (mode == PracticeMode.LOCAL && !config.localSpawnEnabled()) {
            messages(owner, "unavailable", "reason", "local spawn disabled in practice/config.yml");
            return false;
        }
        if (mode == PracticeMode.VOID && !ensureWorld(owner)) {
            return false;
        }
        int slot = mode == PracticeMode.VOID ? dimension.slots().allocate() : -1;
        if (mode == PracticeMode.VOID && slot < 0) {
            messages(owner, "unavailable", "reason", "no free arena slots (limits.max-arenas)");
            return false;
        }
        PracticeSession session = new PracticeSession(owner.getUniqueId(),
                new BotSettings(config), returnLocation, config.maxJournaledBlocks());
        sessions.put(owner.getUniqueId(), session);
        if (mode == PracticeMode.VOID) {
            session.setGridSlot(slot);
            bySlot.put(slot, session);
            Location center = dimension.platformCenter(slot);
            session.setArenaCenter(center);
            try {
                dimension.buildPlatform(slot);
            } catch (RuntimeException failure) {
                plugin.getLogger().warning("practice: could not build arena platform: "
                        + failure.getMessage());
                endSession(owner.getUniqueId(), EndReason.TELEPORT);
                return false;
            }
            owner.teleportAsync(center).whenComplete((ok, ex) -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!owner.isOnline() || sessions.get(owner.getUniqueId()) != session) {
                    return;
                }
                if (ex != null || !Boolean.TRUE.equals(ok)) {
                    endSession(owner.getUniqueId(), EndReason.TELEPORT);
                    return;
                }
                owner.setFallDistance(0);
                owner.setVelocity(new Vector());
                openGui(owner);
            }));
        } else {
            openGui(owner);
        }
        return true;
    }

    /** Slot-indexed arena lookup; verifies bounds before returning a session. */
    public PracticeSession sessionAt(Location location) {
        if (location == null || dimension.world() == null || location.getWorld() != dimension.world()) {
            return null;
        }
        int slot = (int) Math.round(location.getX() / (double) config.gridSpacing());
        PracticeSession session = bySlot.get(slot);
        if (session == null || !dimension.isWithinArenaBounds(session, location)) {
            return null;
        }
        return session;
    }

    private boolean ensureWorld(Player owner) {
        if (dimension.world() == null && !dimension.initializeWorld()) {
            messages(owner, "unavailable", "reason", "void world could not be created");
            return false;
        }
        return true;
    }

    private boolean isTagged(Player player) {
        if (!(plugin instanceof PvPCorePlugin pvp)) {
            return false;
        }
        CombatTagFeature combat = pvp.combat();
        return combat != null && combat.isInCombat(player.getUniqueId());
    }

    public void endSession(UUID ownerId, EndReason reason) {
        PracticeSession session = sessions.remove(ownerId);
        if (session == null) {
            return;
        }
        try {
            try {
                sessionEndHook.accept(ownerId);
            } catch (RuntimeException failure) {
                warn("session-end hook failed for owner " + ownerId + ": " + failure.getMessage());
            }
            removeSessionBot(session);
        } finally {
            try {
                if (session.gridSlot() >= 0 && dimension != null) {
                    bySlot.remove(session.gridSlot(), session);
                    dimension.destroyArena(session);
                }
            } finally {
                returnOwner(session, reason);
            }
        }
    }

    private void warn(String message) {
        if (plugin != null) {
            plugin.getLogger().warning("practice: " + message);
        }
    }

    /** Bridge removal with an unregister fallback: a throwing bridge must not leak the bot or the session bot reference. */
    private void removeSessionBot(PracticeSession session) {
        PracticeBot bot = session.bot();
        if (bot == null) {
            return;
        }
        try {
            if (bridge != null) {
                bridge.remove(bot);
            } else {
                unregisterBot(bot);
            }
        } catch (RuntimeException failure) {
            if (plugin != null) {
                plugin.getLogger().warning("practice: bot removal failed for owner "
                        + session.ownerId() + ": " + failure.getMessage());
            }
            unregisterBot(bot);
        } finally {
            session.setBot(null);
        }
    }

    private void returnOwner(PracticeSession session, EndReason reason) {
        UUID ownerId = session.ownerId();
        Player player = Bukkit.getPlayer(ownerId);
        if (reason == EndReason.DEATH && session.returnLocation() != null) {
            // Teleporting inside PlayerDeathEvent is unreliable: hand the target to
            // the respawn listener (or the join recovery if the player quits dead).
            pendingReturns.put(ownerId, session.returnLocation());
        }
        boolean returnOwner = player != null && player.isOnline()
                && reason != EndReason.QUIT && reason != EndReason.TELEPORT && reason != EndReason.SWITCH
                && reason != EndReason.DEATH
                && session.returnLocation() != null;
        if (returnOwner) {
            returning.add(ownerId);
            Location target = session.returnLocation();
            player.teleportAsync(target).whenComplete((ok, ex) -> Bukkit.getScheduler().runTask(plugin, () -> {
                returning.remove(ownerId);
                if (ex != null || !Boolean.TRUE.equals(ok)) {
                    plugin.getLogger().warning("practice: could not return " + ownerId + " to " + target
                            + (ex != null ? ": " + ex.getMessage() : "")
                            + "; the player may be left in the practice world");
                }
            }));
            messages(player, "session-ended");
        }
    }

    public void endAll(EndReason reason) {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            try {
                endSession(id, reason);
            } catch (RuntimeException failure) {
                if (plugin != null) {
                    plugin.getLogger().warning("practice: ending session failed for owner "
                            + id + ": " + failure.getMessage());
                }
            }
        }
    }

    public boolean isReturning(UUID ownerId) {
        return returning.contains(ownerId);
    }

    /** True while at least one return teleport is still in flight (reload defers world unload). */
    public boolean hasPendingReturns() {
        return !returning.isEmpty();
    }

    /** Consumes the return target captured on death; null when there is none. */
    public Location takePendingReturn(UUID ownerId) {
        return pendingReturns.remove(ownerId);
    }

    public void clearPendingReturn(UUID ownerId) {
        pendingReturns.remove(ownerId);
    }

    public void resetArena(Player owner) {
        PracticeSession session = sessions.get(owner.getUniqueId());
        if (session == null || session.gridSlot() < 0) {
            messages(owner, "arena-not-active");
            return;
        }
        boolean overflowed = session.journalOverflowed();
        dimension.resetArena(session);
        messages(owner, overflowed ? "arena-reset-incomplete" : "arena-reset");
    }

    /** Messages the session owner if they are online (used by journaling failures). */
    public void messageOwner(PracticeSession session, String key) {
        if (session == null) {
            return;
        }
        Player owner = Bukkit.getPlayer(session.ownerId());
        if (owner != null && owner.isOnline()) {
            messages(owner, key);
        }
    }

    public void leave(Player owner) {
        endSession(owner.getUniqueId(), EndReason.LEAVE);
    }

    /** Teleports a player back to the platform after a void fall; one return in flight per player. */
    public void returnFromVoid(Player player) {
        PracticeSession session = sessions.get(player.getUniqueId());
        if (session == null || session.arenaCenter() == null) {
            return;
        }
        UUID ownerId = player.getUniqueId();
        if (!returning.add(ownerId)) {
            return; // a move event during the teleport must not queue another one
        }
        Location target = session.arenaCenter();
        try {
            player.teleportAsync(target).whenComplete((ok, ex) ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        returning.remove(ownerId);
                        if (ex != null || !Boolean.TRUE.equals(ok)) {
                            plugin.getLogger().warning("practice: could not return " + ownerId
                                    + " from the void" + (ex != null ? ": " + ex.getMessage() : ""));
                            return;
                        }
                        if (!player.isOnline() || sessions.get(ownerId) != session) {
                            return;
                        }
                        player.setFallDistance(0);
                        player.setVelocity(new Vector());
                    }));
        } catch (RuntimeException failure) {
            returning.remove(ownerId);
            throw failure;
        }
    }

    public void registerBot(PracticeBot bot) {
        bots.put(bot.uuid(), bot);
    }

    /** One pass over every live bot; scheduled once per tick by the module. A failing bot is isolated. */
    public void tickBots() {
        for (PracticeBot bot : List.copyOf(bots.values())) {
            try {
                bot.tick();
            } catch (Throwable failure) {
                if (bot.recordTickFailure() && plugin != null) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING,
                            "practice: bot " + bot.uuid()
                                    + " failed to tick; further failures for this bot are only counted",
                            failure);
                }
            }
        }
    }

    public void unregisterBot(PracticeBot bot) {
        if (bot != null) {
            bots.remove(bot.uuid());
        }
    }

    public boolean isBot(UUID id) {
        return bots.containsKey(id);
    }

    /**
     * Bot whose entity UUID matches; derived at lookup time so respawn leaves no
     * stale mapping. Falls back to the bot's last live UUID: a body may already
     * be despawned when the death event is handled.
     */
    public PracticeBot botByEntityUuid(UUID entityUuid) {
        if (entityUuid == null) {
            return null;
        }
        for (PracticeBot bot : bots.values()) {
            if (entityUuid.equals(bot.entityUuid()) || entityUuid.equals(bot.lastKnownEntityUuid())) {
                return bot;
            }
        }
        return null;
    }

    public boolean isBotEntity(UUID entityUuid) {
        return botByEntityUuid(entityUuid) != null;
    }

    public PracticeSession sessionOfBot(UUID botId) {
        for (PracticeSession session : sessions.values()) {
            if (session.bot() != null && session.bot().uuid().equals(botId)) {
                return session;
            }
        }
        return null;
    }

    /** Re-creates a dead bot once; a burst of lethal events collapses into one respawn. */
    public void respawnBot(UUID botId) {
        PracticeBot old = bots.get(botId);
        if (old == null || !old.beginRespawn()) {
            return;
        }
        PracticeSession session = null;
        for (PracticeSession candidate : sessions.values()) {
            if (candidate.bot() == old) {
                session = candidate;
                break;
            }
        }
        if (session == null || bridge == null) {
            old.finishRespawn();
            return;
        }
        PracticeSession target = session;
        long delay = Math.max(session.respawnBreaker().recordDeath(Bukkit.getCurrentTick()),
                bridge.corpseDelayTicks(old));
        // Enqueue order matters on a same-tick due: this death handler runs now, so
        // bridge.remove(old) enqueues the corpse teardown before the spawn task below,
        // with delay >= corpseDelayTicks. The scheduler's FIFO order therefore removes
        // the corpse before the fresh bot with the same deterministic UUID spawns.
        bridge.remove(old);
        target.setBot(null);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (sessions.get(target.ownerId()) != target) {
                    return;
                }
                bridge.spawn(target);
            } finally {
                old.finishRespawn();
            }
        }, delay);
    }

    public Collection<PracticeBot> bots() {
        return List.copyOf(bots.values());
    }

    /** Opens the main GUI; replaced by the real screen in Task 5. */
    public void openGui(Player owner) {
        if (plugin instanceof PvPCorePlugin pvp && pvp.practice() != null
                && pvp.practice().manager() != null) {
            org.pvpcore.features.practice.gui.PracticeMainGui.open(pvp.practice(), owner);
        } else {
            messages(owner, "session-started");
        }
    }

    /** Summons the session bot through the mannequin bridge. */
    public void summon(Player owner) {
        PracticeSession session = sessions.get(owner.getUniqueId());
        if (session == null) {
            messages(owner, "no-session");
            return;
        }
        if (session.bot() != null) {
            return;
        }
        if (bridge == null) {
            messages(owner, "unavailable", "reason", "bot bridge not loaded");
            return;
        }
        if (BotInventoryMapping.isEmpty(session.settings().kitContents())) {
            session.settings().setKitContents(BotInventoryMapping.starterKit(), "starter");
        }
        PracticeBot bot = bridge.spawn(session);
        if (bot != null) {
            messages(owner, "bot-summoned");
        } else {
            messages(owner, "unavailable", "reason",
                    bridge.isAvailable() ? "bot spawn failed" : bridge.unavailableDetail());
        }
    }

    /** Removes only the session bot. */
    public void despawn(Player owner) {
        PracticeSession session = sessions.get(owner.getUniqueId());
        if (session == null || session.bot() == null) {
            return;
        }
        PracticeBot bot = session.bot();
        if (bridge != null) {
            bridge.remove(bot);
        } else {
            unregisterBot(bot);
        }
        session.setBot(null);
        messages(owner, "bot-despawned");
    }

    private void messages(Player player, String key, String... pairs) {
        if (plugin instanceof PvPCorePlugin pvp && pvp.practice() != null
                && pvp.practice().messages() != null) {
            pvp.practice().messages().sendMessage(player, key, pairs);
        }
    }
}
