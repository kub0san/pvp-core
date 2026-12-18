package org.pvpcore.features.kits;

import org.pvpcore.config.ConfigFiles;
import org.pvpcore.storage.StorageWorkQueue;
import org.pvpcore.storage.kits.KitStorageException;
import org.pvpcore.storage.kits.StorageManager;
import org.pvpcore.storage.kits.sql.SQLite;
import org.pvpcore.util.kits.IDUtil;
import org.pvpcore.util.kits.Serializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

import static org.pvpcore.storage.kits.KitStorageException.Operation.READ;

/**
 * Persistence mechanics for kits: DB encode/decode, storage work queue, failed writes and retry.
 * Package-private helper owned by {@link KitManager}; not exposed through {@link KitsContext}.
 */
final class KitRecordStore {
    static final String DELETED = "!delete"; // why: internal storage sentinel constant retained as shared static marker.

    private final KitsContext context;
    private final KitCache cache;
    private final StorageWorkQueue storageWork;
    private final Logger logger;
    private final Map<String, String> failedWrites = new ConcurrentHashMap<>();
    private final StorageGenerations generations = new StorageGenerations();
    /** Publications waiting for their bounded slice of the server thread. */
    private static final int PUBLIC_KIT_DECODE_BATCH = 10;
    private final java.util.Queue<Publication> publications = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final java.util.concurrent.atomic.AtomicBoolean publicationScheduled =
            new java.util.concurrent.atomic.AtomicBoolean();

    private record Publication(String id, Runnable work) {
    }
    /** Recovery files still on disk and the kit ids they may contain (see replayRecoveryFiles). */
    private final Map<Path, ConcurrentHashMap<String, String>> recoveryEntries = new ConcurrentHashMap<>();

    KitRecordStore(KitsContext context, KitCache cache) {
        this.context = java.util.Objects.requireNonNull(context, "context");
        this.cache = java.util.Objects.requireNonNull(cache, "cache");
        StorageWorkQueue queue = context.storageWork();
        this.logger = context.plugin().getLogger();
        this.storageWork = queue != null ? queue : new StorageWorkQueue(logger);
        if (queue == null) {
            context.setStorageWork(this.storageWork);
        }
    }

    private StorageManager storageManager() {
        StorageManager storageManager = context.storageManager();
        if (storageManager == null) {
            throw new IllegalStateException("Storage manager is not initialized");
        }
        return storageManager;
    }

    StorageWorkQueue storageWork() {
        return storageWork;
    }

    static boolean isStoredData(String data) {
        return data != null && !DELETED.equals(data);
    }

    static ItemStack[] decodeKit(String data, int size) throws IOException {
        ItemStack[] kit = Serializer.itemStackArrayFromBase64(data);
        // If length is 0, it was a legacy "deleted" string. Skip it silently.
        if (kit.length == 0) {
            return null;
        }
        // The lenient decoder salvages whatever it could read from a truncated blob; such a
        // partial array must never be cached as a complete kit, because autosave or purge
        // would then write the salvaged nulls back and delete the undecodable tail for good.
        Serializer.validateItemArrayStructure(data, size);
        if (!KitContents.hasSize(kit, size)) throw new IOException("Expected " + size + " inventory slots");
        return kit;
    }

    /** A read outside the worker waits at most this long for its ordered turn. */
    private static final long READ_TIMEOUT_SECONDS = 30;

    String readStoredData(String id) {
        String pending = failedWrites.get(id);
        if (pending != null) {
            return pending;
        }
        if (storageWork.isWorkerThread()) {
            // Reentrant: already inside the ordering boundary, a queued task would wait for itself.
            return storageManager().getKitDataByID(id);
        }
        // Every storage read is ordered on the single storage worker so it cannot interleave
        // with a write or a transaction running there.
        try {
            return storageWork.supply(() -> storageManager().getKitDataByID(id))
                    .get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KitStorageException(READ, id, e);
        } catch (ExecutionException | TimeoutException e) {
            throw new KitStorageException(READ, id, e);
        }
    }

    void writeStoredData(String key, String data) {
        if (DELETED.equals(data)) storageManager().deleteKitByID(key);
        else storageManager().saveKitDataByID(key, data);
    }

    long generation(String id) {
        return generations.get(id);
    }

    /** Makes any read snapshot captured for {@code id} stale. */
    void invalidate(String id) {
        generations.bump(id);
    }

    boolean isCurrent(String id, long captured) {
        return generations.isCurrent(id, captured);
    }

    CompletableFuture<Void> queueWrite(String key, String data) {
        // Bump at enqueue time: a read already in flight must be considered stale as soon as
        // a newer write is submitted, not only after it commits.
        generations.bump(key);
        return storageWork.run(() -> {
            try {
                writeStoredData(key, data);
                failedWrites.remove(key);
                invalidateRecoveryEntry(key);
            } catch (RuntimeException e) {
                failedWrites.put(key, data);
                throw e;
            }
        }, () -> failedWrites.put(key, data));
    }

    /**
     * A newer successful write makes any older failed-write record for the same id obsolete.
     * Otherwise a previously failed replay could overwrite this value after another restart.
     */
    private void invalidateRecoveryEntry(String id) {
        for (Map.Entry<Path, ConcurrentHashMap<String, String>> file : recoveryEntries.entrySet()) {
            if (file.getValue().remove(id) == null) continue;
            if (file.getValue().isEmpty()) {
                recoveryEntries.remove(file.getKey());
                try {
                    FailedWriteRecovery.markApplied(file.getKey());
                } catch (IOException e) {
                    logger.warning("Cannot retire superseded recovery file " + file.getKey().getFileName()
                            + ": " + e.getMessage());
                }
            } else {
                FailedWriteRecovery.rewrite(file.getKey(), file.getValue());
            }
        }
    }

    Map<String, String> pendingWritesSnapshot() {
        return Map.copyOf(failedWrites);
    }

    /**
     * Drops failed-write records for ids whose stored data was just rewritten directly.
     * Must run on the storage worker inside the same task as the direct write, so a
     * concurrent failure recorded later is never forgotten.
     */
    void forgetFailedWrites(Iterable<String> ids) {
        for (String id : ids) {
            failedWrites.remove(id);
            invalidateRecoveryEntry(id);
        }
    }

    CompletableFuture<Void> retryFailedWrites() {
        List<CompletableFuture<Void>> writes = new ArrayList<>();
        failedWrites.forEach((key, data) -> writes.add(storageWork.run(() -> {
            if (!data.equals(failedWrites.get(key))) return;
            writeStoredData(key, data);
            failedWrites.remove(key, data);
        })));
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
    }

    /**
     * Restores writes that were recorded as failed on a previous shutdown. Called on enable
     * before cache loading; waits for the recovered writes to commit so the subsequent reads
     * cannot cache stale pre-recovery data.
     */
    void replayRecoveryFiles() {
        Path folder = context.plugin().getDataFolder().toPath();
        for (Path file : FailedWriteRecovery.files(folder)) {
            try {
                ConcurrentHashMap<String, String> entries = new ConcurrentHashMap<>();
                for (FailedWriteRecovery.Entry entry : FailedWriteRecovery.readFile(file)) {
                    if (entry.data() != null) {
                        entries.put(entry.id(), entry.data());
                        failedWrites.putIfAbsent(entry.id(), entry.data());
                    }
                }
                if (entries.isEmpty()) continue;
                recoveryEntries.put(file, entries);
                try {
                    retryFailedWrites().get(30, TimeUnit.SECONDS);
                    FailedWriteRecovery.markApplied(file);
                    recoveryEntries.remove(file);
                } catch (TimeoutException e) {
                    logger.warning("Timed out replaying " + file.getFileName() + "; keeping it for retry");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    logger.warning("Interrupted while replaying " + file.getFileName() + "; keeping it for retry");
                } catch (ExecutionException e) {
                    logger.warning("Failed to replay " + file.getFileName() + "; keeping it for retry: " + e.getMessage());
                } catch (IOException e) {
                    logger.warning("Cannot retire recovery file " + file.getFileName() + ": " + e.getMessage());
                }
            } catch (RuntimeException e) {
                logger.warning("Cannot read recovery file " + file.getFileName() + ": " + e.getMessage());
            }
        }
    }

    CompletableFuture<Void> saveKitToDB(String key) {
        return saveKitToDB(key, cache.getRaw(key));
    }

    /** Persists exactly this snapshot, never whatever the cache happens to hold later. */
    CompletableFuture<Void> saveKitToDB(String key, ItemStack[] contents) {
        ItemStack[] snapshot = KitContents.copy(contents);
        if (snapshot == null) return CompletableFuture.completedFuture(null);
        String data = Serializer.itemStackArrayToBase64(snapshot);
        return queueWrite(key, data);
    }

    CompletableFuture<Void> savePublicKitToDB(String id) {
        return saveKitToDB(IDUtil.getPublicKitId(id));
    }

    void savePlayerKitsToDB(UUID uuid, int max) {
        Map<String, String> writes = new LinkedHashMap<>();
        for (int i = 1; i <= max; i++) {
            addPendingWrite(writes, IDUtil.getPlayerKitId(uuid, i));
            addPendingWrite(writes, IDUtil.getECId(uuid, i));
        }
        if (writes.isEmpty()) return;
        Map<String, KitCache.Mutation> mutations = new LinkedHashMap<>();
        writes.keySet().forEach(key -> mutations.put(key, cache.beginMutation(key, cache.getRaw(key))));
        // Same staleness guarantee as queueWrite: a read in flight is stale from enqueue time.
        writes.keySet().forEach(generations::bump);
        storageWork.run(() -> {
            try {
                writeBatch(writes);
            } catch (RuntimeException e) {
                // All writes rolled back together, so all their recovery entries stay live.
                writes.forEach(failedWrites::put);
                throw e;
            }
            writes.keySet().forEach(key -> {
                failedWrites.remove(key);
                invalidateRecoveryEntry(key);
            });
        }, () -> writes.forEach(failedWrites::put)).whenComplete((unused, error) -> {
            if (error == null) mutations.values().forEach(cache::mutationCommitted);
            else mutations.values().forEach(cache::mutationFailed);
        });
    }

    private void addPendingWrite(Map<String, String> writes, String key) {
        // ItemStack access (copy + serialization) must stay on the thread that owns the
        // inventory; only the resulting blob is handed to the storage worker.
        ItemStack[] snapshot = KitContents.copy(cache.getRaw(key));
        if (snapshot != null) {
            writes.put(key, Serializer.itemStackArrayToBase64(snapshot));
        }
    }

    private void writeBatch(Map<String, String> writes) {
        StorageManager storage = storageManager();
        if (storage instanceof SQLite sqlite) {
            sqlite.runInTransaction(() -> writes.forEach(this::writeStoredData));
        } else {
            writes.forEach(this::writeStoredData);
        }
    }

    CompletableFuture<Void> loadKitEntryFromDB(String id, int size) {
        long captured = generation(id);
        CompletableFuture<Void> done = new CompletableFuture<>();
        storageWork.<String>supply(() -> readStoredData(id)).whenComplete((data, error) -> {
            if (error != null) {
                done.completeExceptionally(error);
                return;
            }
            try {
                context.plugin().getServer().getScheduler().runTask(context.plugin(), () -> {
                    try {
                        KitPublish.publish(cache, generations, id, data, size, captured, logger);
                        done.complete(null);
                    } catch (Throwable failure) {
                        done.completeExceptionally(failure);
                    }
                });
            } catch (IllegalStateException disabled) {
                done.completeExceptionally(disabled); // plugin disabled: nothing may publish
            }
        });
        return done;
    }

    CompletableFuture<Void> loadPlayerKitFromDB(UUID uuid, int slot) {
        return loadKitEntryFromDB(IDUtil.getPlayerKitId(uuid, slot), KitContents.INVENTORY_SIZE);
    }

    CompletableFuture<Void> loadPlayerEnderchestFromDB(UUID uuid, int slot) {
        return loadKitEntryFromDB(IDUtil.getECId(uuid, slot), KitContents.ENDERCHEST_SIZE);
    }

    /**
     * Queues the public-kit read on the storage worker and tracks its lifecycle state. Callers
     * may join the returned future from any thread: publication happens on the server thread.
     */
    CompletableFuture<Void> loadPublicKitFromDB(String id) {
        String key = IDUtil.getPublicKitId(id);
        CompletableFuture<Void> existing = cache.publicLoad(id);
        if (existing != null) {
            return existing;
        }
        CompletableFuture<Void> created = new CompletableFuture<>();
        if (cache.registerPublicLoad(id, created) != created) {
            return cache.publicLoad(id);
        }
        long config = cache.configGeneration();
        long captured = generation(key);
        storageWork.<String>supply(() -> readStoredData(key)).whenComplete((data, error) -> {
            if (error != null) {
                cache.finishPublicLoad(id, PublicKitState.FAILED, error);
                return;
            }
            enqueuePublication(id, () -> finishPublicKitLoad(id, key, data, captured, config));
        });
        return created;
    }

    /** Server thread only: publishes one public kit and records its terminal state. */
    private void finishPublicKitLoad(String id, String key, String data, long captured, long config) {
        if (cache.configGeneration() != config) {
            return; // reloaded: the old future was already cancelled, never publish into the new registry
        }
        KitPublish.Outcome outcome = KitPublish.publish(cache, generations, key, data,
                KitContents.INVENTORY_SIZE, captured, logger);
        switch (outcome) {
            case PUBLISHED -> cache.finishPublicLoad(id, PublicKitState.LOADED, null);
            case ABSENT -> cache.finishPublicLoad(id, PublicKitState.MISSING, null);
            case CORRUPT -> cache.finishPublicLoad(id, PublicKitState.FAILED,
                    new IllegalStateException("Corrupt public kit: " + id));
            case DISCARDED -> cache.finishPublicLoad(id, PublicKitState.UNLOADED, null);
        }
    }

    /**
     * Publications are drained a bounded number per tick, so 5,000 configured public kits
     * cannot all decode in one tick.
     */
    private void enqueuePublication(String id, Runnable work) {
        publications.add(new Publication(id, work));
        schedulePublications();
    }

    private void schedulePublications() {
        if (!publicationScheduled.compareAndSet(false, true)) return;
        try {
            context.plugin().getServer().getScheduler().runTask(context.plugin(), this::drainPublications);
        } catch (IllegalStateException disabled) {
            publicationScheduled.set(false);
            failPublications(disabled);
        }
    }

    private void drainPublications() {
        try {
            for (int i = 0; i < PUBLIC_KIT_DECODE_BATCH; i++) {
                Publication next = publications.poll();
                if (next == null) break;
                next.work().run();
            }
        } finally {
            publicationScheduled.set(false);
            if (!publications.isEmpty()) schedulePublications();
        }
    }

    private void failPublications(Throwable failure) {
        Publication next;
        while ((next = publications.poll()) != null) {
            cache.finishPublicLoad(next.id(), PublicKitState.UNLOADED, failure);
        }
    }

    boolean deleteCachedKit(String id) {
        if (!cache.contains(id)) return false;
        cache.remove(id);
        queueWrite(id, DELETED);
        return true;
    }

    CompletableFuture<Void> queueDelete(String id) {
        return queueWrite(id, DELETED);
    }

    void deletePublicKit(String id) {
        String key = IDUtil.getPublicKitId(id);
        cache.remove(key);
        queueWrite(key, DELETED);
    }

    void shutdown() {
        // close() returns only after the storage worker terminated, so failedWrites below is final.
        storageWork.close();
        if (!storageWork.isTerminatedSafely()) {
            logger.severe("Storage worker did not terminate; skipping the recovery file so it cannot race a live worker");
            return;
        }
        if (!failedWrites.isEmpty()) {
            YamlConfiguration recovery = new YamlConfiguration();
            // SQLite is the only backend; the old config key never existed and wrote null.
            recovery.set("storage-type", "sqlite");
            failedWrites.forEach((id, data) -> recovery.set((DELETED.equals(data) ? "delete." : "kits.") + id, DELETED.equals(data) ? true : data));
            try {
                Path file = context.plugin().getDataFolder().toPath().resolve("failed-kit-writes-" + System.currentTimeMillis() + ".yml");
                ConfigFiles.write(recovery, file);
                logger.severe("Failed kit saves retained in " + file.getFileName() + ". Restore them before using a different backend.");
            } catch (IOException e) {
                logger.severe("Cannot write kit recovery file: " + e.getMessage());
            }
        }
    }
}
