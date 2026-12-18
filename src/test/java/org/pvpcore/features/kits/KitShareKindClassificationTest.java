package org.pvpcore.features.kits;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KitShareKindClassificationTest {

    @Test
    void recordedKindWinsOverArrayLength() {
        assertEquals(KitKind.ENDERCHEST,
                KitShareManager.classifyShareKind(KitKind.ENDERCHEST, KitContents.ENDERCHEST_SIZE));
        assertEquals(KitKind.KIT,
                KitShareManager.classifyShareKind(KitKind.KIT, KitContents.INVENTORY_SIZE));
    }

    @Test
    void aRecordedKindNeverAppliesToAnotherInventory() {
        assertNull(KitShareManager.classifyShareKind(KitKind.ENDERCHEST, KitContents.INVENTORY_SIZE));
        assertNull(KitShareManager.classifyShareKind(KitKind.KIT, KitContents.ENDERCHEST_SIZE));
    }

    @Test
    void legacyCodesWithoutAKindFallBackToTheArrayLength() {
        assertEquals(KitKind.ENDERCHEST, KitShareManager.classifyShareKind(null, KitContents.ENDERCHEST_SIZE));
        assertEquals(KitKind.KIT, KitShareManager.classifyShareKind(null, KitContents.INVENTORY_SIZE));
        assertNull(KitShareManager.classifyShareKind(null, 0));
        assertNull(KitShareManager.classifyShareKind(null, KitContents.ROOM_SIZE));
    }
}
