package org.pvpcore.features.practice.bot;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.features.practice.config.PracticeConfig;
import org.pvpcore.features.practice.model.BotSettings;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeBotTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test void spawnImmunityIsStrictlyBeforeTheBoundary() {
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), null, null);
        bot.markSpawned(100);
        assertTrue(bot.isSpawnImmune(119));
        assertFalse(bot.isSpawnImmune(120));
    }

    @Test void unmarkedBotIsNeverSpawnImmune() {
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), null, null);
        assertFalse(bot.isSpawnImmune(0));
    }

    @Test void finishRespawnReleasesTheGuardOnTheOldBot() {
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), null, null);
        assertTrue(bot.beginRespawn());
        assertFalse(bot.beginRespawn());
        bot.finishRespawn();
        assertTrue(bot.beginRespawn());
    }

    @Test void regenTickPinsVanillaRegenEveryTick() {
        Player player = server.addPlayer();
        RecordingBody body = new RecordingBody(player);
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), body, null);
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        bot.setSettings(settings);
        settings.setNaturalRegen(false);
        bot.tick();
        assertEquals(17, player.getFoodLevel());
        assertEquals(0f, player.getSaturation(), 1e-9);
        assertEquals(1, body.regenPins);
        player.setFoodLevel(20);
        player.setSaturation(5f);
        settings.setNaturalRegen(true);
        bot.tick();
        assertEquals(17, player.getFoodLevel());   // the toggle does not stop the pin
        assertEquals(0f, player.getSaturation(), 1e-9);
        assertEquals(2, body.regenPins);
    }

    @Test void pluginRegenStillHealsWhenNaturalRegenIsOn() {
        Player player = server.addPlayer();
        player.setHealth(10.0);
        RecordingBody body = new RecordingBody(player);
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), body, null);
        bot.setSettings(new BotSettings(PracticeConfig.from(new YamlConfiguration())));
        bot.tick();
        assertEquals(11.0, player.getHealth(), 1e-9);
    }

    @Test void idleRegearDoesNotFireAtSummon() {
        Player player = server.addPlayer();
        RecordingBody body = new RecordingBody(player);
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), body, null);
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        settings.setRegearMode(org.pvpcore.features.practice.model.RegearMode.IDLE_3S);
        ItemStack[] kit = new ItemStack[BotSettings.KIT_SLOTS];
        kit[0] = new ItemStack(org.bukkit.Material.NETHERITE_SWORD);
        settings.setKitContents(kit, "test");
        bot.setSettings(settings);
        bot.applyKit(kit);

        body.equipment().setItemInMainHand(new ItemStack(org.bukkit.Material.AIR));
        bot.tick();

        // With lastDamageMs at epoch 0 this re-applied the kit immediately.
        assertEquals(org.bukkit.Material.AIR, body.equipment().getItemInMainHand().getType());
    }

    @Test void gravityAndInvulnerableTogglesApplyToTheBodyLive() {
        Player player = server.addPlayer();
        RecordingBody body = new RecordingBody(player);
        PracticeBot bot = new PracticeBot(UUID.randomUUID(), body, null);
        BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
        bot.setSettings(settings);

        bot.tick();
        assertTrue(player.hasGravity());
        assertFalse(player.isInvulnerable());

        settings.setGravityEnabled(false);
        settings.setInvulnerable(true);
        bot.tick();
        assertFalse(player.hasGravity());
        assertTrue(player.isInvulnerable());

        settings.setGravityEnabled(true);
        settings.setInvulnerable(false);
        bot.tick();
        assertTrue(player.hasGravity());
        assertFalse(player.isInvulnerable());
    }

    @Test void pinnedFoodBlocksVanillaRegenWithoutStarving() {
        Player player = server.addPlayer();
        PracticeBotBody.pinFood(player);
        assertEquals(17, player.getFoodLevel());   // below the >=18 regen threshold
        assertEquals(0f, player.getSaturation(), 1e-9); // above the food-0 starvation branch
    }
}
