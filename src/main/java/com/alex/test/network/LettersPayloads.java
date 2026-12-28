package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.screen.mayor.VillageBoardScreen;
import com.alex.test.village.letters.BoardDesk;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.letters.Wish;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The Village Board's window: the server sends all of what it shows, the player's clicks go back one by one. */
public final class LettersPayloads {

    private LettersPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(State.TYPE, State.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> VillageBoardScreen.show(payload)));
        registrar.playToServer(Act.TYPE, Act.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) BoardDesk.act(player, payload);
        }));
    }

    /** One wish as this village stands: the one asked here (raids or births off ask another). */
    public record WishLine(Wish.Kind kind, String what, int need, int have, boolean met) {
        private static WishLine read(RegistryFriendlyByteBuf buffer) {
            return new WishLine(buffer.readEnum(Wish.Kind.class), buffer.readUtf(64), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readBoolean());
        }

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeEnum(kind);
            buffer.writeUtf(what, 64);
            buffer.writeVarInt(need);
            buffer.writeVarInt(have);
            buffer.writeBoolean(met);
        }
    }

    /**
     * One of the thirteen.
     *
     * @param met     the village knows them
     * @param open    their job is open here, met or paid
     * @param letter  their letter hangs on the board
     * @param invited waiting for their wishes; {@code coming}: they are all met
     * @param here    walking around the village right now
     */
    public record Person(Newcomer who, boolean met, boolean open, boolean letter, boolean invited, boolean coming,
                         boolean here, List<WishLine> wishes) {}

    /** Somebody who put their name under a job. {@code trait} is a PersonalityTraits.Trait by network id, -1 for none. */
    public record Applicant(UUID id, int entityId, String name, int level, int trait) {}

    public record Pin(String job, List<Applicant> names) {}

    /**
     * Everything the window shows.
     *
     * @param open    a click opened it: show the window. Else only an open one takes it over.
     * @param size    {@code VillageSize} by ordinal
     * @param mayUse  may invite, pin and hire; {@code mayPay}: may buy here
     * @param working the jobs somebody does here, as bits by Profession
     * @param step    the Mayor's next {@code FirstStep} by ordinal, -1 when all are done
     * @param notice  a line about the last click, empty for none
     */
    public record State(boolean open, BlockPos board, String village, int size, int villagers, boolean mayUse, boolean mayPay,
                        int emeralds, long working, int step, String notice, boolean bad, List<Person> people,
                        List<Pin> pins) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "village_board_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buffer, state) -> state.write(buffer), State::read);

        private static State read(RegistryFriendlyByteBuf buffer) {
            boolean open = buffer.readBoolean();
            BlockPos board = buffer.readBlockPos();
            String village = buffer.readUtf();
            int size = buffer.readVarInt();
            int villagers = buffer.readVarInt();
            boolean mayUse = buffer.readBoolean();
            boolean mayPay = buffer.readBoolean();
            int emeralds = buffer.readVarInt();
            long working = buffer.readVarLong();
            int step = buffer.readVarInt() - 1;
            String notice = buffer.readUtf();
            boolean bad = buffer.readBoolean();
            List<Person> people = new ArrayList<>();
            for (Newcomer who : Newcomer.values()) {
                int bits = buffer.readVarInt();
                List<WishLine> wishes = new ArrayList<>();
                for (int i = buffer.readVarInt(); i > 0; i--) wishes.add(WishLine.read(buffer));
                people.add(new Person(who, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0,
                        (bits & 16) != 0, (bits & 32) != 0, List.copyOf(wishes)));
            }
            List<Pin> pins = new ArrayList<>();
            for (int i = buffer.readVarInt(); i > 0; i--) {
                String job = buffer.readUtf(64);
                List<Applicant> names = new ArrayList<>();
                for (int n = buffer.readVarInt(); n > 0; n--) {
                    names.add(new Applicant(buffer.readUUID(), buffer.readVarInt(), buffer.readUtf(), buffer.readVarInt(),
                            buffer.readVarInt() - 1));
                }
                pins.add(new Pin(job, List.copyOf(names)));
            }
            return new State(open, board, village, size, villagers, mayUse, mayPay, emeralds, working, step, notice, bad,
                    List.copyOf(people), List.copyOf(pins));
        }

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBoolean(open);
            buffer.writeBlockPos(board);
            buffer.writeUtf(village);
            buffer.writeVarInt(size);
            buffer.writeVarInt(villagers);
            buffer.writeBoolean(mayUse);
            buffer.writeBoolean(mayPay);
            buffer.writeVarInt(emeralds);
            buffer.writeVarLong(working);
            buffer.writeVarInt(step + 1);
            buffer.writeUtf(notice);
            buffer.writeBoolean(bad);
            for (Person one : people) {
                buffer.writeVarInt((one.met ? 1 : 0) | (one.open ? 2 : 0) | (one.letter ? 4 : 0) | (one.invited ? 8 : 0)
                        | (one.coming ? 16 : 0) | (one.here ? 32 : 0));
                buffer.writeVarInt(one.wishes.size());
                for (WishLine wish : one.wishes) wish.write(buffer);
            }
            buffer.writeVarInt(pins.size());
            for (Pin pin : pins) {
                buffer.writeUtf(pin.job, 64);
                buffer.writeVarInt(pin.names.size());
                for (Applicant one : pin.names) {
                    buffer.writeUUID(one.id);
                    buffer.writeVarInt(one.entityId);
                    buffer.writeUtf(one.name);
                    buffer.writeVarInt(one.level);
                    buffer.writeVarInt(one.trait + 1);
                }
            }
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** LOOK only asks for fresh numbers. The others name a job (Newcomer or Profession); HIRE also a nomad. */
    public enum Deed { LOOK, INVITE, CANCEL, PAY, PIN, UNPIN, HIRE }

    private static final UUID NOBODY = new UUID(0L, 0L);

    public record Act(BlockPos board, Deed deed, String job, UUID nomad) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "village_board_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (buffer, act) -> {
                    buffer.writeBlockPos(act.board);
                    buffer.writeEnum(act.deed);
                    buffer.writeUtf(act.job, 64);
                    buffer.writeUUID(act.nomad);
                },
                buffer -> new Act(buffer.readBlockPos(), buffer.readEnum(Deed.class), buffer.readUtf(64), buffer.readUUID()));

        public Act(BlockPos board, Deed deed, String job) { this(board, deed, job, NOBODY); }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
