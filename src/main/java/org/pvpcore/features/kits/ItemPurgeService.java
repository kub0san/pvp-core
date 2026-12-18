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

import org.pvpcore.storage.StorageWorkQueue;
import org.pvpcore.storage.kits.StorageManager;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Serializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Deletes a specific item type from stored kits and ender chests.
 * <p>
 * Kits are stored as serialized blobs in every backend (SQLite, MySQL,
 * PostgreSQL, Redis, YAML), so the purge works the same way everywhere:
 * enumerate the entry IDs, deserialize each entry, strip the item (including
 * inside shulker boxes, other container items, and bundles via
 * {@link ItemPurger}), and write the result back. Entries that end up empty
 * are deleted, and cached copies for online players are refreshed.
 */
public class ItemPurgeService {

    private static final int UUID_LENGTH = 36;

    private final StorageManager storage;
    private final KitManager kitManager;

    public ItemPurgeService(StorageManager storage, KitManager kitManager) {
        this.storage = storage;
        this.kitManager = kitManager;
    }

    /**
     * Purges the material from every player kit and ender chest entry in the
     * database, regardless of whether the owning players are online.
     */
    public PurgeResult purgeAllPlayers(Material target, Consumer<String> progress) {
        List<String> ids = storage.getAllKitIDs().stream()
                .filter(ItemPurgeService::isPlayerDataId)
                .sorted()
                .toList();
        return purgeEntries(ids, target, progress);
    }

    /**
     * Purges the material from all kit and ender chest slots of the given players.
     */
    public PurgeResult purgePlayers(Material target, Collection<UUID> players, Consumer<String> progress) {
        Set<String> uuids = players.stream().map(UUID::toString).collect(Collectors.toSet());
        List<String> ids = storage.getAllKitIDs().stream()
                .filter(ItemPurgeService::isPlayerDataId)
                .filter(id -> uuids.contains(id.substring(0, UUID_LENGTH)))
                .sorted()
                .toList();
        return purgeEntries(ids, target, progress);
    }

    private PurgeResult purgeEntries(List<String> ids, Material target, Consumer<String> progress) {
        int scanned = 0;
        int modified = 0;
        int deleted = 0;
        int itemsRemoved = 0;
        int failed = 0;

        int processed = 0;
        for (String id : ids) {
            processed++;
            try {
                // One entry's read-modify-write runs as one ordered storage operation, so a
                // concurrent player save can never land between our read and our write.
                PurgeOutcome outcome = runOrdered(() -> purgeEntry(id, target));
                if (outcome == null) {
                    continue;
                }
                scanned += outcome.scanned();
                modified += outcome.modified();
                deleted += outcome.deleted();
                itemsRemoved += outcome.removed();
            } catch (RuntimeException e) {
                Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
                failed++;
                if (progress != null) {
                    progress.accept("Failed to process entry " + id + ": " + cause.getMessage());
                }
            }

            if (progress != null && processed % 100 == 0) {
                progress.accept("Progress: " + processed + "/" + ids.size() + " entries processed...");
            }
        }

        return new PurgeResult(scanned, modified, deleted, itemsRemoved, failed);
    }

    /** Purges one stored entry. Returns null when the entry does not exist. */
    private PurgeOutcome purgeEntry(String id, Material target) {
        // Reserve a generation first: a write racing this purge is then detected at write-back.
        long token = kitManager == null ? 0 : kitManager.beginExternalMutation(id);
        String data = runOrdered(() -> storage.getKitDataByID(id));
        if (data == null) {
            return null;
        }

        PurgeIntent intent = runOnMain(() -> {
            try {
                return process(data, target);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Cannot decode stored kit " + id + ": " + e.getMessage(), e);
            }
        });
        if (intent.action() == Action.NONE) {
            return new PurgeOutcome(1, 0, 0, 0);
        }

        Boolean applied = runOrdered(() -> {
            if (kitManager != null && !kitManager.isCurrent(id, token)) {
                return false; // another write landed between our read and write-back
            }
            if (intent.action() == Action.DELETE) {
                storage.deleteKitByID(id);
            } else {
                storage.saveKitDataByID(id, intent.data());
            }
            // The purge supersedes any failed write for this id; replaying it would resurrect
            // the pre-purge blob.
            if (kitManager != null) {
                kitManager.forgetFailedWrites(Set.of(id));
            }
            return true;
        });
        if (!Boolean.TRUE.equals(applied)) {
            throw new IllegalStateException("Entry changed during purge; skipped " + id);
        }

        if (kitManager != null) {
            kitManager.updateCachedKit(id, intent.contents());
        }
        return new PurgeOutcome(1, 1, intent.action() == Action.DELETE ? 1 : 0, intent.removed());
    }

    /** The item work for one record: decode, strip, re-encode. Must run on the server thread. */
    static PurgeIntent process(String data, Material target) throws java.io.IOException {
        // Strict decode: a truncated or malformed record must abort the entry, never be
        // written back as a salvaged partial inventory.
        ItemStack[] contents = Serializer.decodeItemArrayStrict(data, -1);
        int removed = ItemPurger.purgeContents(contents, target);
        if (removed == 0) {
            return new PurgeIntent(Action.NONE, null, null, 0);
        }
        if (ItemPurger.isEmpty(contents)) {
            // The plugin never stores fully empty kits, so drop the entry.
            return new PurgeIntent(Action.DELETE, null, null, removed);
        }
        return new PurgeIntent(Action.WRITE, Serializer.itemStackArrayToBase64(contents), contents, removed);
    }

    enum Action {
        NONE, WRITE, DELETE
    }

    record PurgeIntent(Action action, String data, ItemStack[] contents, int removed) {
    }

    /** Runs on the server thread; refuses to block the server thread waiting for itself. */
    private <T> T runOnMain(java.util.function.Supplier<T> work) {
        if (kitManager == null) {
            return work.get();
        }
        if (org.bukkit.Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Purge must not block the server thread waiting for itself");
        }
        try {
            return org.bukkit.Bukkit.getScheduler()
                    .callSyncMethod(kitManager.context().plugin(), work::get)
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while purging items", e);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException("Timed out waiting for the server thread to purge items", e);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Cannot purge items on the server thread", cause);
        }
    }

    <T> T runOrdered(Supplier<T> work) {
        StorageWorkQueue queue = kitManager == null ? null : kitManager.storageWork();
        if (queue == null || queue.isWorkerThread()) {
            // Reentrant: purgeEntry already runs inside the ordering boundary, so queueing
            // its read/write would wait for the task that is waiting for them.
            return work.get();
        }
        try {
            return queue.supply(work).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    private record PurgeOutcome(int scanned, int modified, int deleted, int removed) {
    }

    /**
     * Matches per-player entries only: kit IDs ({@code <uuid><slot>}) and ender
     * chest IDs ({@code <uuid>ec<slot>}). Public kits and the kit room are
     * intentionally excluded — those are admin-managed via /savepublickit and
     * /kitroom.
     */
    static boolean isPlayerDataId(String id) {
        return IDUtil.isPlayerDataId(id);
    }

    /**
     * Outcome of a purge run. {@code modified} counts every entry that was
     * changed, including the {@code deleted} entries that became empty and were
     * removed entirely. {@code itemsRemoved} counts individual items (stack
     * amounts included).
     */
    public record PurgeResult(int scanned, int modified, int deleted, int itemsRemoved, int failed) {
    }
}
