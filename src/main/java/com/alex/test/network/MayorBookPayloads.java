package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.client.MayorBookClient;
import com.alex.test.town.MayorBook;
import com.alex.test.town.MayorBookMarks;
import com.alex.test.ui.MayorStatsMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Messages of the Mayor's Book: taking one, opening it (by key, or where only the guide can show) and its mark. */
public final class MayorBookPayloads {

    /**
     * {@link OpenGuide} reasons: not inside a village this player belongs to; its Mayor is not loaded; the village is
     * paused (its Town Hall token is out); it is still being built after a world load; its Town Hall is broken.
     */
    public static final int OUTSIDE = 0;
    public static final int MAYOR_AWAY = 1;
    public static final int PAUSED = 2;
    public static final int WAKING = 3;
    public static final int HALL_BROKEN = 4;

    private MayorBookPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Take.TYPE, Take.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (payload.board()) MayorBook.takeBoard(player, payload.mayorId());
            else MayorBook.take(player, payload.mayorId());
        }));
        registrar.playToClient(OpenGuide.TYPE, OpenGuide.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> MayorBookClient.openGuide(payload.reason())));
        registrar.playToServer(Open.TYPE, Open.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) MayorBook.open(player);
        }));
        registrar.playToClient(Steps.TYPE, Steps.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof MayorStatsMenu menu && menu.mayorId() == payload.mayorId()) {
                menu.applySteps(payload.done(), payload.fresh());
            }
        }));
        registrar.playToServer(SawOverview.TYPE, SawOverview.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) MayorBookMarks.sawOverview(player, payload.mayorId());
        }));
        registrar.playToServer(SawSteps.TYPE, SawSteps.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) MayorBookMarks.sawSteps(player, payload.mayorId());
        }));
        registrar.playToServer(HideSteps.TYPE, HideSteps.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) MayorBookMarks.hideSteps(player, payload.hidden());
        }));
        registrar.playToServer(ShowHomeless.TYPE, ShowHomeless.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) ModPayloads.showHomeless(player, payload.mayorId());
        }));
        registrar.playToClient(Mark.TYPE, Mark.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> MayorBookClient.setMark(payload)));
    }

    /** The key: "open the Mayor's Book I carry". The server checks that they do. */
    public record Open() implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_open"));
        public static final StreamCodec<FriendlyByteBuf, Open> CODEC = StreamCodec.unit(new Open());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "The Overview is in front of me": what it lists is seen. */
    public record SawOverview(int mayorId) implements CustomPacketPayload {
        public static final Type<SawOverview> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_saw_overview"));
        public static final StreamCodec<FriendlyByteBuf, SawOverview> CODEC = new StreamCodec<>() {
            @Override public SawOverview decode(FriendlyByteBuf buffer) {
                return new SawOverview(buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, SawOverview payload) {
                buffer.writeVarInt(payload.mayorId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "Show me" beside "villagers have no bed" on the Overview. A building's uses {@code MayorBuildingPayloads.Locate}. */
    public record ShowHomeless(int mayorId) implements CustomPacketPayload {
        public static final Type<ShowHomeless> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_show_homeless"));
        public static final StreamCodec<FriendlyByteBuf, ShowHomeless> CODEC = new StreamCodec<>() {
            @Override public ShowHomeless decode(FriendlyByteBuf buffer) {
                return new ShowHomeless(buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, ShowHomeless payload) {
                buffer.writeVarInt(payload.mayorId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "The first steps are in front of me": the finished ones are seen. */
    public record SawSteps(int mayorId) implements CustomPacketPayload {
        public static final Type<SawSteps> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_saw_steps"));
        public static final StreamCodec<FriendlyByteBuf, SawSteps> CODEC = new StreamCodec<>() {
            @Override public SawSteps decode(FriendlyByteBuf buffer) {
                return new SawSteps(buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, SawSteps payload) {
                buffer.writeVarInt(payload.mayorId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "Put the first steps away" (or bring them back), for this player only. */
    public record HideSteps(boolean hidden) implements CustomPacketPayload {
        public static final Type<HideSteps> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_hide_steps"));
        public static final StreamCodec<FriendlyByteBuf, HideSteps> CODEC = new StreamCodec<>() {
            @Override public HideSteps decode(FriendlyByteBuf buffer) {
                return new HideSteps(buffer.readBoolean());
            }
            @Override public void encode(FriendlyByteBuf buffer, HideSteps payload) {
                buffer.writeBoolean(payload.hidden());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * What the book's icon shows this player now ({@link MayorBookMarks}): a problem they have not seen (yellow), or a
     * first step finished since they last read the list (green).
     *
     * @param giver the Mayor who has something for them to collect ({@code MayorBook.gifts}), as entity id: a mark hangs
     *              above its head; -1 none
     */
    public record Mark(boolean problem, boolean step, int giver) implements CustomPacketPayload {
        public static final Mark NONE = new Mark(false, false, -1);
        public static final Type<Mark> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_mark"));
        public static final StreamCodec<FriendlyByteBuf, Mark> CODEC = new StreamCodec<>() {
            @Override public Mark decode(FriendlyByteBuf buffer) {
                return new Mark(buffer.readBoolean(), buffer.readBoolean(), buffer.readVarInt() - 1);
            }
            @Override public void encode(FriendlyByteBuf buffer, Mark payload) {
                buffer.writeBoolean(payload.problem());
                buffer.writeBoolean(payload.step());
                buffer.writeVarInt(payload.giver() + 1);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** A first step was finished while the Guide tab's window stood open: the list as it is now. */
    public record Steps(int mayorId, int done, int fresh) implements CustomPacketPayload {
        public static final Type<Steps> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_steps"));
        public static final StreamCodec<FriendlyByteBuf, Steps> CODEC = new StreamCodec<>() {
            @Override public Steps decode(FriendlyByteBuf buffer) {
                return new Steps(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, Steps payload) {
                buffer.writeVarInt(payload.mayorId());
                buffer.writeVarInt(payload.done());
                buffer.writeVarInt(payload.fresh());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "Give me a Mayor's Book" or the village's free Village Board, from the Mayor's Overview. */
    public record Take(int mayorId, boolean board) implements CustomPacketPayload {
        public static final Type<Take> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_take"));
        public static final StreamCodec<FriendlyByteBuf, Take> CODEC = new StreamCodec<>() {
            @Override public Take decode(FriendlyByteBuf buffer) {
                return new Take(buffer.readVarInt(), buffer.readBoolean());
            }
            @Override public void encode(FriendlyByteBuf buffer, Take payload) {
                buffer.writeVarInt(payload.mayorId());
                buffer.writeBoolean(payload.board());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Only the guide's pages, and why ({@link #OUTSIDE} and the ones after it). */
    public record OpenGuide(int reason) implements CustomPacketPayload {
        public static final Type<OpenGuide> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_book_guide"));
        public static final StreamCodec<FriendlyByteBuf, OpenGuide> CODEC = new StreamCodec<>() {
            @Override public OpenGuide decode(FriendlyByteBuf buffer) {
                return new OpenGuide(buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, OpenGuide payload) {
                buffer.writeVarInt(payload.reason());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
