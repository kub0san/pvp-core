package org.pvpcore.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreConfigLoaderTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Regression for #8: malformed YAML must not abort the owning module's enable. */
    @Test
    void invalidYamlFallsBackWithoutThrowing() throws Exception {
        PluginMock plugin = MockBukkit.createMockPlugin();
        String raw = "key: [unclosed\n";
        File file = new File(plugin.getDataFolder(), "broken.yml");
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), raw, StandardCharsets.UTF_8);

        var result = assertDoesNotThrow(() ->
                CoreConfigLoader.loadWithStatus(plugin, "broken.yml", List.of()));

        assertNotNull(result.config());
        assertEquals(raw, Files.readString(file.toPath(), StandardCharsets.UTF_8),
                "a malformed admin file must not be silently overwritten");
    }

    /** B-P1-01: listed obsolete keys are dropped; every other admin value survives. */
    @Test
    void removedKeysAreDroppedAndOtherValuesKept() throws Exception {
        PluginMock plugin = MockBukkit.createMockPlugin();
        File file = new File(plugin.getDataFolder(), "legacy.yml");
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(),
                "keep: admin\nobsolete: old\nnested:\n  dead: x\n  live: y\n",
                StandardCharsets.UTF_8);

        var result = CoreConfigLoader.loadWithStatus(plugin, "legacy.yml",
                List.of("obsolete", "nested.dead"));

        assertTrue(result.changed());
        assertFalse(result.config().contains("obsolete"));
        assertFalse(result.config().contains("nested.dead"));
        assertEquals("admin", result.config().getString("keep"));
        assertEquals("y", result.config().getString("nested.live"));

        String written = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        assertFalse(written.contains("obsolete"), "the obsolete key must be gone from disk");
        assertTrue(written.contains("admin"), "the admin value must be preserved");
    }
}
