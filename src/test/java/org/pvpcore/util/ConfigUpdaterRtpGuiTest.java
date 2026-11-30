package org.pvpcore.util;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** BUILD2-8: rtp-gui.yml must ship as a bundled default and be managed by ConfigUpdater. */
class ConfigUpdaterRtpGuiTest {

    @Test
    void rtpGuiYmlIsBundledAsAResource() {
        assertNotNull(getClass().getClassLoader().getResource("rtp-gui.yml"));
    }

    @Test
    void rtpGuiYmlIsListedInBundledConfigs() throws Exception {
        Field field = ConfigUpdater.class.getDeclaredField("BUNDLED_CONFIGS");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<ConfigUpdater.ConfigSpec> specs = (List<ConfigUpdater.ConfigSpec>) field.get(null);

        assertTrue(specs.stream().anyMatch(spec -> spec.path().equals("rtp-gui.yml")));
    }
}
