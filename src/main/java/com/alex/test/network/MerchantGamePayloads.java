package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * The Large Merchant's coin flip and auction (docs/features/visitors/2026-12-19-merchant-coin-flip-pets.plan.md A,
 * 2026-12-19-merchant-auction.plan.md): the player's click to the server, and the state back. The server checks everything.
 */
public final class MerchantGamePayloads {
    private MerchantGamePayloads() {}

    /** Call heads ({@code value} 1) or tails (0). */
    public static final int COIN = 0;
    /** Bid {@code value} emeralds in total on his auction. */
    public static final int BID = 1;

    public record Act(int merchantId, int action, int value) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "merchant_game_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = new StreamCodec<>() {
            @Override public Act decode(FriendlyByteBuf buf) {
                return new Act(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, Act value) {
                buf.writeVarInt(value.merchantId());
                buf.writeVarInt(value.action());
                buf.writeVarInt(value.value());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The games' state for an open screen: flips left, the coin ({@code coinStatus} 0 none, 1 in the air, 2 you won,
     * 3 you lost; {@code coinText} what to say), his purse, and the auction as {@code MerchantAuction.View} text ("" none).
     */
    public record State(int merchantId, int flipsLeft, int coinStatus, String coinText, int purse, String auction)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "merchant_game_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = new StreamCodec<>() {
            @Override public State decode(FriendlyByteBuf buf) {
                return new State(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(200), buf.readInt(),
                        buf.readUtf(4000));
            }
            @Override public void encode(FriendlyByteBuf buf, State value) {
                buf.writeVarInt(value.merchantId());
                buf.writeVarInt(value.flipsLeft());
                buf.writeVarInt(value.coinStatus());
                buf.writeUtf(value.coinText(), 200);
                buf.writeInt(value.purse());
                buf.writeUtf(value.auction(), 4000);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
