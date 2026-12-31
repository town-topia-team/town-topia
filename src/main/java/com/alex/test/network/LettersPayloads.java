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
     * @param brings  the Mayor does not sell the building they ask for yet: their letter or an invitation brings it
     */
    public record Person(Newcomer who, boolean met, boolean open, boolean letter, boolean invited, boolean coming,
                         boolean here, boolean brings, List<WishLine> wishes) {}

    /** A job somebody knows. */
    public record Skill(String job, int level) {}

    /**
     * Somebody who can be hired today: a nomad, or one of the village's own people without a job.
     *
     * @param newcomer {@code Newcomer} by ordinal, -1 for everybody else
     * @param leaves   in how many days: 0 tonight, 1 tomorrow; meaningless for the village's {@code own}
     * @param signed   wrote their name on the board
     * @param traits   PersonalityTraits.Trait by network id
     */
    public record Guest(UUID id, String name, int newcomer, int leaves, boolean own, boolean signed, List<Skill> skills,
                        List<Integer> traits) {}

    /** What hiring for a job costs. {@code price} -1: never sold. {@code free}: its poster is paid for, or the player carries its token. {@code place}: somebody new could work there. */
    public record JobLine(String job, int price, boolean open, boolean free, boolean place) {}

    /** What the village has for one more nomad. */
    public record Space(int beds, boolean food, int more) {}

    /**
     * Everything the window shows.
     *
     * @param open    a click opened it: show the window. Else only an open one takes it over.
     * @param size    {@code VillageSize} by ordinal
     * @param wanted  the jobs that hang there as posters, by Profession name; the first {@code paid} were paid for with a token
     * @param fresh   jobs this player has not seen open yet, a bit for each {@code Newcomer}
     * @param banners the paths whose banner was taken, a bit for each {@code BoardPath}
     * @param allSeen everybody who lives here was loaded once, so no job somebody already does is missing
     * @param mayUse  may invite, hang posters and hire; {@code mayPay}: may buy here
     * @param working the jobs somebody does here, as bits by Profession
     * @param notice  a line about the last click, empty for none
     */
    public record State(boolean open, BlockPos board, String village, int size, int villagers, boolean mayUse, boolean mayPay,
                        int emeralds, long working, String notice, boolean bad, List<Person> people,
                        List<String> wanted, int paid, List<Guest> guests, List<JobLine> jobs, Space space,
                        int fresh, int banners, boolean allSeen) implements CustomPacketPayload {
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
            String notice = buffer.readUtf();
            boolean bad = buffer.readBoolean();
            List<Person> people = new ArrayList<>();
            for (Newcomer who : Newcomer.values()) {
                int bits = buffer.readVarInt();
                List<WishLine> wishes = new ArrayList<>();
                for (int i = buffer.readVarInt(); i > 0; i--) wishes.add(WishLine.read(buffer));
                people.add(new Person(who, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0,
                        (bits & 16) != 0, (bits & 32) != 0, (bits & 64) != 0, List.copyOf(wishes)));
            }
            List<String> wanted = new ArrayList<>();
            for (int i = buffer.readVarInt(); i > 0; i--) wanted.add(buffer.readUtf(64));
            int paid = buffer.readVarInt();
            List<Guest> guests = new ArrayList<>();
            for (int i = buffer.readVarInt(); i > 0; i--) {
                UUID id = buffer.readUUID();
                String name = buffer.readUtf();
                int newcomer = buffer.readVarInt() - 1, leaves = buffer.readVarInt(), bits = buffer.readVarInt();
                List<Skill> skills = new ArrayList<>();
                for (int n = buffer.readVarInt(); n > 0; n--) skills.add(new Skill(buffer.readUtf(64), buffer.readVarInt()));
                List<Integer> traits = new ArrayList<>();
                for (int n = buffer.readVarInt(); n > 0; n--) traits.add(buffer.readVarInt());
                guests.add(new Guest(id, name, newcomer, leaves, (bits & 1) != 0, (bits & 2) != 0, List.copyOf(skills), List.copyOf(traits)));
            }
            List<JobLine> jobs = new ArrayList<>();
            for (int i = buffer.readVarInt(); i > 0; i--) {
                jobs.add(new JobLine(buffer.readUtf(64), buffer.readVarInt() - 1, buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));
            }
            Space space = new Space(buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt());
            return new State(open, board, village, size, villagers, mayUse, mayPay, emeralds, working, notice, bad,
                    List.copyOf(people), List.copyOf(wanted), paid, List.copyOf(guests), List.copyOf(jobs), space, buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean());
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
            buffer.writeUtf(notice);
            buffer.writeBoolean(bad);
            for (Person one : people) {
                buffer.writeVarInt((one.met ? 1 : 0) | (one.open ? 2 : 0) | (one.letter ? 4 : 0) | (one.invited ? 8 : 0)
                        | (one.coming ? 16 : 0) | (one.here ? 32 : 0) | (one.brings ? 64 : 0));
                buffer.writeVarInt(one.wishes.size());
                for (WishLine wish : one.wishes) wish.write(buffer);
            }
            buffer.writeVarInt(wanted.size());
            for (String job : wanted) buffer.writeUtf(job, 64);
            buffer.writeVarInt(paid);
            buffer.writeVarInt(guests.size());
            for (Guest one : guests) {
                buffer.writeUUID(one.id);
                buffer.writeUtf(one.name);
                buffer.writeVarInt(one.newcomer + 1);
                buffer.writeVarInt(one.leaves);
                buffer.writeVarInt((one.own ? 1 : 0) | (one.signed ? 2 : 0));
                buffer.writeVarInt(one.skills.size());
                for (Skill skill : one.skills) {
                    buffer.writeUtf(skill.job, 64);
                    buffer.writeVarInt(skill.level);
                }
                buffer.writeVarInt(one.traits.size());
                for (int trait : one.traits) buffer.writeVarInt(trait);
            }
            buffer.writeVarInt(jobs.size());
            for (JobLine one : jobs) {
                buffer.writeUtf(one.job, 64);
                buffer.writeVarInt(one.price + 1);
                buffer.writeBoolean(one.open);
                buffer.writeBoolean(one.free);
                buffer.writeBoolean(one.place);
            }
            buffer.writeVarInt(space.beds);
            buffer.writeBoolean(space.food);
            buffer.writeVarInt(space.more);
            buffer.writeVarInt(fresh);
            buffer.writeVarInt(banners);
            buffer.writeBoolean(allSeen);
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** LOOK only asks for fresh numbers. The others name a job (Newcomer or Profession); HIRE also somebody and the price shown.
     * SEEN: this player saw that job open. BANNER names a BoardPath. */
    public enum Deed { LOOK, INVITE, CANCEL, PAY, HANG, TAKE_DOWN, HIRE, SEEN, BANNER }

    private static final UUID NOBODY = new UUID(0L, 0L);

    public record Act(BlockPos board, Deed deed, String job, UUID person, int price) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "village_board_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (buffer, act) -> {
                    buffer.writeBlockPos(act.board);
                    buffer.writeEnum(act.deed);
                    buffer.writeUtf(act.job, 64);
                    buffer.writeUUID(act.person);
                    buffer.writeVarInt(act.price);
                },
                buffer -> new Act(buffer.readBlockPos(), buffer.readEnum(Deed.class), buffer.readUtf(64), buffer.readUUID(), buffer.readVarInt()));

        public Act(BlockPos board, Deed deed, String job) { this(board, deed, job, NOBODY, 0); }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
