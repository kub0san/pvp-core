package org.pvpcore.features.kits;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitLoadPolicyTest {

    @Test
    void defaultsAreFiveSecondsAndDropOverflow() {
        KitLoadPolicy policy = KitLoadPolicy.from(new YamlConfiguration());
        assertEquals(5, policy.cooldownSeconds());
        assertTrue(policy.overflowDrop());
    }

    @Test
    void destroyOverflowAndZeroCooldownParse() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("kits.load-cooldown-seconds", 0);
        yaml.set("kits.load-overflow", "destroy");
        KitLoadPolicy policy = KitLoadPolicy.from(yaml);
        assertEquals(0, policy.cooldownSeconds());
        assertFalse(policy.overflowDrop());
    }

    @Test
    void negativeCooldownClampsToZero() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("kits.load-cooldown-seconds", -30);
        assertEquals(0, KitLoadPolicy.from(yaml).cooldownSeconds());
    }
}
