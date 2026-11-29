package org.pvpcore.features.kits;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertTrue;

class KitsThreadVisibilityTest {

    /** C2-06: the async keep-alive reads these fields outside the main thread. */
    @Test
    void asyncKeepAliveFieldsAreVolatile() throws Exception {
        assertVolatile(KitsContext.class, "storageManager");
        assertVolatile(KitsContext.class, "kitManager");
        assertVolatile(Kits.class, "storageManager");
        assertVolatile(Kits.class, "plugin");
    }

    private static void assertVolatile(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        assertTrue(Modifier.isVolatile(field.getModifiers()),
                owner.getSimpleName() + "." + name + " must be volatile for the async keep-alive");
    }
}
