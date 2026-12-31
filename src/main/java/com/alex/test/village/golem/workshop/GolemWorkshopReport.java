package com.alex.test.village.golem.workshop;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.chat.RegistrationFailure;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.upgrade.GolemFittingActivity;
import com.alex.test.village.golem.waking.GolemWakingActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.behavior.SculptorActivity;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the Golem Workshop's window shows of the place itself and of the Golem Sculptors. The golems come from {@code GolemWorkshopAccess}. */
public final class GolemWorkshopReport {

    private GolemWorkshopReport() {}

    /** The blocks of one statue that stands here, legs first; also spots that are still empty. */
    public record Standing(UUID statue, List<BlockPos> blocks) {}

    /** What keeps the place from being a workshop, and where; {@code count} of {@code required} tiles of a yard. */
    public record Fault(RegistrationFailure reason, BlockPos at, int count, int required) {}

    /**
     * @param yard    in the open, without walls and door
     * @param floor   where one can walk, and the plinth, also under a statue
     * @param stand   the tile beside the stonecutter it is worked from, or null
     * @param plinth  the nine tiles golems are made on; empty without one
     */
    public record Room(boolean loaded, boolean valid, boolean yard, List<BlockPos> floor, @Nullable BlockPos stonecutter, @Nullable BlockPos stand,
                       @Nullable BlockPos anvil, List<BlockPos> plinth, List<Standing> statues, @Nullable Fault fault) {}

    /** What a Sculptor does now; BREAK: everything that is not its job. */
    public enum Doing { MENDING, CARVING, PRACTISING, UPGRADING, WAKING, WORKING, ASLEEP, BREAK, FAR }

    /**
     * One Golem Sculptor of the village. {@code entityId} -1: too far away to be seen; {@code elsewhere}: at work in another
     * workshop; {@code reason}: why it is not working, or what it misses; {@code mends}: the golem it mends now.
     */
    public record Sculptor(int entityId, String name, int level, boolean inside, boolean elsewhere, Doing doing, WorkReason reason, @Nullable UUID mends) {}

    /** {@code waker}: a Druid or a Mage lives here, who can wake a finished statue. */
    public record People(List<Sculptor> sculptors, boolean waker) {}

    public static Room room(VillageManager village, ServerLevel level, GolemWorkshopBuilding shop) {
        boolean loaded = level.isLoaded(shop.getDoorPos());
        Set<BlockPos> floor = new LinkedHashSet<>(shop.getNavMeshBlocks());
        // A statue on the plinth takes its tiles out of the walkable floor; they are floor all the same.
        List<BlockPos> plinth = floor.isEmpty() ? List.of() : shop.plinthTiles();
        floor.addAll(plinth);
        List<Standing> statues = new ArrayList<>();
        for (GolemStatue statue : GolemBook.get(level.getServer()).statues(village.getVillageId())) {
            if (statue.dimension().equals(level.dimension()) && shop.holds(statue.base())) statues.add(new Standing(statue.id(), List.copyOf(statue.blocks())));
        }
        statues.sort(Comparator.comparing(Standing::statue));
        BlockPos cutter = shop.stonecutter(), stand = null;
        if (cutter != null && village.getGraph() != null) stand = shop.standAtStonecutter(village.getGraph(), shop.getItemFramePos());
        GolemWorkshopBuilding.Trouble trouble = shop.trouble();
        return new Room(loaded, shop.isValid(), shop.isYard(), floor.stream().map(BlockPos::immutable).sorted().toList(), cutter, stand, shop.anvil(), plinth, List.copyOf(statues),
                trouble == null ? null : new Fault(trouble.reason(), trouble.at().immutable(), trouble.count(), trouble.required()));
    }

    public static People people(VillageManager village, GolemWorkshopBuilding shop) {
        List<Sculptor> sculptors = new ArrayList<>();
        boolean waker = false;
        for (VillagerModel model : village.getVillagers()) {
            Profession job = model.brain().profession();
            waker |= job == Profession.DRUID || job == Profession.MAGE;
            if (job == Profession.SCULPTOR) sculptors.add(sculptor(shop, model, model.puppet()));
        }
        sculptors.sort(Comparator.comparing(Sculptor::name).thenComparingInt(Sculptor::entityId));
        return new People(List.copyOf(sculptors), waker);
    }

    private static Sculptor sculptor(GolemWorkshopBuilding shop, VillagerModel model, @Nullable NpcEntity npc) {
        String name = VillageManager.displayName(model);
        if (npc == null) return new Sculptor(-1, name, 0, false, false, Doing.FAR, WorkReason.NONE, null);
        Activity now = model.brain().currentActivity();
        SculptorActivity work = now instanceof SculptorActivity activity ? activity : null;
        Doing doing = npc.isSleeping() ? Doing.ASLEEP : now instanceof GolemFittingActivity ? Doing.UPGRADING : now instanceof GolemWakingActivity ? Doing.WAKING
                : work == null ? Doing.BREAK : switch (work.now()) {
                    case MENDING -> Doing.MENDING;
                    case CARVING -> Doing.CARVING;
                    case PRACTISING -> Doing.PRACTISING;
                    case NOTHING_YET -> Doing.WORKING;
                };
        UUID where = work == null ? null : work.workshop();
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = SculptorSettingsSchema.of(npc).getBool(SculptorSettingsSchema.WORK_ENABLED) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        return new Sculptor(npc.getId(), name, model.brain().sculptorSkillLevel(), RoomStations.isInside(shop, npc),
                where != null && !where.equals(shop.getItemFrameId()), doing, reason, doing == Doing.MENDING ? work.mends() : null);
    }

    // ------------------------------------------------------------------------------------------------ sending

    public static void write(FriendlyByteBuf buffer, Room room) {
        buffer.writeBoolean(room.loaded());
        buffer.writeBoolean(room.valid());
        buffer.writeBoolean(room.yard());
        cells(buffer, room.floor());
        buffer.writeNullable(room.stonecutter(), (buf, pos) -> buf.writeBlockPos(pos));
        buffer.writeNullable(room.stand(), (buf, pos) -> buf.writeBlockPos(pos));
        buffer.writeNullable(room.anvil(), (buf, pos) -> buf.writeBlockPos(pos));
        cells(buffer, room.plinth());
        buffer.writeCollection(room.statues(), (buf, one) -> {
            buf.writeUUID(one.statue());
            cells(buf, one.blocks());
        });
        buffer.writeNullable(room.fault(), (buf, fault) -> {
            buf.writeEnum(fault.reason());
            buf.writeBlockPos(fault.at());
            buf.writeVarInt(fault.count());
            buf.writeVarInt(fault.required());
        });
    }

    /** Arguments are read in the order they are written: Java evaluates them left to right. */
    public static Room readRoom(FriendlyByteBuf buffer) {
        return new Room(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), cells(buffer), buffer.readNullable(buf -> buf.readBlockPos()),
                buffer.readNullable(buf -> buf.readBlockPos()), buffer.readNullable(buf -> buf.readBlockPos()), cells(buffer),
                buffer.readList(buf -> new Standing(buf.readUUID(), cells(buf))),
                buffer.readNullable(buf -> new Fault(buf.readEnum(RegistrationFailure.class), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt())));
    }

    public static void write(FriendlyByteBuf buffer, People people) {
        buffer.writeCollection(people.sculptors(), (buf, one) -> {
            buf.writeInt(one.entityId());
            buf.writeUtf(one.name());
            buf.writeVarInt(one.level());
            buf.writeBoolean(one.inside());
            buf.writeBoolean(one.elsewhere());
            buf.writeEnum(one.doing());
            buf.writeEnum(one.reason());
            buf.writeNullable(one.mends(), (b, id) -> b.writeUUID(id));
        });
        buffer.writeBoolean(people.waker());
    }

    public static People readPeople(FriendlyByteBuf buffer) {
        return new People(buffer.readList(buf -> new Sculptor(buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readEnum(Doing.class), buf.readEnum(WorkReason.class), buf.readNullable(b -> b.readUUID()))), buffer.readBoolean());
    }

    private static void cells(FriendlyByteBuf buffer, List<BlockPos> cells) {
        buffer.writeCollection(cells, (buf, pos) -> buf.writeBlockPos(pos));
    }

    private static List<BlockPos> cells(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> buf.readBlockPos());
    }
}
