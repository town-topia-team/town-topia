package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * The player's own "Darkness from the Enchanter" client setting, sent when they join and whenever it
 * changes ({@code EnchanterDarknessSync}); the server keeps it in {@code EnchanterDarkness}.
 */
public record EnchanterDarknessPayload(boolean on) implements CustomPacketPayload {
    public static final Type<EnchanterDarknessPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            DynamicVillages.MODID, "enchanter_darkness"));
    public static final StreamCodec<FriendlyByteBuf, EnchanterDarknessPayload> CODEC = new StreamCodec<>() {
        @Override public EnchanterDarknessPayload decode(FriendlyByteBuf buffer) {
            return new EnchanterDarknessPayload(buffer.readBoolean());
        }
        @Override public void encode(FriendlyByteBuf buffer, EnchanterDarknessPayload payload) {
            buffer.writeBoolean(payload.on());
        }
    };
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
