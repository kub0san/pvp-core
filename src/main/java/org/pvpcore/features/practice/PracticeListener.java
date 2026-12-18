package org.pvpcore.features.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.pvpcore.features.practice.bot.BotDecisions;
import org.pvpcore.features.practice.bot.HurtFlash;
import org.pvpcore.features.practice.bot.PracticeBot;
import org.pvpcore.features.practice.bot.PracticeDamageAuth;
import org.pvpcore.features.practice.bot.ServerPlayerBotBody;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.world.PocketDimensionManager;

/** Arena journaling, void-fall return, session end on quit/teleport and local despawn. */
public final class PracticeListener implements Listener {

    private final PracticeManager manager;
    private final PracticeConfig config;
    private final PocketDimensionManager dimension;
    /** Crystal entity id to the player who placed it; TNT is attributed from its primed source. */
    private final java.util.Map<java.util.UUID, java.util.UUID> explosiveOwners =
            new java.util.concurrent.ConcurrentHashMap<>();
    private boolean hurtFlashFailureLogged;

    public PracticeListener(PracticeManager manager, PracticeConfig config,
                            PocketDimensionManager dimension) {
        this.manager = manager;
        this.config = config;
        this.dimension = dimension;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        manager.endSession(event.getPlayer().getUniqueId(), EndReason.QUIT);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player joiner = event.getPlayer();
        if (manager.bridge() != null) {
            for (org.pvpcore.features.practice.bot.PracticeBot bot : manager.bots()) {
                PracticeSession owner = manager.sessionOfBot(bot.uuid());
                if (owner != null && owner.ownerId().equals(joiner.getUniqueId())) {
                    manager.bridge().showBotTo(bot, joiner);
                } else {
                    manager.bridge().hideBotFrom(bot, joiner);
                }
            }
        }
    }

    @EventHandler
    public void onOwnerDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        // Also receives bot deaths: sessions are keyed by owner UUID, and the bot UUID
        // is deterministic (uuidFor), so endSession(botEntityUuid) is a no-op.
        manager.endSession(event.getEntity().getUniqueId(), EndReason.DEATH);
    }

    /**
     * Player bodies die as players. Resolve at LOWEST: the body may already be
     * dead/despawned when the death is handled, so the bot is found through the
     * last known UUID. The respawn CAS collapses a second death event for the
     * same death.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBotPlayerDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        onBotDeath(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBotEntityDeath(org.bukkit.event.entity.EntityDeathEvent event) {
        onBotDeath(event);
    }

    /** Shared death path: clears drops/exp and requests exactly one respawn (CAS-guarded in the manager). */
    private void onBotDeath(org.bukkit.event.entity.EntityDeathEvent event) {
        PracticeBot bot = manager.botByEntityUuid(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        if (event instanceof org.bukkit.event.entity.PlayerDeathEvent playerDeath) {
            // Never let a bot death broadcast a vanilla death message to the server.
            playerDeath.setDeathMessage(null);
            if (bot.body() instanceof ServerPlayerBotBody serverBody) {
                // Stops tickBody immediately; the corpse window is scheduled by the bridge.
                serverBody.markDying();
            }
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        manager.respawnBot(bot.uuid());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBotDamageByEntity(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof LivingEntity victim
                && !handleBotDamage(victim, event.getDamager(), event.getCause(),
                        damageLocation(event))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBotDamage(org.bukkit.event.entity.EntityDamageEvent event) {
        if (event instanceof org.bukkit.event.entity.EntityDamageByEntityEvent) {
            return; // already handled by onBotDamageByEntity
        }
        if (event.getEntity() instanceof LivingEntity victim
                && !handleBotDamage(victim, null, event.getCause(), damageLocation(event))) {
            event.setCancelled(true);
        }
    }

    /**
     * Stuns the shield from the real block outcome (MONITOR: all damage modifiers
     * are applied). A blocked front hit has 0 final damage; a fully absorbed
     * non-blocked hit also reports 0 and is accepted as a false positive.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBotDamageOutcome(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        PracticeBot bot = manager.botByEntityUuid(event.getEntity().getUniqueId());
        if (bot == null || !(event.getDamager() instanceof Player attacker)) {
            return;
        }
        if (!Tag.ITEMS_AXES.isTagged(attacker.getInventory().getItemInMainHand().getType())) {
            return;
        }
        boolean actuallyBlocked = event.getFinalDamage() <= 0.0;
        if (BotDecisions.shieldStunApplies(actuallyBlocked, Bukkit.getCurrentTick(),
                bot.shieldDisabledUntilTick())) {
            bot.onShieldStunned();
        }
    }

    /** Relays the hurt animation the bot's silent connection drops to the bot's owner (MONITOR, read-only). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBotHurtFlash(org.bukkit.event.entity.EntityDamageEvent event) {
        try {
            PracticeBot bot = manager.botByEntityUuid(event.getEntity().getUniqueId());
            if (bot == null
                    || !HurtFlash.shouldFlash(event.isCancelled(), event.getFinalDamage())) {
                return;
            }
            long now = Bukkit.getCurrentTick();
            if (!HurtFlash.canFlash(now, bot.lastHurtFlashTick())) {
                return;
            }
            Location source = damageLocation(event);
            Location botLocation = bot.entity() == null ? null : bot.entity().getLocation();
            float yaw = HurtFlash.yawFrom(botLocation, source);
            if (manager.flashHurt(bot, yaw)) {
                bot.markHurtFlash(now);
            }
        } catch (Throwable failure) {
            if (!hurtFlashFailureLogged) {
                hurtFlashFailureLogged = true;
                if (manager.plugin() != null) {
                    manager.plugin().getLogger().warning(
                            "practice: hurt-flash relay failed: " + failure);
                }
            }
        }
    }

    private static Location damageLocation(org.bukkit.event.entity.EntityDamageEvent event) {
        return event.getDamageSource() != null ? event.getDamageSource().getDamageLocation() : null;
    }

    /** @return true when the damage may proceed (not a bot, no session, VOID, or authorised bot damage). */
    private boolean handleBotDamage(LivingEntity victim, org.bukkit.entity.Entity damager,
                                    org.bukkit.event.entity.EntityDamageEvent.DamageCause cause,
                                    Location damageLocation) {
        PracticeBot bot = manager.botByEntityUuid(victim.getUniqueId());
        if (bot == null) {
            return true;
        }
        PracticeSession session = manager.sessionOfBot(bot.uuid());
        if (session == null
                || cause == org.bukkit.event.entity.EntityDamageEvent.DamageCause.VOID) {
            return true;
        }
        if (bot.isSpawnImmune(Bukkit.getCurrentTick())) {
            return false;
        }
        java.util.UUID attributedPlayerId = null;
        if (damager instanceof Player player) {
            attributedPlayerId = player.getUniqueId();
        } else if (damager instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            attributedPlayerId = shooter.getUniqueId();
        }
        java.util.UUID explosiveOwnerId = damager instanceof EnderCrystal || damager instanceof TNTPrimed
                ? explosiveOwner(damager) : null;
        boolean explosiveInBounds = explosiveOwnerId != null
                && inBounds(session, damager.getLocation(), victim.getLocation());
        Location blockExplosionLocation = damageLocation != null ? damageLocation : victim.getLocation();
        boolean blockExplosionInBounds = cause == org.bukkit.event.entity.EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                && inBounds(session, blockExplosionLocation, victim.getLocation());
        if (!PracticeDamageAuth.isDamageAllowed(session.ownerId(), attributedPlayerId,
                explosiveOwnerId, explosiveInBounds, blockExplosionInBounds)) {
            return false;
        }
        bot.onDamaged();
        return true;
    }

    /** VOID sessions use arena bounds; LOCAL sessions (no arenaCenter) fall back to range from the bot. */
    private boolean inBounds(PracticeSession session, Location location, Location botLocation) {
        if (session.arenaCenter() != null) {
            return dimension.isWithinArenaBounds(session, location);
        }
        if (location == null || botLocation == null || location.getWorld() != botLocation.getWorld()) {
            return false;
        }
        return PracticeDamageAuth.inLocalRange(location.distance(botLocation), config.localMaxDistance());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBotResurrect(org.bukkit.event.entity.EntityResurrectEvent event) {
        PracticeBot bot = manager.botByEntityUuid(event.getEntity().getUniqueId());
        if (bot != null) {
            bot.onTotemPop(event.getHand());
        }
    }

    @EventHandler
    public void onBotInteractEntity(PlayerInteractEntityEvent event) {
        if (manager.isBotEntity(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBotInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (manager.isBotEntity(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        PracticeSession session = manager.session(event.getPlayer().getUniqueId());
        if (session == null) {
            return;
        }
        World practice = dimension.world();
        if (practice != null && event.getTo() != null
                && event.getTo().getWorld() != practice
                && event.getFrom().getWorld() == practice
                && !manager.isReturning(event.getPlayer().getUniqueId())) {
            manager.endSession(event.getPlayer().getUniqueId(), EndReason.TELEPORT);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        PracticeSession session = manager.session(player.getUniqueId());
        if (session == null) {
            return;
        }
        World practice = dimension.world();
        if (practice != null && player.getWorld() == practice
                && player.getLocation().getY() < config.voidFallY()) {
            manager.returnFromVoid(player);
            return;
        }
        if (session.bot() != null && session.gridSlot() < 0
                && session.bot().spawnAnchor() != null
                && player.getLocation().getWorld() == session.bot().spawnAnchor().getWorld()
                && player.getLocation().distanceSquared(session.bot().spawnAnchor())
                        > config.localMaxDistance() * config.localMaxDistance()) {
            session.bot().destroy();
            manager.unregisterBot(session.bot());
            session.setBot(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceGuard(BlockPlaceEvent event) {
        if (!config.allowBlockChanges() && isArenaBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakGuard(BlockBreakEvent event) {
        if (!config.allowBlockChanges() && isArenaBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        recordReplaced(event.getBlock(), event.getBlockReplacedState());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFromTo(BlockFromToEvent event) {
        record(event.getToBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent event) {
        record(event.getBlock());
        for (org.bukkit.block.BlockState state : event.getBlocks()) {
            record(state.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (event.getLocation() != null) {
            record(event.getLocation().getBlock());
        }
        for (org.bukkit.block.BlockState state : event.getBlocks()) {
            record(state.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            record(block);
            record(block.getRelative(event.getDirection()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            record(block);
            record(block.getRelative(event.getDirection()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplodeGuard(EntityExplodeEvent event) {
        if (!config.localAllowExplosions() && nearLocalBot(event.getLocation())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplodeGuard(BlockExplodeEvent event) {
        if (!config.localAllowExplosions() && nearLocalBot(event.getBlock().getLocation())) {
            event.blockList().clear();
        }
    }

    /** Remembers who placed a crystal, so only that player's explosives count inside their session. */
    @EventHandler(ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getEntity() instanceof EnderCrystal && event.getPlayer() != null) {
            explosiveOwners.put(event.getEntity().getUniqueId(), event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onEntityRemove(EntityRemoveEvent event) {
        explosiveOwners.remove(event.getEntity().getUniqueId());
    }

    /**
     * Containment when LOCAL explosions are disabled: a session player's explosive may still
     * affect that player and their own bot, but never bystanders or another player's bot.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplosionDamage(EntityDamageEvent event) {
        if (config.localAllowExplosions()) {
            return;
        }
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                && event.getCause() != EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            return;
        }
        Location center = explosionCenter(event);
        if (center == null || !nearLocalBot(center)) {
            return;
        }
        java.util.UUID explosiveOwnerId = explosionOwner(event);
        PracticeSession ownerSession = explosiveOwnerId != null ? manager.session(explosiveOwnerId) : null;
        if (ownerSession != null) {
            if (!isParticipant(event.getEntity(), ownerSession)) {
                event.setCancelled(true);
            }
            return;
        }
        // An unattributed explosive near a session must not hurt a session participant.
        java.util.UUID victimId = event.getEntity().getUniqueId();
        if (manager.session(victimId) != null || manager.botByEntityUuid(victimId) != null) {
            event.setCancelled(true);
        }
    }

    private static boolean isParticipant(org.bukkit.entity.Entity victim, PracticeSession session) {
        if (victim.getUniqueId().equals(session.ownerId())) {
            return true;
        }
        PracticeBot bot = session.bot();
        return bot != null && victim.getUniqueId().equals(bot.uuid());
    }

    private java.util.UUID explosionOwner(EntityDamageEvent event) {
        if (event instanceof org.bukkit.event.entity.EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() != null) {
            return explosiveOwner(byEntity.getDamager());
        }
        return null;
    }

    private static Location explosionCenter(EntityDamageEvent event) {
        Location location = event.getDamageSource() != null
                ? event.getDamageSource().getDamageLocation() : null;
        if (location == null && event instanceof org.bukkit.event.entity.EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() != null) {
            location = byEntity.getDamager().getLocation();
        }
        return location != null ? location : event.getEntity().getLocation();
    }

    /** Player credited with an explosive: TNT keeps its primed source; crystals are tracked on placement. */
    private java.util.UUID explosiveOwner(org.bukkit.entity.Entity explosive) {
        if (explosive instanceof TNTPrimed tnt && tnt.getSource() instanceof Player source) {
            return source.getUniqueId();
        }
        return explosiveOwners.get(explosive.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            record(block);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            record(block);
        }
    }

    private boolean nearLocalBot(Location center) {
        for (PracticeSession session : manager.sessions()) {
            if (session.gridSlot() >= 0 || session.bot() == null
                    || session.bot().entity() == null) {
                continue;
            }
            Location bot = session.bot().entity().getLocation();
            double maxDistance = config.localMaxDistance();
            if (bot.getWorld() == center.getWorld()
                    && bot.distanceSquared(center) <= maxDistance * maxDistance) {
                return true;
            }
        }
        return false;
    }

    /** Resolves arena membership first: {@code getState(true)} is a full NBT snapshot, so it must
     * only be paid for blocks inside a practice arena. */
    private void record(Block block) {
        if (block == null) {
            return;
        }
        PracticeSession session = sessionAt(block.getLocation());
        if (session != null) {
            record(session, block, block.getState(true));
        }
    }

    /** Place events already carry the replaced state; no extra snapshot needed. */
    private void recordReplaced(Block block, BlockState replaced) {
        if (block == null || replaced == null) {
            return;
        }
        PracticeSession session = sessionAt(block.getLocation());
        if (session != null) {
            record(session, block, replaced);
        }
    }

    private void record(PracticeSession session, Block block, BlockState previous) {
        if (!session.recordOriginalBlock(block, previous) && !session.journalFullWarned()) {
            session.setJournalFullWarned(true);
            manager.plugin().getLogger().warning("practice: block journal cap reached for session of "
                    + session.ownerId() + "; further block changes will not be restored");
        }
    }

    private boolean isArenaBlock(Block block) {
        return sessionAt(block.getLocation()) != null;
    }

    private PracticeSession sessionAt(Location location) {
        return manager.sessionAt(location);
    }
}
