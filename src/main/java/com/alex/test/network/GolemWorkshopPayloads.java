package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.village.building.GolemWorkshopAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.UUID;

/** The Golem Workshop's window: what the server shows in it, and what a player asks for there. */
public final class GolemWorkshopPayloads {

    private static final int LONGEST_NAME = 50;

    /**
     * What the village can say about one kind of upgrade.
     *
     * @param jobsMissing a bit for each of its jobs nobody lives here for, in {@code UpgradeWork.jobs} order
     * @param have        how many there are of each of its goods, in {@code UpgradeWork.cost} order
     */
    public record Means(int jobsMissing, List<Integer> have) {
        private void write(FriendlyByteBuf buf) {
            buf.writeVarInt(jobsMissing);
            buf.writeCollection(have, FriendlyByteBuf::writeVarInt);
        }

        private static Means read(FriendlyByteBuf buf) {
            return new Means(buf.readVarInt(), buf.readList(FriendlyByteBuf::readVarInt));
        }
    }

    /**
     * The upgrade the village works on.
     *
     * @param golem    NEXT_GOLEM: none
     * @param workingNow they are at it this moment
     * @param trouble  {@code GolemFitting.Trouble}, what it waits for
     */
    public record Project(UUID golem, byte upgrade, int sittings, boolean workingNow, byte trouble) {
        private void write(FriendlyByteBuf buf) {
            buf.writeUUID(golem);
            buf.writeByte(upgrade);
            buf.writeVarInt(sittings);
            buf.writeBoolean(workingNow);
            buf.writeByte(trouble);
        }

        private static Project read(FriendlyByteBuf buf) {
            return new Project(buf.readUUID(), buf.readByte(), buf.readVarInt(), buf.readBoolean(), buf.readByte());
        }
    }

    private GolemWorkshopPayloads() {}

    /** STATUE: still blocks. ALIVE. FAR: alive, but where nobody is near. CORE: it fell. NEXT: the one that is not begun yet. */
    public enum State { STATUE, ALIVE, FAR, CORE, NEXT }

    /** The id of the NEXT entry. */
    public static final UUID NEXT_GOLEM = new UUID(0, 0);

    /**
     * One golem or statue.
     *
     * @param id       the golem, or the statue
     * @param entity   its number on the client, or -1
     * @param carved   a statue: how far it is, in percent
     * @param waker    GolemWaker
     * @param helper   GolemHelper: whom it takes after; for a statue and the next golem, who was asked
     * @param helped   a statue: that villager has lent a hand, so it can't be changed any more
     * @param waitsHelp a statue: it waits for that villager, not for its magic
     * @param madeAgo  days since it was woken, or -1 for one nobody here woke
     * @param friend   its best friend's name, or ""
     * @param flower   the item id of the flower it gives, or ""
     * @param upgrades GolemUpgrade bits
     * @param woken    the village woke it, so it can be upgraded
     * @param again    it was a Colossus before it fell: only the ceremony is missing
     * @param green    a copper golem: CopperAge, and 4 more with honeycomb on; 8 when it has frozen, 9 when frozen and with honeycomb on
     */
    public record Entry(UUID id, State state, String name, int entity, float health, float most, int carved, byte waker, byte helper, boolean helped, boolean waitsHelp, int seams,
                        int madeAgo, List<String> madeBy, String friend, String flower, int flowers, int beaten, int mended, boolean homeward, byte kind, int upgrades, boolean woken, boolean again, byte green) {

        private void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeEnum(state);
            buf.writeUtf(name);
            buf.writeVarInt(entity + 1);
            buf.writeFloat(health);
            buf.writeFloat(most);
            buf.writeVarInt(carved);
            buf.writeByte(waker);
            buf.writeByte(helper);
            buf.writeBoolean(helped);
            buf.writeBoolean(waitsHelp);
            buf.writeVarInt(seams);
            buf.writeVarInt(madeAgo + 1);
            buf.writeCollection(madeBy, FriendlyByteBuf::writeUtf);
            buf.writeUtf(friend);
            buf.writeUtf(flower);
            buf.writeVarInt(flowers);
            buf.writeVarInt(beaten);
            buf.writeVarInt(mended);
            buf.writeBoolean(homeward);
            buf.writeByte(kind);
            buf.writeVarInt(upgrades);
            buf.writeBoolean(woken);
            buf.writeBoolean(again);
            buf.writeByte(green);
        }

        private static Entry read(FriendlyByteBuf buf) {
            return new Entry(buf.readUUID(), buf.readEnum(State.class), buf.readUtf(), buf.readVarInt() - 1, buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt() - 1, buf.readList(FriendlyByteBuf::readUtf),
                    buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readByte(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readByte());
        }
    }

    /**
     * @param open      true opens the window, false only brings an open one up to date
     * @param sculptor  the name of the one who works here, or ""
     * @param limit     how many golems the village's Sculptor can look after, 0 without one
     * @param living    how many iron golems there are
     * @param snow      how many snow golems; the limit counts for each kind
     * @param copper    how many copper golems
     * @param mayChange false: this player may only look
     * @param jobs      a bit for each GolemHelper somebody of that job lives here for
     * @param level     the best Golem Sculptor's level
     * @param means     for each GolemUpgrade
     * @param mends     whether a Sculptor lives here who may mend
     * @param mayor     the Mayor (its number) the window was opened through, or -1 when its token opened it
     */
    public record Show(UUID frame, boolean open, int mayor, String sculptor, int limit, int living, int snow, int copper, boolean mayChange, boolean mends, int jobs, int level, Project project, List<Means> means, List<Entry> golems) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_workshop"));
        public static final StreamCodec<FriendlyByteBuf, Show> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.frame);
            buf.writeBoolean(p.open);
            buf.writeVarInt(p.mayor);
            buf.writeUtf(p.sculptor);
            buf.writeVarInt(p.limit);
            buf.writeVarInt(p.living);
            buf.writeVarInt(p.snow);
            buf.writeVarInt(p.copper);
            buf.writeBoolean(p.mayChange);
            buf.writeBoolean(p.mends);
            buf.writeVarInt(p.jobs);
            buf.writeVarInt(p.level);
            p.project.write(buf);
            buf.writeCollection(p.means, (b, means) -> means.write(b));
            buf.writeCollection(p.golems, (b, entry) -> entry.write(b));
        }, buf -> new Show(buf.readUUID(), buf.readBoolean(), buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), Project.read(buf), buf.readList(Means::read), buf.readList(Entry::read)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public enum Wish { LOOK, CALL_HOME, NAME, HELPER, UPGRADE, STOP_UPGRADE }

    /**
     * @param mayor the Mayor the window was opened through, or -1
     * @param name  for HELPER the GolemHelper's name, for UPGRADE the GolemUpgrade's
     */
    public record Ask(UUID frame, int mayor, Wish wish, UUID golem, String name) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_workshop_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.frame);
            buf.writeVarInt(p.mayor);
            buf.writeEnum(p.wish);
            buf.writeUUID(p.golem);
            buf.writeUtf(p.name, LONGEST_NAME);
        }, buf -> new Ask(buf.readUUID(), buf.readVarInt(), buf.readEnum(Wish.class), buf.readUUID(), buf.readUtf(LONGEST_NAME)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Show.TYPE, Show.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> com.alex.test.ui.screen.GolemWorkshopScreen.show(payload)));
        registrar.playToServer(Ask.TYPE, Ask.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) GolemWorkshopAccess.answer(player, payload);
        }));
    }
}
