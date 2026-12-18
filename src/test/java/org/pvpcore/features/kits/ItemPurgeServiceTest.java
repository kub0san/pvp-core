package org.pvpcore.features.kits;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.storage.StorageWorkQueue;
import org.pvpcore.util.kits.Serializer;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemPurgeServiceTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void removesTheTargetItem() throws Exception {
        String data = Serializer.itemStackArrayToBase64(new ItemStack[]{
                new ItemStack(Material.STONE), new ItemStack(Material.DIAMOND)});

        ItemPurgeService.PurgeIntent intent = ItemPurgeService.process(data, Material.STONE);

        assertEquals(ItemPurgeService.Action.WRITE, intent.action());
        assertEquals(1, intent.removed());
    }

    @Test
    void emptyResultIsADelete() throws Exception {
        String data = Serializer.itemStackArrayToBase64(new ItemStack[]{new ItemStack(Material.STONE)});

        assertEquals(ItemPurgeService.Action.DELETE, ItemPurgeService.process(data, Material.STONE).action());
    }

    @Test
    void truncatedDataIsRejectedInsteadOfSalvaged() {
        byte[] bytes = java.util.Base64.getDecoder().decode(
                Serializer.itemStackArrayToBase64(new ItemStack[]{new ItemStack(Material.STONE)}));
        String data = java.util.Base64.getEncoder()
                .encodeToString(java.util.Arrays.copyOf(bytes, bytes.length - 3));

        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> ItemPurgeService.process(data, Material.STONE));
    }

    @Test
    void noMatchIsNoOp() throws Exception {
        String data = Serializer.itemStackArrayToBase64(new ItemStack[]{new ItemStack(Material.DIAMOND)});

        assertEquals(ItemPurgeService.Action.NONE, ItemPurgeService.process(data, Material.STONE).action());
    }

    /**
     * H-P2-02: purgeEntry runs inside the storage queue and orders its own read/write again.
     * The nested work must run inline on the worker instead of waiting for the task that is
     * waiting for it, which would deadlock the single-threaded queue.
     */
    @Test
    void orderedWorkIsReentrantOnTheStorageWorker() throws Exception {
        ServerMock server = (ServerMock) org.bukkit.Bukkit.getServer();
        PvPCorePlugin plugin = (PvPCorePlugin) server.getPluginManager().loadPlugin(TestPlugin.class);
        StorageWorkQueue queue = new StorageWorkQueue(plugin.getLogger());
        try {
            KitsContext context = new KitsContext(plugin);
            context.setStorageWork(queue);
            ItemPurgeService service = new ItemPurgeService(null, new KitManager(context));

            int result = queue.supply(() -> service.runOrdered(() -> 42)).get(5, TimeUnit.SECONDS);

            assertEquals(42, result);
        } finally {
            queue.close();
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
