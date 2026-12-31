package com.alex.test.village.villagers.archer.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.villagers.archer.ArcherBowUtils;
import com.alex.test.village.villagers.archer.settings.ArcherSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

/**
 * The village's archers as the windows of an Archery Range and a Watchtower show them (12-28): what each does now, and
 * the bow and arrows it carries. Looking changes nothing.
 */
public final class ArcherRoster {

    private ArcherRoster() {}

    /**
     * What an archer does now. PRACTISING and COMING: at a target of the range one looks at; WATCHING and CLIMBING: on
     * the tower one looks at. ELSEWHERE and OTHER_TOWER: the same at another one. BREAK: everything but its job.
     */
    public enum Doing { PRACTISING, COMING, WATCHING, CLIMBING, ELSEWHERE, OTHER_TOWER, FIGHTING, MAKING, ON_DUTY, ASLEEP, BREAK, FAR }

    /** What keeps it from practising, by the rules of {@link ArcheryPractice#canPractiseNow}. */
    public enum Hold { NONE, OFF, NO_BOW, FEW_ARROWS, WORN_BOW }

    /**
     * {@code place}: the target it is at; {@code arrows} it carries, {@code needs} is how many it wants for practice.
     * {@code entityId} -1: not in sight.
     */
    public record Archer(int entityId, String name, int level, boolean inside, Doing doing, WorkReason reason, @Nullable BlockPos place,
                         boolean bow, int arrows, int needs, Hold hold, boolean mage) {
        /** The same archer, busy at the place one looks at. */
        public Archer at(Doing doing, @Nullable BlockPos place) {
            return new Archer(entityId, name, level, inside, doing, reason, place, bow, arrows, needs, hold, mage);
        }
    }

    /** By name, always in the same order, or the window would be sent again for nothing. */
    public static List<Archer> sorted(List<Archer> archers) {
        return archers.stream().sorted(Comparator.comparing(Archer::name).thenComparingInt(Archer::entityId)).toList();
    }

    /** One archer (or a mage at the range) as it is now, wherever it is. */
    public static Archer look(VillageManager village, ServerLevel level, VillagerModel model, boolean inside) {
        String name = VillageManager.displayName(model);
        boolean mage = model.brain().profession() == Profession.MAGE;
        NpcEntity npc = model.puppet();
        if (npc == null) return new Archer(-1, name, 0, false, Doing.FAR, WorkReason.NONE, null, false, 0, 0, Hold.NONE, mage);
        int arrows = ArcherBowUtils.countArrows(npc.getInventory()), needs = mage ? 0 : ArcherBowUtils.refillLine(npc) + ArcheryPractice.END_ARROWS;
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = mage || ArcherBowUtils.setting(npc, ArcherSettingsSchema.WORK_ENABLED) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        return new Archer(npc.getId(), name, model.brain().defenderSkillLevel(), inside, doing(npc, model.brain().currentActivity()), reason, null,
                ArcherBowUtils.hasBow(npc.getInventory()), arrows, needs, mage ? Hold.NONE : hold(village, level, model, npc, arrows, needs), mage);
    }

    private static Doing doing(NpcEntity npc, @Nullable Activity now) {
        if (npc.isSleeping()) return Doing.ASLEEP;
        if (now instanceof ArcherActivity duty) {
            return duty.isThreatResponseActive() ? Doing.FIGHTING : duty.activeTower() != null ? Doing.OTHER_TOWER : Doing.ON_DUTY;
        }
        return now instanceof RangePracticeActivity ? Doing.ELSEWHERE : now instanceof FletchArrowsActivity ? Doing.MAKING : Doing.BREAK;
    }

    private static Hold hold(VillageManager village, ServerLevel level, VillagerModel model, NpcEntity npc, int arrows, int needs) {
        if (!ArcherBowUtils.setting(npc, ArcherSettingsSchema.RANGE_PRACTICE)) return Hold.OFF;
        if (!ArcherBowUtils.hasBow(npc.getInventory())) return Hold.NO_BOW;
        if (arrows < needs || ArcherBowUtils.findPlainArrowSlot(npc.getInventory()) < 0) return Hold.FEW_ARROWS;
        // A spare in storage lets a worn bow be used: only asked when that loads nothing.
        boolean kept = BowWear.bowWorn(npc) && RoomStations.storageLoaded(village, level)
                && !BowWear.mayPractise(new Activity.Context(model.brain(), model, village, level, npc));
        return kept ? Hold.WORN_BOW : Hold.NONE;
    }

    // ------------------------------------------------------------- on the wire

    public static void write(FriendlyByteBuf buffer, List<Archer> archers) {
        buffer.writeCollection(archers, (buf, one) -> {
            buf.writeInt(one.entityId());
            buf.writeUtf(one.name());
            buf.writeVarInt(one.level());
            buf.writeBoolean(one.inside());
            buf.writeEnum(one.doing());
            buf.writeEnum(one.reason());
            buf.writeBoolean(one.place() != null);
            if (one.place() != null) buf.writeBlockPos(one.place());
            buf.writeBoolean(one.bow());
            buf.writeVarInt(one.arrows());
            buf.writeVarInt(one.needs());
            buf.writeEnum(one.hold());
            buf.writeBoolean(one.mage());
        });
    }

    /** Arguments are read in the order they are written: Java evaluates them left to right. */
    public static List<Archer> read(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> new Archer(buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readEnum(Doing.class),
                buf.readEnum(WorkReason.class), buf.readBoolean() ? buf.readBlockPos() : null, buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                buf.readEnum(Hold.class), buf.readBoolean()));
    }
}
