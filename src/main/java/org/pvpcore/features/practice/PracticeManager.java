package org.pvpcore.features.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.features.combat.CombatTagFeature;
import org.pvpcore.features.practice.bot.BotNmsBridge;
import org.pvpcore.features.practice.bot.NmsClassResolver;
import org.pvpcore.features.practice.bot.PracticeBot;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.BotSettings;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.world.PocketDimensionManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Owns practice sessions, the bot registry and entry/exit flows. Server thread only. */
public final class PracticeManager {

    private final Plugin plugin;
    private final PracticeConfig config;
    private final PocketDimensionManager dimension;
    private final Map<UUID, PracticeSession> sessions = new HashMap<>();
    private final Map<UUID, PracticeBot> bots = new HashMap<>();
    private final Set<UUID> returning = new HashSet<>();
    private BotNmsBridge bridge;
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

    public BotNmsBridge bridge() {
        return bridge;
    }

    public void setBridge(BotNmsBridge bridge) {
        this.bridge = bridge;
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
        PracticeSession existing = sessions.get(owner.getUniqueId());
        if (existing != null) {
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
        if (mode == PracticeMode.VOID && !ensureWorld(owner)) {
            return false;
        }
        PracticeSession session = new PracticeSession(owner.getUniqueId(),
                new BotSettings(config), owner.getLocation());
        sessions.put(owner.getUniqueId(), session);
        if (mode == PracticeMode.VOID) {
            int slot = dimension.slots().allocate();
            session.setGridSlot(slot);
            Location center = dimension.platformCenter(slot);
            session.setArenaCenter(center);
            dimension.buildPlatform(slot);
            owner.teleportAsync(center).thenRun(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                owner.setFallDistance(0);
                owner.setVelocity(new Vector());
                openGui(owner);
            }));
        } else {
            openGui(owner);
        }
        return true;
    }

    private boolean ensureWorld(Player owner) {
        if (dimension.world() == null && !dimension.initializeWorld()) {
            messages(owner, "unavailable", "void world could not be created");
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
        sessionEndHook.accept(ownerId);
        if (session.bot() != null) {
            PracticeBot bot = session.bot();
            if (bridge != null) {
                bridge.remove(bot);
            } else {
                unregisterBot(bot);
            }
            session.setBot(null);
        }
        if (session.gridSlot() >= 0) {
            dimension.destroyArena(session);
        }
        Player player = Bukkit.getPlayer(ownerId);
        boolean returnOwner = player != null && player.isOnline()
                && reason != EndReason.QUIT && reason != EndReason.TELEPORT
                && session.returnLocation() != null;
        if (returnOwner) {
            returning.add(ownerId);
            Location target = session.returnLocation();
            player.teleportAsync(target).thenRun(() -> Bukkit.getScheduler().runTask(plugin,
                    () -> returning.remove(ownerId)));
            messages(player, "session-ended");
        }
    }

    public void endAll(EndReason reason) {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            endSession(id, reason);
        }
    }

    public boolean isReturning(UUID ownerId) {
        return returning.contains(ownerId);
    }

    public void resetArena(Player owner) {
        PracticeSession session = sessions.get(owner.getUniqueId());
        if (session == null || session.gridSlot() < 0) {
            messages(owner, "arena-not-active");
            return;
        }
        dimension.resetArena(session);
        messages(owner, "arena-reset");
    }

    public void leave(Player owner) {
        endSession(owner.getUniqueId(), EndReason.LEAVE);
    }

    /** Teleports a player back to the platform after a void fall. */
    public void returnFromVoid(Player player) {
        PracticeSession session = sessions.get(player.getUniqueId());
        if (session == null || session.arenaCenter() == null) {
            return;
        }
        player.teleportAsync(session.arenaCenter()).thenRun(() -> Bukkit.getScheduler().runTask(plugin, () -> {
            player.setFallDistance(0);
            player.setVelocity(new Vector());
        }));
    }

    public void registerBot(PracticeBot bot) {
        bots.put(bot.uuid(), bot);
    }

    /** One pass over every live bot; scheduled once per tick by the module. */
    public void tickBots() {
        for (PracticeBot bot : List.copyOf(bots.values())) {
            bot.tick();
        }
    }

    public void unregisterBot(PracticeBot bot) {
        if (bot != null) {
            bots.remove(bot.uuid());
        }
    }

    public void unregisterBotByUuid(UUID uuid) {
        bots.remove(uuid);
    }

    public boolean isBot(UUID id) {
        return bots.containsKey(id);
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
        bridge.remove(old);
        target.setBot(null);
        Bukkit.getScheduler().runTask(plugin, () -> {
            PracticeBot fresh = bridge.spawn(target);
            if (fresh != null) {
                fresh.finishRespawn();
            } else {
                old.finishRespawn();
            }
        });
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

    /** Summons the session bot through the NMS bridge. */
    public void summon(Player owner) {
        PracticeSession session = sessions.get(owner.getUniqueId());
        if (session == null || session.bot() != null) {
            return;
        }
        if (bridge == null || !bridge.isAvailable()) {
            messages(owner, "unavailable", bridge == null ? "bot bridge not loaded"
                    : bridge.unavailableReason());
            return;
        }
        PracticeBot bot = bridge.spawn(session);
        if (bot != null) {
            messages(owner, "bot-summoned");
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
