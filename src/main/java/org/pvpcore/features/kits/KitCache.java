package org.pvpcore.features.kits;

import org.pvpcore.util.kits.IDUtil;

import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory kit cache and public-kit registry. Package-private helper owned by {@link KitManager};
 * not exposed through {@link KitsContext}.
 * <p>
 * Each entry tracks both the visible (desired) contents and the last contents known to have
 * reached storage (committed), with monotonic revisions. A failed optimistic write may only
 * roll back while its own revision still owns the desired contents.
 */
final class KitCache {

    /** Token for one optimistic write; carries the contents that write persists. */
    record Mutation(String id, long revision, ItemStack[] contents) {
    }

    private record Entry(ItemStack[] desired, long desiredRevision,
                         ItemStack[] committed, long committedRevision, boolean committedKnown) {
        static Entry unknown() {
            return new Entry(null, 0, null, 0, false);
        }
    }

    private final Map<String, Entry> kits = new ConcurrentHashMap<>();
    private final AtomicLong revisions = new AtomicLong();
    private final Map<String, PublicKitState> publicStates = new ConcurrentHashMap<>();
    private final Map<String, java.util.concurrent.CompletableFuture<Void>> publicLoads = new ConcurrentHashMap<>();
    private final AtomicLong configGeneration = new AtomicLong();
    // Exposed by getPublicKitList() and iterated from async snapshot reads while the main
    // thread registers/removes public kits; a plain ArrayList throws ConcurrentModificationException.
    private final List<PublicKit> publicKits = new CopyOnWriteArrayList<>();

    ItemStack[] getRaw(String id) {
        Entry entry = kits.get(id);
        return entry == null ? null : entry.desired();
    }

    boolean contains(String id) {
        Entry entry = kits.get(id);
        return entry != null && entry.desired() != null;
    }

    /** True when the committed state (present or absent) is known, not merely unloaded. */
    boolean isKnown(String id) {
        Entry entry = kits.get(id);
        return entry != null && entry.committedKnown();
    }

    Mutation beginMutation(String id, ItemStack[] desired) {
        ItemStack[] owned = KitContents.copy(desired);
        long[] assigned = new long[1];
        // Revision assignment and entry replacement are one per-key atomic operation, so an
        // older revision can never replace a newer desired state.
        kits.compute(id, (key, previous) -> {
            assigned[0] = revisions.incrementAndGet();
            Entry base = previous == null ? Entry.unknown() : previous;
            return new Entry(owned, assigned[0], base.committed(), base.committedRevision(), base.committedKnown());
        });
        return new Mutation(id, assigned[0], KitContents.copy(owned));
    }

    void mutationCommitted(Mutation mutation) {
        kits.computeIfPresent(mutation.id(), (key, entry) -> {
            if (mutation.revision() <= entry.committedRevision()) return entry;
            boolean ownsDesired = entry.desiredRevision() == mutation.revision();
            return new Entry(
                    ownsDesired ? mutation.contents() : entry.desired(),
                    entry.desiredRevision(),
                    KitContents.copy(mutation.contents()),
                    mutation.revision(),
                    true);
        });
    }

    void mutationFailed(Mutation mutation) {
        kits.computeIfPresent(mutation.id(), (key, entry) -> {
            if (entry.desiredRevision() != mutation.revision()) return entry;
            if (!entry.committedKnown()) return null; // unknown baseline: caller reloads from storage
            return new Entry(KitContents.copy(entry.committed()), entry.committedRevision(),
                    entry.committed(), entry.committedRevision(), true);
        });
    }

    /**
     * Publishes a loaded (or externally rewritten) value as committed. Takes ownership of a
     * prepared or decoded snapshot; outward reads always copy it. A null value is a known
     * absence, not an unknown entry.
     */
    void cacheKit(String id, ItemStack[] kit) {
        long revision = revisions.incrementAndGet();
        ItemStack[] owned = KitContents.copy(kit);
        kits.put(id, new Entry(owned, revision, owned, revision, true));
    }

    /**
     * Refreshes a cached kit after its stored data was rewritten externally (e.g. by an admin item purge).
     * Passing null removes the cached entry; a non-null kit only replaces an existing entry.
     */
    void updateCachedKit(String id, ItemStack[] kit) {
        if (kit == null) {
            kits.remove(id);
            return;
        }
        kits.computeIfPresent(id, (key, entry) -> {
            long revision = revisions.incrementAndGet();
            ItemStack[] owned = KitContents.copy(kit);
            boolean noPendingWrite = entry.desiredRevision() == entry.committedRevision();
            return new Entry(noPendingWrite ? owned : entry.desired(), entry.desiredRevision(),
                    owned, revision, true);
        });
    }

    void remove(String id) {
        kits.remove(id);
    }

    void removePlayerSlots(UUID uuid, int absoluteMaxSlot) {
        for (int slot = 1; slot <= absoluteMaxSlot; slot++) {
            kits.remove(IDUtil.getPlayerKitId(uuid, slot));
            kits.remove(IDUtil.getECId(uuid, slot));
        }
    }

    /**
     * An immutable snapshot. The registry is only changed through
     * {@link #registerPublicKit(PublicKit)} and {@link #removePublicKit(PublicKit)}.
     */
    List<PublicKit> getPublicKitList() {
        return List.copyOf(publicKits);
    }

    PublicKit findPublicKit(String id) {
        for (PublicKit kit : publicKits) {
            if (kit.id.equals(id)) return kit;
        }
        return null;
    }

    void registerPublicKit(PublicKit kit) {
        // One entry per id: a re-registration (reload, import, admin save) replaces the
        // old descriptor instead of leaving a duplicate that find/remove cannot reach.
        publicKits.removeIf(existing -> existing.id.equals(kit.id));
        publicKits.add(kit);
    }

    boolean removePublicKit(PublicKit kit) {
        return publicKits.remove(kit);
    }

    /**
     * Clears the public-kit registry and any cached public-kit contents. Used on reload
     * so kits removed from config do not linger in the contents map.
     */
    void clearPublicKits() {
        for (PublicKit kit : publicKits) {
            kits.remove(IDUtil.getPublicKitId(kit.id));
        }
        publicKits.clear();
        // A load started under the old configuration must not publish into the new one.
        configGeneration.incrementAndGet();
        publicStates.replaceAll((id, state) -> PublicKitState.UNLOADED);
        publicLoads.values().forEach(future ->
                future.completeExceptionally(new java.util.concurrent.CancellationException("public kits reloaded")));
        publicLoads.clear();
    }

    long configGeneration() {
        return configGeneration.get();
    }

    PublicKitState publicState(String id) {
        return publicStates.getOrDefault(id, PublicKitState.UNLOADED);
    }

    void markPublicState(String id, PublicKitState state) {
        publicStates.put(id, state);
    }

    java.util.concurrent.CompletableFuture<Void> publicLoad(String id) {
        return publicLoads.get(id);
    }

    /** Registers {@code created} as the load for {@code id} unless one already exists. */
    java.util.concurrent.CompletableFuture<Void> registerPublicLoad(String id,
                                                                    java.util.concurrent.CompletableFuture<Void> created) {
        java.util.concurrent.CompletableFuture<Void> existing = publicLoads.putIfAbsent(id, created);
        if (existing != null) {
            return existing;
        }
        markPublicState(id, PublicKitState.LOADING);
        return created;
    }

    void finishPublicLoad(String id, PublicKitState state, Throwable failure) {
        markPublicState(id, state);
        java.util.concurrent.CompletableFuture<Void> future = publicLoads.remove(id);
        if (future == null) {
            return;
        }
        if (failure == null) {
            future.complete(null);
        } else {
            future.completeExceptionally(failure);
        }
    }

    boolean hasPublicKit(String id) {
        return contains(IDUtil.getPublicKitId(id));
    }

    ItemStack[] getPublicKit(String id) {
        return KitContents.copy(kits.get(IDUtil.getPublicKitId(id)) == null
                ? null : kits.get(IDUtil.getPublicKitId(id)).desired());
    }

    ItemStack[] peekPublicKit(String id) {
        return KitContents.copy(getRaw(IDUtil.getPublicKitId(id)));
    }

    ItemStack[] getItemStackArrayById(String id) {
        return KitContents.copy(getRaw(id));
    }
}
