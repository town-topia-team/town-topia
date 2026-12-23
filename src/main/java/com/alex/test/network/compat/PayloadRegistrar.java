package com.alex.test.network.compat;

import net.minecraft.network.FriendlyByteBuf;

/** NeoForge's registrar shape on 1.20.1: every call adds one payload type to {@link Net}'s channel. */
public final class PayloadRegistrar {

    /** Handles one payload on the game thread. */
    @FunctionalInterface
    public interface Handler<T extends CustomPacketPayload> {
        void handle(T payload, IPayloadContext context);
    }

    PayloadRegistrar() {}

    public <T extends CustomPacketPayload> PayloadRegistrar playToClient(
            CustomPacketPayload.Type<T> type, StreamCodec<? super FriendlyByteBuf, T> codec, Handler<T> handler) {
        Net.add(type, codec, handler, Net.Direction.TO_CLIENT);
        return this;
    }

    public <T extends CustomPacketPayload> PayloadRegistrar playToServer(
            CustomPacketPayload.Type<T> type, StreamCodec<? super FriendlyByteBuf, T> codec, Handler<T> handler) {
        Net.add(type, codec, handler, Net.Direction.TO_SERVER);
        return this;
    }

    public <T extends CustomPacketPayload> PayloadRegistrar playBidirectional(
            CustomPacketPayload.Type<T> type, StreamCodec<? super FriendlyByteBuf, T> codec, Handler<T> handler) {
        Net.add(type, codec, handler, Net.Direction.BOTH);
        return this;
    }
}
