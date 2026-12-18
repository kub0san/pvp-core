/*
 * Copyright 2022-2026 Noah Ross
 *
 * This file is part of Kits.
 *
 * Kits is free software: you can redistribute it and/or modify it under
 * the terms of the GNU Affero General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Kits is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for
 * more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Kits. If not, see <https://www.gnu.org/licenses/>.
 */

package org.pvpcore.features.kits;

import org.pvpcore.util.kits.BroadcastManager;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.KitSlots;
import org.pvpcore.util.kits.Lang;
import org.pvpcore.util.kits.Serializer;
import org.bukkit.Bukkit;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.pvpcore.util.kits.SoundManager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import org.bukkit.plugin.Plugin;
import org.pvpcore.storage.StorageWorkQueue;

public class KitManager {
    private final KitsContext context;
    private final KitCache cache = new KitCache();
    private final KitRecordStore store;
    private final PlayerKitSession sessions;
    private final KitLoader loader;
    public record KitReference(Integer slot, String publicId) {
        String key(UUID player) { return publicId == null ? IDUtil.getPlayerKitId(player, slot) : IDUtil.getPublicKitId(publicId); }
    }

    public KitManager(KitsContext context) {
        this.context = java.util.Objects.requireNonNull(context, "context");
        this.store = new KitRecordStore(context, cache);
        this.sessions = new PlayerKitSession(context, cache, store, this::maxConfiguredSlots, (p, s) -> loadEnderchestSilent(p, s));
        this.loader = new KitLoader(context, cache, sessions);
    }

    public KitsContext context() {
        return context;
    }

    /**
     * Delivers save feedback only once the storage write has resolved. The storage worker is
     * off the main thread, so the callback is marshalled back before touching Bukkit state,
     * and the player is re-resolved in case they left while the write was queued.
     */
    static void reportWhenWritten(Plugin plugin, UUID playerId, CompletableFuture<Void> write,
                                  BiConsumer<Player, Boolean> reporter) {
        write.whenComplete((unused, error) -> {
            if (!plugin.isEnabled()) return; // shutdown: never schedule onto a disabled plugin
            try {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    Player player = Bukkit.getPlayer(playerId);
                    if (player != null) {
                        reporter.accept(player, error == null);
                    }
                });
            } catch (org.bukkit.plugin.IllegalPluginAccessException disabled) {
                // The plugin disabled between the check and scheduling; feedback is moot.
            }
        });
    }

    /**
     * Connects one queued write to the cache's revision state. A failed write rolls back only
     * while it still owns the visible contents; an unknown baseline is reloaded, never guessed.
     */
    static void trackWrite(KitCache cache, KitCache.Mutation mutation, CompletableFuture<Void> write,
                           Runnable reloadUnknownBaseline) {
        write.whenComplete((unused, error) -> {
            if (error == null) {
                cache.mutationCommitted(mutation);
                return;
            }
            boolean known = cache.isKnown(mutation.id());
            cache.mutationFailed(mutation);
            if (!known) reloadUnknownBaseline.run();
        });
    }

    private void reloadFromStorage(String id, int size) {
        Runnable load = () -> store.loadKitEntryFromDB(id, size);
        if (Bukkit.isPrimaryThread()) load.run();
        else context.plugin().getServer().getScheduler().runTask(context.plugin(), load);
    }

    private org.pvpcore.config.kits.KitsSettings settings() {
        return context.settings();
    }

    private org.pvpcore.storage.kits.StorageManager storageManager() {
        return context.storageManager();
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

    public ItemStack[] getItemStackArrayById(String id) {
        return cache.getItemStackArrayById(id);
    }

    /** Takes ownership of a prepared or decoded snapshot; outward reads always copy it. */

    private void cacheKit(String id, ItemStack[] kit) {
        cache.cacheKit(id, kit);
    }

    public List<PublicKit> getPublicKitList() {
        return cache.getPublicKitList();
    }

    public void clearPublicKits() {
        cache.clearPublicKits();
    }

    /**
     * Refreshes a cached kit after its stored data was rewritten externally
     * (e.g. by an admin item purge). Passing null removes the cached entry;
     * a non-null kit only replaces an existing entry, so kits of offline
     * players are not pulled into the cache.
     */

    public void updateCachedKit(String id, ItemStack[] kit) {
        cache.updateCachedKit(id, kit);
    }

    /** Legacy accessor: returns -1 when the last kit is public. */

    public int getLastKitLoaded(UUID uuid) {
        return sessions.getLastKitLoaded(uuid);
    }

    public KitReference getLastKitReference(UUID uuid) { return sessions.getLastKitReference(uuid); }

    public boolean hasLastKit(UUID uuid) {
        return sessions.hasLastKit(uuid);
    }

    public boolean isLoading(UUID uuid) { return sessions.isLoading(uuid); }

    public StorageWorkQueue storageWork() { return store.storageWork(); }

    /** Combat + cooldown gate for loud kit deliveries (loads, share copies). Package-private. */
    boolean loudLoadBlocked(Player player) { return loader.loudLoadBlocked(player); }

    /** Starts the loud-load cooldown after a share-code delivery. Package-private. */
    void markLoudLoad(Player player) { loader.markLoudLoad(player); }

    /** In-memory writes that have not reached storage yet; the export overlays them. */
    public Map<String, String> pendingWritesSnapshot() { return store.pendingWritesSnapshot(); }

    /** Marks any in-flight read snapshot for {@code id} stale after a direct storage write. */
    public void invalidate(String id) { store.invalidate(id); }

    /**
     * Forgets failed writes superseded by a direct storage write. Call it on the storage
     * worker in the same task that committed the write.
     */
    public void forgetFailedWrites(Iterable<String> ids) { store.forgetFailedWrites(ids); }

    /** Reserves a token for an external read-modify-write (purge); later writes supersede it. */
    public long beginExternalMutation(String id) {
        store.invalidate(id);
        return store.generation(id);
    }

    public long generation(String id) { return store.generation(id); }

    public boolean isCurrent(String id, long generation) { return store.isCurrent(id, generation); }

    /** Replays failed-write recovery files before any cache load is queued. */
    void replayFailedWrites() {
        store.replayRecoveryFiles();
    }

    public boolean savekit(UUID uuid, int slot, ItemStack[] kit) {
        return savePersonalKit(uuid, slot, kit, false, false);
    }

    public boolean savekit(UUID uuid, int slot, ItemStack[] kit, boolean silent) {
        return savePersonalKit(uuid, slot, kit, false, silent);
    }

    public boolean saveEC(UUID uuid, int slot, ItemStack[] kit) {
        return savePersonalKit(uuid, slot, kit, true, false);
    }

    public boolean saveECSilent(UUID uuid, int slot, ItemStack[] kit) {
        return savePersonalKit(uuid, slot, kit, true, true);
    }

    private boolean savePersonalKit(UUID uuid, int slot, ItemStack[] contents, boolean enderchest, boolean silent) {
        if (uuid == null || slot < 1 || slot > 99) return false; // why: absolute slot bounds constant values retained by domain rules
        if (sessions.isLoading(uuid)) {
            context.plugin().getLogger().warning("Kit save rejected: session still loading for " + uuid);
            return false;
        }

        Player player = silent ? null : Bukkit.getPlayer(uuid);

        if (itemFilter().filtersSaves()) {
            if (!itemFilter().isReady()) {
                if (player != null) lang().send(player, "error.kitroom-not-ready");
                context.plugin().getLogger().warning("Kit save rejected: item filter not ready for " + uuid);
                return false;
            }
            contents = itemFilter().filterKit(contents, player);
            if (contents == null) {
                context.plugin().getLogger().warning("Kit save rejected by item filter for " + uuid);
                return false;
            }
        }
        contents = itemFilter().sanitizeKit(contents);
        ItemStack[] prepared = KitContents.prepare(contents, enderchest);
        if (prepared == null) {
            if (player != null) lang().send(player, enderchest ? "error.empty-ec" : "error.empty-kit");
            context.plugin().getLogger().warning("Kit save rejected: prepared kit empty/invalid for " + uuid);
            return false;
        }
        String id = enderchest ? IDUtil.getECId(uuid, slot) : IDUtil.getPlayerKitId(uuid, slot);
        KitCache.Mutation mutation = cache.beginMutation(id, prepared);
        CompletableFuture<Void> write = store.saveKitToDB(id, mutation.contents());
        trackWrite(cache, mutation, write,
                () -> reloadFromStorage(id, enderchest ? KitContents.ENDERCHEST_SIZE : KitContents.INVENTORY_SIZE));
        if (silent) {
            // Editor autosaves, kit swaps and share deliveries must not spam chat.
            return true;
        }
        UUID playerId = uuid;
        boolean enderchestSlot = enderchest;
        int savedSlot = slot;
        reportWhenWritten(context.plugin(), playerId, write, (recipient, ok) -> {
            if (ok) {
                lang().send(recipient, enderchestSlot ? "success.ec-saved" : "success.kit-saved",
                        "slot", String.valueOf(savedSlot));
            } else {
                lang().send(recipient, enderchest ? "error.ec-save-failed" : "error.kit-save-failed");
            }
        });
        return true;
    }

    /**
     * Explicit async save for cosmetic Apply. Mirrors the silent synchronous path's validation,
     * filtering, preparation and caching, but hands back the queued write instead of sending chat.
     * Existing savekit/saveEC callers keep their original behaviour.
     */
    public KitSaveResult savePersonalKitAsync(UUID uuid, int slot, ItemStack[] contents) {
        if (uuid == null || slot < 1 || slot > 99 || sessions.isLoading(uuid)) return KitSaveResult.rejected();

        if (itemFilter().filtersSaves()) {
            if (!itemFilter().isReady()) return KitSaveResult.rejected();
            contents = itemFilter().filterKit(contents, null);
            if (contents == null) return KitSaveResult.rejected();
        }
        contents = itemFilter().sanitizeKit(contents);
        ItemStack[] prepared = KitContents.prepare(contents, false);
        if (prepared == null) return KitSaveResult.rejected();

        String id = IDUtil.getPlayerKitId(uuid, slot);
        KitCache.Mutation mutation = cache.beginMutation(id, prepared);
        CompletableFuture<Void> write = store.saveKitToDB(id, mutation.contents());
        trackWrite(cache, mutation, write, () -> reloadFromStorage(id, KitContents.INVENTORY_SIZE));
        return new KitSaveResult(true, write);
    }

    public boolean savePublicKit(Player player, String id, ItemStack[] contents) {
        if (player == null) return false;
        ItemFilter filter = itemFilter();
        if (filter != null) contents = filter.sanitizeKit(contents);
        ItemStack[] prepared = KitContents.prepare(contents, false);
        if (prepared == null) {
            lang().send(player, "error.empty-kit");
            return false;
        }
        String key = IDUtil.getPublicKitId(id);
        KitCache.Mutation mutation = cache.beginMutation(key, prepared);
        CompletableFuture<Void> write = store.saveKitToDB(key, mutation.contents());
        trackWrite(cache, mutation, write, () -> reloadFromStorage(key, KitContents.INVENTORY_SIZE));
        write.whenComplete((unused, error) -> {
            if (error == null) cache.markPublicState(id, PublicKitState.LOADED);
        });
        String savedId = id;
        reportWhenWritten(context.plugin(), player.getUniqueId(), write, (recipient, ok) -> {
            if (ok) {
                lang().send(recipient, "success.public-kit-saved", "kitname", savedId);
            } else {
                lang().send(recipient, "error.public-kit-save-failed", "kitid", savedId);
            }
        });
        return true;
    }

    /** Caches a public kit. Call savePublicKitToDB after preparing a batch of public kits. */

    public boolean savePublicKit(String id, ItemStack[] contents) {
        // shortcut: two-step callers (starter seeding, admin command) cache optimistically without
        // revision rollback; use savePublicKit(Player, ...) when the write outcome must roll back.
        if (id == null || id.isBlank()) return false;
        ItemFilter filter = itemFilter();
        if (filter != null) contents = filter.sanitizeKit(contents);
        ItemStack[] prepared = KitContents.prepare(contents, false);
        if (prepared == null) return false;
        cacheKit(IDUtil.getPublicKitId(id), prepared);
        cache.markPublicState(id, PublicKitState.LOADED); // contents are now present, regardless of the DB write
        return true;
    }

    public boolean regearKit(Player player, int slot) {
        return KitItemSupport.regearKit(player, slot, cache, sessions, loader, itemFilter(), settings());
    }

    public boolean regearLastKit(Player player) {
        return KitItemSupport.regearLastKit(player, cache, sessions, loader, itemFilter(), settings());
    }

    public boolean loadKit(Player player, int slot) {
        return loader.loadKit(player, slot);
    }

    public boolean loadKitSilent(Player player, int slot) {
        return loader.loadKitSilent(player, slot);
    }

    public boolean loadPublicKit(Player player, String id) {
        return loader.loadPublicKit(player, id);
    }

    public boolean loadPublicKitSilent(Player player, String id) {
        return loader.loadPublicKitSilent(player, id);
    }

    public boolean loadEnderchest(Player player, int slot) {
        return loader.loadEnderchest(player, slot);
    }

    public boolean loadEnderchestSilent(Player player, int slot) {
        return loader.loadEnderchestSilent(player, slot);
    }

    public boolean loadLastKit(Player player) {
        return loader.loadLastKit(player);
    }

    public void restoreLastEnderchest(Player player) {
        sessions.restoreLastEnderchest(player);
    }

    public boolean hasKit(UUID uuid, int slot) {
        return cache.contains(IDUtil.getPlayerKitId(uuid, slot));
    }

    public boolean hasEC(UUID uuid, int slot) {
        return cache.contains(IDUtil.getECId(uuid, slot));
    }

    public ItemStack[] getPlayerEC(UUID uuid, int slot) {
        return KitContents.copy(cache.getRaw(IDUtil.getECId(uuid, slot)));
    }

    public ItemStack[] getPlayerKit(UUID uuid, int slot) {
        return KitContents.copy(cache.getRaw(IDUtil.getPlayerKitId(uuid, slot)));
    }

    public boolean hasPublicKit(String id) {
        return cache.hasPublicKit(id);
    }

    public ItemStack[] getPublicKit(String id) {
        return cache.getPublicKit(id);
    }

    public void loadPlayerDataFromDB(UUID uuid) {
        // The session loader reads config and publishes cache state on the server thread.
        if (Bukkit.isPrimaryThread()) {
            sessions.loadPlayerDataAsync(uuid);
            return;
        }
        context.plugin().getServer().getScheduler().runTask(context.plugin(),
                () -> sessions.loadPlayerDataAsync(uuid));
    }

    public CompletableFuture<Void> loadPlayerKitFromDB(UUID uuid, int slot) {
        return store.loadPlayerKitFromDB(uuid, slot);
    }

    public CompletableFuture<Void> loadPlayerEnderchestFromDB(UUID uuid, int slot) {
        return store.loadPlayerEnderchestFromDB(uuid, slot);
    }

    public void savePlayerKitsToDB(UUID uuid) {
        store.savePlayerKitsToDB(uuid, maxConfiguredSlots());
    }

    public void savePlayerKitToDB(UUID uuid, int slot) { store.savePlayerKitToDB(uuid, slot); }
    public void saveEnderchestToDB(UUID uuid, int slot) { store.saveEnderchestToDB(uuid, slot); }
    public void savePublicKitToDB(String id) { store.savePublicKitToDB(id); }

    public void queueWrite(String key, String data) {
        store.queueWrite(key, data);
    }

    public void retryFailedWrites() {
        store.retryFailedWrites();
    }

    public void loadPlayerDataAsync(UUID uuid) {
        sessions.loadPlayerDataAsync(uuid);
    }

    private void restoreSelections(UUID uuid, String inventory, String enderchest) {
        sessions.restoreSelections(uuid, inventory, enderchest);
    }

    public void unloadPlayer(UUID uuid) {
        sessions.unloadPlayer(uuid);
    }

    private int maxConfiguredSlots() {
        return context.maxKits();
    }

    public void shutdown() {
        store.shutdown();
    }

    public CompletableFuture<Void> loadPublicKitFromDB(String id) {
        return store.loadPublicKitFromDB(id);
    }

    public PublicKitState publicKitState(String id) {
        return cache.publicState(id);
    }

    public CompletableFuture<Void> publicKitLoadFuture(String id) {
        return cache.publicLoad(id);
    }

    /**
     * Seeds bundled starter contents once every declared public kit has a known state.
     * With {@code onlyIfNoneExisting}, seeds nothing unless no declared kit has
     * contents (fresh-install shape); otherwise seeds only confirmed-missing kits.
     */
    public CompletableFuture<Integer> seedStarterPublicKits(boolean onlyIfNoneExisting) {
        java.util.List<String> declaredIds = getPublicKitList().stream().map(kit -> kit.id).toList();
        java.util.List<CompletableFuture<Void>> loads =
                declaredIds.stream().map(this::loadPublicKitFromDB).toList();
        return CompletableFuture
                .allOf(loads.toArray(CompletableFuture[]::new))
                .handle((unused, error) -> onlyIfNoneExisting
                        ? StarterKits.seedIfNoPublicContents(this, declaredIds)
                        : StarterKits.seedMissing(this, declaredIds));
    }

    public void deletePublicKit(String id) {
        String key = IDUtil.getPublicKitId(id);
        if (!deleteCached(key, KitContents.INVENTORY_SIZE,
                () -> cache.markPublicState(id, PublicKitState.MISSING))) {
            store.deletePublicKit(id);
            cache.markPublicState(id, PublicKitState.MISSING);
        }
    }

    public boolean deleteKit(UUID uuid, int slot) {
        return deleteCached(IDUtil.getPlayerKitId(uuid, slot), KitContents.INVENTORY_SIZE, () -> { });
    }

    public boolean deleteEnderchest(UUID uuid, int slot) {
        return deleteCached(IDUtil.getECId(uuid, slot), KitContents.ENDERCHEST_SIZE, () -> { });
    }

    private boolean deleteCached(String id, int size, Runnable onCommitted) {
        if (!cache.contains(id)) return false;
        KitCache.Mutation mutation = cache.beginMutation(id, null);
        CompletableFuture<Void> write = store.queueDelete(id);
        trackWrite(cache, mutation, write, () -> reloadFromStorage(id, size));
        write.whenComplete((unused, error) -> {
            if (error == null) onCommitted.run();
        });
        return true;
    }

    // ------------------------------------------------------------------ kind-based API

    /** Whether the player has something saved in that slot. */
    public boolean has(KitKind kind, UUID uuid, int slot) {
        return cache.contains(kind.id(uuid, slot));
    }

    /** An owned copy of the slot's contents, or null. Safe to modify. */
    public ItemStack[] get(KitKind kind, UUID uuid, int slot) {
        return KitContents.copy(cache.getRaw(kind.id(uuid, slot)));
    }

    /**
     * An owned copy of the cached contents, or null. Kept as a separate name from {@link #get}
     * for rendering call sites; it no longer exposes the internal array.
     */
    public ItemStack[] peek(KitKind kind, UUID uuid, int slot) {
        return KitContents.copy(cache.getRaw(kind.id(uuid, slot)));
    }

    /** Read-only view of a premade kit, see {@link #peek}. */
    public ItemStack[] peekPublicKit(String id) {
        return cache.peekPublicKit(id);
    }

    public boolean load(KitKind kind, Player player, int slot) {
        return kind == KitKind.KIT ? loadKit(player, slot) : loadEnderchest(player, slot);
    }

    public boolean delete(KitKind kind, UUID uuid, int slot) {
        return kind == KitKind.KIT ? deleteKit(uuid, slot) : deleteEnderchest(uuid, slot);
    }

    // ------------------------------------------------------------------ premade kit registry

    public PublicKit findPublicKit(String id) {
        return cache.findPublicKit(id);
    }

    public void registerPublicKit(PublicKit kit) {
        cache.registerPublicKit(kit);
    }

    public boolean removePublicKit(PublicKit kit) {
        return cache.removePublicKit(kit);
    }
}

