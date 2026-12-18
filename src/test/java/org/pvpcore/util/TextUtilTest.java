package org.pvpcore.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Direct coverage for the legacy-code conversion that messages and item text rely on,
 * plus issue #89: malformed MiniMessage must degrade to plain text, not abort the caller.
 */
class TextUtilTest {

    @Test
    void convertsLegacyColorCodesToTags() {
        assertEquals("<reset><green>Hello", TextUtil.legacyCodesToTags("\u00A7aHello"));
        assertEquals("<reset><red>x<reset><gold>y", TextUtil.legacyCodesToTags("\u00A7cx\u00A76y"));
    }

    @Test
    void convertsHexColorsToTags() {
        assertEquals("<reset><#123456>", TextUtil.legacyCodesToTags("\u00A7x\u00A71\u00A72\u00A73\u00A74\u00A75\u00A76"));
    }

    @Test
    void keepsFormattingCodesWithoutReset() {
        assertEquals("<bold>", TextUtil.legacyCodesToTags("\u00A7l"));
        assertEquals("<reset>", TextUtil.legacyCodesToTags("\u00A7r"));
    }

    @Test
    void dropsStraySectionSigns() {
        assertEquals("azb", TextUtil.legacyCodesToTags("a\u00A7zb"));
    }

    @Test
    void leavesPlainTextUntouched() {
        assertEquals("plain text", TextUtil.legacyCodesToTags("plain text"));
    }

    @Test
    void serializesMiniMessageToLegacyText() {
        assertEquals("\u00A7chi", TextUtil.toLegacy("<red>hi"));
        assertTrue(TextUtil.toLegacy("<reset><red>hi").startsWith("\u00A7r"));
        assertEquals("\u00A7l", TextUtil.formattingPrefix("<bold>"));
    }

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
