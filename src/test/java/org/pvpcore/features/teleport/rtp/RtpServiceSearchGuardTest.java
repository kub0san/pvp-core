package org.pvpcore.features.teleport.rtp;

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
import org.pvpcore.features.teleport.TeleportModule;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** On-demand searches obey the per-player guard and the shared concurrency cap. */
class RtpServiceSearchGuardTest {

    private ServerMock server;
    private TeleportModule teleport;
    private RtpService service;
    private PlayerMock player;
    private RtpRegion region;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        teleport = new TeleportModule(plugin);
        teleport.enable();
        service = new RtpService(plugin, teleport);

        World world = server.createWorld(new WorldCreator("rtp-guard"));
        region = new RtpRegion("guard", world.getName(), RtpRegion.Shape.CIRCLE, true, 0, 0,
                0, 1000, RtpRegion.Vertical.SURFACE, Integer.MIN_VALUE, Integer.MAX_VALUE, "");
        RtpSettings settings = new RtpSettings(true, "guard", 0, 0, 12, 6, 16, 2, 15,
                false, false, 0, 900, 10, Set.of(), Set.of(), false, Map.of("guard", region));
        service.configure(settings, List.of());
        player = server.addPlayer("GuardTester");
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
        teleport.disable();
        MockBukkit.unmock();
    }

    @Test
    void secondSearchForTheSamePlayerIsRejected() {
        searching().add(player.getUniqueId());

        CompletableFuture<Location> result = service.acquire(region, player);

        assertNull(result.getNow(null));
        assertTrue(drain(player).stream().anyMatch(line -> line.contains("already have a teleport in progress")));
    }

    @Test
    void onDemandSearchIsRejectedWhenTheConcurrencyCapIsReached() {
        setActiveSearches(2);

        CompletableFuture<Location> result = service.acquire(region, player);

        assertNull(result.getNow(null));
        assertTrue(drain(player).stream().anyMatch(line -> line.contains("Too many random teleport searches")));
    }

    @SuppressWarnings("unchecked")
    private Set<java.util.UUID> searching() {
        return (Set<java.util.UUID>) read("searching");
    }

    private void setActiveSearches(int value) {
        try {
            Field field = RtpService.class.getDeclaredField("activeSearches");
            field.setAccessible(true);
            field.setInt(service, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private Object read(String name) {
        try {
            Field field = RtpService.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(service);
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
