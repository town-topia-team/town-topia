package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.GolemWorkshopMenu;
import com.alex.test.village.building.GolemWorkshopAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

    /** STATUE: still blocks. ALIVE. FAR: alive, but where nobody is near. CORE: it fell. NEXT: the one that is not begun yet. PIECES: the old one, not all dug up yet. */
    public enum State { STATUE, ALIVE, FAR, CORE, NEXT, PIECES }

    /** The id of the NEXT entry, and of the PIECES one. */
    public static final UUID NEXT_GOLEM = new UUID(0, 0), OLD_GOLEM = new UUID(0, 1);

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
     * @param old      the old golem the Delvers dug up; it is one more than the Sculptor can look after
     * @param doing    what it is at right now, a GolemDoing by its number
     */
    public record Entry(UUID id, State state, String name, int entity, float health, float most, int carved, byte waker, byte helper, boolean helped, boolean waitsHelp, int seams,
                        int madeAgo, List<String> madeBy, String friend, String flower, int flowers, int beaten, int mended, boolean homeward, byte kind, int upgrades, boolean woken, boolean again, byte green, boolean old, byte doing) {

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
            buf.writeBoolean(old);
            buf.writeByte(doing);
        }

        private static Entry read(FriendlyByteBuf buf) {
            return new Entry(buf.readUUID(), buf.readEnum(State.class), buf.readUtf(), buf.readVarInt() - 1, buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt() - 1, buf.readList(FriendlyByteBuf::readUtf),
                    buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readByte(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readByte(), buf.readBoolean(), buf.readByte());
        }
    }

    /**
     * The village's golems, and what its Sculptor could do for them.
     *
     * @param limit     how many golems the village's Sculptor can look after, 0 without one
     * @param living    how many iron golems there are
     * @param snow      how many snow golems; the limit counts for each kind
     * @param copper    how many copper golems
     * @param mayChange false: this player may only look
     * @param jobs      a bit for each GolemHelper somebody of that job lives here for
     * @param level     the best Golem Sculptor's level
     * @param means     for each GolemUpgrade
     * @param mends     whether a Sculptor lives here who may mend
     * @param pieces    which pieces of the old golem are dug up, a bit for each ({@code AncientFinds.bit})
     */
    public record Show(int limit, int living, int snow, int copper, boolean mayChange, boolean mends, int jobs, int level, int pieces, Project project, List<Means> means, List<Entry> golems) {
        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(limit);
            buf.writeVarInt(living);
            buf.writeVarInt(snow);
            buf.writeVarInt(copper);
            buf.writeBoolean(mayChange);
            buf.writeBoolean(mends);
            buf.writeVarInt(jobs);
            buf.writeVarInt(level);
            buf.writeVarInt(pieces);
            project.write(buf);
            buf.writeCollection(means, (b, one) -> one.write(b));
            buf.writeCollection(golems, (b, entry) -> entry.write(b));
        }

        public static Show read(FriendlyByteBuf buf) {
            return new Show(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    Project.read(buf), buf.readList(Means::read), buf.readList(Entry::read));
        }
    }

    /** The server's fresh snapshot for an open window. */
    public record Sync(UUID frame, GolemWorkshopMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_workshop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.frame);
            GolemWorkshopMenu.writeSnapshot(buf, p.snapshot);
        }, buf -> new Sync(buf.readUUID(), GolemWorkshopMenu.readSnapshot(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public enum Wish { CALL_HOME, NAME, HELPER, UPGRADE, STOP_UPGRADE }

    /**
     * @param name for HELPER the GolemHelper's name, for UPGRADE the GolemUpgrade's
     */
    public record Ask(UUID frame, Wish wish, UUID golem, String name) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_workshop_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.frame);
            buf.writeEnum(p.wish);
            buf.writeUUID(p.golem);
            buf.writeUtf(p.name, LONGEST_NAME);
        }, buf -> new Ask(buf.readUUID(), buf.readEnum(Wish.class), buf.readUUID(), buf.readUtf(LONGEST_NAME)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof GolemWorkshopMenu menu && menu.frameId().equals(payload.frame())) menu.applySnapshot(payload.snapshot());
        }));
        registrar.playToServer(Ask.TYPE, Ask.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) GolemWorkshopAccess.answer(player, payload);
        }));
    }
}
