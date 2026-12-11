package org.pvpcore.gui.base;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiThemePagerTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void leftAdvancesAndWraps() {
        assertEquals(1, GuiTheme.pagerTarget(ClickType.LEFT, 0, 3));
        assertEquals(0, GuiTheme.pagerTarget(ClickType.LEFT, 2, 3));
    }

    @Test
    void rightGoesBackAndWraps() {
        assertEquals(2, GuiTheme.pagerTarget(ClickType.RIGHT, 0, 3));
        assertEquals(1, GuiTheme.pagerTarget(ClickType.RIGHT, 2, 3));
    }

    @Test
    void shiftClicksJumpToEnds() {
        assertEquals(2, GuiTheme.pagerTarget(ClickType.SHIFT_LEFT, 0, 3));
        assertEquals(2, GuiTheme.pagerTarget(ClickType.SHIFT_LEFT, 1, 3));
        assertEquals(2, GuiTheme.pagerTarget(ClickType.SHIFT_LEFT, 2, 3));
        assertEquals(0, GuiTheme.pagerTarget(ClickType.SHIFT_RIGHT, 0, 3));
        assertEquals(0, GuiTheme.pagerTarget(ClickType.SHIFT_RIGHT, 1, 3));
        assertEquals(0, GuiTheme.pagerTarget(ClickType.SHIFT_RIGHT, 2, 3));
    }

    @Test
    void singlePageAlwaysStaysAtZero() {
        for (ClickType click : ClickType.values()) {
            assertEquals(0, GuiTheme.pagerTarget(click, 0, 1), click.name());
        }
    }

    @Test
    void doubleClickIsTreatedAsNext() {
        assertEquals(1, GuiTheme.pagerTarget(ClickType.DOUBLE_CLICK, 0, 3));
    }

    @Test
    void pageItemHintNamesEndsAsLastFirst() {
        var meta = GuiTheme.pageItem(0, 3).getItemMeta();
        String lore = meta.lore().stream()
                .map(c -> PlainTextComponentSerializer.plainText().serialize(c))
                .reduce("", (a, b) -> a + "\n" + b);
        assertTrue(lore.contains("last/first"), lore);
    }
}
