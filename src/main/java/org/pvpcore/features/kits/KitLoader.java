package org.pvpcore.features.kits;

import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.util.kits.BroadcastManager;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Lang;
import org.pvpcore.util.kits.SoundManager;

/**
 * Kit/enderchest load pipeline. Package-private helper owned by {@link KitManager};
 * not exposed through {@link KitsContext}.
 */
final class KitLoader {
    /**
     * Pickup delay (ticks) on items dropped by a loud overflow load, so a
     * stationary player cannot instantly re-collect/merge the previous
     * inventory. Hardcoded per house convention (no config key).
     */
    static final int OVERFLOW_PICKUP_DELAY_TICKS = 60;

    private final KitsContext context;
    private final KitCache cache;
    private final PlayerKitSession sessions;
    /** Last successful loud (command/GUI) load per player; silent rekit loads bypass this. */
    private final java.util.Map<java.util.UUID, Long> lastLoudLoadAt = new java.util.concurrent.ConcurrentHashMap<>();

    KitLoader(KitsContext context, KitCache cache, PlayerKitSession sessions) {
        this.context = java.util.Objects.requireNonNull(context, "context");
        this.cache = java.util.Objects.requireNonNull(cache, "cache");
        this.sessions = java.util.Objects.requireNonNull(sessions, "sessions");
    }

    private org.pvpcore.config.kits.KitsSettings settings() {
        return context.settings();
    }

    private Lang lang() {
        return context.lang();
    }

    private ItemFilter itemFilter() {
        return context.itemFilter();
    }

    private BroadcastManager broadcastManager() {
        return context.broadcastManager();
    }

    boolean filterReady(Player player) {
        if (itemFilter().isReady()) return true;
        lang().send(player, "error.kitroom-not-ready");
        return false;
    }

    /** Combat + cooldown gate for loud loads. Silent loads (rekit) never hit this. */
    boolean loudLoadBlocked(Player player) {
        var combat = context.plugin().combat();
        if (combat != null && combat.blocksKitAction(player)) {
            lang().send(player, "error.in-combat");
            SoundManager.playFailure(player);
            return true;
        }
        int cooldownSeconds = KitLoadPolicy.from(settings()).cooldownSeconds();
        if (cooldownSeconds > 0) {
            Long last = lastLoudLoadAt.get(player.getUniqueId());
            if (last != null) {
                long remainingMs = cooldownSeconds * 1000L - (System.currentTimeMillis() - last);
                if (remainingMs > 0) {
                    lang().send(player, "error.kit-load-cooldown", "seconds", String.valueOf((remainingMs + 999) / 1000));
                    SoundManager.playFailure(player);
                    return true;
                }
            }
        }
        return false;
    }

    boolean loadKitInternal(Player player, String kitId, Runnable notFoundMessage, boolean isEnderChest, Runnable afterLoad) {
        if (player == null) {
            return false;
        }
        boolean loud = notFoundMessage != null;
        KitLoadPolicy policy = KitLoadPolicy.from(settings());
        if (loud && loudLoadBlocked(player)) {
            return false;
        }

        ItemStack[] kit = cache.getRaw(kitId);
        if (kit == null) {
            if (notFoundMessage != null) {
                notFoundMessage.run();
                SoundManager.playFailure(player);
            }
            return false;
        }

        if (!filterReady(player)) return false;
        kit = itemFilter().filterKit(kit, notFoundMessage == null ? null : player);
        if (kit == null) return false;
        if (isEnderChest) {
            // Enderchest loads keep replace semantics: the slot is a saved copy of
            // exactly what should be in the EC (see kits/config.yml kits.load-overflow).
            player.getEnderChest().setContents(kit);
        } else {
            ItemStack[] previous = null;
            if (loud && policy.overflowDrop()) {
                previous = player.getInventory().getContents().clone();
            }
            player.getInventory().setContents(kit);
            // Force a client-side resync of the whole inventory (including the
            // offhand slot) so the client doesn't keep rendering a stale item,
            // e.g. a "ghost" totem in the offhand on the death screen.
            player.updateInventory();
            if (previous != null) {
                for (ItemStack item : previous) {
                    if (item != null) {
                        Item dropped = player.getWorld().dropItemNaturally(player.getLocation(), item.clone());
                        dropped.setPickupDelay(OVERFLOW_PICKUP_DELAY_TICKS);
                    }
                }
            }
        }

        if (afterLoad != null) {
            afterLoad.run();
        }
        SoundManager.playSuccess(player);
        KitItemSupport.applyLoadEffects(player, isEnderChest, settings());
        if (loud) {
            markLoudLoad(player);
        }
        return true;
    }

    /** Starts the loud-load cooldown; share-code deliveries count as loud loads. */
    void markLoudLoad(Player player) {
        lastLoudLoadAt.put(player.getUniqueId(), System.currentTimeMillis());
    }

    boolean loadKit(Player player, int slot) {
        if (player == null) {
            return false;
        }
        return loadKitInternal(player, IDUtil.getPlayerKitId(player.getUniqueId(), slot),
                () -> lang().send(player, "error.kit-slot-not-found", "slot", String.valueOf(slot)),
                false, () -> {
                    broadcastManager().broadcastPlayerLoadedPrivateKit(player, "Kit " + slot);
                    lang().send(player, "success.kit-loaded", "slot", String.valueOf(slot));
                    sessions.rememberKit(player.getUniqueId(), new KitManager.KitReference(slot, null));
                });
    }

    boolean loadKitSilent(Player player, int slot) {
        if (player == null) {
            return false;
        }
        return loadKitInternal(player, IDUtil.getPlayerKitId(player.getUniqueId(), slot), null, false, null);
    }

    boolean loadPublicKit(Player player, String id) {
        PublicKit publicKit = cache.findPublicKit(id);
        String kitDisplayName = publicKit != null ? publicKit.name : id;
        return loadKitInternal(player, IDUtil.getPublicKitId(id),
                () -> lang().send(player, "error.kit-not-found"),
                false, () -> {
                    sessions.rememberKit(player.getUniqueId(), new KitManager.KitReference(null, id));
                    broadcastManager().broadcastPlayerLoadedPublicKit(player, kitDisplayName);
                    lang().send(player, "success.public-kit-loaded");
                    lang().send(player, "info.custom-version-available");
                });
    }

    boolean loadPublicKitSilent(Player player, String id) {
        return loadKitInternal(player, IDUtil.getPublicKitId(id), null, false, null);
    }

    boolean loadEnderchest(Player player, int slot) {
        if (player == null) {
            return false;
        }
        return loadKitInternal(player, IDUtil.getECId(player.getUniqueId(), slot),
                () -> lang().send(player, "error.kit-slot-not-found", "slot", String.valueOf(slot)),
                true, () -> {
                    sessions.rememberEnderchest(player.getUniqueId(), slot);
                    broadcastManager().broadcastPlayerLoadedEnderChest(player);
                    lang().send(player, "success.ec-loaded", "slot", String.valueOf(slot));
                });
    }

    boolean loadEnderchestSilent(Player player, int slot) {
        if (player == null) {
            return false;
        }
        return loadKitInternal(player, IDUtil.getECId(player.getUniqueId(), slot), null, true, null);
    }

    boolean loadLastKit(Player player) {
        if (player == null) return false;
        KitManager.KitReference ref = sessions.getLastKitReference(player.getUniqueId());
        if (ref == null) return false;
        return ref.publicId() == null ? loadKitSilent(player, ref.slot()) : loadPublicKitSilent(player, ref.publicId());
    }
}
