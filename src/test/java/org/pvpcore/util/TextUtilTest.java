package org.pvpcore.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Issue #89: malformed MiniMessage must degrade to plain text, not abort the caller. */
class TextUtilTest {

    @Test
    void malformedMiniMessageFallsBackToPlainText() {
        String malformed = "<red";

        Component parsed = TextUtil.parse(malformed);

        assertNotNull(parsed);
        assertEquals(malformed, PlainTextComponentSerializer.plainText().serialize(parsed));
    }

    @Test
    void validMiniMessageStillParses() {
        assertEquals("hello", PlainTextComponentSerializer.plainText()
                .serialize(TextUtil.parse("<red>hello</red>")));
    }
}
