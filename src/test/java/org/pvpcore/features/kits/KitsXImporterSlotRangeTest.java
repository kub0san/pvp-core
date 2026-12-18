package org.pvpcore.features.kits;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.util.kits.importutil.KitsXImporter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** KIT2-8: the importer must not persist slots beyond the configured kits.max-slots. */
class KitsXImporterSlotRangeTest {

    private static final UUID PLAYER = UUID.fromString("befc5d95-fd63-4cae-b0f5-7c2fb271c699");

    private ServerMock server;
    private PvPCorePlugin plugin;
    private KitsContext context;
    private KitsContext previousContext;
    private RecordingKitManager manager;

    @BeforeEach
    void setUp() throws IOException {
        previousContext = Kits.context;
        server = MockBukkit.mock();
        plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        Path data = plugin.getDataFolder().toPath().resolve("data");
        Files.createDirectories(data);
        Files.writeString(data.resolve("kitroom.yml"), "", StandardCharsets.UTF_8);
        Files.writeString(data.resolve("enderchest.yml"), "", StandardCharsets.UTF_8);
        Files.writeString(data.resolve("kits.yml"), """
                %s:
                  Kit 1:
                    '0':
                      type: STONE
                      amount: 1
                  Kit 95:
                    '0':
                      type: DIAMOND
                      amount: 1
                """.formatted(PLAYER), StandardCharsets.UTF_8);

        YamlConfiguration config = new YamlConfiguration();
        config.set("kits.max-slots", 90);
        context = new KitsContext(plugin);
        context.setSettings(org.pvpcore.config.kits.KitsSettingsTestSupport.of(config));
        manager = new RecordingKitManager(context);
        context.setKitManager(manager);
        Kits.context = context;
    }

    @AfterEach
    void tearDown() {
        org.pvpcore.features.kits.data.KitRoomDataManager.shutdown();
        Kits.context = previousContext;
        if (context != null && context.storageWork() != null) {
            context.storageWork().close();
        }
        MockBukkit.unmock();
    }

    @Test
    void skipsOutOfRangeKitButImportsInRangeKit() {
        new KitsXImporter(plugin, server.getConsoleSender()).importFiles();

        assertTrue(manager.savedSlots.contains(1), "in-range kit should be imported");
        assertFalse(manager.savedSlots.contains(95), "kit beyond max-slots must not be persisted");
    }

    /** Issue #117: a scalar/list categories entry must not NPE and abort the whole import. */
    @Test
    void malformedKitroomCategoriesDoesNotAbortTheImport() throws IOException {
        Files.writeString(plugin.getDataFolder().toPath().resolve("data").resolve("kitroom.yml"),
                "categories: []\n", StandardCharsets.UTF_8);
        context.setKitRoomDataManager(new org.pvpcore.features.kits.data.KitRoomDataManager(context));

        assertDoesNotThrow(() -> new KitsXImporter(plugin, server.getConsoleSender()).importFiles());

        assertTrue(manager.savedSlots.contains(1), "kits must still import after a malformed kitroom.yml");
    }

    private static final class RecordingKitManager extends KitManager {
        private final List<Integer> savedSlots = new ArrayList<>();

        private RecordingKitManager(KitsContext context) {
            super(context);
        }

        @Override
        public boolean savekit(UUID uuid, int slot, ItemStack[] kit) {
            savedSlots.add(slot);
            return true;
        }

        @Override
        public void savePlayerKitsToDB(UUID uuid) {
            // No storage in this unit test.
        }
    }

    /** Loaded by MockBukkit with a real classloader, but skips full startup. */
    public static class TestPlugin extends PvPCorePlugin {
        @Override
        public void onLoad() {
        }

        @Override
        public void onEnable() {
        }

        @Override
        public void onDisable() {
        }
    }
}
