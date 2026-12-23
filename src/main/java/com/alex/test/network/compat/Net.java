package com.alex.test.network.compat;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Carries the mod's 1.21-style payloads over one Forge {@link SimpleChannel} ({@code towntopia:main}).
 *
 * <p>Every payload rides inside one wrapper message: a var-int index (the order {@code ModPayloads.register} added
 * the types in, the same on both sides) and the payload's own codec bytes. Handlers run on the game thread, as they
 * do on NeoForge 1.21. A payload that arrives on the wrong side (a client sending a server-to-client type) is dropped.
 */
public final class Net {

    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    enum Direction { TO_CLIENT, TO_SERVER, BOTH }

    private record Entry<T extends CustomPacketPayload>(int index, CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, PayloadRegistrar.Handler<T> handler, Direction direction) {

        @SuppressWarnings("unchecked")
        void encode(FriendlyByteBuf buf, CustomPacketPayload payload) {
            codec.encode(buf, (T) payload);
        }

        @SuppressWarnings("unchecked")
        void handle(CustomPacketPayload payload, IPayloadContext context) {
            handler.handle((T) payload, context);
        }
    }

    /** The wrapper the channel sends: one payload and the entry that knows its codec and handler. */
    static final class Message {
        final Entry<?> entry;
        final CustomPacketPayload payload;

        Message(Entry<?> entry, CustomPacketPayload payload) {
            this.entry = entry;
            this.payload = payload;
        }
    }

    private static final List<Entry<?>> BY_INDEX = new ArrayList<>();
    private static final Map<ResourceLocation, Entry<?>> BY_TYPE = new HashMap<>();
    /** The versions the registrars were asked for, in order. */
    private static final List<String> VERSIONS = new ArrayList<>();
    private static SimpleChannel channel;

    /** The local player on a client; set by the client setup so this class never loads client classes. */
    public static Supplier<Player> clientPlayer = () -> null;

    private Net() {}

    static void version(String version) { VERSIONS.add(version); }

    /** Opens the channel, once every payload is added: Forge reads the version here and never asks again. */
    public static void open() {
        if (channel != null) throw new IllegalStateException("towntopia:main is open already");
        String protocol = protocol();
        channel = NetworkRegistry.newSimpleChannel(
                new ResourceLocation(DynamicVillages.MODID, "main"), () -> protocol, protocol::equals, protocol::equals);
        channel.messageBuilder(Message.class, 0)
                .encoder(Net::write)
                .decoder(Net::read)
                .consumerMainThread(Net::handle)
                .add();
    }

    /**
     * The channel's version: the registrars' versions plus a number made from every payload id in order. Payloads are told apart by their
     * place in the list, so a game with other messages (an older or newer TownTopia) must be refused at the door:
     * it would read one message as another. Raise a registrar's version when a payload's contents change.
     */
    private static String protocol() {
        int ids = 1;
        for (Entry<?> entry : BY_INDEX) ids = 31 * ids + entry.type().id().toString().hashCode();
        return String.join(".", VERSIONS) + "-" + Integer.toHexString(ids);
    }

    /** Whether the player's game takes our messages (false for a machine's stand-in player). */
    public static boolean reaches(ServerPlayer player) {
        return channel != null && player.connection != null && player.connection.connection.channel() != null
                && channel.isRemotePresent(player.connection.connection);
    }

    static <T extends CustomPacketPayload> void add(CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, PayloadRegistrar.Handler<T> handler, Direction direction) {
        if (channel != null) throw new IllegalStateException("Payload added after the channel opened: " + type.id());
        if (BY_TYPE.containsKey(type.id())) {
            throw new IllegalStateException("Payload registered twice: " + type.id());
        }
        Entry<T> entry = new Entry<>(BY_INDEX.size(), type, codec, handler, direction);
        BY_INDEX.add(entry);
        BY_TYPE.put(type.id(), entry);
    }

    static Message wrap(CustomPacketPayload payload) {
        Entry<?> entry = BY_TYPE.get(payload.type().id());
        if (entry == null) {
            throw new IllegalStateException("Payload not registered: " + payload.type().id());
        }
        return new Message(entry, payload);
    }

    static SimpleChannel channel() {
        if (channel == null) throw new IllegalStateException("towntopia:main is not open yet");
        return channel;
    }

    private static void write(Message message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.entry.index());
        message.entry.encode(buf, message.payload);
    }

    private static Message read(FriendlyByteBuf buf) {
        int index = buf.readVarInt();
        if (index < 0 || index >= BY_INDEX.size()) {
            throw new IllegalArgumentException("Unknown towntopia payload index " + index);
        }
        Entry<?> entry = BY_INDEX.get(index);
        return new Message(entry, entry.codec().decode(buf));
    }

    private static void handle(Message message, Supplier<NetworkEvent.Context> source) {
        NetworkEvent.Context ctx = source.get();
        boolean onServer = ctx.getDirection().getReceptionSide().isServer();
        Direction allowed = message.entry.direction();
        if (allowed != Direction.BOTH && (allowed == Direction.TO_SERVER) != onServer) {
            LOGGER.warn("Dropped {} payload that arrived on the wrong side", message.entry.type().id());
            return;
        }
        ServerPlayer sender = ctx.getSender();
        IPayloadContext context = new IPayloadContext() {
            @Override
            public Player player() {
                return onServer ? sender : clientPlayer.get();
            }

            @Override
            public PacketFlow flow() {
                return onServer ? PacketFlow.SERVERBOUND : PacketFlow.CLIENTBOUND;
            }

            @Override
            public void reply(CustomPacketPayload payload) {
                if (onServer) {
                    if (sender != null) PacketDistributor.sendToPlayer(sender, payload);
                } else {
                    PacketDistributor.sendToServer(payload);
                }
            }
        };
        message.entry.handle(message.payload, context);
    }
}
