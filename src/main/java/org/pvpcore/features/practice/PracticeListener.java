package org.pvpcore.features.practice;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.world.PocketDimensionManager;

/** Arena journaling, void-fall return, session end on quit/teleport and local despawn. */
public final class PracticeListener implements Listener {

    private final PracticeManager manager;
    private final PracticeConfig config;
    private final PocketDimensionManager dimension;

    public PracticeListener(PracticeManager manager, PracticeConfig config,
                            PocketDimensionManager dimension) {
        this.manager = manager;
        this.config = config;
        this.dimension = dimension;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        if (manager.isBot(event.getPlayer().getUniqueId())) {
            event.quitMessage(null);
            return;
        }
        manager.endSession(event.getPlayer().getUniqueId(), EndReason.QUIT);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        if (manager.isBot(event.getPlayer().getUniqueId())) {
            event.joinMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (manager.isBot(event.getPlayer().getUniqueId())) {
            event.message(null);
        }
    }

    @EventHandler
    public void onBotDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        if (!manager.isBot(event.getEntity().getUniqueId())) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.deathMessage(null);
        manager.respawnBot(event.getEntity().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBotDamage(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)
                || !manager.isBot(victim.getUniqueId())) {
            return;
        }
        PracticeSession session = manager.sessionOfBot(victim.getUniqueId());
        if (session == null || event.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.VOID) {
            return;
        }
        org.bukkit.entity.Entity damager = event.getDamager();
        boolean owner = damager instanceof Player attacker
                && attacker.getUniqueId().equals(session.ownerId());
        if (!owner) {
            event.setCancelled(true);
            return;
        }
        org.pvpcore.features.practice.bot.PracticeBot bot = session.bot();
        if (bot == null) {
            return;
        }
        bot.onDamaged();
        if (victim.isBlocking() && damager instanceof Player attacker
                && org.bukkit.Tag.ITEMS_AXES.isTagged(
                        attacker.getInventory().getItemInMainHand().getType())) {
            bot.onShieldStunned();
            int ticks = (int) Math.round(session.settings().getShieldCooldownSeconds() * 20);
            org.bukkit.Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                if (bot.bukkit() != null && bot.bukkit().isValid()) {
                    bot.bukkit().setCooldown(org.bukkit.Material.SHIELD, ticks);
                }
            });
        }
    }

    @EventHandler
    public void onBotResurrect(org.bukkit.event.entity.EntityResurrectEvent event) {
        if (event.getEntity() instanceof Player player && manager.isBot(player.getUniqueId())) {
            PracticeSession session = manager.sessionOfBot(player.getUniqueId());
            if (session != null && session.bot() != null) {
                session.bot().onTotemPop();
            }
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
                && player.getLocation().distanceSquared(session.bot().spawnAnchor())
                        > config.localMaxDistance() * config.localMaxDistance()) {
            session.bot().destroy();
            manager.unregisterBot(session.bot());
            session.setBot(null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!config.allowBlockChanges() && isArenaBlock(event.getBlock())) {
            event.setCancelled(true);
            return;
        }
        record(event.getBlock(), event.getBlockReplacedState().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!config.allowBlockChanges() && isArenaBlock(event.getBlock())) {
            event.setCancelled(true);
            return;
        }
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFromTo(BlockFromToEvent event) {
        record(event.getToBlock(), event.getToBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            record(block, block.getBlockData());
            record(block.getRelative(event.getDirection()), block.getRelative(event.getDirection()).getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            record(block, block.getBlockData());
            record(block.getRelative(event.getDirection()), block.getRelative(event.getDirection()).getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        record(event.getBlock(), event.getBlock().getBlockData());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        handleExplosion(event.blockList(), event.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        handleExplosion(event.blockList(), event.getBlock().getLocation());
    }

    private void handleExplosion(java.util.List<Block> blocks, Location center) {
        if (!config.localAllowExplosions() && nearLocalBot(center)) {
            blocks.clear();
            return;
        }
        for (Block block : blocks) {
            record(block, block.getBlockData());
        }
    }

    private boolean nearLocalBot(Location center) {
        for (PracticeSession session : manager.sessions()) {
            if (session.gridSlot() >= 0 || session.bot() == null
                    || session.bot().bukkit() == null) {
                continue;
            }
            Location bot = session.bot().bukkit().getLocation();
            if (bot.getWorld() == center.getWorld() && bot.distanceSquared(center) <= 64) {
                return true;
            }
        }
        return false;
    }

    private void record(Block block, BlockData previous) {
        PracticeSession session = sessionAt(block.getLocation());
        if (session != null) {
            session.recordOriginalBlock(block, previous);
        }
    }

    private boolean isArenaBlock(Block block) {
        return sessionAt(block.getLocation()) != null;
    }

    private PracticeSession sessionAt(Location location) {
        for (PracticeSession session : manager.sessions()) {
            if (session.arenaCenter() != null && dimension.isWithinArenaBounds(session, location)) {
                return session;
            }
        }
        return null;
    }
}
