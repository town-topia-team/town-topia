package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerDelays;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Messages of the bell fight (docs/features/raids/2026-12-27-toller-raid.plan.md). */
public final class TollerPayloads {

    private TollerPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "toller_" + name));
    }

    /** To the server: I struck his bell, {@code elapsed} ticks into the toll that began at {@code tollBegan}. */
    public record Strike(int toller, long tollBegan, float elapsed) implements CustomPacketPayload {
        public static final Type<Strike> TYPE = named("strike");
        public static final StreamCodec<FriendlyByteBuf, Strike> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Strike::toller,
                ByteBufCodecs.VAR_LONG, Strike::tollBegan, ByteBufCodecs.FLOAT, Strike::elapsed, Strike::new);
        @Override public Type<Strike> type() { return TYPE; }
    }

    /** To the players near: something that is no move of his own. {@code teller}: the player who has seen it already, or -1. */
    public record Act(int toller, int act, int teller) implements CustomPacketPayload {
        /** {@code NOT_SO}: to one player alone, whose screen showed a CLANG where the blow came too early; {@code TAKEN_BACK}: where it came too late or not near enough. */
        public static final int KNOCK = 0, SHOVE = 1, NOT_SO = 2, TAKEN_BACK = 3;
        public static final Type<Act> TYPE = named("act");
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::toller,
                ByteBufCodecs.VAR_INT, Act::act, ByteBufCodecs.VAR_INT, Act::teller, Act::new);
        @Override public Type<Act> type() { return TYPE; }
    }

    /** To a player and straight back: how long is the line? */
    public record Ask(int number) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = named("ask");
        public static final StreamCodec<FriendlyByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Ask::number, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Answer(int number) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = named("answer");
        public static final StreamCodec<FriendlyByteBuf, Answer> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Answer::number, Answer::new);
        @Override public Type<Answer> type() { return TYPE; }
    }

    /** To a player: hold every message of the bell fight back so long, to feel a slow line ({@code /vtest toller delay}). */
    public record Slow(int ms) implements CustomPacketPayload {
        public static final Type<Slow> TYPE = named("slow");
        public static final StreamCodec<FriendlyByteBuf, Slow> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Slow::ms, Slow::new);
        @Override public Type<Slow> type() { return TYPE; }
    }

    /** To a player: act one or act three with the musician's music or with ours ({@code /vtest toller music}). */
    public record Music(boolean third, boolean musicians) implements CustomPacketPayload {
        public static final Type<Music> TYPE = named("music");
        public static final StreamCodec<FriendlyByteBuf, Music> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Music::third, ByteBufCodecs.BOOL, Music::musicians, Music::new);
        @Override public Type<Music> type() { return TYPE; }
    }

    /** To a player in the village he comes to, just before he is there: his arrival is filmed for you, however far off you are. */
    public record Film(int toller) implements CustomPacketPayload {
        public static final Type<Film> TYPE = named("film");
        public static final StreamCodec<FriendlyByteBuf, Film> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Film::toller, Film::new);
        @Override public Type<Film> type() { return TYPE; }
    }

    /**
     * Land far from a player is lent to their game for a film (chunks follow this): it has to hold as much as with a view distance of
     * {@code wide}. 0: the film is over, as much as with {@code usual} again.
     */
    public record Land(int wide, int usual) implements CustomPacketPayload {
        public static final Type<Land> TYPE = named("film_land");
        public static final StreamCodec<FriendlyByteBuf, Land> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Land::wide, ByteBufCodecs.VAR_INT, Land::usual, Land::new);
        @Override public Type<Land> type() { return TYPE; }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Strike.TYPE, Strike.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player && player.level().getEntity(payload.toller()) instanceof Toller toller) {
                toller.struckBy(player, payload.tollBegan(), payload.elapsed());
            }
        }));
        registrar.playToServer(Answer.TYPE, Answer.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) TollerDelays.answered(player, payload.number());
        }));
        registrar.playToClient(Act.TYPE, Act.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.TollerSight.hear(payload)));
        registrar.playToClient(Ask.TYPE, Ask.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.TollerLine.answer(payload)));
        registrar.playToClient(Slow.TYPE, Slow.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.TollerLine.slow(payload.ms())));
        registrar.playToClient(Film.TYPE, Film.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.TollerSight.isFilmed(payload.toller())));
        registrar.playToClient(Land.TYPE, Land.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.cinema.CameraShot.lends(payload.wide(), payload.usual())));
        registrar.playToClient(Music.TYPE, Music.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.TollerMarch.choose(payload.third(), payload.musicians())));
    }
}
