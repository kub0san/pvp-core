package org.pvpcore.features.kits;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitCachePublicStateTest {

    @Test
    void duplicateLoadsShareOneFuture() {
        KitCache cache = new KitCache();
        CompletableFuture<Void> first = cache.registerPublicLoad("x", new CompletableFuture<>());
        CompletableFuture<Void> second = cache.registerPublicLoad("x", new CompletableFuture<>());

        assertSame(first, second);
        assertEquals(PublicKitState.LOADING, cache.publicState("x"));
    }

    @Test
    void finishingCompletesTheFutureAndRecordsTheState() {
        KitCache cache = new KitCache();
        CompletableFuture<Void> future = cache.registerPublicLoad("x", new CompletableFuture<>());

        cache.finishPublicLoad("x", PublicKitState.LOADED, null);

        assertTrue(future.isDone());
        assertEquals(PublicKitState.LOADED, cache.publicState("x"));
    }

    @Test
    void aFailedLoadCompletesExceptionally() {
        KitCache cache = new KitCache();
        CompletableFuture<Void> future = cache.registerPublicLoad("x", new CompletableFuture<>());

        cache.finishPublicLoad("x", PublicKitState.FAILED, new IllegalStateException("boom"));

        assertTrue(future.isCompletedExceptionally());
        assertEquals(PublicKitState.FAILED, cache.publicState("x"));
    }

    @Test
    void clearingCancelsPendingLoadsAndMarksEverythingUnloaded() {
        KitCache cache = new KitCache();
        cache.registerPublicKit(new PublicKit("x", "X", org.bukkit.Material.CHEST));
        CompletableFuture<Void> future = cache.registerPublicLoad("x", new CompletableFuture<>());
        long before = cache.configGeneration();

        cache.clearPublicKits();

        assertTrue(cache.configGeneration() > before);
        assertEquals(PublicKitState.UNLOADED, cache.publicState("x"));
        assertTrue(future.isCompletedExceptionally());
    }

    @Test
    void registeringTheSameIdTwiceKeepsOneEntry() {
        KitCache cache = new KitCache();
        cache.registerPublicKit(new PublicKit("x", "X", org.bukkit.Material.CHEST));
        cache.registerPublicKit(new PublicKit("x", "X renamed", org.bukkit.Material.CHEST));

        assertEquals(1, cache.getPublicKitList().size());
        assertEquals("X renamed", cache.findPublicKit("x").name);
    }

    @Test
    void unknownIdIsUnloaded() {
        assertEquals(PublicKitState.UNLOADED, new KitCache().publicState("never"));
    }
}
