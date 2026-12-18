package org.pvpcore.features.kits;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitRecordStoreTest {

    /** Regression for #7: "error" is valid stored data, not a missing-kit marker. */
    @Test
    void errorStringIsValidStoredData() {
        assertTrue(KitRecordStore.isStoredData("error"));
        assertTrue(KitRecordStore.isStoredData("whatever"));
        assertFalse(KitRecordStore.isStoredData(null));
        assertFalse(KitRecordStore.isStoredData(KitRecordStore.DELETED));
    }

    /** #128: a truncated blob must not be cached as a complete 41-slot kit. */
    @Test
    void truncatedKitIsRejectedInsteadOfDecodedPartially() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(out)) {
            data.writeInt(41);   // declares a full inventory
            data.writeInt(64);   // first item claims 64 bytes...
            data.write(new byte[4]); // ...but only 4 follow
        }
        String blob = Base64.getEncoder().encodeToString(out.toByteArray());

        assertThrows(IOException.class, () -> KitRecordStore.decodeKit(blob, 41));
    }
}
