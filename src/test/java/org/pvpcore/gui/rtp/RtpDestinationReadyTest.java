package org.pvpcore.gui.rtp;

import org.bukkit.WorldCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.features.teleport.TeleportModule;
import org.pvpcore.features.teleport.TeleportService;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The click-time guard: a stale "Ready" card must not spend an async RTP spot search. */
class RtpDestinationReadyTest {
    private static final String WORLD = "rtp-ready-world";

    private ServerMock server;
    private PluginMock plugin;
    private TeleportModule teleport;
    private TeleportService service;
    private PlayerMock player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        teleport = new TeleportModule(plugin);
        teleport.enable();
        service = teleport.service();
        player = server.addPlayer("ReadyTester");
        player.setOp(false); // op bypasses the cooldown
    }

    @AfterEach
    void tearDown() {
        teleport.disable();
        MockBukkit.unmock();
    }

    @Test
    void readyWhenWorldLoadedWithoutCooldownOrPending() {
        server.createWorld(new WorldCreator(WORLD));

        assertTrue(RtpDestinationPage.destinationReady(service, player, WORLD));
    }

    @Test
    void activeCooldownIsNotReady() throws Exception {
        server.createWorld(new WorldCreator(WORLD));
        setCooldown(player.getUniqueId(), System.currentTimeMillis() + 60_000L);

        assertFalse(RtpDestinationPage.destinationReady(service, player, WORLD));
    }

    @Test
    void pendingWarmupIsNotReady() {
        server.createWorld(new WorldCreator(WORLD));
        service.begin(player, () -> player.getLocation(),
                new TeleportService.Options(60, 0, "rtp-failed", "rtp-success"));
        assertTrue(service.hasPending(player));

        assertFalse(RtpDestinationPage.destinationReady(service, player, WORLD));
    }

    @Test
    void unloadedWorldIsNotReady() {
        assertFalse(RtpDestinationPage.destinationReady(service, player, WORLD));
    }

    private void setCooldown(UUID id, long untilMillis) throws Exception {
        Field field = TeleportService.class.getDeclaredField("cooldownUntil");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, Long> cooldowns = (Map<UUID, Long>) field.get(service);
        cooldowns.put(id, untilMillis);
    }
}
