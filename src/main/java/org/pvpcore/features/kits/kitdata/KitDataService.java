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
package org.pvpcore.features.kits.kitdata;

import org.pvpcore.features.kits.KitContents;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.PublicKit;
import org.pvpcore.features.kits.kitdata.KitDataSnapshot.PublicKitEntry;
import org.pvpcore.storage.StorageWorkQueue;
import org.pvpcore.storage.kits.StorageManager;
import org.pvpcore.storage.kits.sql.SQLite;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Serializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * Builds kit data snapshots from storage for export and applies imported
 * snapshots back. Item data blobs are copied verbatim between the storage
 * backend and the snapshot, so this works identically with every backend
 * (SQLite, MySQL, PostgreSQL, Redis, YAML).
 * <p>
 * Bukkit-side effects of an import (config entries for public kits, cache
 * reloads) are handled by the command; this class only touches storage.
 */
public class KitDataService {

    /** What to include in an export. */
    public enum Scope {
        ALL, KITROOM, PUBLICKITS, PLAYERKITS;

        public static Scope fromString(String input) {
            try {
                return valueOf(input.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        public String lowercase() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What an import would overwrite. Public kits count as existing when they
     * are registered in the config even without saved item data, because the
     * import also rewrites their config name and icon.
     */
    public record ImportPlan(int kitRoomPagesOverwritten, int publicKitsOverwritten, int playerKitsOverwritten) {
        public boolean overwritesAnything() {
            return kitRoomPagesOverwritten > 0 || publicKitsOverwritten > 0 || playerKitsOverwritten > 0;
        }
    }

    private final StorageManager storage;
    private final KitManager kitManager;
    private final java.util.function.Consumer<String> invalidator;
    private final java.util.function.Consumer<Runnable> scheduler;

    public KitDataService(StorageManager storage, KitManager kitManager) {
        this(storage, kitManager, id -> {
            if (kitManager != null) kitManager.invalidate(id);
        }, task -> {
            if (kitManager == null) task.run();
            else org.bukkit.Bukkit.getScheduler().runTask(kitManager.context().plugin(), task);
        });
    }

    /** Test seam: lets a test observe which keys an import marks stale without a live KitManager. */
    KitDataService(StorageManager storage, KitManager kitManager, java.util.function.Consumer<String> invalidator) {
        this(storage, kitManager, invalidator, task -> {
            if (kitManager == null) task.run();
            else org.bukkit.Bukkit.getScheduler().runTask(kitManager.context().plugin(), task);
        });
    }

    KitDataService(StorageManager storage, KitManager kitManager,
                   java.util.function.Consumer<String> invalidator,
                   java.util.function.Consumer<Runnable> scheduler) {
        this.storage = storage;
        this.kitManager = kitManager;
        this.invalidator = invalidator;
        this.scheduler = scheduler;
    }

    /**
     * Reads the requested data out of storage. Kit room pages and public kits
     * that have never been saved to the database are skipped (public kits are
     * still included config-only, without item data).
     */
    public KitDataSnapshot buildSnapshot(Scope scope) {
        // A consistent snapshot needs the same ordering boundary as the writes it may race.
        return runOrdered(() -> buildSnapshotNow(scope));
    }

    private KitDataSnapshot buildSnapshotNow(Scope scope) {
        KitDataSnapshot snapshot = new KitDataSnapshot();
        boolean room = scope == Scope.ALL || scope == Scope.KITROOM;
        boolean publicKits = scope == Scope.ALL || scope == Scope.PUBLICKITS;
        boolean playerKits = scope == Scope.ALL || scope == Scope.PLAYERKITS;

        if (publicKits && kitManager != null) {
            // Configured kits are exported even when they have no stored item data yet.
            for (PublicKit kit : kitManager.getPublicKitList()) {
                snapshot.getPublicKits().put(kit.id, new PublicKitEntry(
                        kit.id,
                        kit.name == null ? kit.id : kit.name,
                        kit.icon == null ? "CHEST" : kit.icon.name(),
                        null));
            }
        }

        // One traversal for every category; query count does not grow with record count.
        storage.forEachKitData((id, data) ->
                applyRecord(snapshot, room, publicKits, playerKits, id, data));
        if (kitManager != null) {
            // Journaled writes that have not reached SQLite yet must not export as stale rows.
            kitManager.pendingWritesSnapshot().forEach((id, data) ->
                    applyRecord(snapshot, room, publicKits, playerKits, id, data));
        }
        return snapshot;
    }

    private static final String KITROOM_PREFIX = "kitroom";
    private static final String PUBLIC_PREFIX = "public";
    /** Tombstones are not exportable contents. */
    private static final String DELETED_MARKER = "!delete";

    private static void applyRecord(KitDataSnapshot snapshot, boolean room, boolean publicKits,
                                    boolean playerKits, String id, String data) {
        String stored = DELETED_MARKER.equals(data) ? null : data;
        if (room && id.startsWith(KITROOM_PREFIX)) {
            Integer page = parseIndex(id.substring(KITROOM_PREFIX.length()));
            if (page != null && page >= 0 && page < KitDataFile.KIT_ROOM_PAGES) {
                if (isPresent(stored)) snapshot.getKitRoomPages().put(page, stored);
                else snapshot.getKitRoomPages().remove(page);
            }
            return;
        }
        if (publicKits && id.startsWith(PUBLIC_PREFIX)) {
            String kitId = id.substring(PUBLIC_PREFIX.length());
            if (kitId.isEmpty()) return; // "public" alone is not a kit id
            PublicKitEntry existing = snapshot.getPublicKits().get(kitId);
            if (existing != null) {
                snapshot.getPublicKits().put(kitId, new PublicKitEntry(existing.id(), existing.name(),
                        existing.icon(), isPresent(stored) ? stored : null));
            }
            return;
        }
        if (playerKits && IDUtil.isPlayerDataId(id)) {
            if (isPresent(stored)) snapshot.getPlayerKits().put(id, stored);
            else snapshot.getPlayerKits().remove(id);
        }
    }

    private static Integer parseIndex(String suffix) {
        try {
            return Integer.valueOf(suffix);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** Determines what applying the snapshot would overwrite. */
    public ImportPlan analyzeImport(KitDataSnapshot snapshot) {
        Set<String> existingIds = storage.getAllKitIDs();

        int kitRoomPages = 0;
        for (int page : snapshot.getKitRoomPages().keySet()) {
            if (existingIds.contains(IDUtil.getKitRoomId(page))) {
                kitRoomPages++;
            }
        }

        Set<String> configuredPublicKits = kitManager.getPublicKitList().stream()
                .map(kit -> kit.id)
                .collect(java.util.stream.Collectors.toSet());
        int publicKits = 0;
        for (PublicKitEntry kit : snapshot.getPublicKits().values()) {
            if (configuredPublicKits.contains(kit.id())
                    || existingIds.contains(IDUtil.getPublicKitId(kit.id()))) {
                publicKits++;
            }
        }

        int playerKits = 0;
        for (String id : snapshot.getPlayerKits().keySet()) {
            if (existingIds.contains(id)) {
                playerKits++;
            }
        }

        return new ImportPlan(kitRoomPages, publicKits, playerKits);
    }

    /** Writes every item data blob in the snapshot to storage, verbatim. */
    public void applyToStorage(KitDataSnapshot snapshot) {
        runOrdered(() -> {
            List<String> written = new ArrayList<>();
            snapshot.getKitRoomPages().keySet().forEach(page -> written.add(IDUtil.getKitRoomId(page)));
            snapshot.getPublicKits().values().stream()
                    .filter(kit -> kit.data() != null)
                    .forEach(kit -> written.add(IDUtil.getPublicKitId(kit.id())));
            snapshot.getPlayerKits().keySet().forEach(written::add);
            // Queued in the same FIFO task as the writes: a read submitted before this task is
            // stale and discarded; a read submitted after it runs after the writes and sees them.
            written.forEach(invalidator);
            if (storage instanceof SQLite s) {
                s.runInTransaction(() -> writeAll(snapshot));
            } else {
                writeAll(snapshot);
            }
            // The direct writes supersede any failed write recorded for the same ids; otherwise
            // the 30s retry would replay the pre-import blob over this confirmed import.
            if (kitManager != null) {
                kitManager.forgetFailedWrites(written);
            }
            return null;
        });
    }

    private void writeAll(KitDataSnapshot snapshot) {
        for (var entry : snapshot.getKitRoomPages().entrySet()) {
            storage.saveKitDataByID(IDUtil.getKitRoomId(entry.getKey()), entry.getValue());
        }
        for (PublicKitEntry kit : snapshot.getPublicKits().values()) {
            if (kit.data() != null) {
                storage.saveKitDataByID(IDUtil.getPublicKitId(kit.id()), kit.data());
            }
        }
        for (var entry : snapshot.getPlayerKits().entrySet()) {
            storage.saveKitDataByID(entry.getKey(), entry.getValue());
        }
    }

    /** Runs on the shared storage worker when one exists, so bulk work shares its ordering. */
    private <T> T runOrdered(Supplier<T> work) {
        StorageWorkQueue queue = kitManager == null ? null : kitManager.storageWork();
        if (queue == null) {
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

    /**
     * Structure-only validation of every blob, with the inventory dimension its record type
     * requires. Safe on an asynchronous thread; item construction follows on the server thread.
     */
    public void validateItemDataStructure(KitDataSnapshot snapshot) throws InvalidKitDataException {
        for (var entry : snapshot.getKitRoomPages().entrySet()) {
            validateStructure(entry.getValue(), "kit room page " + entry.getKey(), org.pvpcore.features.kits.KitContents.ROOM_SIZE);
        }
        for (PublicKitEntry kit : snapshot.getPublicKits().values()) {
            if (kit.data() != null) {
                validateStructure(kit.data(), "public kit " + kit.id(), org.pvpcore.features.kits.KitContents.INVENTORY_SIZE);
            }
        }
        for (var entry : snapshot.getPlayerKits().entrySet()) {
            int size = IDUtil.isEnderchestId(entry.getKey())
                    ? org.pvpcore.features.kits.KitContents.ENDERCHEST_SIZE
                    : org.pvpcore.features.kits.KitContents.INVENTORY_SIZE;
            validateStructure(entry.getValue(), "player kit " + entry.getKey(), size);
        }
    }

    private void validateStructure(String data, String what, int expectedSize) throws InvalidKitDataException {
        try {
            Serializer.validateItemArrayStructure(data, expectedSize);
        } catch (Exception e) {
            throw new InvalidKitDataException("item data for " + what + " could not be validated", e);
        }
    }

    // Bounds for one server-thread batch: any one of them ends the batch.
    static final int IMPORT_VALIDATION_RECORDS_PER_BATCH = 100;
    static final long IMPORT_VALIDATION_BYTES_PER_BATCH = 8L * 1024 * 1024;
    static final int IMPORT_VALIDATION_ITEMS_PER_BATCH = 4096;
    static final long IMPORT_VALIDATION_BUDGET_NANOS = 20_000_000L;

    private record ItemRecord(String data, String what, int size) {
    }

    /**
     * Deserializes every imported record on the server thread, in bounded batches, and
     * completes only after the whole snapshot passed. Must be joined off the primary thread
     * (see {@link #joinOffMainThread}).
     */
    public CompletableFuture<Void> validateItemDataOnMainThread(KitDataSnapshot snapshot) {
        List<ItemRecord> records = new ArrayList<>();
        snapshot.getKitRoomPages().forEach((page, data) ->
                records.add(new ItemRecord(data, "kit room page " + page, KitContents.ROOM_SIZE)));
        snapshot.getPublicKits().values().forEach(kit -> {
            if (kit.data() != null) {
                records.add(new ItemRecord(kit.data(), "public kit " + kit.id(), KitContents.INVENTORY_SIZE));
            }
        });
        snapshot.getPlayerKits().forEach((id, data) -> records.add(new ItemRecord(data, "player kit " + id,
                IDUtil.isEnderchestId(id) ? KitContents.ENDERCHEST_SIZE : KitContents.INVENTORY_SIZE)));

        CompletableFuture<Void> done = new CompletableFuture<>();
        scheduleItemBatch(records, 0, done);
        return done;
    }

    /** Joins import validation, refusing to block the server thread on its own scheduled work. */
    public static void joinOffMainThread(CompletableFuture<Void> validation) {
        if (org.bukkit.Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Import validation must not be joined from the primary thread");
        }
        validation.join();
    }

    private void scheduleItemBatch(List<ItemRecord> records, int start, CompletableFuture<Void> done) {
        if (start >= records.size()) {
            done.complete(null);
            return;
        }
        try {
            scheduler.accept(() -> runItemBatch(records, start, done));
        } catch (RuntimeException rejected) {
            // Plugin disabled or scheduler refusing: the waiting import thread must not hang.
            done.completeExceptionally(rejected);
        }
    }

    private void runItemBatch(List<ItemRecord> records, int start, CompletableFuture<Void> done) {
        try {
            int index = start;
            long bytes = 0;
            int items = 0;
            long deadline = System.nanoTime() + IMPORT_VALIDATION_BUDGET_NANOS;
            while (index < records.size()
                    && index - start < IMPORT_VALIDATION_RECORDS_PER_BATCH
                    && bytes < IMPORT_VALIDATION_BYTES_PER_BATCH
                    && items < IMPORT_VALIDATION_ITEMS_PER_BATCH
                    && (index == start || System.nanoTime() < deadline)) {
                ItemRecord record = records.get(index++);
                bytes += record.data().length();
                items += record.size();
                Serializer.decodeItemArrayStrict(record.data(), record.size());
            }
            scheduleItemBatch(records, index, done);
        } catch (Throwable failure) {
            done.completeExceptionally(failure);
        }
    }

    private static boolean isPresent(String data) {
        return data != null;
    }
}
