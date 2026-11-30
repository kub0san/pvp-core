package org.pvpcore.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Missing message keys must reach the admin log, never the player. */
class MessagesTest {

    private static final String MISSING_KEY = "feedback.missing.key";

    private PluginMock plugin;
    private Logger logger;
    private Handler handler;
    private boolean parentHandlers;
    private List<String> warnings;

    @BeforeEach
    void setUp() throws Exception {
        MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin("messages-feedback-test");
        warnings = new ArrayList<>();
        logger = plugin.getLogger();
        parentHandlers = logger.getUseParentHandlers();
        logger.setUseParentHandlers(false);
        handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);

        File file = new File(plugin.getDataFolder(), "messages.yml");
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), "existing-key: \"Hello <player>!\"\n", StandardCharsets.UTF_8);
    }

    @AfterEach
    void tearDown() {
        logger.removeHandler(handler);
        logger.setUseParentHandlers(parentHandlers);
        MockBukkit.unmock();
    }

    @Test
    void missingKeyIsSafeForPlayersAndWarnsOnce() {
        Messages messages = Messages.load(plugin, new File(plugin.getDataFolder(), "messages.yml"),
                "messages-feedback-test-bundle.yml");

        String fallback = plain(messages.get(MISSING_KEY));
        assertFalse(fallback.contains("Missing message"), "raw key leaked to players: " + fallback);
        assertTrue(fallback.contains("internal error"), "no user-safe fallback: " + fallback);

        messages.component(MISSING_KEY);
        messages.get(MISSING_KEY);

        assertEquals(1, warnings.stream().filter(w -> w.contains(MISSING_KEY)).count(),
                "repeated lookups must warn once: " + warnings);
        assertTrue(warnings.contains("Missing message key: " + MISSING_KEY), "admin warning missing: " + warnings);
    }

    @Test
    void presentKeysStillResolve() {
        Messages messages = Messages.load(plugin, new File(plugin.getDataFolder(), "messages.yml"),
                "messages-feedback-test-bundle.yml");

        assertEquals("Hello Steve!", plain(messages.get("existing-key", "player", "Steve")));
        assertTrue(warnings.isEmpty(), "present keys must not warn: " + warnings);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
