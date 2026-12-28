package com.alex.test.village.villagers.teacher;

import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.teacher.behavior.TeacherActivity;
import com.alex.test.village.villagers.teacher.settings.TeacherSettingsSchema;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.LecternBlock;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the School window shows of the room, its teachers and its children (12-28). Desks, places and the teacher's
 * spot are {@link SchoolSeats}' own, classes and who sits in them {@link SchoolClasses}', so the window says what the
 * class goes by. Looking changes nothing.
 */
public final class SchoolRoomReport {

    private SchoolRoomReport() {}

    /** A lectern, and where its teacher stands; null when there is no free tile beside it. */
    public record Lectern(BlockPos pos, @Nullable BlockPos stand) {}

    /**
     * The room. {@code desks}: chairs a child learns on; {@code standing}: tiles for children without one;
     * {@code strays}: chairs that are no desk; {@code blocked}: lecterns and chairs nobody can get to. Not
     * {@code loaded}: only what the village remembers.
     */
    public record Room(boolean loaded, List<BlockPos> floor, List<Lectern> lecterns, List<BlockPos> desks,
                       List<BlockPos> standing, List<BlockPos> strays, List<BlockPos> blocked, int shelves) {}

    /** A class that is on now. {@code subject}: null in reading hour and between lessons. */
    public record ClassNow(BlockPos lectern, SchoolClasses.Mode mode, @Nullable Profession subject) {}

    /** What a teacher does now; WAITING: its class is open and no child is there yet; BREAK: everything else. */
    public enum Teaching { LESSON, READING, WAITING, RECESS, TRIP, PREPARING, ASLEEP, BREAK, FAR }

    /** One teacher of this school. {@code reason}: why it is not teaching. {@code entityId} -1: too far away to be seen. */
    public record Teacher(int entityId, String name, int level, boolean inside, boolean atLectern, Teaching doing,
                          WorkReason reason, BlockPos lectern) {}

    public enum Learning { DESK, STANDING, BACK, DREAMING, COMING, PLAYING, TRIP, ASLEEP, ELSEWHERE }

    /**
     * One child of this school. {@code likes}: the subject it has a talent for ({@link PupilRecord#leaning});
     * {@code most}: the one it is best at so far, or null; {@code seat}: the chair or tile it has in class now.
     */
    public record Pupil(int entityId, String name, boolean inside, Learning doing, Profession likes,
                        @Nullable Profession most, BlockPos lectern, @Nullable BlockPos seat) {
        /** With its class, wherever that is. */
        public boolean here() {
            return switch (doing) {
                case DESK, STANDING, BACK, DREAMING, PLAYING, TRIP -> true;
                case COMING, ASLEEP, ELSEWHERE -> false;
            };
        }
    }

    /** What keeps a school from teaching, the first thing to put right first. NO_CHILDREN stops nothing. */
    public enum Problem { ROOM, WAY, NO_LECTERN, BOXED_IN, NO_TEACHER, NO_TEACHER_HERE, TEACHERS_OFF, STRAYS, NO_CHILDREN }

    /**
     * Who is there and what they do. {@code unseen}: villagers too far away to know what they do; {@code needs}:
     * "Teaching What's Needed" is on; {@code workers}: how many villagers have each job of {@link SchoolSubjects#TEACHABLE}.
     */
    public record People(List<ClassNow> classes, List<Teacher> teachers, List<Pupil> pupils, int unseen, boolean recess,
                         boolean needs, List<Integer> workers) {}

    // ------------------------------------------------------------- the room

    /** Looks the room over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, SchoolBuilding school) {
        NavGraph graph = village.getGraph();
        boolean loaded = graph != null && !school.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, school);
        List<BlockPos> floor = RoomStations.floor(level, graph, school, loaded);
        List<BlockPos> all = school.getLecterns().stream().sorted().toList();
        if (!loaded) {
            return new Room(false, floor, all.stream().map(pos -> new Lectern(pos.immutable(), null)).toList(),
                    List.of(), List.of(), List.of(), List.of(), 0);
        }
        // Each class gets the floor nearest its own lectern, counting only lecterns that have one.
        Set<BlockPos> used = new HashSet<>(taughtAt(village, level, school));
        used.retainAll(all);
        if (used.isEmpty()) used.addAll(all);
        List<Lectern> lecterns = new ArrayList<>();
        Set<BlockPos> desks = new LinkedHashSet<>(), standing = new LinkedHashSet<>();
        for (BlockPos lectern : all) {
            boolean on = used.contains(lectern);
            SchoolSeats.Layout layout = SchoolSeats.fresh(level, graph, school, lectern, on ? used : all);
            lecterns.add(new Lectern(lectern.immutable(), layout.teacherStand()));
            if (!on) continue;
            for (SchoolSeats.Seat seat : layout.seats()) {
                if (seat.overflow()) continue;
                (seat.chair() != null ? desks : standing).add(seat.key().immutable());
            }
        }
        List<BlockPos> strays = new ArrayList<>();
        for (VillageChairs.Chair chair : SchoolSeats.chairsIn(level, graph, school)) {
            if (!desks.contains(chair.pos())) strays.add(chair.pos());
        }
        Set<BlockPos> blocked = new LinkedHashSet<>();
        for (Lectern lectern : lecterns) if (lectern.stand() == null) blocked.add(lectern.pos());
        blocked.addAll(RoomStations.boxedIn(village, level, school,
                state -> state.getBlock() instanceof LecternBlock || state.getBlock() instanceof WoodenChairBlock));
        return new Room(true, floor, List.copyOf(lecterns), sorted(desks), sorted(standing), sorted(strays), sorted(blocked),
                school.bookshelves(level));
    }

    private static List<BlockPos> sorted(Collection<BlockPos> cells) {
        return cells.stream().map(BlockPos::immutable).distinct().sorted().toList();
    }

    /** The lecterns with a class: those open now, else those a teacher has taken. */
    private static List<BlockPos> taughtAt(VillageManager village, ServerLevel level, SchoolBuilding school) {
        List<BlockPos> open = new ArrayList<>();
        for (SchoolClasses.ClassKey key : SchoolClasses.openClasses(level)) if (isAt(key, school)) open.add(key.lectern());
        if (!open.isEmpty()) return open;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain().profession() != Profession.TEACHER) continue;
            SchoolClasses.ClassKey key = SchoolClasses.claimOf(village, model);
            if (isAt(key, school)) open.add(key.lectern());
        }
        return open;
    }

    private static boolean isAt(@Nullable SchoolClasses.ClassKey key, SchoolBuilding school) {
        return key != null && key.school().equals(school.getItemFrameId());
    }

    // ------------------------------------------------------------- who is there

    public static People people(VillageManager village, ServerLevel level, SchoolBuilding school, Room room) {
        List<ClassNow> classes = new ArrayList<>();
        for (SchoolClasses.ClassKey key : SchoolClasses.openClasses(level)) {
            if (isAt(key, school)) classes.add(new ClassNow(key.lectern(), SchoolClasses.mode(level, key), SchoolClasses.subject(level, key)));
        }
        classes.sort(Comparator.comparing(ClassNow::lectern));
        List<Teacher> teachers = new ArrayList<>();
        List<Pupil> pupils = new ArrayList<>();
        int unseen = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            // One out on a trip is not here to teach or learn.
            if (npc == null && !village.isOnTrip(model.npcId)) unseen++;
            Profession job = model.brain().profession();
            if (job == Profession.TEACHER) {
                SchoolClasses.ClassKey key = SchoolClasses.claimOf(village, model);
                if (isAt(key, school)) teachers.add(teacher(level, school, room, key, model, npc));
            } else if (job == Profession.CHILD && npc != null && npc.isAlive()) {
                Pupil pupil = pupil(level, school, room, model, npc);
                if (pupil != null) pupils.add(pupil);
            }
        }
        teachers.sort(Comparator.comparing(Teacher::name).thenComparing(Teacher::lectern));
        pupils.sort(Comparator.comparing(Pupil::name).thenComparingInt(Pupil::entityId));
        Map<Profession, Integer> counts = SchoolSubjects.workerCounts(village);
        return new People(List.copyOf(classes), List.copyOf(teachers), List.copyOf(pupils), unseen,
                isOn(village, school, TeacherSettingsSchema.RECESS), isOn(village, school, TeacherSettingsSchema.VILLAGE_NEEDS),
                SchoolSubjects.TEACHABLE.stream().map(subject -> counts.getOrDefault(subject, 0)).toList());
    }

    private static Teacher teacher(ServerLevel level, SchoolBuilding school, Room room, SchoolClasses.ClassKey key,
                                   VillagerModel model, @Nullable NpcEntity npc) {
        String name = VillageManager.displayName(model);
        if (npc == null) return new Teacher(-1, name, 0, false, false, Teaching.FAR, WorkReason.NONE, key.lectern());
        Teaching doing;
        if (npc.isSleeping()) doing = Teaching.ASLEEP;
        else if (model.npcId.equals(SchoolClasses.teacherOf(level, key))) {
            doing = switch (SchoolClasses.mode(level, key)) {
                case RECESS -> Teaching.RECESS;
                case TRIP -> Teaching.TRIP;
                case CLASS -> SchoolClasses.pupilsIn(level, key).isEmpty() ? Teaching.WAITING
                        : SchoolClasses.subject(level, key) == null ? Teaching.READING : Teaching.LESSON;
            };
        } else doing = model.brain().currentActivity() instanceof TeacherActivity ? Teaching.PREPARING : Teaching.BREAK;
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = setting(npc, TeacherSettingsSchema.WORK_ENABLED) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        BlockPos stand = room.lecterns().stream().filter(lectern -> lectern.pos().equals(key.lectern()))
                .map(Lectern::stand).findFirst().orElse(null);
        boolean atLectern = stand != null && npc.distanceToSqr(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5) < 1.5;
        return new Teacher(npc.getId(), name, model.brain().teacherSkillLevel(), RoomStations.isInside(school, npc), atLectern, doing, reason, key.lectern());
    }

    /** Null for a child of no school, or of another. */
    @Nullable
    private static Pupil pupil(ServerLevel level, SchoolBuilding school, Room room, VillagerModel model, NpcEntity npc) {
        UUID id = model.npcId;
        SchoolClasses.ClassKey now = SchoolClasses.classOf(level, id), own = SchoolClasses.savedEnrolment(npc);
        boolean here = isAt(now, school);
        if (!here && !isAt(own, school)) return null;
        BlockPos seat = null;
        Learning doing = Learning.ELSEWHERE;
        if (npc.isSleeping()) doing = Learning.ASLEEP;
        else if (here && SchoolClasses.mode(level, now) == SchoolClasses.Mode.RECESS) doing = Learning.PLAYING;
        else if (here && SchoolClasses.mode(level, now) == SchoolClasses.Mode.TRIP) doing = Learning.TRIP;
        else if (here && !SchoolClasses.pupilsIn(level, now).contains(id)) doing = Learning.COMING;
        else if (here) {
            if (npc.getBrainData().contains(SchoolClasses.TAG_PUPIL_SEAT)) {
                seat = BlockPos.of(npc.getBrainData().getLong(SchoolClasses.TAG_PUPIL_SEAT));
            }
            doing = SchoolClasses.isDaydreaming(level, id) ? Learning.DREAMING : SchoolClasses.isAtBack(level, id) ? Learning.BACK
                    : npc.isChairSeated() || seat != null && room.desks().contains(seat) ? Learning.DESK : Learning.STANDING;
        }
        return new Pupil(npc.getId(), VillageManager.displayName(model), RoomStations.isInside(school, npc), doing, PupilRecord.leaning(id),
                PupilRecord.favourite(npc.getBrainData()), here ? now.lectern() : own.lectern(), seat);
    }

    private static boolean setting(NpcEntity teacher, String id) {
        return ProfessionSettings.of(teacher, TeacherSettingsSchema.SCHEMA).getBool(id);
    }

    /** Whether a teacher of this school has the setting on; as it is by default (on) when none can be asked. */
    static boolean isOn(VillageManager village, SchoolBuilding school, String id) {
        boolean asked = false;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || model.brain().profession() != Profession.TEACHER
                    || !isAt(SchoolClasses.claimOf(village, model), school)) continue;
            if (setting(npc, id)) return true;
            asked = true;
        }
        return !asked;
    }

    // ------------------------------------------------------------- what is wrong, and what would help

    public static List<Problem> problems(VillageManager village, SchoolBuilding school, Room room, People people) {
        List<Problem> problems = new ArrayList<>();
        if (!school.isShapeValid()) problems.add(Problem.ROOM);
        else if (!school.isValid()) problems.add(Problem.WAY);
        if (school.isShapeValid() && room.lecterns().isEmpty()) problems.add(Problem.NO_LECTERN);
        if (!room.blocked().isEmpty()) problems.add(Problem.BOXED_IN);
        if (people.teachers().isEmpty()) {
            boolean any = village.getVillagers().stream().anyMatch(model -> model.brain().profession() == Profession.TEACHER);
            // Somebody too far away to see may be the teacher.
            if (people.unseen() == 0) problems.add(any ? Problem.NO_TEACHER_HERE : Problem.NO_TEACHER);
        } else if (people.teachers().stream().allMatch(teacher -> teacher.reason() == WorkReason.WORK_SWITCHED_OFF)) {
            problems.add(Problem.TEACHERS_OFF);
        }
        if (!room.strays().isEmpty()) problems.add(Problem.STRAYS);
        if (people.unseen() == 0 && people.pupils().isEmpty()
                && village.getVillagers().stream().noneMatch(model -> model.brain().profession() == Profession.CHILD)) {
            problems.add(Problem.NO_CHILDREN);
        }
        return List.copyOf(problems);
    }

    public static List<SchoolTips.Tip> ideas(Room room, People people) {
        if (!room.loaded() || room.lecterns().isEmpty()) return List.of();
        int biggest = 0, size = 0;
        for (Teacher teacher : people.teachers()) {
            if (teacher.doing() == Teaching.FAR) continue;
            int children = (int) people.pupils().stream().filter(pupil -> pupil.lectern().equals(teacher.lectern())).count();
            int most = TeacherBalance.classSize(teacher.level());
            if (size == 0 || children - most > biggest - size) {
                biggest = children;
                size = most;
            }
        }
        return SchoolTips.of(people.pupils().size(), room.desks().size(), room.standing().size(), room.lecterns().size(),
                people.teachers().size(), biggest, size, room.shelves());
    }
}
