package org.pvpcore.features.practice.model;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.pvpcore.features.practice.config.PracticeConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BotSettingsTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void pingAndCooldownClampAndKitCopies() {
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        settings.setPingMs(9000);
        assertEquals(500, settings.getPingMs());
        settings.setPingMs(-1);
        assertEquals(0, settings.getPingMs());
        settings.setShieldCooldownSeconds(-5);
        assertEquals(0.0, settings.getShieldCooldownSeconds());

        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemStack[] kit = new ItemStack[41];
        kit[0] = sword;
        settings.setKitContents(kit, "test");
        sword.setAmount(7);                    // mutating the source must not leak in
        assertEquals(1, settings.getKitContents()[0].getAmount());
        settings.getKitContents()[0].setAmount(5); // mutating the copy must not leak in
        assertEquals(1, settings.getKitContents()[0].getAmount());
        assertEquals("test", settings.activeKitLabel());
    }
}
