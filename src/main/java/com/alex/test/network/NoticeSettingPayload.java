package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** To the server: whether this player wants villagers to greet it ("Villagers notice you"). Sent on joining and when it is changed. */
public record NoticeSettingPayload(boolean on) implements CustomPacketPayload {

    public static final Type<NoticeSettingPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "notice_setting"));

    public static final StreamCodec<FriendlyByteBuf, NoticeSettingPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeBoolean(payload.on()), buffer -> new NoticeSettingPayload(buffer.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
