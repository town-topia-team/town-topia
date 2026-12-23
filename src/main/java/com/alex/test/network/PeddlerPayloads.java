package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.alex.test.entity.peddler.PeddlerWares;
import com.alex.test.ui.PeddlerMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.visitors.PeddlerShop;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import com.alex.test.network.compat.StreamCodec;
import com.alex.test.network.compat.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.alex.test.network.compat.PacketDistributor;

import java.util.List;

/** The Night Peddler's screen clicks and the server's answer (docs/features/visitors/2026-12-19-night-peddler.plan.md). */
public final class PeddlerPayloads {
    private PeddlerPayloads() {}

    /** Buy one lot of ware {@code index} ({@code sell} false), or sell him buy line {@code index} ({@code sell} true). */
    public record Act(int peddlerId, boolean sell, int index) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(new ResourceLocation(DynamicVillages.MODID, "peddler_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = new StreamCodec<>() {
            @Override public Act decode(FriendlyByteBuf buf) { return new Act(buf.readVarInt(), buf.readBoolean(), buf.readVarInt()); }
            @Override public void encode(FriendlyByteBuf buf, Act v) {
                buf.writeVarInt(v.peddlerId());
                buf.writeBoolean(v.sell());
                buf.writeVarInt(v.index());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** {@code message}: his answer, put into words by each player's own language (12-21). */
    public record Result(int peddlerId, Component message, List<Integer> left, List<Integer> carried, int purse)
            implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(new ResourceLocation(DynamicVillages.MODID, "peddler_result"));
        public static final StreamCodec<FriendlyByteBuf, Result> CODEC = new StreamCodec<>() {
            @Override public Result decode(FriendlyByteBuf buf) {
                return new Result(buf.readVarInt(), com.alex.test.network.compat.ByteBufCodecs.COMPONENT.decode(buf), buf.readList(FriendlyByteBuf::readVarInt),
                        buf.readList(FriendlyByteBuf::readVarInt), buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, Result v) {
                buf.writeVarInt(v.peddlerId());
                com.alex.test.network.compat.ByteBufCodecs.COMPONENT.encode(buf, v.message());
                buf.writeCollection(v.left(), FriendlyByteBuf::writeVarInt);
                buf.writeCollection(v.carried(), FriendlyByteBuf::writeVarInt);
                buf.writeVarInt(v.purse());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** On the server: a click from the peddler's screen. */
    static void handle(Act act, net.minecraft.world.entity.player.Player sender) {
        if (!(sender instanceof ServerPlayer player) || !(player.containerMenu instanceof PeddlerMenu menu)
                || menu.peddlerId() != act.peddlerId()
                || !(player.level().getEntity(act.peddlerId()) instanceof NightPeddlerEntity peddler)
                || !menu.isFor(peddler) || !peddler.open()) return;
        Component message;
        if (!act.sell()) {
            var out = PeddlerShop.buy(player, peddler.wares(), act.index());
            if (out.paid() > 0) peddler.noteBought(out.paid());   // a creative player's free lot counts for nothing
            if (out.success()) peddler.showWares();                // the last of a ware leaves his blanket
            message = out.message();
        } else {
            int i = act.index();
            int paid = PeddlerShop.sell(player, i, peddler.purse());
            if (paid > 0) {
                peddler.notePaid(paid);
                message = Tr.c("screen.dynamicvillages.peddler.reply.sold", "\"Pleasure doing business.\"");
                // a raid trophy sold off: word gets round, the village is less proud
                if (i >= 0 && i < PeddlerWares.BUYS.size() && PeddlerWares.TROPHY.equals(PeddlerWares.BUYS.get(i).id())
                        && peddler.villageId() != null) {
                    VillageManager v = VillageManagerRegistry.get(player.server).get(peddler.villageId());
                    if (v != null) {
                        v.raids().loseFame(2);
                        message = Tr.c("screen.dynamicvillages.peddler.reply.trophy",
                                "\"A fine trophy.\" (The village loses 2 fame.)");
                    }
                }
            } else message = i >= 0 && i < PeddlerWares.BUYS.size() && peddler.purse() < PeddlerWares.BUYS.get(i).emeralds()
                    ? Tr.c("screen.dynamicvillages.peddler.reply.light", "\"My purse is light tonight.\"")
                    : Tr.c("screen.dynamicvillages.peddler.reply.not_enough", "You don't have enough of those.");
        }
        PacketDistributor.sendToPlayer(player, new Result(peddler.getId(), message,
                peddler.wares().stream().map(w -> w.left).toList(), PeddlerMenu.carriedBy(player), peddler.purse()));
    }
}
