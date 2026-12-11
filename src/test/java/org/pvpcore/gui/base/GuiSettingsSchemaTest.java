package org.pvpcore.gui.base;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiSettingsSchemaTest {

    @Test
    void customizeEnchantTogglesAreReloadImpact() {
        Map<String, GuiSettingsSchema.Def> byPath = GuiSettingsSchema.groups().stream()
                .flatMap(g -> g.defs().stream())
                .collect(Collectors.toMap(GuiSettingsSchema.Def::path, d -> d, (a, b) -> a));
        assertEquals(GuiSettingsSchema.Impact.RELOAD,
                byPath.get("customize.enchantments.allow-over-levelled").impact());
        assertEquals(GuiSettingsSchema.Impact.RELOAD,
                byPath.get("customize.enchantments.allow-incompatible").impact());
        // Pre-existing entries untouched (out of scope):
        assertEquals(GuiSettingsSchema.Impact.LIVE,
                byPath.get("item-filter.enchantments.allow-incompatible").impact());
    }
}
