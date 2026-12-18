package org.pvpcore.features.teleport.rtp;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.features.teleport.TeleportModule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** GUI edits must report whether the file was actually saved, and never overwrite a corrupt file. */
class RtpModuleSaveResultTest {

    @TempDir
    Path folder;

    private ServerMock server;
    private TeleportModule teleport;
    private RtpModule rtp;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        teleport = new TeleportModule(plugin);
        teleport.enable();
        rtp = new RtpModule(plugin, teleport, teleport.service(), folder.toFile());
    }

    @AfterEach
    void tearDown() {
        teleport.disable();
        MockBukkit.unmock();
    }

    @Test
    void successfulEditReturnsTrueAndWritesTheValue() throws IOException {
        assertTrue(rtp.updateSetting("warmup-seconds", 7));

        assertTrue(Files.readString(folder.resolve("rtp.yml")).contains("warmup-seconds: 7"));
    }

    @Test
    void corruptFileReturnsFalseAndIsLeftUntouched() throws IOException {
        Path file = folder.resolve("rtp.yml");
        Files.writeString(file, "broken: [unclosed");

        assertFalse(rtp.updateSetting("warmup-seconds", 7));

        assertEquals("broken: [unclosed", Files.readString(file));
    }
}
