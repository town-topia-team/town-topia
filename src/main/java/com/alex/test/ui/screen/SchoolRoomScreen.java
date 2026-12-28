package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.SchoolRoomMenu;
import com.alex.test.ui.SchoolRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.alex.test.village.villagers.teacher.SchoolClasses;
import com.alex.test.village.villagers.teacher.SchoolDay;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.ClassNow;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Learning;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Lectern;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.People;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Problem;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Pupil;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Room;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Teacher;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Teaching;
import com.alex.test.village.villagers.teacher.SchoolSubjects;
import com.alex.test.village.villagers.teacher.SchoolTips;
import com.alex.test.village.villagers.teacher.TeacherBalance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One School, looked at from its token or through the Mayor (12-28), as {@link WorkRoomScreen} shows a room. The day's
 * timetable hangs on the blackboard. The side panel counts the desks, says what is wrong or would help, shows each
 * teacher with its children, and every lesson with how often it comes up. It only shows; what the player may set is on
 * the teacher's own page.
 */
public final class SchoolRoomScreen extends WorkRoomScreen<SchoolRoomMenu> {
    private static final int TAB_TIPS = 1, TAB_CLASS = 2, TAB_LESSONS = 3;
    /** Where a child without a chair stands. */
    private static final int STAND = 0xFF5A86A6;
    private static final int PUPIL_H = 19, LESSON_STEP = 22;

    /** A part of the school day, as a slip on the blackboard; the home bell is only a moment. */
    private enum Part { LESSON_1, RECESS, LESSON_2, LUNCH, LESSON_3, READING, HOME }

    private record Hour(Part part, int start, int end) {}

    /** The lesson clicked on, or last pointed at; null: the one taught now. */
    @Nullable private Profession picked;

    public SchoolRoomScreen(SchoolRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private People people() { return menu.snapshot().people(); }

    private static String lesson(Profession subject) { return SchoolSubjects.lessonText(subject).getString(); }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.SCHOOL.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.TEACHER); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.school.key.free", "Free place"); }
    @Override String noSlips() { return ""; }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        // The blackboard ends above the frame of the room, which is two wide.
        WorkRoomLook.boardedWall(graphics, x, y, width, height, headH, viewRight() + 2, y + headH + 31);
    }

    @Override List<Key> keys() {
        return List.of(new Key(SPOT, placeName()), new Key(USED, Tr.s("screen.dynamicvillages.school.key.taken", "Taken")),
                new Key(BAD, Tr.s("screen.dynamicvillages.school.key.none", "No desk")));
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (Lectern lectern : room.lecterns()) places.add(new Place(lectern.pos(), lectern.stand()));
        for (BlockPos desk : room.desks()) places.add(new Place(desk, null));
        Set<BlockPos> useless = new HashSet<>(room.blocked());
        useless.addAll(room.strays());
        return new Model(room.floor(), places, useless);
    }

    /** Lecterns with their teacher at them; who has which desk is {@link #seats}. */
    @Override Set<BlockPos> used() { return teachersAt().keySet(); }

    private Map<BlockPos, String> teachersAt() {
        Map<BlockPos, String> at = new HashMap<>();
        for (Teacher teacher : people().teachers()) if (teacher.atLectern()) at.put(teacher.lectern(), teacher.name());
        return at;
    }

    /** Every chair and tile a child has now, and whose it is. */
    private Map<BlockPos, String> seats() {
        Map<BlockPos, String> seats = new LinkedHashMap<>();
        for (Pupil pupil : people().pupils()) if (pupil.seat() != null) seats.put(pupil.seat(), pupil.name());
        return seats;
    }

    @Override Map<BlockPos, Integer> morePads() {
        Room room = room();
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (BlockPos tile : room.standing()) pads.put(tile, STAND);
        for (BlockPos desk : room.desks()) pads.put(desk, SPOT);
        for (BlockPos chair : room.strays()) pads.put(chair, BAD);
        for (BlockPos seat : seats().keySet()) pads.put(seat, USED);
        return pads;
    }

    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> children = new LinkedHashMap<>();
        for (Pupil pupil : people().pupils()) if (pupil.inside()) children.put(pupil.entityId(), pupilTip(pupil));
        return children;
    }

    @Override List<Worker> workers() {
        return people().teachers().stream().map(this::worker).toList();
    }

    private Worker worker(Teacher teacher) {
        Profession subject = teacher.doing() == Teaching.LESSON || teacher.doing() == Teaching.TRIP ? subjectAt(teacher.lectern()) : null;
        List<Work> list = subject == null ? List.of() : List.of(new Work(SchoolSubjects.prop(subject), 1, true, false, false,
                List.of(Component.literal(capital(lesson(subject))), Tr.c("screen.dynamicvillages.school.taught", "Taught now"))));
        return new Worker(teacher.entityId(), teacher.name(), teacher.level(), teacher.inside(), doing(teacher),
                teacher.doing() == Teaching.FAR ? StorageUi.MUTED
                        : inkOf(isAtWork(teacher), teacher.doing() == Teaching.ASLEEP, teacher.reason()), teacherTip(teacher), list);
    }

    @Nullable private Profession subjectAt(BlockPos lectern) {
        for (ClassNow one : people().classes()) if (one.lectern().equals(lectern)) return one.subject();
        return null;
    }

    private static boolean isAtWork(Teacher teacher) {
        return switch (teacher.doing()) {
            case LESSON, READING, WAITING, RECESS, TRIP, PREPARING -> true;
            case ASLEEP, BREAK, FAR -> false;
        };
    }

    private String doing(Teacher teacher) {
        return switch (teacher.doing()) {
            case LESSON -> {
                Profession subject = subjectAt(teacher.lectern());
                yield subject == null ? Tr.s("screen.dynamicvillages.school.teacher.class", "With the class")
                        : Tr.s("screen.dynamicvillages.school.teacher.lesson", "Teaching %s", lesson(subject));
            }
            case READING -> Tr.s("screen.dynamicvillages.school.teacher.class", "With the class");
            case WAITING -> Tr.s("screen.dynamicvillages.school.teacher.waiting", "Waiting for the children");
            case RECESS -> Tr.s("screen.dynamicvillages.school.teacher.recess", "Watching recess");
            case TRIP -> Tr.s("screen.dynamicvillages.school.teacher.trip", "On a field trip");
            case PREPARING -> Tr.s("screen.dynamicvillages.school.teacher.preparing", "Getting lessons ready");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case FAR -> Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
            case BREAK -> teacher.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(teacher.reason(), Profession.TEACHER);
        };
    }

    private List<Component> teacherTip(Teacher teacher) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(teacher.name()));
        int color = isAtWork(teacher) ? USED : teacher.doing() == Teaching.BREAK ? WorkReasonText.colour(teacher.reason()) : StorageUi.MUTED;
        lines.add(Component.literal(doing(teacher)).withColor(color));
        if (teacher.doing() == Teaching.BREAK) lines.addAll(WorkReasonText.fix(teacher.reason(), Profession.TEACHER));
        return lines;
    }

    private static String doing(Learning doing) {
        return switch (doing) {
            case DESK -> Tr.s("screen.dynamicvillages.school.pupil.desk", "At a desk");
            case STANDING -> Tr.s("screen.dynamicvillages.school.pupil.standing", "Standing");
            case BACK -> Tr.s("screen.dynamicvillages.school.pupil.back", "At the back");
            case DREAMING -> Tr.s("screen.dynamicvillages.school.pupil.dreaming", "Daydreaming");
            case COMING -> Tr.s("screen.dynamicvillages.school.pupil.coming", "On the way");
            case PLAYING -> Tr.s("screen.dynamicvillages.school.pupil.playing", "At recess");
            case TRIP -> Tr.s("screen.dynamicvillages.school.pupil.trip", "On a trip");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.school.pupil.elsewhere", "Not here");
        };
    }

    private static int inkOf(Learning doing) {
        return switch (doing) {
            case DESK, STANDING, PLAYING, TRIP -> StorageUi.ACCENT;
            case BACK, DREAMING, COMING -> StorageUi.GOLD;
            case ASLEEP, ELSEWHERE -> StorageUi.MUTED;
        };
    }

    private static List<Component> pupilTip(Pupil pupil) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(pupil.name()));
        lines.add(Component.literal(doing(pupil.doing())).withColor(inkOf(pupil.doing())));
        if (pupil.doing() == Learning.DREAMING) {
            lines.addAll(Tr.lines("screen.dynamicvillages.school.pupil.dreaming.tip", "Learns less for now. Children\ndaydream when they are unhappy."));
        } else if (pupil.doing() == Learning.BACK) {
            lines.addAll(Tr.lines("screen.dynamicvillages.school.pupil.back.tip", "No place left, so it learns less."));
        }
        lines.addAll(Tr.lines("screen.dynamicvillages.school.pupil.likes", "Has a talent for: %s", lesson(pupil.likes())));
        if (pupil.most() != null) lines.addAll(Tr.lines("screen.dynamicvillages.school.pupil.most", "Best at so far: %s", lesson(pupil.most())));
        return lines;
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        Map<BlockPos, String> teachers = teachersAt(), seats = seats();
        Set<BlockPos> strays = new HashSet<>(room.strays());
        for (BlockPos pos : room.blocked()) if (!strays.contains(pos)) tip(pos, named(world, pos, null), blockedTip());
        for (BlockPos pos : room.strays()) tip(pos, named(world, pos, ModItems.WOODEN_CHAIR.get()), strayTip());
        for (Lectern lectern : room.lecterns()) {
            if (room.blocked().contains(lectern.pos())) continue;
            tip(lectern.pos(), named(world, lectern.pos(), Items.LECTERN), lecternTip());
        }
        for (BlockPos desk : room.desks()) {
            tip(desk, named(world, desk, ModItems.WOODEN_CHAIR.get()), deskTip(), useTip(seats.get(desk)));
        }
        for (BlockPos tile : room.standing()) {
            tip(tile, standingTip(), useTip(seats.get(tile)));
        }
        seats.forEach((seat, name) -> {
            if (!room.desks().contains(seat) && !room.standing().contains(seat)) tip(seat, useTip(name));
        });
        describeShared(teachers, Tr.lines("screen.dynamicvillages.school.view.teacher", "The teacher stands here.\nKeep it free."));
    }

    private static List<Component> lecternTip() {
        return Tr.lines("screen.dynamicvillages.school.view.lectern", "One teacher teaches here.\nA second lectern makes room\nfor a second class.");
    }

    private static List<Component> deskTip() {
        return Tr.lines("screen.dynamicvillages.school.view.desk", "This chair faces the lectern,\nso it is a desk.");
    }

    private static List<Component> standingTip() {
        return Tr.lines("screen.dynamicvillages.school.view.standing", "A child without a desk stands here.\nIt learns just as much.");
    }

    private static List<Component> strayTip() {
        return Tr.lines("screen.dynamicvillages.school.view.stray", "This chair is no desk. Put it in\nfront of the lectern and turn it\nto face the lectern.");
    }

    private static List<Component> blockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.view.blocked", "Nobody can use this.\nIt must stand on the floor with\na free tile right beside it.");
    }

    // =========================================================================
    // The day: the slips on the blackboard and the clock
    // =========================================================================

    private List<Hour> hours() {
        List<Hour> hours = new ArrayList<>();
        hours.add(new Hour(Part.LESSON_1, SchoolDay.LESSON_1_START, SchoolDay.RECESS_START));
        if (people().recess()) {
            hours.add(new Hour(Part.RECESS, SchoolDay.RECESS_START, SchoolDay.LESSON_2_START));
            hours.add(new Hour(Part.LESSON_2, SchoolDay.LESSON_2_START, SchoolDay.LUNCH_START));
        } else {
            hours.add(new Hour(Part.LESSON_2, SchoolDay.RECESS_START, SchoolDay.LUNCH_START));
        }
        hours.add(new Hour(Part.LUNCH, SchoolDay.LUNCH_START, SchoolDay.LESSON_3_START));
        hours.add(new Hour(Part.LESSON_3, SchoolDay.LESSON_3_START, SchoolDay.READING_START));
        hours.add(new Hour(Part.READING, SchoolDay.READING_START, SchoolDay.HOME_BELL));
        hours.add(new Hour(Part.HOME, SchoolDay.HOME_BELL, SchoolDay.HOME_BELL));
        return hours;
    }

    private static int timeOfDay() {
        ClientLevel world = Minecraft.getInstance().level;
        return world == null ? 0 : (int) Math.floorMod(world.getDayTime(), 24000L);
    }

    @Nullable private Hour hourNow() {
        int now = timeOfDay();
        for (Hour hour : hours()) if (now >= hour.start() && now < hour.end()) return hour;
        return null;
    }

    /** What the classes learn now, each lesson once. */
    private Set<Profession> taught() {
        Set<Profession> taught = new LinkedHashSet<>();
        for (ClassNow one : people().classes()) {
            if (one.mode() != SchoolClasses.Mode.RECESS && one.subject() != null) taught.add(one.subject());
        }
        return taught;
    }

    private String taughtWords(Set<Profession> taught) {
        return String.join(", ", taught.stream().map(SchoolRoomScreen::lesson).toList());
    }

    /** The teachers' lessons hang there once, as part of the day. */
    @Override List<Slip> workSlips() { return List.of(); }

    @Override List<Slip> moreSlips(boolean anyWork) {
        int time = timeOfDay();
        Set<Profession> taught = taught();
        List<Slip> slips = new ArrayList<>();
        for (Hour hour : hours()) {
            boolean now = time >= hour.start() && time < hour.end(), past = !now && time >= hour.end();
            boolean lesson = hour.part() == Part.LESSON_1 || hour.part() == Part.LESSON_2 || hour.part() == Part.LESSON_3;
            boolean named = now && lesson && !taught.isEmpty();
            // Nobody teaches: the time still passes, so the line fills, but not in green.
            boolean on = now && (hour.part() == Part.LUNCH || !people().classes().isEmpty());
            List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(hour.part()))));
            words.add(Component.literal(hour.start() == hour.end() ? SchoolDay.clock(hour.start())
                    : Tr.s("screen.dynamicvillages.school.slip.time", "%1$s to %2$s", SchoolDay.clock(hour.start()), SchoolDay.clock(hour.end())))
                    .withColor(StorageUi.MUTED));
            if (named) words.add(Component.literal(capital(taughtWords(taught))).withColor(StorageUi.ACCENT));
            else if (lesson && !past && !now) {
                words.addAll(Tr.lines("screen.dynamicvillages.school.slip.later", "The teacher picks what it is\nabout when it starts."));
            }
            slips.add(new Slip(new ItemStack(named ? SchoolSubjects.prop(taught.iterator().next()) : iconOf(hour.part())), null,
                    !now ? 0 : on ? WorkRoomLook.SLIP_NOW : WorkRoomLook.SLIP_SAVING,
                    now ? (time - hour.start()) / (double) (hour.end() - hour.start()) : 1, false, past, words, List.of()));
        }
        // A small window has no room for the whole day: what is over makes way.
        int fit = Math.max(1, (viewRight() - leftPos - 10) / WorkRoomLook.SLIP_STEP);
        while (slips.size() > fit && slips.get(0).past()) slips.remove(0);
        return slips;
    }

    private static Item iconOf(Part part) {
        return switch (part) {
            case LESSON_1, LESSON_2, LESSON_3 -> Items.WRITABLE_BOOK;
            case RECESS -> Items.SLIME_BALL;
            case LUNCH -> Items.BREAD;
            case READING -> Items.BOOKSHELF;
            case HOME -> Items.BELL;
        };
    }

    private static String nameOf(Part part) {
        return switch (part) {
            case LESSON_1 -> Tr.s("screen.dynamicvillages.school.part.lesson", "Lesson %s", 1);
            case LESSON_2 -> Tr.s("screen.dynamicvillages.school.part.lesson", "Lesson %s", 2);
            case LESSON_3 -> Tr.s("screen.dynamicvillages.school.part.lesson", "Lesson %s", 3);
            case RECESS -> Tr.s("screen.dynamicvillages.school.part.recess", "Recess");
            case LUNCH -> Tr.s("screen.dynamicvillages.school.part.lunch", "Lunch");
            case READING -> Tr.s("screen.dynamicvillages.school.part.reading", "Reading hour");
            case HOME -> Tr.s("screen.dynamicvillages.school.part.home", "Home time");
        };
    }

    private static String capital(String words) {
        return words.isEmpty() ? words : words.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + words.substring(1);
    }

    // =========================================================================
    // Tips: what is wrong, then what would help the children learn
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot school = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : school.problems()) tips.add(tipOf(problem, school.room()));
        for (SchoolTips.Tip idea : school.ideas()) tips.add(tipOf(idea));
        return tips;
    }

    private static Tip tipOf(Problem problem, Room room) {
        Item icon = switch (problem) {
            case ROOM, WAY -> Items.OAK_DOOR;
            case NO_LECTERN, BOXED_IN -> Items.LECTERN;
            case NO_TEACHER, NO_TEACHER_HERE -> VillagerJobManager.tokenItem(Profession.TEACHER);
            case TEACHERS_OFF -> Items.COMPARATOR;
            case STRAYS -> ModItems.WOODEN_CHAIR.get();
            case NO_CHILDREN -> ModItems.SCHOOL.get();
        };
        String how = switch (problem) {
            case ROOM -> Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token.");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door.");
            case NO_LECTERN -> Tr.s("screen.dynamicvillages.school.tip.lectern.how", "Put one inside with a free tile beside it. Each teacher needs one.");
            case BOXED_IN -> Tr.s("screen.dynamicvillages.school.tip.blocked.how", "Red in the room. A lectern or a chair must stand on the floor with a free tile right beside it.");
            case NO_TEACHER -> Tr.s("screen.dynamicvillages.school.tip.teacher.how", "Give a villager the Teacher job.");
            case NO_TEACHER_HERE -> Tr.s("screen.dynamicvillages.school.tip.teacher_here.how", "A teacher takes a free lectern in a school it can walk to. Give one more villager the Teacher job if the others teach elsewhere.");
            case TEACHERS_OFF -> Tr.s("screen.dynamicvillages.school.tip.teachers_off.how", "Open a teacher's settings and switch Working on.");
            case STRAYS -> room.strays().size() > 1 ? Tr.s("screen.dynamicvillages.school.tip.strays.how", "Red in the room. Put them in front of the lectern and turn them to face it, then children can sit there in class.")
                    : Tr.s("screen.dynamicvillages.school.tip.stray.how", "Red in the room. Put it in front of the lectern and turn it to face the lectern, then a child can sit there in class.");
            case NO_CHILDREN -> Tr.s("screen.dynamicvillages.school.tip.children.how", "The teacher waits until the village has some.");
        };
        return new Tip(problem != Problem.NO_CHILDREN, icon, titleOf(problem, room), how,
                problem == Problem.BOXED_IN ? room.blocked() : problem == Problem.STRAYS ? room.strays() : List.of());
    }

    private static String titleOf(Problem problem, Room room) {
        return switch (problem) {
            case ROOM -> Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here");
            case NO_LECTERN -> Tr.s("screen.dynamicvillages.school.tip.lectern", "No lectern");
            case BOXED_IN -> Tr.s("screen.dynamicvillages.kitchen.tip.blocked", "Nobody can use: %s", room.blocked().size());
            case NO_TEACHER -> Tr.s("screen.dynamicvillages.school.tip.teacher", "The village has no teacher");
            case NO_TEACHER_HERE -> Tr.s("screen.dynamicvillages.school.tip.teacher_here", "No teacher teaches here");
            case TEACHERS_OFF -> Tr.s("screen.dynamicvillages.school.tip.teachers_off", "Teaching is switched off");
            case STRAYS -> room.strays().size() == 1 ? Tr.s("screen.dynamicvillages.school.tip.stray", "1 chair is no desk")
                    : Tr.s("screen.dynamicvillages.school.tip.strays", "%s chairs are no desks", room.strays().size());
            case NO_CHILDREN -> Tr.s("screen.dynamicvillages.school.tip.children", "No children yet");
        };
    }

    private static Tip tipOf(SchoolTips.Tip idea) {
        int count = idea.count();
        return switch (idea.kind()) {
            case PLACES -> idea(ModItems.WOODEN_CHAIR.get(), Tr.s("screen.dynamicvillages.school.idea.places", "Children without a place: %s", count),
                    Tr.s("screen.dynamicvillages.school.idea.places.how", "They stand at the back and learn less. Add chairs that face the lectern."));
            case TEACHER -> idea(VillagerJobManager.tokenItem(Profession.TEACHER), Tr.s("screen.dynamicvillages.school.idea.teacher", "One more teacher"),
                    Tr.s("screen.dynamicvillages.school.idea.teacher.how", "A class of %s is too big for one teacher, so every child learns less. A lectern is still free.", count));
            case LECTERN -> idea(Items.LECTERN, Tr.s("screen.dynamicvillages.school.idea.lectern", "A second class"),
                    Tr.s("screen.dynamicvillages.school.idea.lectern.how", "A class of %s is too big for one teacher, so every child learns less. Add a lectern and one more teacher.", count));
            case SHELVES -> idea(Items.BOOKSHELF, Tr.s("screen.dynamicvillages.school.idea.shelves", "More bookshelves"),
                    Tr.s("screen.dynamicvillages.school.idea.shelves.how", "Children learn more in reading hour with shelves beside the floor. Up to %s more help.", count));
        };
    }

    private static Tip idea(Item icon, String title, String how) {
        return new Tip(false, icon, title, how, List.of());
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.LECTERN, Tr.s("screen.dynamicvillages.kitchen.tab.room", "Room"), null),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.school.tab.class", "Class"), null),
                new Tab(Items.WRITABLE_BOOK, Tr.s("screen.dynamicvillages.school.tab.lessons", "Lessons"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_CLASS -> renderClasses(graphics, x, y, width, mouseX, mouseY, hoverY);
            case TAB_LESSONS -> renderLessons(graphics, x, y, width, mouseX, hoverY);
            default -> renderRoom(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** What is going on, who is there, and how long it lasts. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot school = menu.snapshot();
        // A chair or lectern in a bad corner does not keep the others from being used.
        Problem trouble = school.problems().stream().filter(problem -> problem != Problem.STRAYS && problem != Problem.NO_CHILDREN
                && (problem != Problem.BOXED_IN || school.room().lecterns().stream().allMatch(lectern -> lectern.stand() == null))).findFirst().orElse(null);
        Hour now = hourNow();
        graphics.drawString(font, trim(trouble != null ? titleOf(trouble, school.room()) : statusWords(now), width), x, y,
                trouble != null ? StorageUi.DENIED : StorageUi.TEXT, false);

        int teachers = school.people().teachers().size(), children = school.people().pupils().size();
        long here = school.people().pupils().stream().filter(Pupil::here).count();
        graphics.drawString(font, trim(teachers == 1 ? Tr.s("screen.dynamicvillages.school.status.teacher", "1 teacher, %1$s of %2$s children here", here, children)
                : Tr.s("screen.dynamicvillages.school.status.teachers", "%1$s teachers, %2$s of %3$s children here", teachers, here, children), width),
                x, y + 11, StorageUi.MUTED, false);

        int time = timeOfDay();
        // Between the first bell and the first lesson the children walk in.
        if (now == null && time >= SchoolDay.FIRST_BELL && time < SchoolDay.LESSON_1_START) {
            now = new Hour(Part.LESSON_1, SchoolDay.FIRST_BELL, SchoolDay.LESSON_1_START);
        }
        String until = now != null ? Tr.s("screen.dynamicvillages.school.status.until", "until %s", SchoolDay.clock(now.end()))
                : Tr.s("screen.dynamicvillages.school.status.bell", "first bell %s", SchoolDay.clock(SchoolDay.FIRST_BELL));
        graphics.renderFakeItem(new ItemStack(Items.CLOCK), x - 1, y + 21);
        graphics.drawString(font, until, x + width - font.width(until), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(until) - 6,
                now == null ? 0 : (time - now.start()) / (double) (now.end() - now.start()), StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.school.card.tip",
                "It is %1$s now. School is from\n%2$s to %3$s, every day.", SchoolDay.clock(time),
                SchoolDay.clock(SchoolDay.FIRST_BELL), SchoolDay.clock(SchoolDay.HOME_BELL)), List.of());
    }

    private String statusWords(@Nullable Hour now) {
        List<ClassNow> classes = people().classes();
        int time = timeOfDay();
        if (classes.isEmpty()) {
            if (now != null && now.part() == Part.LUNCH) return nameOf(Part.LUNCH);
            if (time < SchoolDay.FIRST_BELL) return Tr.s("screen.dynamicvillages.school.status.early", "School has not started yet");
            return time >= SchoolDay.HOME_BELL ? Tr.s("screen.dynamicvillages.school.status.over", "School is over for today")
                    : Tr.s("screen.dynamicvillages.school.status.none", "No class now");
        }
        if (classes.stream().allMatch(one -> one.mode() == SchoolClasses.Mode.RECESS)) return nameOf(Part.RECESS);
        Set<Profession> taught = taught();
        if (!taught.isEmpty()) {
            return classes.stream().allMatch(one -> one.mode() == SchoolClasses.Mode.TRIP)
                    ? Tr.s("screen.dynamicvillages.school.status.trip", "Field trip: %s", taughtWords(taught))
                    : Tr.s("screen.dynamicvillages.school.status.lesson", "Lesson: %s", taughtWords(taught));
        }
        if (now != null && now.part() == Part.READING) return nameOf(Part.READING);
        return time < SchoolDay.LESSON_1_START ? Tr.s("screen.dynamicvillages.school.status.gather", "The children are coming in")
                : Tr.s("screen.dynamicvillages.school.status.class", "In class");
    }

    /** What the school has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Room room = room();
        if (menu.snapshot().problems().contains(Problem.ROOM)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        y = piece(graphics, Items.LECTERN, Tr.s("screen.dynamicvillages.school.row.lecterns", "Lecterns"), false, lecternTip(),
                room.lecterns().stream().map(Lectern::pos).toList(), x, y, width, mouseX, mouseY);
        if (!room.loaded()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers."), x, y + 4, width, StorageUi.MUTED);
        }
        y = piece(graphics, ModItems.WOODEN_CHAIR.get(), Tr.s("screen.dynamicvillages.school.row.desks", "Desks"), false, deskTip(), room.desks(), x, y, width, mouseX, mouseY) + 4;
        Set<BlockPos> taken = seats().keySet();
        List<BlockPos> free = room.desks().stream().filter(desk -> !taken.contains(desk)).toList();
        y = count(graphics, Tr.s("screen.dynamicvillages.school.row.taken", "Taken now"), taken.size(), USED, taken, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.school.row.taken.tip", "Desks and places children\nhave in class now."));
        y = count(graphics, Tr.s("screen.dynamicvillages.school.row.free", "Free desks"), free.size(), SPOT, free, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.school.row.free.tip", "Desks nobody sits at now."));
        y = count(graphics, Tr.s("screen.dynamicvillages.school.row.standing", "Places to stand"), room.standing().size(), STAND, room.standing(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.school.row.standing.tip", "For children without a desk.\nThey learn just as much there."));
        if (!room.strays().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.school.row.strays", "Chairs that are no desk"), room.strays().size(), BAD, room.strays(), x, y, width, mouseX, mouseY, strayTip());
        }
        if (!room.blocked().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.blocked", "Nobody can use"), room.blocked().size(), BAD, room.blocked(), x, y, width, mouseX, mouseY, blockedTip());
        }
        y = thing(graphics, Items.BOOKSHELF, Tr.s("screen.dynamicvillages.school.row.shelves", "Bookshelves"), room.shelves() + "", room.shelves() == 0, false,
                Tr.lines("screen.dynamicvillages.school.row.shelves.tip", "Shelves beside the floor. Up to %s\nmake reading hour better.", TeacherBalance.MAX_SHELVES), List.of(), x, y, width, mouseX, mouseY);
        return drawNote(graphics, Tr.s("screen.dynamicvillages.school.row.note", "A chair in front of the lectern that faces it is a desk."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!room().loaded()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers."), x, y, width, StorageUi.MUTED);
        }
        if (!tips.isEmpty()) return y;
        return people().teachers().isEmpty() ? drawNote(graphics, noTeacherSeen(), x, y, width, StorageUi.MUTED)
                : drawNote(graphics, Tr.s("screen.dynamicvillages.school.tips.fine", "All is well. The school has everything it needs."), x, y, width, StorageUi.ACCENT);
    }

    private static String noTeacherSeen() {
        return Tr.s("screen.dynamicvillages.school.teachers.unseen", "No teacher is near enough to be seen.");
    }

    // ------------------------------------------------------------- the classes

    /** Each teacher with its children under it, then children whose teacher is not known. */
    private int renderClasses(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        People people = people();
        List<Worker> workers = workers();
        List<Pupil> left = new ArrayList<>(people.pupils());
        if (workers.isEmpty()) {
            y = drawNote(graphics, people.unseen() > 0 ? noTeacherSeen()
                    : Tr.s("screen.dynamicvillages.school.teachers.none", "Nobody teaches here yet. Give a villager the Teacher job."), x, y, width, StorageUi.MUTED) + 5;
        }
        for (int i = 0; i < workers.size(); i++) {
            BlockPos lectern = people.teachers().get(i).lectern();
            y = renderWorkers(graphics, List.of(workers.get(i)), 0, "", "", List.of(), x, y, width, mouseX, mouseY, hoverY) - 1;
            for (Pupil pupil : people.pupils()) {
                if (pupil.lectern().equals(lectern) && left.remove(pupil)) y = renderPupil(graphics, pupil, x, y, width, mouseX, hoverY);
            }
            y += 5;
        }
        for (Pupil pupil : left) y = renderPupil(graphics, pupil, x, y, width, mouseX, hoverY);
        if (people.pupils().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.school.pupils.none", "No child goes to this school now."), x, y, width, StorageUi.MUTED) + 5;
        }
        if (people.unseen() > 0) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see"), people.unseen(), 0, List.of(), x, y + 4, width, mouseX, hoverY,
                    Tr.lines("screen.dynamicvillages.school.row.unseen.tip", "Villagers that are not loaded now.\nThere may be children among them."));
        }
        return y;
    }

    /** A child: what it has a talent for, its name and what it is at. */
    private int renderPupil(GuiGraphics graphics, Pupil pupil, int x, int y, int width, int mouseX, int mouseY) {
        WorkRoomLook.band(graphics, x, y, width, PUPIL_H - 1, StorageUi.inside(mouseX, mouseY, x, y, width, PUPIL_H));
        graphics.renderFakeItem(new ItemStack(SchoolSubjects.prop(pupil.likes())), x + 2, y + 1);
        String doing = doing(pupil.doing());
        int doingX = x + width - 4 - font.width(doing);
        graphics.drawString(font, trim(pupil.name(), doingX - x - 28), x + 24, y + 5, pupil.here() ? StorageUi.TEXT : StorageUi.MUTED, false);
        graphics.drawString(font, doing, doingX, y + 5, inkOf(pupil.doing()), false);
        hit(x, y, width, PUPIL_H, null, pupilTip(pupil), pupil.inside() ? List.of(targetOf(pupil.entityId())) : List.of());
        return y + PUPIL_H;
    }

    // ------------------------------------------------------------- the lessons

    private int workersOf(Profession subject) {
        int index = SchoolSubjects.TEACHABLE.indexOf(subject);
        return index >= 0 && index < people().workers().size() ? people().workers().get(index) : 0;
    }

    /** Every lesson there is: green round what is taught now, gold round jobs nobody has; the one pointed at is explained under them. */
    private int renderLessons(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Set<Profession> taught = taught();
        List<Profession> lessons = SchoolSubjects.TEACHABLE;
        int columns = Math.max(1, (width + LESSON_STEP - WorkRoomLook.SLOT - 2) / LESSON_STEP);
        for (int i = 0; i < lessons.size(); i++) {
            Profession subject = lessons.get(i);
            int slotX = x + 1 + i % columns * LESSON_STEP, slotY = y + i / columns * LESSON_STEP;
            boolean hover = StorageUi.inside(mouseX, mouseY, slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT);
            if (hover) picked = subject;
            WorkRoomLook.slot(graphics, slotX, slotY, hover, taught.contains(subject) ? USED : workersOf(subject) == 0 ? StorageUi.GOLD : 0);
            graphics.renderFakeItem(new ItemStack(SchoolSubjects.prop(subject)), slotX + 1, slotY + 1);
            hit(slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, List.of(Component.literal(capital(lesson(subject)))), List.of());
        }
        y += (lessons.size() + columns - 1) / columns * LESSON_STEP + 3;

        Profession shown = picked != null ? picked : taught.isEmpty() ? lessons.get(0) : taught.iterator().next();
        String words = lessonWords(shown);
        int high = 9 + LINE * (1 + font.split(Component.literal(words), width - 30).size());
        WorkRoomLook.card(graphics, x, y, width, high);
        graphics.renderFakeItem(new ItemStack(SchoolSubjects.prop(shown)), x + 5, y + 4);
        String job = shown.shownName();
        int jobX = x + width - 5 - font.width(job);
        graphics.drawString(font, trim(capital(lesson(shown)), jobX - x - 30), x + 26, y + 5, StorageUi.GOLD, false);
        graphics.drawString(font, job, jobX, y + 5, StorageUi.MUTED, false);
        drawNote(graphics, words, x + 26, y + 5 + LINE, width - 30, StorageUi.MUTED);
        y += high + 4;

        y = count(graphics, Tr.s("screen.dynamicvillages.school.taught", "Taught now"), taught.size(), USED, List.of(), x, y, width, mouseX, mouseY, List.of());
        int nobody = (int) lessons.stream().filter(subject -> workersOf(subject) == 0).count();
        y = count(graphics, Tr.s("screen.dynamicvillages.school.row.nobody", "Nobody has this job"), nobody, StorageUi.GOLD, List.of(), x, y, width, mouseX, mouseY, List.of());
        return drawNote(graphics, people().needs() ? Tr.s("screen.dynamicvillages.school.lessons.note", "A child grows up good at what it was taught most.")
                : Tr.s("screen.dynamicvillages.school.lessons.note_off", "A child grows up good at what it was taught most. Every lesson comes up as often, as Teaching What's Needed is off in the teacher's settings."),
                x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private String lessonWords(Profession subject) {
        int have = workersOf(subject);
        boolean needs = people().needs();
        String words = have == 0
                ? needs ? Tr.s("screen.dynamicvillages.school.lesson.nobody_often", "Nobody has this job yet, so it is taught three times as often.")
                        : Tr.s("screen.dynamicvillages.school.lesson.nobody", "Nobody has this job yet.")
                : have == 1
                ? needs ? Tr.s("screen.dynamicvillages.school.lesson.one_often", "Only one villager has this job, so it is taught twice as often.")
                        : Tr.s("screen.dynamicvillages.school.lesson.one", "One villager has this job.")
                : Tr.s("screen.dynamicvillages.school.lesson.some", "%s villagers have this job.", have);
        List<String> best = people().pupils().stream().filter(pupil -> pupil.likes() == subject).map(Pupil::name).toList();
        return best.isEmpty() ? words : words + " " + Tr.s("screen.dynamicvillages.school.lesson.best", "Talent for it: %s.", String.join(", ", best));
    }
}
