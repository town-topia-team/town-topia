package com.alex.test.network.compat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** The few 1.21 {@code ByteBufCodecs} the mod uses, for 1.20.1. */
public final class ByteBufCodecs {

    public static final StreamCodec<ByteBuf, Boolean> BOOL = StreamCodec.of(ByteBuf::writeBoolean, ByteBuf::readBoolean);

    /** 1.21's {@code ComponentSerialization.TRUSTED_STREAM_CODEC}: a chat component as 1.20.1 sends it. */
    public static final StreamCodec<FriendlyByteBuf, Component> COMPONENT =
            StreamCodec.of(FriendlyByteBuf::writeComponent, FriendlyByteBuf::readComponent);

    private ByteBufCodecs() {}
}
