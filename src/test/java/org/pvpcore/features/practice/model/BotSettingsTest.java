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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void handSettingsDefaultClampAndCopy() {
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        assertEquals(BotHand.AUTO, settings.getTotemHand());
        assertEquals(BotHand.AUTO, settings.getShieldHand());
        assertFalse(settings.isDoubleTotem());

        settings.setTotemHand(BotHand.MAINHAND);
        settings.setShieldHand(BotHand.OFFHAND);
        settings.setDoubleTotem(true);
        settings.setTotemHand(null); // clamped to AUTO, never null
        assertEquals(BotHand.AUTO, settings.getTotemHand());

        BotSettings copy = settings.copy();
        assertEquals(BotHand.OFFHAND, copy.getShieldHand());
        assertTrue(copy.isDoubleTotem());
        assertEquals(BotHand.AUTO, copy.getTotemHand());
    }

    @Test
    void gravityAndInvulnerableDefaultFromConfigAndCopy() {
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        assertTrue(settings.isGravityEnabled());
        assertFalse(settings.isInvulnerable());

        var yaml = new YamlConfiguration();
        yaml.set("bot-defaults.gravity", false);
        yaml.set("bot-defaults.invulnerable", true);
        BotSettings configured = new BotSettings(PracticeConfig.from(yaml));
        assertFalse(configured.isGravityEnabled());
        assertTrue(configured.isInvulnerable());

        settings.setGravityEnabled(false);
        settings.setInvulnerable(true);
        BotSettings copy = settings.copy();
        assertFalse(copy.isGravityEnabled());
        assertTrue(copy.isInvulnerable());
    }
}
