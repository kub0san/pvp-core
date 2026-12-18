package org.pvpcore.util;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** B-P1-01: the bundled specs must carry the obsolete keys, not an empty list. */
class ConfigUpdaterRemovedKeysTest {

    @Test
    void bundledSpecsListObsoleteKeys() throws Exception {
        Field field = ConfigUpdater.class.getDeclaredField("BUNDLED_CONFIGS");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<ConfigUpdater.ConfigSpec> specs = (List<ConfigUpdater.ConfigSpec>) field.get(null);
        Map<String, List<String>> removed = specs.stream()
                .collect(Collectors.toMap(ConfigUpdater.ConfigSpec::path, ConfigUpdater.ConfigSpec::removedKeys));

        assertTrue(removed.get("messages.yml").containsAll(List.of(
                "teleportation.rtp-setup-prompt",
                "teleportation.rtp-setup-cancelled",
                "teleportation.rtp-region-added",
                "teleportation.rtp-setup-invalid-name",
                "teleportation.teleport-busy",
                "teleportation.rtp-no-region")));
        assertEquals(List.of("default-region"), removed.get("teleport/rtp.yml"));
    }
}
