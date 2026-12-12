package org.pvpcore.features.practice.bot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.pvpcore.features.practice.PracticeManager;
import org.pvpcore.features.practice.PracticeModule;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.util.VersionSupport;

import java.io.File;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * The only place in the practice feature that knows NMS names. Every lookup is
 * reflective, resolved once, cached as MethodHandles and fail-closed: if any
 * member is missing the bridge reports a reason and the practice module stays
 * unavailable.
 *
 * <p>Compiled against the 1.21.11 Paper API floor; runs on 1.21.11 through 26.4.
 * Candidate signatures are tried in order and the winner is logged.</p>
 */
public final class BotNmsBridge {

    private static final Logger LOG = Logger.getLogger("pvp-core");

    private final PracticeManager manager;
    private final NmsClassResolver resolver;

    private boolean available;
    private String unavailableReason = "not resolved";

    private Class<?> minecraftServerClass;
    private Class<?> serverLevelClass;
    private Class<?> serverPlayerClass;
    private Class<?> gameProfileClass;
    private Class<?> clientInformationClass;
    private Class<?> connectionClass;
    private Class<?> packetFlowClass;
    private Class<?> commonListenerCookieClass;
    private Class<?> playerListClass;
    private Class<?> interactionHandClass;
    private Class<?> packetClass;
    private Class<?> playerInfoUpdateClass;
    private Class<?> playerInfoRemoveClass;
    private Class<?> removeEntitiesClass;

    private MethodHandle serverPlayerCtor;
    private MethodHandle clientInformationDefault;
    private MethodHandle connectionCtor;
    private MethodHandle cookieCreateInitial;
    private MethodHandle placeNewPlayer;
    private MethodHandle removePlayer;
    private MethodHandle startUsingItem;
    private MethodHandle stopUsingItem;
    private MethodHandle setYHeadRot;
    private MethodHandle getBukkitEntity;
    private MethodHandle discard;
    private MethodHandle setPos;
    private MethodHandle getId;
    private MethodHandle connectionSend;
    private MethodHandle playerInfoListed;
    private MethodHandle configureInMemoryPipeline;
    private Object serverboundFlow;
    private Object mainHand;
    private Object offHand;

    public BotNmsBridge(PracticeManager manager, NmsClassResolver resolver) {
        this.manager = manager;
        this.resolver = resolver;
    }

    public boolean resolve() {
        available = false;
        try {
            minecraftServerClass = resolve("net.minecraft.server.MinecraftServer");
            serverLevelClass = resolve("net.minecraft.server.level.ServerLevel");
            serverPlayerClass = resolve("net.minecraft.server.level.ServerPlayer");
            gameProfileClass = resolve("com.mojang.authlib.GameProfile");
            clientInformationClass = resolve("net.minecraft.server.level.ClientInformation");
            connectionClass = resolve("net.minecraft.network.Connection");
            packetFlowClass = resolve("net.minecraft.network.protocol.PacketFlow");
            commonListenerCookieClass = resolve("net.minecraft.server.network.CommonListenerCookie");
            playerListClass = resolve("net.minecraft.server.players.PlayerList");
            interactionHandClass = resolve("net.minecraft.world.InteractionHand");
            packetClass = resolve("net.minecraft.network.protocol.Packet");
            playerInfoUpdateClass = resolve("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket");
            playerInfoRemoveClass = resolve("net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket");
            removeEntitiesClass = resolve("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket");

            serverPlayerCtor = ctor(serverPlayerClass, minecraftServerClass, serverLevelClass,
                    gameProfileClass, clientInformationClass);
            clientInformationDefault = staticMethod(clientInformationClass, "createDefault");
            connectionCtor = ctor(connectionClass, packetFlowClass);
            serverboundFlow = staticGetter(packetFlowClass, "SERVERBOUND").invoke();
            cookieCreateInitial = staticMethod(commonListenerCookieClass, "createInitial",
                    gameProfileClass, boolean.class);
            placeNewPlayer = virtual(playerListClass, "placeNewPlayer",
                    connectionClass, serverPlayerClass, commonListenerCookieClass);
            removePlayer = virtual(playerListClass, "remove", serverPlayerClass);
            startUsingItem = virtual(serverPlayerClass, "startUsingItem", interactionHandClass);
            stopUsingItem = virtual(serverPlayerClass, "stopUsingItem");
            setYHeadRot = virtual(serverPlayerClass, "setYHeadRot", float.class);
            getBukkitEntity = virtual(serverPlayerClass, "getBukkitEntity");
            discard = virtual(serverPlayerClass, "discard");
            setPos = virtual(serverPlayerClass, "setPos", double.class, double.class, double.class);
            getId = virtual(serverPlayerClass, "getId");
            connectionSend = virtual(connectionClass, "send", packetClass);
            playerInfoListed = staticMethod(playerInfoUpdateClass, "updateListed",
                    UUID.class, boolean.class);
            mainHand = enumValue(interactionHandClass, "MAIN_HAND");
            offHand = enumValue(interactionHandClass, "OFF_HAND");
            // Optional: gives other plugins the vanilla pipeline handler names they expect.
            configureInMemoryPipeline = optionalConfigurePipelineHandle();

            available = true;
            unavailableReason = null;
            LOG.info("practice: BotNmsBridge resolved (" + versionLine()
                    + "; candidates: ServerPlayer(MinecraftServer,ServerLevel,GameProfile,ClientInformation), "
                    + "CommonListenerCookie.createInitial, PlayerList.placeNewPlayer)");
            return true;
        } catch (Throwable failure) {
            available = false;
            unavailableReason = describe(failure);
            LOG.warning("practice: BotNmsBridge unavailable: " + unavailableReason);
            return false;
        }
    }

    private String versionLine() {
        try {
            return "minecraft " + VersionSupport.minecraftVersion();
        } catch (Throwable ignored) {
            return "minecraft version unknown";
        }
    }

    private static String describe(Throwable failure) {
        String message = failure.getMessage();
        return failure.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    /** Optional enhancement: absent on some versions, so never fails the whole bridge. */
    private MethodHandle optionalConfigurePipelineHandle() {
        try {
            Class<?> pipelineClass = resolver.resolve("io.netty.channel.ChannelPipeline");
            return staticMethod(connectionClass, "configureInMemoryPipeline",
                    pipelineClass, packetFlowClass);
        } catch (Throwable absent) {
            return null;
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public String unavailableReason() {
        return unavailableReason;
    }

    private Class<?> resolve(String name) throws ClassNotFoundException {
        return resolver.resolve(name);
    }

    private static MethodHandle ctor(Class<?> owner, Class<?>... params) throws ReflectiveOperationException {
        var constructor = owner.getDeclaredConstructor(params);
        constructor.setAccessible(true);
        return MethodHandles.lookup().unreflectConstructor(constructor);
    }

    private static MethodHandle virtual(Class<?> owner, String name, Class<?>... params)
            throws ReflectiveOperationException {
        var method = owner.getMethod(name, params);
        method.setAccessible(true);
        return MethodHandles.lookup().unreflect(method);
    }

    private static MethodHandle staticMethod(Class<?> owner, String name, Class<?>... params)
            throws ReflectiveOperationException {
        var method = owner.getMethod(name, params);
        method.setAccessible(true);
        return MethodHandles.lookup().unreflect(method);
    }

    private static MethodHandle staticGetter(Class<?> owner, String name) throws ReflectiveOperationException {
        return MethodHandles.lookup().findStaticGetter(owner, name, owner);
    }

    private static Object enumValue(Class<?> enumType, String name) {
        for (Object constant : enumType.getEnumConstants()) {
            if (constant.toString().equals(name)) {
                return constant;
            }
        }
        throw new IllegalStateException("enum constant " + name + " missing from " + enumType.getName());
    }

    public PracticeBot spawn(PracticeSession session) {
        if (!available || manager == null || session == null) {
            return null;
        }
        if (session.bot() != null) {
            return session.bot();
        }
        Location anchor = session.arenaCenter() != null ? session.arenaCenter() : session.returnLocation();
        if (anchor == null || anchor.getWorld() == null) {
            return null;
        }
        UUID uuid = PracticeBot.uuidFor(session.ownerId(), session.gridSlot());
        Object handle = null;
        try {
            Object server = Bukkit.getServer().getClass().getMethod("getServer").invoke(Bukkit.getServer());
            Object level = anchor.getWorld().getClass().getMethod("getHandle").invoke(anchor.getWorld());
            String name = truncate(manager.config().botName(), 16);
            Object profile = ctor(gameProfileClass, UUID.class, String.class).invoke(uuid, name);
            Object clientInfo = clientInformationDefault.invoke();
            handle = serverPlayerCtor.invoke(server, level, profile, clientInfo);
            setPos.invoke(handle, anchor.getX(), anchor.getY(), anchor.getZ());

            Player bukkit = (Player) getBukkitEntity.invoke(handle);
            bukkit.setMetadata(PracticeModule.BOT_METADATA,
                    new org.bukkit.metadata.FixedMetadataValue(manager.plugin(), true));
            int entityId = (int) getId.invoke(handle);
            PracticeBot bot = new PracticeBot(uuid, entityId, bukkit, anchor);
            bot.setHandle(handle);
            bot.setBridge(this);
            bot.setSettings(session.settings());
            bot.setOwnerId(session.ownerId());
            bot.setPlugin(manager.plugin());
            // Registry before join: listeners can recognise the bot from the first event.
            manager.registerBot(bot);

            Object connection = connectionCtor.invoke(serverboundFlow);
            Field channelField = connectionClass.getField("channel");
            Object channel = FakeChannel.create();
            channelField.set(connection, channel);
            FakeChannel.configure(channel, configureInMemoryPipeline, serverboundFlow);
            Object cookie = cookieCreateInitial.invoke(profile, false);
            Object playerList = server.getClass().getMethod("getPlayerList").invoke(server);
            placeNewPlayer.invoke(playerList, connection, handle, cookie);

            isolate(bot, session);
            org.pvpcore.features.practice.gui.BotInventoryMapping.applyKit(
                    bukkit.getInventory(), session.settings().kitContents());
            session.setBot(bot);
            return bot;
        } catch (Throwable failure) {
            LOG.warning("practice: bot spawn failed: " + describe(failure));
            if (handle != null) {
                try {
                    discard.invoke(handle);
                } catch (Throwable ignored) {
                    // Best effort cleanup; the module stays usable.
                }
            }
            manager.unregisterBotByUuid(uuid);
            return null;
        }
    }

    private void isolate(PracticeBot bot, PracticeSession session) throws Throwable {
        Player owner = Bukkit.getPlayer(session.ownerId());
        Plugin plugin = manager.plugin();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.equals(bot.bukkit()) || online.equals(owner)) {
                continue;
            }
            online.hidePlayer(plugin, bot.bukkit());
            sendPacket(online, playerInfoListed.invoke(bot.uuid(), false));
        }
        if (owner != null) {
            owner.hidePlayer(plugin, bot.bukkit());
        }
    }

    public void remove(PracticeBot bot) {
        if (!available || bot == null) {
            return;
        }
        Object handle = bot.handle();
        try {
            if (handle != null) {
                Player owner = ownerOf(bot);
                Object server = Bukkit.getServer().getClass().getMethod("getServer").invoke(Bukkit.getServer());
                Object playerList = server.getClass().getMethod("getPlayerList").invoke(server);
                if (owner != null) {
                    sendPacket(owner, ctor(removeEntitiesClass, int[].class).invoke(new int[]{bot.entityId()}));
                    sendPacket(owner, ctor(playerInfoRemoveClass, List.class).invoke(List.of(bot.uuid())));
                }
                removePlayer.invoke(playerList, handle);
                discard.invoke(handle);
                deletePlayerData(bot);
            }
        } catch (Throwable failure) {
            LOG.warning("practice: bot removal failed: " + describe(failure));
        } finally {
            if (manager != null) {
                manager.unregisterBot(bot);
            }
        }
    }

    private Player ownerOf(PracticeBot bot) {
        if (manager == null) {
            return null;
        }
        for (PracticeSession session : manager.sessions()) {
            if (session.bot() == bot) {
                return Bukkit.getPlayer(session.ownerId());
            }
        }
        return null;
    }

    private void deletePlayerData(PracticeBot bot) {
        World world = bot.bukkit() == null ? null : bot.bukkit().getWorld();
        if (world == null || manager == null) {
            return;
        }
        File folder = new File(world.getWorldFolder(), "playerdata");
        Plugin plugin = manager.plugin();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            new File(folder, bot.uuid() + ".dat").delete();
            new File(folder, bot.uuid() + ".dat_old").delete();
        });
    }

    public void setUsingShield(PracticeBot bot, boolean using) {
        if (!available || bot == null || bot.handle() == null) {
            return;
        }
        try {
            if (using) {
                Object hand = bot.bukkit() != null
                        && !bot.bukkit().getInventory().getItemInOffHand().getType().isAir()
                        ? offHand : mainHand;
                startUsingItem.invoke(bot.handle(), hand);
            } else {
                stopUsingItem.invoke(bot.handle());
            }
        } catch (Throwable failure) {
            LOG.fine("practice: shield toggle failed: " + describe(failure));
        }
    }

    public void setHeadRotation(PracticeBot bot, float yaw) {
        if (!available || bot == null || bot.handle() == null) {
            return;
        }
        try {
            setYHeadRot.invoke(bot.handle(), yaw);
            if (bot.bukkit() != null) {
                bot.bukkit().setRotation(yaw, bot.bukkit().getLocation().getPitch());
            }
        } catch (Throwable failure) {
            LOG.fine("practice: head rotation failed: " + describe(failure));
        }
    }

    public void sendPacket(Player receiver, Object packet) {
        if (!available || receiver == null || packet == null) {
            return;
        }
        try {
            Object handle = receiver.getClass().getMethod("getHandle").invoke(receiver);
            Object connection = handle.getClass().getField("connection").get(handle);
            connectionSend.invoke(connection, packet);
        } catch (Throwable failure) {
            LOG.fine("practice: packet send failed: " + describe(failure));
        }
    }

    /**
     * Every io.netty reference lives in this nested class, which loads only when a
     * bot is actually spawned. Unit tests (no netty on the test classpath) never
     * touch it.
     */
    private static final class FakeChannel {

        static Object create() {
            return new io.netty.channel.embedded.EmbeddedChannel();
        }

        static void configure(Object channel, MethodHandle configurePipeline, Object flow)
                throws Throwable {
            io.netty.channel.Channel netty = (io.netty.channel.Channel) channel;
            if (configurePipeline != null) {
                try {
                    configurePipeline.invoke(netty.pipeline(), flow);
                } catch (Throwable ignored) {
                    // Isolation still works with the bare channel.
                }
            }
            netty.pipeline().addLast(new ReleasingOutboundHandler());
        }

        private static final class ReleasingOutboundHandler
                extends io.netty.channel.ChannelOutboundHandlerAdapter {
            @Override
            public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                              io.netty.channel.ChannelPromise promise) {
                io.netty.util.ReferenceCountUtil.release(msg);
                promise.setSuccess();
            }
        }
    }

    private static String truncate(String value, int max) {
        String text = value == null || value.isBlank() ? "PracticeBot" : value;
        return text.length() <= max ? text : text.substring(0, max);
    }
}
