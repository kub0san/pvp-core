package org.pvpcore.features.teleport;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.pvpcore.config.Messages;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Operation lifecycle: one teleport at a time, /back only on success, shutdown invalidation. */
class TeleportServiceLifecycleTest {

    private ServerMock server;
    private PluginMock plugin;
    private TeleportModule teleport;
    private TeleportService service;
    private Messages messages;
    private PlayerMock player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        teleport = new TeleportModule(plugin);
        teleport.enable();
        service = teleport.service();
        messages = teleport.messages();
        player = server.addPlayer("LifecycleTester");
        player.setOp(false);
    }

    @AfterEach
    void tearDown() {
        teleport.disable();
        MockBukkit.unmock();
    }

    @Test
    void successfulTeleportCommitsBackLocation() {
        World from = server.createWorld(new WorldCreator("back-from"));
        World to = server.createWorld(new WorldCreator("back-to"));
        Location origin = new Location(from, 1, 64, 1);
        player.teleport(origin);

        service.teleportNow(player, new Location(to, 5, 64, 5));

        assertEquals(origin, service.backLocation(player),
                "/back must point at the pre-teleport spot after a successful teleport");
    }

    @Test
    void secondRequestIsRejectedWhileATeleportIsInFlight() {
        // Simulate the async window: a teleport was started and has not completed yet.
        setInFlight(player.getUniqueId(), new Object());

        service.begin(player, () -> player.getLocation(),
                new TeleportService.Options(0, 0, "teleport-failed", "teleport-success"));

        List<String> received = drain(player);
        assertTrue(received.stream().anyMatch(line -> line.contains("already have a teleport in progress")),
                "a second request must be told a teleport is already pending, got " + received);
        assertTrue(received.stream().noneMatch(line -> line.contains("Teleporting in")),
                "no warmup may start for the second request, got " + received);
    }

    @Test
    void quitInvalidatesTheInFlightCompletion() {
        setInFlight(player.getUniqueId(), new Object());
        assertTrue(service.hasPending(player));

        service.forgetOnQuit(player.getUniqueId());

        assertFalse(service.hasPending(player),
                "a completion arriving after quit must no longer be current");
    }

    @Test
    void forcedTeleportCancelsAPendingWarmup() {
        World world = server.createWorld(new WorldCreator("warmup-cancel"));
        player.teleport(new Location(world, 1, 64, 1));
        service.begin(player, () -> new Location(world, 5, 64, 5),
                new TeleportService.Options(10, 0, "teleport-failed", "teleport-success"));
        assertEquals(1, warmupCount());

        service.teleportNow(player, new Location(world, 9, 64, 9));

        assertEquals(0, warmupCount(), "an immediate teleport must cancel the pending warmup");
    }

    @Test
    void worldChangeCancelsAPendingWarmup() {
        World from = server.createWorld(new WorldCreator("warmup-from"));
        World to = server.createWorld(new WorldCreator("warmup-to"));
        player.teleport(new Location(from, 1, 64, 1));
        service.begin(player, () -> new Location(to, 5, 64, 5),
                new TeleportService.Options(10, 0, "teleport-failed", "teleport-success"));
        assertEquals(1, warmupCount());

        new TeleportListener(teleport, service)
                .onChangedWorld(new org.bukkit.event.player.PlayerChangedWorldEvent(player, from));

        assertEquals(0, warmupCount(), "a world change must cancel the pending warmup");
    }

    @Test
    void settingACooldownPrunesExpiredEntries() {
        World world = server.createWorld(new WorldCreator("cooldown-prune"));
        player.teleport(new Location(world, 1, 64, 1));
        UUID stale = UUID.randomUUID();
        cooldowns().put(stale, System.currentTimeMillis() - 1_000);

        service.begin(player, () -> new Location(world, 5, 64, 5),
                new TeleportService.Options(0, 5, "teleport-failed", "teleport-success"));

        assertFalse(cooldowns().containsKey(stale),
                "expired cooldowns must be pruned when a new one is stored");
        assertTrue(cooldowns().containsKey(player.getUniqueId()));
    }

    private int warmupCount() {
        try {
            Field field = TeleportService.class.getDeclaredField("warmups");
            field.setAccessible(true);
            return ((Map<?, ?>) field.get(service)).size();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, Long> cooldowns() {
        try {
            Field field = TeleportService.class.getDeclaredField("cooldownUntil");
            field.setAccessible(true);
            return (Map<UUID, Long>) field.get(service);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void setInFlight(UUID uuid, Object token) {
        try {
            Field field = TeleportService.class.getDeclaredField("inFlight");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<UUID, Object> inFlight = (Map<UUID, Object>) field.get(service);
            inFlight.put(uuid, token);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static List<String> drain(PlayerMock player) {
        List<String> out = new ArrayList<>();
        net.kyori.adventure.text.Component message;
        while ((message = player.nextComponentMessage()) != null) {
            out.add(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(message));
        }
        return out;
    }
}
