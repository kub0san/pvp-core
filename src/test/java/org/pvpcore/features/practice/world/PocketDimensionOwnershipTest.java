package org.pvpcore.features.practice.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PocketDimensionOwnershipTest {

    @Test
    void unmarkedLoadedWorldIsRefused() {
        // e.g. world-name: world pointing at the live overworld
        assertEquals(PocketDimensionManager.Ownership.REFUSE,
                PocketDimensionManager.ownership(true, true, false));
    }

    @Test
    void unmarkedExistingFolderIsRefusedEvenWhenNotLoaded() {
        // Multiverse-style world not loaded yet: creating it would still hijack it.
        assertEquals(PocketDimensionManager.Ownership.REFUSE,
                PocketDimensionManager.ownership(false, true, false));
    }

    @Test
    void markedWorldIsStillManaged() {
        assertEquals(PocketDimensionManager.Ownership.ADOPT,
                PocketDimensionManager.ownership(true, true, true));
        assertEquals(PocketDimensionManager.Ownership.RECREATE,
                PocketDimensionManager.ownership(false, true, true));
    }

    @Test
    void missingWorldIsCreated() {
        assertEquals(PocketDimensionManager.Ownership.CREATE,
                PocketDimensionManager.ownership(false, false, false));
    }
}
