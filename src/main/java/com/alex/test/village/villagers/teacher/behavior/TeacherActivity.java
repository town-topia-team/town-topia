package com.alex.test.village.villagers.teacher.behavior;

import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.EveningSchedule;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ProfessionTopics;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.teacher.PupilRecord;
import com.alex.test.village.villagers.teacher.SchoolClasses;
import com.alex.test.village.villagers.teacher.SchoolDay;
import com.alex.test.village.villagers.teacher.SchoolSeats;
import com.alex.test.village.villagers.teacher.SchoolSubjects;
import com.alex.test.village.villagers.teacher.TeachMoves;
import com.alex.test.village.villagers.teacher.TeacherBalance;
import com.alex.test.village.villagers.teacher.settings.TeacherSettingsSchema;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Teacher's working day, by the school timetable ({@link SchoolDay}).
 *
 * <p>Each teacher has its own class at its own lectern ({@link SchoolClasses}).
 * One stretch of work runs from a bell to lunch, or from the bell after lunch
 * to the home bell:
 * <ul>
 *   <li><b>Bell</b>: at the start of each part of the day the teacher rings a
 *       hand bell at the school door (a held bell and its sound, never a bell
 *       block: a player ringing one sounds the village alarm). Children
 *       playing nearby drop what they are doing and come.</li>
 *   <li><b>Lessons</b>: each lesson is about one job ({@link SchoolSubjects}).
 *       The teacher moves through stages: explaining with the job's tool held
 *       up, reading aloud, walking the rows to a child, taking a child's
 *       question, quiet work. Tired or sad children sometimes daydream and
 *       learn less until the teacher comes over.</li>
 *   <li><b>Recess</b>: the class goes out to the yard to play (tag, a circle
 *       dance, or free play) while the teacher watches from outside the door.</li>
 *   <li><b>Field trip</b>: once a week lesson 3 is a walk to a workplace that
 *       matches the subject, to watch, and back.</li>
 *   <li><b>Reading hour</b>: everyone reads; bookshelves in the school help.</li>
 *   <li><b>After school</b>: the teacher marks work at its lectern for a minute.
 *       A village without children gets this once a day as lesson preparation.</li>
 * </ul>
 *
 * <p>What it is seen doing are the moves of {@link TeachMoves}: they are started here one after the
 * other ({@link #play}), and the villager stands in the middle of its tile, square to the class, the
 * child or the lectern, for as long as they last ({@link #hold}).
 *
 * <p>Each lesson unit pays every child in class ({@link PupilRecord}, at most a
 * day's limit) and the teacher its own experience (its 1..100 track).
 */
public final class TeacherActivity extends WorkActivity {

    private static final int UNIT_TICKS = TeacherBalance.UNIT_TICKS;
    /** Longest wait for the first child once the class has opened. */
    private static final int OPENING_WAIT_TICKS = 1200;
    /** Longest an empty class stays open for children said to be on their way. */
    private static final int MAX_EMPTY_WAIT_TICKS = 2400;
    /** After a class nobody came to, no new one for this long; doubled for each one in a row, up to 4x. */
    private static final int QUIET_AFTER_EMPTY_TICKS = 2400;
    /** After it could not reach its school or its spot: one try a minute, never longer. */
    private static final int PAUSE_AFTER_FAILED_TICKS = 1200;
    /** After-school marking, or lesson preparation in a village without children. */
    private static final int MARKING_TICKS = 1200;
    private static final int MARKING_RECHECK_TICKS = 100;

    /** The bell counts as rung for this part of the day if it rang this soon after it began. */
    private static final int BELL_GRACE_TICKS = 200;
    /** A field trip goes no further than this from the school door. */
    private static final int TRIP_RANGE = 64;
    private static final int TRIP_GATHER_TICKS = 600;

    /** A workplace counts as busy, worth more as a trip, with one of its workers this near its door. */
    private static final int TRIP_WORKER_NEAR = 16;
    /** The class watches a worker from this far off, so it does not stand in the way. */
    private static final int TRIP_WATCH_DISTANCE = 4;
    /** Brain data: the job last week's field trip was about, so this week's is likely another. */
    private static final String TAG_LAST_TRIP = "TeacherLastTrip";
    /** Two teachers in one school: the bell counts as rung for both this soon after. */
    private static final int SHARED_BELL_TICKS = 40;
    private static final int YARD_DISTANCE = 3;
    /** Behind the lectern with the class this near straight ahead (degrees), it stands square to the lectern. */
    private static final float SQUARE_TO_LECTERN = 60f;
    /** It turns this far from its lectern to the child that asks: further round, it would lean over the lectern's corner. */
    private static final float TURN_TO_CHILD = 35f;
    /** How fast it slides to its spot under a move that begins (blocks a tick), and from how far. */
    private static final double CENTRE_SPEED = 0.04, CENTRE_RANGE = 0.75;
    /** A walk can end most of a block short: the last step to the middle of the tile, how near is enough and for how long at most. */
    private static final double STEP_NEAR = 0.12, STEP_FAR = 1.3;
    private static final int STEP_TICKS = 20;
    /** A standing child is met where it stands, this far off the middle of its tile (blocks). */
    private static final double CHILD_OFF_MIDDLE = 0.3;
    /** The child's floor may be this much higher or lower for a hand on its shoulder. */
    private static final double SAME_FLOOR = 0.2;

    /** RING_OUT: the bell for lunch or home, where it stands; the class is over at its stroke. */
    private enum State { TO_BELL, RING, TO_STAND, CLASS, TO_YARD, YARD, TRIP_OUT, TRIP_WAIT, TRIP_WATCH, RING_OUT, MARKING }

    private enum Stage { EXPLAIN, READ_ALOUD, WALK_ROWS, QUESTION, QUIET_WORK }

    @Nullable private MoveActivity move;
    /** Where that walk goes, and the ticks of the last step onto the middle of it (0: not stepping). */
    private BlockPos walkGoal = BlockPos.ZERO;
    private int stepTicks;
    @Nullable private SchoolBuilding school;
    @Nullable private SchoolClasses.ClassKey key;
    @Nullable private BlockPos stand;
    @Nullable private BlockPos yardSpot;
    @Nullable private BlockPos tripSpot;
    /** What the trip watches: the workplace door, or where the worker was. */
    @Nullable private BlockPos tripLook;
    /** The worker the trip watches, when one is at it. */
    @Nullable private UUID tripWorker;
    private String tripName = "";
    private State state = State.TO_STAND;
    /** Standing inside the school this tick (for the alarm). */
    private boolean indoors;
    /** The alarm kept this recess indoors: the class reads in its seats. */
    private boolean indoorRecess;
    /** Where to go once the bell has rung. */
    private State afterBell = State.TO_STAND;
    private SchoolDay.Phase phase = SchoolDay.Phase.OFF;
    private boolean recessOn;
    private int shelves;
    private int level = 1;

    private int unitTimer = UNIT_TICKS;
    private int stateTicks;
    private int emptyTicks;
    private int waitedTicks;
    private int centreTimer;
    private boolean pupilsCame;
    private boolean taughtThisSession;
    private int lastPaidCount = -1;
    private Vec3 lookAt = Vec3.ZERO;
    /** The middle of its class's seats. */
    private Vec3 classCentre = Vec3.ZERO;

    @Nullable private Stage stage;
    private int stageTicks;
    private int stageLength;
    @Nullable private UUID stageKid;
    /** WALK_ROWS: 0 walking over, 1 beside the child, 2 walking back. */
    private int rowStep;

    /** The moves being played, the ticks since the first began, and the next one to start; null for none. */
    @Nullable private TeachMoves.Plan moves;
    private int moveTicks;
    private int nextMove;
    /** Where it stands and which way it faces while they last. */
    private Vec3 holdSpot = Vec3.ZERO;
    private float holdYaw;
    /** The last way it explained this lesson's thing; -1 before the first. */
    private int lastScene = -1;
    /** The stage before ran to its end, the lesson's thing and the stick still up: the next can go straight on from there. */
    private boolean thingInHand;

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected void start(Context ctx) {
        key = SchoolClasses.resolveTeacherClass(ctx, true);
        if (key == null) {
            pauseAWhile(ctx, "no free lectern in a school it can reach");
            return;
        }
        school = SchoolClasses.usableSchool(ctx, key);
        if (school == null) {
            key = null;
            pauseAWhile(ctx, "cannot get into its school");
            return;
        }
        List<BlockPos> otherClasses = SchoolSeats.otherLecternsInUse(ctx.level(), school, key.lectern());
        SchoolSeats.Layout layout = SchoolSeats.layout(ctx.level(), ctx.mgr().getGraph(), school, key.lectern(), otherClasses);
        stand = layout.teacherStand();
        lookAt = classCentre = layout.classCentre();
        if (stand == null) {
            pauseAWhile(ctx, "no room to stand beside lectern " + key.lectern().toShortString());
            key = null;
            return;
        }
        level = ctx.brain().teacherSkillLevel();
        recessOn = settings(ctx).getBool(TeacherSettingsSchema.RECESS);
        shelves = countShelves(ctx, school);
        phase = phaseNow(ctx);

        boolean pupils = SchoolClasses.anyPupilFor(ctx, school, key);
        if (!phase.atSchool() || !pupils) {
            state = State.MARKING;
            // Not among a colleague's pupils: the lectern's reading side may be in the middle of their rows.
            if (!phase.atSchool() || otherClasses.isEmpty()) stand = markingSpot(ctx);
            walkTo(ctx, stand);
            diary(ctx, "TEACHER heading to lectern " + key.lectern().toShortString()
                    + (pupils ? " to mark today's work" : " to prepare lessons (no children)"));
            return;
        }

        SchoolClasses.open(ctx.level(), key, me(ctx));
        // A fresh class starts in its seats, whatever an old one left behind.
        SchoolClasses.setMode(ctx.level(), key, SchoolClasses.Mode.CLASS);
        if (phase == SchoolDay.Phase.RECESS && alarmed(ctx)) {
            indoorRecess = true;
            ringIfDue(ctx, State.TO_STAND);
        } else if (phase == SchoolDay.Phase.RECESS) {
            beginRecess(ctx);
            ringIfDue(ctx, State.TO_YARD);
        } else {
            if (phase.isLesson()) beginLesson(ctx);
            if (phase == SchoolDay.Phase.LESSON_3 && planTrip(ctx)) {
                ringIfDue(ctx, State.TRIP_OUT);
            } else {
                ringIfDue(ctx, State.TO_STAND);
            }
        }
        diary(ctx, "TEACHER off to school for " + phase.name().toLowerCase(Locale.ROOT) + ", lectern "
                + key.lectern().toShortString());
    }

    @Override
    protected Status doTick(Context ctx) {
        if (!settings(ctx).getBool(TeacherSettingsSchema.WORK_ENABLED)) return finish(ctx);
        if (key == null || school == null || stand == null) return finish(ctx);
        if (!school.isValid() || !school.getFunctionalBlocks().contains(key.lectern())) {
            diary(ctx, "TEACHER school or lectern gone, ending the lesson");
            return finish(ctx);
        }
        stateTicks++;
        indoors = isIndoors(ctx);
        if (state == State.RING_OUT) return tickRingOut(ctx);
        if (state == State.MARKING) return tickMarking(ctx);

        SchoolClasses.open(ctx.level(), key, me(ctx));
        SchoolDay.Phase now = phaseNow(ctx);
        if (now != phase) {
            SchoolDay.Phase was = phase;
            phase = now;
            Status changed = onPhaseChange(ctx, was, now);
            if (changed != null) return changed;
        }

        // The alarm went while the class was out at recess (or on its way out):
        // everybody back inside.
        if (SchoolClasses.mode(ctx.level(), key) == SchoolClasses.Mode.RECESS && alarmed(ctx)) {
            callClassIn(ctx);
            return Status.RUNNING;
        }

        if (move != null || stepTicks > 0) {
            Status status = tickWalk(ctx);
            if (status == Status.RUNNING) {
                if (state == State.TRIP_OUT) payUnit(ctx);
                return Status.RUNNING;
            }
            if (status == Status.FAILED && state != State.CLASS) {
                return arriveFailed(ctx);
            }
            arrived(ctx);
            return Status.RUNNING;
        }

        return switch (state) {
            case RING -> tickRing(ctx);
            case CLASS -> tickClass(ctx);
            case YARD -> tickYard(ctx);
            case TRIP_WAIT, TRIP_WATCH -> tickTrip(ctx);
            default -> {
                // A walk that ended with nothing next: carry on from where it stands.
                arrived(ctx);
                yield Status.RUNNING;
            }
        };
    }

    @Override
    public void doStop(Context ctx) {
        endWalk(ctx);
        if (key != null) SchoolClasses.close(ctx.level(), key, me(ctx));
        stopMoves(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() {
        return move != null || stepTicks > 0;
    }

    /**
     * A class is open (in its seats, out at recess or on a trip): it carries on while a player looks.
     * A teacher that stopped to face the player let the class time out, and the children left.
     */
    @Override
    public boolean carriesOnWithScreenOpen() {
        return key != null && state != State.MARKING;
    }

    /** The children are waiting: no stopping for a chat. */
    @Override
    public boolean allowsChatWhileWalking() {
        return false;
    }

    /**
     * The alarm goes while the teacher is in the school (teaching, walking the
     * rows, ringing at the door, marking): the class stays put, indoors. Out at
     * recess it calls the class back in instead of running off alone; on a
     * field trip everybody shelters on their own.
     */
    @Override
    public boolean sheltersInPlace() {
        if (key == null || school == null) return false;
        return switch (state) {
            case TO_YARD, YARD -> true;
            case TRIP_OUT, TRIP_WAIT, TRIP_WATCH -> false;
            case TO_STAND -> indoors || indoorRecess;
            default -> indoors;
        };
    }

    // =========================================================================
    // The timetable
    // =========================================================================

    @Nullable
    private Status onPhaseChange(Context ctx, SchoolDay.Phase was, SchoolDay.Phase now) {
        endWalk(ctx);
        endStage(ctx);
        boolean onTrip = state == State.TRIP_OUT || state == State.TRIP_WAIT || state == State.TRIP_WATCH;
        switch (now) {
            case LESSON_1 -> beginLesson(ctx);
            case RECESS -> {
                if (alarmed(ctx)) {
                    // Nobody goes out while the alarm is on: the class reads in its seats.
                    indoorRecess = true;
                    SchoolClasses.setSubject(ctx.level(), key, null);
                    diary(ctx, "TEACHER alarm: recess indoors, the class reads");
                } else {
                    beginRecess(ctx);
                    ring(ctx, State.TO_YARD);
                }
            }
            case LESSON_2 -> {
                SchoolClasses.setMode(ctx.level(), key, SchoolClasses.Mode.CLASS);
                if (was == SchoolDay.Phase.RECESS && !indoorRecess) giveRecessJoy(ctx);
                indoorRecess = false;
                beginLesson(ctx);
                ring(ctx, State.TO_STAND);
            }
            case LESSON_3 -> {
                beginLesson(ctx);
                ring(ctx, State.TO_STAND);
            }
            case READING -> {
                if (onTrip) {
                    // The trip runs on into reading hour; walk back where it left off.
                    if (state == State.TRIP_OUT) walkTo(ctx, tripSpot);
                } else {
                    SchoolClasses.setSubject(ctx.level(), key, null);
                    diary(ctx, "TEACHER reading hour");
                    if (state == State.TO_STAND) walkTo(ctx, stand);
                }
            }
            case LUNCH, AFTER, OFF -> {
                if (!ringsTheBell(ctx)) {
                    classOver(ctx);
                    return afterClass(ctx);
                }
                state = State.RING_OUT;
                stateTicks = 0;
                ctx.model().stopMoving();
                play(ctx, TeachMoves.single(VillagerAnimationState.TEACH_BELL_HOME, 1), bellYaw(ctx));
                return Status.RUNNING;
            }
            default -> { }
        }
        resumeWalk(ctx);
        return null;
    }

    /** A part of the day began mid-walk (the walk was dropped): set off again for where it was going. */
    private void resumeWalk(Context ctx) {
        if (move != null) return;
        BlockPos target = switch (state) {
            case TO_STAND, CLASS -> ctx.npc().blockPosition().equals(stand) ? null : stand;
            case TO_YARD -> yardSpot;
            case TO_BELL -> school.entryTile();
            case TRIP_OUT -> tripSpot;
            default -> null;
        };
        if (target != null) walkTo(ctx, target);
    }

    private SchoolDay.Phase phaseNow(Context ctx) {
        return SchoolDay.phase(ctx.level().getOverworldClockTime(), recessOn);
    }

    private void beginLesson(Context ctx) {
        lastScene = -1;
        Profession subject = SchoolSubjects.pick(ctx.mgr(), ctx.npc().getRandom(),
                settings(ctx).getBool(TeacherSettingsSchema.VILLAGE_NEEDS));
        SchoolClasses.setSubject(ctx.level(), key, subject);
        ThoughtIcon icon = ProfessionTopics.shopTalk(subject);
        ctx.brain().showIcon(icon, 100, ctx.level());
        for (UUID id : SchoolClasses.pupilsIn(ctx.level(), key)) {
            VillagerModel kid = ctx.mgr().getModel(id);
            if (kid != null && ctx.npc().getRandom().nextFloat() < 0.3f) kid.brain().showIcon(icon, 60, ctx.level());
        }
        diary(ctx, "TEACHER " + phase.name().toLowerCase(Locale.ROOT) + ": " + SchoolSubjects.lessonName(subject));
    }

    // =========================================================================
    // Bell
    // =========================================================================

    /** Rings at the door unless this part of the day's bell has already rung, then goes on to {@code next}. */
    private void ringIfDue(Context ctx, State next) {
        int into = SchoolDay.ticksInto(ctx.level().getOverworldClockTime(), recessOn);
        if (SchoolClasses.bellRecent(ctx.level(), key.school(), into + BELL_GRACE_TICKS)) {
            goOn(ctx, next);
        } else {
            ring(ctx, next);
        }
    }

    /** Walks to the door and rings (or rings where it stands, if in class), then goes on to {@code next}. */
    private void ring(Context ctx, State next) {
        afterBell = next;
        if (!ringsTheBell(ctx)) {
            goOn(ctx, next);
            return;
        }
        BlockPos door = school.entryTile();
        if (isAt(ctx, door, 2) || state == State.CLASS || state == State.YARD) {
            startRinging(ctx);
        } else {
            state = State.TO_BELL;
            stateTicks = 0;
            walkTo(ctx, door);
        }
    }

    private void startRinging(Context ctx) {
        state = State.RING;
        stateTicks = 0;
        ctx.model().stopMoving();
        play(ctx, TeachMoves.single(VillagerAnimationState.TEACH_BELL, 1), bellYaw(ctx));
    }

    private Status tickRing(Context ctx) {
        boolean ringing = tickMoves(ctx);
        if (ringing) return Status.RUNNING;
        stopMoves(ctx);
        // It may be standing on its own tile already: no walk then to take the bell's last pose away.
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        SchoolClasses.bellRung(ctx.level(), key.school());
        diary(ctx, "TEACHER rang the bell");
        goOn(ctx, afterBell);
        return Status.RUNNING;
    }

    /** One stroke where it stands, for lunch or for home, and a wave after the children, who are off at the stroke. */
    private Status tickRingOut(Context ctx) {
        boolean ringing = tickMoves(ctx);
        if (moveTicks == TeachMoves.HOME_BELL_RING) {
            SchoolClasses.bellRung(ctx.level(), key.school());
            classOver(ctx);
        }
        if (ringing) return Status.RUNNING;
        stopMoves(ctx);
        return afterClass(ctx);
    }

    /** Lunch or home time: the class is off. */
    private void classOver(Context ctx) {
        SchoolClasses.close(ctx.level(), key, me(ctx));
        if (phase == SchoolDay.Phase.LUNCH) {
            diary(ctx, "TEACHER lunch bell, class off until " + SchoolDay.clock(SchoolDay.LESSON_3_START));
        } else {
            diary(ctx, "TEACHER home bell");
            proudOrSad(ctx);
        }
    }

    /** The class is off: today's marking if it is still to do, else its own time. */
    private Status afterClass(Context ctx) {
        if (phase == SchoolDay.Phase.AFTER && !SchoolClasses.preparedOn(ctx.npc(), today(ctx)) && isAtSchool(ctx)) {
            state = State.MARKING;
            stateTicks = 0;
            stand = markingSpot(ctx);
            walkTo(ctx, stand);
            return Status.RUNNING;
        }
        return finish(ctx);
    }

    /**
     * Which way it rings: to the class or the yard, at the door into the school; but the bell swings out most of two
     * blocks to its right, so another way if a wall is there.
     */
    private float bellYaw(Context ctx) {
        BlockPos at = ctx.npc().blockPosition();
        float first = isAt(ctx, school.entryTile(), 2) ? school.getInteriorDirection().toYRot() : yawTo(ctx, lookAt);
        for (int turn = 0; turn < 4; turn++) {
            Direction to = Direction.fromYRot(first + 90f * turn);
            BlockPos right = at.relative(to.getClockWise()).above();
            if (isOpen(ctx, right) && isOpen(ctx, right.relative(to))) return turn == 0 ? first : to.toYRot();
        }
        return first;
    }

    private static boolean isOpen(Context ctx, BlockPos pos) {
        return ctx.level().getBlockState(pos).getCollisionShape(ctx.level(), pos).isEmpty();
    }

    /**
     * One bell per school. With two classes open there, the teacher with the
     * smaller id rings it, and a bell that has only just rung counts for
     * both: the other teacher goes straight on.
     */
    private boolean ringsTheBell(Context ctx) {
        if (SchoolClasses.bellRecent(ctx.level(), key.school(), SHARED_BELL_TICKS)) return false;
        UUID me = me(ctx);
        for (SchoolClasses.ClassKey other : SchoolClasses.openClasses(ctx.level())) {
            if (other.equals(key) || !other.school().equals(key.school())) continue;
            UUID teacher = SchoolClasses.teacherOf(ctx.level(), other);
            if (teacher != null && teacher.compareTo(me) < 0) return false;
        }
        return true;
    }

    private void goOn(Context ctx, State next) {
        stateTicks = 0;
        switch (next) {
            case TO_YARD -> {
                state = State.TO_YARD;
                if (yardSpot == null || isAt(ctx, yardSpot, 1)) arrived(ctx);
                else walkTo(ctx, yardSpot);
            }
            case TRIP_OUT -> {
                state = State.TRIP_OUT;
                SchoolClasses.startTrip(ctx.level(), key, tripSpot, tripLook, tripWorker);
                walkTo(ctx, tripSpot);
            }
            default -> {
                state = State.TO_STAND;
                if (ctx.npc().blockPosition().equals(stand)) arrived(ctx);
                else walkTo(ctx, stand);
            }
        }
    }

    // =========================================================================
    // Walking
    // =========================================================================

    private void walkTo(Context ctx, BlockPos where) {
        endWalk(ctx);
        stopMoves(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        walkGoal = where;
        move = new MoveActivity(where, VillagerModel.WALK_SPEED, false, true);
    }

    private void endWalk(Context ctx) {
        if (move != null) move.stop(ctx);
        move = null;
        stepTicks = 0;
    }

    /** The walk, then the last step onto the middle of the tile it was for. */
    private Status tickWalk(Context ctx) {
        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            endWalk(ctx);
            if (status == Status.FAILED) return Status.FAILED;
        }
        NpcEntity npc = ctx.npc();
        double x = walkGoal.getX() + 0.5, z = walkGoal.getZ() + 0.5, dx = x - npc.getX(), dz = z - npc.getZ();
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far > STEP_NEAR && far < STEP_FAR && ++stepTicks <= STEP_TICKS) {
            npc.getMoveControl().setWantedPosition(x, npc.getY(), z, 0.5);
            return Status.RUNNING;
        }
        if (stepTicks > 0) npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0.0);
        stepTicks = 0;
        return Status.DONE;
    }

    private void arrived(Context ctx) {
        stateTicks = 0;
        switch (state) {
            case TO_BELL -> startRinging(ctx);
            case TO_STAND -> {
                state = State.CLASS;
                unitTimer = UNIT_TICKS;
                ctx.model().stopMoving();
                diary(ctx, "TEACHER in class at " + stand.toShortString());
            }
            case TO_YARD -> {
                state = State.YARD;
                ctx.model().stopMoving();
            }
            case TRIP_OUT -> {
                state = State.TRIP_WAIT;
                ctx.model().stopMoving();
                diary(ctx, "TEACHER field trip reached " + tripName);
            }
            case CLASS -> {
                // A walk along the rows ended.
                if (stage == Stage.WALK_ROWS) rowArrived(ctx);
            }
            default -> { }
        }
    }

    private Status arriveFailed(Context ctx) {
        switch (state) {
            case TO_BELL -> {
                // Could not get to the door: ring where it stands.
                startRinging(ctx);
                return Status.RUNNING;
            }
            case TRIP_OUT -> {
                diary(ctx, "TEACHER could not reach the field trip, back to class");
                SchoolClasses.setMode(ctx.level(), key, SchoolClasses.Mode.CLASS);
                goOn(ctx, State.TO_STAND);
                return Status.RUNNING;
            }
            case TO_YARD -> {
                state = State.YARD;
                return Status.RUNNING;
            }
            default -> {
                // Not straight back: walking at a spot it cannot reach all day is the old pacing.
                pauseAWhile(ctx, "could not reach its spot " + stand.toShortString());
                return finish(ctx);
            }
        }
    }

    // =========================================================================
    // Class
    // =========================================================================

    private Status tickClass(Context ctx) {
        List<UUID> here = SchoolClasses.pupilsIn(ctx.level(), key);
        if (here.isEmpty()) {
            waitedTicks++;
            if (SchoolClasses.coming(ctx.level(), key) > 0) emptyTicks = 0;
            else emptyTicks++;
            int patience = settings(ctx).getInt(TeacherSettingsSchema.IDLE_TOLERANCE_UNITS) * UNIT_TICKS;
            if (!pupilsCame) patience = Math.max(patience, OPENING_WAIT_TICKS);
            if (emptyTicks >= patience || waitedTicks >= MAX_EMPTY_WAIT_TICKS) {
                if (!pupilsCame) restAWhile(ctx, "nobody came to class");
                else diary(ctx, "TEACHER class empty, lesson over");
                return finish(ctx);
            }
        } else {
            emptyTicks = 0;
            waitedTicks = 0;
            if (!pupilsCame) SchoolClasses.classFilled(ctx.level(), me(ctx));
            pupilsCame = true;
        }

        if (phase == SchoolDay.Phase.READING || phase == SchoolDay.Phase.RECESS) {
            // Reading hour, or a recess kept indoors by the alarm (which teaches nothing).
            tickReadingHour(ctx);
        } else if (phase.isLesson()) {
            tickStage(ctx, here);
        } else {
            // Waiting for the first lesson: face the children as they come in.
            faceClass(ctx, here);
        }
        payUnit(ctx);
        return Status.RUNNING;
    }

    private void tickReadingHour(Context ctx) {
        if (stage != null) endStage(ctx);
        keepLooping(ctx, VillagerAnimationState.TEACH_READ_QUIET, classYaw(ctx, SchoolClasses.pupilsIn(ctx.level(), key)));
        SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.READING, null, 40);
    }

    private void tickStage(Context ctx, List<UUID> here) {
        if (stage == null || ++stageTicks >= stageLength) {
            if (stage == Stage.WALK_ROWS && rowStep < 2) {
                // Still out among the rows: walk back first.
                rowStep = 2;
                stageTicks = 0;
                stageLength = 600;
                walkTo(ctx, stand);
                return;
            }
            thingInHand = stage == Stage.EXPLAIN && moves != null
                    && ctx.npc().getAnimation() == moves.pieces().getLast().clip();
            nextStage(ctx, here);
            return;
        }
        tickMoves(ctx);
        switch (stage) {
            case EXPLAIN, READ_ALOUD, QUIET_WORK -> { }
            case QUESTION -> {
                if (stageTicks == TeachMoves.QUESTION_NOD) ctx.npc().nod();
                if (stageTicks == stageLength - 1) answered(ctx, stageKid);
            }
            case WALK_ROWS -> {
                if (rowStep == 1) {
                    if (stageTicks == TeachMoves.WAKE_TAP) wake(ctx, stageKid);
                } else if (rowStep == 2) {
                    // Back at the lectern after the walk.
                    stageLength = 0;
                }
            }
        }
    }

    private void nextStage(Context ctx, List<UUID> here) {
        boolean goesOn = thingInHand;
        endStage(ctx);
        rollDaydreams(ctx, here);
        int roll = ctx.npc().getRandom().nextInt(100);
        Stage next;
        if (here.isEmpty()) next = roll < 60 ? Stage.EXPLAIN : Stage.QUIET_WORK;
        else if (roll < 30) next = Stage.EXPLAIN;
        else if (roll < 45) next = Stage.READ_ALOUD;
        else if (roll < 65) next = Stage.WALK_ROWS;
        else if (roll < 85) next = Stage.QUESTION;
        else next = Stage.QUIET_WORK;

        stage = next;
        stageTicks = 0;
        stageKid = null;
        NpcEntity npc = ctx.npc();
        switch (next) {
            case EXPLAIN -> beginExplain(ctx, here, goesOn);
            case READ_ALOUD -> {
                play(ctx, TeachMoves.reading(VillagerAnimationState.TEACH_READ_ALOUD, npc.getRandom()::nextInt), classYaw(ctx, here));
                stageLength = moves.ticks();
                SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.READ_ALOUD, null, stageLength);
            }
            case QUIET_WORK -> {
                // The class works on its own: it marks at its lectern or reads, and keeps an eye on them.
                VillagerAnimationState clip = npc.getRandom().nextBoolean() ? markingClip(ctx) : VillagerAnimationState.TEACH_READ_QUIET;
                play(ctx, TeachMoves.reading(clip, npc.getRandom()::nextInt),
                        clip == VillagerAnimationState.TEACH_READ_QUIET ? classYaw(ctx, here) : lecternYaw(ctx));
                stageLength = moves.ticks();
                SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.QUIET_WORK, null, stageLength);
            }
            case QUESTION -> {
                stageKid = pickKid(ctx, here, false);
                play(ctx, TeachMoves.single(VillagerAnimationState.TEACH_QUESTION, 1), childYaw(ctx, here, stageKid));
                stageLength = moves.ticks();
                SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.QUESTION, stageKid, stageLength);
                VillagerModel kid = stageKid != null ? ctx.mgr().getModel(stageKid) : null;
                if (kid != null) kid.brain().showIcon(ThoughtIcon.EMOTE_QUESTION, 50, ctx.level());
            }
            case WALK_ROWS -> {
                stageKid = pickKid(ctx, here, true);
                BlockPos beside = stageKid != null ? besideKid(ctx, stageKid) : null;
                if (beside == null) {
                    // No room beside the child: it explains some more instead.
                    stage = Stage.EXPLAIN;
                    stageKid = null;
                    beginExplain(ctx, here, goesOn);
                    return;
                }
                stageLength = 600;
                rowStep = 0;
                SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.WALK_ROWS, stageKid, stageLength);
                walkTo(ctx, beside);
            }
        }
    }

    /** The lesson's thing in one hand, the stick in the other: shows it, explains it, acts the job out. */
    private void beginExplain(Context ctx, List<UUID> here, boolean goesOn) {
        lastScene = TeachMoves.nextScene(lastScene, ctx.npc().getRandom()::nextInt);
        play(ctx, TeachMoves.explain(thingPath(ctx), lastScene, goesOn), classYaw(ctx, here));
        stageLength = moves.ticks();
        SchoolClasses.setCue(ctx.level(), key, SchoolClasses.CueKind.EXPLAIN, null, stageLength);
    }

    private void endStage(Context ctx) {
        thingInHand = false;
        if (stage == null) return;
        stopMoves(ctx);
        if (ctx.npc().getAnimation() != VillagerAnimationState.IDLE) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        stage = null;
        stageKid = null;
    }

    /** A walk along the rows ended: beside the child, or back at the lectern. */
    private void rowArrived(Context ctx) {
        if (rowStep != 0) {
            stageLength = 0;
            return;
        }
        stageTicks = 0;
        NpcEntity kid = puppet(ctx, stageKid);
        Direction to = kid != null ? towardsBeside(ctx, kid) : null;
        if (to == null) {
            // The way was blocked, or the child got up: back to the lectern.
            rowStep = 2;
            stageLength = 600;
            walkTo(ctx, stand);
            return;
        }
        rowStep = 1;
        boolean dreaming = SchoolClasses.isDaydreaming(ctx.level(), stageKid), seated = kid.isChairSeated();
        double floor = seated && kid.seatedChairPos() != null ? kid.seatedChairPos().getY() : kid.getY();
        VillagerAnimationState clip = Math.abs(floor - ctx.npc().getY()) > SAME_FLOOR ? VillagerAnimationState.TEACH_READ_QUIET
                : dreaming ? seated ? VillagerAnimationState.TEACH_WAKE : VillagerAnimationState.TEACH_WAKE_STAND
                : seated ? VillagerAnimationState.TEACH_LEAN_IN : VillagerAnimationState.TEACH_LEAN_IN_STAND;
        play(ctx, TeachMoves.single(clip, 1), to.toYRot());
        // One block from where the child really is: its hand comes down on that shoulder.
        BlockPos tile = ctx.npc().blockPosition();
        holdSpot = new Vec3(
                Mth.clamp(kid.getX() - to.getStepX(), tile.getX() + 0.5 - CHILD_OFF_MIDDLE, tile.getX() + 0.5 + CHILD_OFF_MIDDLE), 0,
                Mth.clamp(kid.getZ() - to.getStepZ(), tile.getZ() + 0.5 - CHILD_OFF_MIDDLE, tile.getZ() + 0.5 + CHILD_OFF_MIDDLE));
        stageLength = moves.ticks();
    }

    /** From the tile it stands on to the child's, when that is right beside it; else null. */
    @Nullable
    private static Direction towardsBeside(Context ctx, NpcEntity kid) {
        BlockPos from = NavGraph.feetCell(ctx.npc()), at = tileOf(kid);
        for (Direction d : Direction.Plane.HORIZONTAL) if (from.relative(d).equals(at)) return d;
        return null;
    }

    /** The child's chair, or the tile it stands on (on a slab that is not its blockPosition). */
    private static BlockPos tileOf(NpcEntity kid) {
        return kid.isChairSeated() && kid.seatedChairPos() != null ? kid.seatedChairPos() : NavGraph.feetCell(kid);
    }

    /** The second tap on the shoulder: a daydreaming child is back with the class. */
    private void wake(Context ctx, @Nullable UUID kidId) {
        if (kidId == null || !SchoolClasses.isDaydreaming(ctx.level(), kidId)) return;
        SchoolClasses.wakeUp(ctx.level(), kidId);
        VillagerModel kid = ctx.mgr().getModel(kidId);
        if (kid != null) kid.brain().showIcon(ThoughtIcon.EMOTE_SURPRISED, 40, ctx.level());
    }

    /** A child the teacher turns to: one daydreaming first when walking the rows. */
    @Nullable
    private UUID pickKid(Context ctx, List<UUID> here, boolean daydreamersFirst) {
        if (here.isEmpty()) return null;
        if (daydreamersFirst) {
            for (UUID id : here) if (SchoolClasses.isDaydreaming(ctx.level(), id)) return id;
        }
        List<UUID> awake = new ArrayList<>();
        for (UUID id : here) if (!SchoolClasses.isDaydreaming(ctx.level(), id)) awake.add(id);
        List<UUID> pool = awake.isEmpty() ? here : awake;
        return pool.get(ctx.npc().getRandom().nextInt(pool.size()));
    }

    /** A free floor tile next to the child, inside the school. */
    @Nullable
    private BlockPos besideKid(Context ctx, UUID kidId) {
        VillagerModel kid = ctx.mgr().getModel(kidId);
        NpcEntity puppet = kid != null ? kid.puppet() : null;
        NavGraph graph = ctx.mgr().getGraph();
        if (puppet == null || graph == null) return null;
        BlockPos at = tileOf(puppet);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos tile = at.relative(d);
            if (!school.getNavMeshBlocks().contains(tile)) continue;
            NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node == null || !node.isRoutable()) continue;
            if (someoneOn(ctx, tile)) continue;
            return tile;
        }
        return null;
    }

    private static boolean someoneOn(Context ctx, BlockPos tile) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other != null && other != ctx.npc() && other.isAlive()
                    && NavGraph.feetCell(other).equals(tile)) return true;
        }
        return false;
    }

    /** The child who asked gets its answer: a little extra learning, and a bright idea. */
    private void answered(Context ctx, @Nullable UUID kidId) {
        VillagerModel kid = kidId != null ? ctx.mgr().getModel(kidId) : null;
        NpcEntity puppet = kid != null ? kid.puppet() : null;
        if (puppet == null) return;
        PupilRecord.learn(puppet.getBrainData(), kid.brain().skills(), today(ctx),
                TeacherBalance.unitGain(level) * TeacherBalance.QUESTION_UNITS, TeacherBalance.dailyCap(level));
        kid.brain().showIcon(ThoughtIcon.EMOTE_IDEA, 50, ctx.level());
    }

    /** Tired or sad children may drift off at the start of a stage. */
    private void rollDaydreams(Context ctx, List<UUID> here) {
        float chance = TeacherBalance.daydreamChance(level);
        for (UUID id : here) {
            VillagerModel kid = ctx.mgr().getModel(id);
            if (kid == null || kid.brain().needs().wellbeing >= TeacherBalance.DAYDREAM_WELLBEING) continue;
            if (SchoolClasses.isDaydreaming(ctx.level(), id)) continue;
            if (ctx.npc().getRandom().nextFloat() >= chance) continue;
            SchoolClasses.daydream(ctx.level(), id, ctx.level().getGameTime() + 400 + ctx.npc().getRandom().nextInt(400));
            kid.brain().showIcon(ThoughtIcon.EMOTE_BOREDOM, 60, ctx.level());
        }
    }

    // =========================================================================
    // Paying the class
    // =========================================================================

    /** Every lesson unit of paid class time: the children learn, the teacher practises. */
    private void payUnit(Context ctx) {
        if (--unitTimer > 0) return;
        unitTimer = UNIT_TICKS;
        if (!phase.pays()) return;
        List<UUID> here = SchoolClasses.pupilsIn(ctx.level(), key);
        if (here.isEmpty()) return;

        boolean trip = SchoolClasses.mode(ctx.level(), key) == SchoolClasses.Mode.TRIP;
        Profession subject = SchoolClasses.subject(ctx.level(), key);
        float base = TeacherBalance.unitGain(level) * TeacherBalance.crowdShare(level, here.size());
        if (phase == SchoolDay.Phase.READING && !trip) base *= TeacherBalance.readingShare(level, shelves);
        float cap = TeacherBalance.dailyCap(level);
        long day = today(ctx);
        int paid = 0;
        for (UUID id : here) {
            VillagerModel kid = ctx.mgr().getModel(id);
            NpcEntity puppet = kid != null ? kid.puppet() : null;
            if (puppet == null || kid.brain().profession() != Profession.CHILD) continue;
            float share = base;
            if (SchoolClasses.isAtBack(ctx.level(), id)) share *= TeacherBalance.BACK_OF_CLASS_SHARE;
            if (SchoolClasses.isDaydreaming(ctx.level(), id)) share *= TeacherBalance.DAYDREAM_SHARE;
            PupilRecord.learn(puppet.getBrainData(), kid.brain().skills(), day, share, cap);
            if (subject != null) PupilRecord.taught(puppet.getBrainData(), id, subject, trip ? 2f : 1f);
            PupilRecord.taughtBy(puppet.getBrainData(), level);
            paid++;
        }
        if (paid > 0) {
            taughtThisSession = true;
            com.alex.test.village.brain.DiaryWork.most(ctx, "TAUGHT", paid);
            ctx.brain().onTeacherUnit(ctx, TeacherBalance.unitWeight(paid));
            level = ctx.brain().teacherSkillLevel();
        }
        if (paid != lastPaidCount) {
            lastPaidCount = paid;
            diary(ctx, "TEACHER teaching " + paid + " child(ren)"
                    + (subject != null ? " " + SchoolSubjects.lessonName(subject) : ""));
        }
    }

    // =========================================================================
    // Recess
    // =========================================================================

    private void beginRecess(Context ctx) {
        endStage(ctx);
        yardSpot = outsideDoor(ctx, school, YARD_DISTANCE, 1);
        BlockPos centre = outsideDoor(ctx, school, YARD_DISTANCE + 3, 0);
        if (centre == null) centre = yardSpot != null ? yardSpot : school.entryTile();
        List<UUID> kids = new ArrayList<>(SchoolClasses.pupilsIn(ctx.level(), key));
        SchoolClasses.Game game = SchoolClasses.Game.FREE;
        UUID it = null, chased = null;
        if (kids.size() >= 2) {
            int roll = ctx.npc().getRandom().nextInt(100);
            game = roll < 45 ? SchoolClasses.Game.TAG : roll < 75 ? SchoolClasses.Game.CIRCLE : SchoolClasses.Game.FREE;
            it = kids.get(ctx.npc().getRandom().nextInt(kids.size()));
            for (UUID k : kids) if (!k.equals(it)) { chased = k; break; }
        }
        SchoolClasses.startRecess(ctx.level(), key, game, centre, it, chased);
        SchoolClasses.setSubject(ctx.level(), key, null);
        diary(ctx, "TEACHER recess: " + game.name().toLowerCase(Locale.ROOT) + " with " + kids.size() + " child(ren)");
    }

    private Status tickYard(Context ctx) {
        // Watch the children play.
        SchoolClasses.Recess recess = SchoolClasses.recess(ctx.level(), key);
        if (recess != null) lookAt = Vec3.atCenterOf(recess.centre);
        keepLooping(ctx, VillagerAnimationState.TEACH_WATCH, yawTo(ctx, lookAt));
        return Status.RUNNING;
    }

    /** Recess cheers the children up a little. */
    private void giveRecessJoy(Context ctx) {
        for (UUID id : SchoolClasses.pupilsIn(ctx.level(), key)) {
            VillagerModel kid = ctx.mgr().getModel(id);
            if (kid == null) continue;
            kid.brain().needs().wellbeing = Math.min(100f,
                    kid.brain().needs().wellbeing + TeacherBalance.RECESS_WELLBEING);
        }
    }

    /** A walkable spot {@code out} blocks out of the school door and {@code side} to its right. */
    @Nullable
    static BlockPos outsideDoor(Context ctx, SchoolBuilding school, int out, int side) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        Direction outward = school.getInteriorDirection().getOpposite();
        BlockPos guess = school.getDoorPos().relative(outward, out).relative(outward.getClockWise(), side);
        NavNode node = graph.nearestNonAvoided(guess, 3, 3);
        if (node == null) return null;
        BlockPos spot = node.feetPos();
        if (school.getNavMeshBlocks().contains(spot)) return null;
        return ctx.model().canReach(graph, spot) ? spot : null;
    }

    // =========================================================================
    // Field trip
    // =========================================================================

    /** One possible field trip: the job, where the class stands, and what it watches. */
    private record TripPlan(Profession subject, BlockPos spot, BlockPos look, String place,
                            @Nullable UUID worker) {}

    /**
     * Once a week lesson 3 is a walk to watch a job; true when today is the day
     * and there is somewhere to go. Every job with a workplace in reach can
     * come up, and jobs without one (farming, woodcutting, nature...) when one
     * of their workers is busy outdoors nearby. The pick is random: jobs the
     * village needs come up more often with "Teaching What's Needed" on,
     * a place where somebody is working right now twice as often, and last
     * week's job half as often. Never while the alarm is on.
     */
    private boolean planTrip(Context ctx) {
        if (!settings(ctx).getBool(TeacherSettingsSchema.FIELD_TRIPS) || alarmed(ctx)) return false;
        long day = today(ctx);
        if (Math.floorMod(day + key.lectern().asLong(), 7L) != 0) return false;
        boolean villageNeeds = settings(ctx).getBool(TeacherSettingsSchema.VILLAGE_NEEDS);
        Map<Profession, Integer> workers = SchoolSubjects.workerCounts(ctx.mgr());
        Profession last = Profession.byName(ctx.npc().getBrainData().getStringOr(TAG_LAST_TRIP, ""));
        List<TripPlan> plans = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int total = 0;
        for (Profession subject : SchoolSubjects.TEACHABLE) {
            TripPlan plan = tripTo(ctx, subject);
            if (plan == null) continue;
            int weight = SchoolSubjects.needWeight(workers, subject, villageNeeds)
                    * (plan.worker() != null ? 2 : 1) * (subject == last ? 1 : 2);
            plans.add(plan);
            weights.add(weight);
            total += weight;
        }
        if (plans.isEmpty()) return false;
        int roll = ctx.npc().getRandom().nextInt(total);
        TripPlan pick = plans.getLast();
        for (int i = 0; i < plans.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) {
                pick = plans.get(i);
                break;
            }
        }
        tripSpot = pick.spot();
        tripLook = pick.look();
        tripWorker = pick.worker();
        tripName = pick.place();
        ctx.npc().getBrainData().putString(TAG_LAST_TRIP, pick.subject().name());
        SchoolClasses.setSubject(ctx.level(), key, pick.subject());
        ctx.brain().showIcon(ProfessionTopics.shopTalk(pick.subject()), 100, ctx.level());
        diary(ctx, "TEACHER field trip today: " + SchoolSubjects.lessonName(pick.subject()) + " at "
                + pick.place() + " " + pick.spot().toShortString() + " (" + plans.size() + " choices"
                + (pick.worker() != null ? ", someone at work there" : "") + ")");
        return true;
    }

    /** Where a trip about {@code subject} would go, or null when there is nowhere in reach. */
    @Nullable
    private TripPlan tripTo(Context ctx, Profession subject) {
        BlockPos from = school.getDoorPos();
        Building place = SchoolSubjects.workplace(ctx.mgr(), subject, from, TRIP_RANGE);
        if (place != null) {
            BlockPos spot = outsideBuilding(ctx, place);
            if (spot != null) {
                VillagerModel worker = workerNear(ctx, subject, place.getDoorPos(), TRIP_WORKER_NEAR, false);
                return new TripPlan(subject, spot, place.getDoorPos(), "the " + place.getDisplayName(),
                        worker != null ? worker.npcId : null);
            }
        }
        // No workplace to visit: watch one of the job's workers busy outdoors.
        VillagerModel worker = workerNear(ctx, subject, from, TRIP_RANGE, true);
        if (worker == null || worker.puppet() == null) return null;
        BlockPos at = worker.puppet().blockPosition();
        BlockPos spot = watchSpot(ctx, at, from);
        if (spot == null) return null;
        return new TripPlan(subject, spot, at, "a " + subject.displayName() + " at work", worker.npcId);
    }

    /**
     * The nearest villager doing {@code subject} within {@code range} of
     * {@code around} and working right now; with {@code outdoorsOnly}, not
     * inside any building.
     */
    @Nullable
    private static VillagerModel workerNear(Context ctx, Profession subject, BlockPos around, int range,
                                            boolean outdoorsOnly) {
        VillagerModel best = null;
        double bestDist = (double) range * range;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            if (model.brain().profession() != subject) continue;
            if (!(model.brain().currentActivity() instanceof WorkActivity)) continue;
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isSleeping()) continue;
            double d = npc.blockPosition().distSqr(around);
            if (d >= bestDist) continue;
            if (outdoorsOnly && insideAnyBuilding(ctx, npc.blockPosition())) continue;
            bestDist = d;
            best = model;
        }
        return best;
    }

    private static boolean insideAnyBuilding(Context ctx, BlockPos pos) {
        for (Building b : ctx.mgr().getBuildings()) {
            if (b.getNavMeshBlocks().contains(pos)) return true;
        }
        return false;
    }

    /** A reachable outdoor spot a few blocks from a worker, on the school's side, to watch from. */
    @Nullable
    private static BlockPos watchSpot(Context ctx, BlockPos worker, BlockPos school) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        double dx = school.getX() - worker.getX();
        double dz = school.getZ() - worker.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        BlockPos guess = len < 1.0 ? worker
                : worker.offset((int) Math.round(dx / len * TRIP_WATCH_DISTANCE), 0,
                        (int) Math.round(dz / len * TRIP_WATCH_DISTANCE));
        NavNode node = graph.nearestNonAvoided(guess, 3, 3);
        if (node == null) return null;
        BlockPos spot = node.feetPos();
        if (insideAnyBuilding(ctx, spot)) return null;
        return ctx.model().canReach(graph, spot) ? spot : null;
    }

    /** The worker the trip came to watch, while it is near enough to see. */
    @Nullable
    private NpcEntity tripWorkerPuppet(Context ctx) {
        VillagerModel model = tripWorker != null ? ctx.mgr().getModel(tripWorker) : null;
        NpcEntity npc = model != null ? model.puppet() : null;
        return npc != null && npc.isAlive() && npc.distanceToSqr(ctx.npc()) < 24 * 24 ? npc : null;
    }

    @Nullable
    private static BlockPos outsideBuilding(Context ctx, Building place) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        Direction outward = place.getInteriorDirection().getOpposite();
        NavNode node = graph.nearestNonAvoided(place.getDoorPos().relative(outward, 2), 3, 3);
        if (node == null) return null;
        BlockPos spot = node.feetPos();
        return ctx.model().canReach(graph, spot) ? spot : null;
    }

    private Status tickTrip(Context ctx) {
        payUnit(ctx);
        if (state == State.TRIP_WAIT) {
            ctx.npc().getLookControl().setLookAt(Vec3.atCenterOf(school.getDoorPos()));
            int here = SchoolClasses.pupilsIn(ctx.level(), key).size();
            int all = SchoolClasses.headcount(ctx.level(), key);
            if (here >= all || stateTicks >= TRIP_GATHER_TICKS) {
                state = State.TRIP_WATCH;
                stateTicks = 0;
                play(ctx, TeachMoves.trip(thingPath(ctx)), workerYaw(ctx));
                diary(ctx, "TEACHER field trip: " + here + " child(ren) watching");
            }
            return Status.RUNNING;
        }
        // Watching: shows them the worker (or the workplace), then turns to the children and explains.
        if (moves != null && (moves.turnsAt(moveTicks) || !moves.toClass(moveTicks) && moveTicks % 20 == 0)) {
            holdYaw = moves.toClass(moveTicks) ? yawTo(ctx, classMiddle(ctx, SchoolClasses.pupilsIn(ctx.level(), key))) : workerYaw(ctx);
        }
        if (tickMoves(ctx)) return Status.RUNNING;
        diary(ctx, "TEACHER field trip over, back to school");
        SchoolClasses.setMode(ctx.level(), key, SchoolClasses.Mode.CLASS);
        state = State.TO_STAND;
        walkTo(ctx, stand);
        return Status.RUNNING;
    }

    // =========================================================================
    // Marking and preparation
    // =========================================================================

    private Status tickMarking(Context ctx) {
        if (move != null || stepTicks > 0) {
            Status status = tickWalk(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            if (status == Status.FAILED) {
                pauseAWhile(ctx, "could not reach its spot " + stand.toShortString());
                return finish(ctx);
            }
            stateTicks = 0;
        }
        keepLooping(ctx, markingClip(ctx), lecternYaw(ctx));
        if (stateTicks % MARKING_RECHECK_TICKS == 0 && phaseNow(ctx).atSchool()
                && SchoolClasses.anyPupilFor(ctx, school, key)) {
            diary(ctx, "TEACHER a child can come now, opening class");
            return finish(ctx);
        }
        if (stateTicks < MARKING_TICKS) return Status.RUNNING;
        SchoolClasses.markPrepared(ctx.npc(), today(ctx));
        taughtThisSession = true;
        diary(ctx, "TEACHER work marked and lessons ready for tomorrow");
        return finish(ctx);
    }

    // =========================================================================
    // Looking
    // =========================================================================

    /** Faces the middle of the children in class, or of the class's seats while it waits. */
    private void faceClass(Context ctx, List<UUID> here) {
        if (--centreTimer <= 0) {
            centreTimer = 20;
            classMiddle(ctx, here);
        }
        ctx.npc().getLookControl().setLookAt(lookAt.x, lookAt.y, lookAt.z, 20f, 20f);
    }

    /** The middle of the children who are here, else of their seats. */
    private Vec3 classMiddle(Context ctx, List<UUID> here) {
        double x = 0, y = 0, z = 0;
        int n = 0;
        for (UUID id : here) {
            NpcEntity pupil = puppet(ctx, id);
            if (pupil == null) continue;
            Vec3 eye = pupil.getEyePosition();
            x += eye.x; y += eye.y; z += eye.z;
            n++;
        }
        lookAt = n > 0 ? new Vec3(x / n, y / n, z / n) : classCentre;
        return lookAt;
    }

    @Nullable
    private static NpcEntity puppet(Context ctx, @Nullable UUID id) {
        VillagerModel model = id != null ? ctx.mgr().getModel(id) : null;
        return model != null ? model.puppet() : null;
    }

    private static float yawTo(Context ctx, Vec3 at) {
        double dx = at.x - ctx.npc().getX(), dz = at.z - ctx.npc().getZ();
        if (dx * dx + dz * dz < 1.0e-4) return ctx.npc().getYRot();
        return Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f);
    }

    private float lecternYaw(Context ctx) {
        // From the middle of its tile: it may still have a step to go to it.
        BlockPos at = NavGraph.feetCell(ctx.npc()), lectern = key.lectern();
        if (at.distManhattan(lectern) != 1 || at.getY() != lectern.getY()) return yawTo(ctx, Vec3.atCenterOf(lectern));
        return Direction.getApproximateNearest(lectern.getX() - at.getX(), 0, lectern.getZ() - at.getZ()).toYRot();
    }

    /** To the class: square to its lectern when they sit beyond it. */
    private float classYaw(Context ctx, List<UUID> here) {
        float there = yawTo(ctx, classMiddle(ctx, here));
        if (!NavGraph.feetCell(ctx.npc()).equals(stand)) return there;
        float lectern = lecternYaw(ctx);
        return Math.abs(Mth.wrapDegrees(there - lectern)) <= SQUARE_TO_LECTERN ? lectern : there;
    }

    /** To the child that asks, not far round from where it teaches. */
    private float childYaw(Context ctx, List<UUID> here, @Nullable UUID kidId) {
        float square = classYaw(ctx, here);
        NpcEntity kid = puppet(ctx, kidId);
        if (kid == null) return square;
        return square + Mth.clamp(Mth.wrapDegrees(yawTo(ctx, kid.position()) - square), -TURN_TO_CHILD, TURN_TO_CHILD);
    }

    private float workerYaw(Context ctx) {
        NpcEntity worker = tripWorkerPuppet(ctx);
        return yawTo(ctx, worker != null ? worker.position() : Vec3.atCenterOf(tripLook));
    }

    /** Where it marks: on the lectern's reading side (the class is gone, it may stand on theirs), else where it teaches. */
    private BlockPos markingSpot(Context ctx) {
        BlockState lectern = ctx.level().getBlockState(key.lectern());
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || !(lectern.getBlock() instanceof LecternBlock)) return stand;
        BlockPos side = key.lectern().relative(lectern.getValue(LecternBlock.FACING));
        NavNode node = school.getNavMeshBlocks().contains(side) ? graph.nodeAt(side.getX(), side.getY(), side.getZ()) : null;
        return node != null && node.isRoutable() ? side : stand;
    }

    /**
     * Bent over the lectern with a quill when it stands where a reader would (the lectern may be turned any way, or it at
     * its side); a book lying there already is the one it writes in. Else it reads.
     */
    private VillagerAnimationState markingClip(Context ctx) {
        BlockState lectern = ctx.level().getBlockState(key.lectern());
        if (!(lectern.getBlock() instanceof LecternBlock)
                || !NavGraph.feetCell(ctx.npc()).equals(key.lectern().relative(lectern.getValue(LecternBlock.FACING)))) {
            return VillagerAnimationState.TEACH_READ_QUIET;
        }
        return lectern.getValue(LecternBlock.HAS_BOOK) ? VillagerAnimationState.TEACH_MARK_OWN : VillagerAnimationState.TEACH_MARK;
    }

    // =========================================================================
    // Its moves
    // =========================================================================

    /** The lesson's thing by its registry path. */
    private String thingPath(Context ctx) {
        return BuiltInRegistries.ITEM.getKey(SchoolSubjects.prop(SchoolClasses.subject(ctx.level(), key))).getPath();
    }

    /** Starts {@code plan} on the tile it stands on, facing {@code yaw}. */
    private void play(Context ctx, TeachMoves.Plan plan, float yaw) {
        moves = plan;
        moveTicks = 0;
        nextMove = 0;
        BlockPos tile = ctx.npc().blockPosition();
        holdSpot = new Vec3(tile.getX() + 0.5, 0, tile.getZ() + 0.5);
        holdYaw = yaw;
        startDue(ctx);
        hold(ctx);
    }

    /** One tick of them; false once the last is over. */
    private boolean tickMoves(Context ctx) {
        if (moves == null) return false;
        moveTicks++;
        startDue(ctx);
        if (ctx.npc().getAnimation() == VillagerAnimationState.IDLE) {
            // Somebody else had it for a moment (a cleric, a preview): the running move again.
            nextMove--;
            startDue(ctx);
        }
        hold(ctx);
        return moveTicks < moves.ticks();
    }

    private void startDue(Context ctx) {
        NpcEntity npc = ctx.npc();
        while (nextMove < moves.pieces().size() && moves.pieces().get(nextMove).start() <= moveTicks) {
            VillagerAnimationState clip = moves.pieces().get(nextMove++).clip();
            npc.setCookProp(clip.showsLessonThing()
                    ? new ItemStack(SchoolSubjects.prop(SchoolClasses.subject(ctx.level(), key))) : ItemStack.EMPTY);
            npc.startWorkAnimation(clip, 1f);
        }
    }

    /** {@code clip} (a loop) over and over, facing {@code yaw}; put back if something ended it. */
    private void keepLooping(Context ctx, VillagerAnimationState clip, float yaw) {
        if (moves != null && ctx.npc().getAnimation() == clip) {
            holdYaw = yaw;
            hold(ctx);
        } else {
            play(ctx, TeachMoves.single(clip, 1), yaw);
        }
    }

    /** In the middle of its tile and square to what it does; clients turn it there smoothly (NpcEntity.createBodyControl). */
    private void hold(Context ctx) {
        NpcEntity npc = ctx.npc();
        Vec3 off = new Vec3(holdSpot.x - npc.getX(), 0, holdSpot.z - npc.getZ());
        double far = off.length();
        if (far > 0.01 && far < CENTRE_RANGE) npc.move(MoverType.SELF, far <= CENTRE_SPEED ? off : off.scale(CENTRE_SPEED / far));
        npc.setYRot(holdYaw);
        npc.setYBodyRot(holdYaw);
        npc.setYHeadRot(holdYaw);
    }

    /** No more moves; what it held goes with them. The caller says what it does next. */
    private void stopMoves(Context ctx) {
        moves = null;
        ctx.npc().setCookProp(ItemStack.EMPTY);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private Status finish(Context ctx) {
        if (key != null) SchoolClasses.close(ctx.level(), key, me(ctx));
        endStage(ctx);
        return taughtThisSession ? Status.DONE : Status.FAILED;
    }

    /** A proud face after a day with children in class, a sad one after a day without. */
    private void proudOrSad(Context ctx) {
        if (pupilsCame) {
            ctx.brain().rememberAndShow(MemoryTopic.SCHOOL_DAY, ThoughtIcon.EMOTE_PRIDE, 60, ctx.level());
        } else {
            ctx.brain().showIcon(ThoughtIcon.EMOTE_HEARTBREAK, 60, ctx.level());
        }
    }

    private static boolean alarmed(Context ctx) {
        return GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level());
    }

    /** The alarm went during recess: the class goes back to its seats and reads until lesson 2. */
    private void callClassIn(Context ctx) {
        indoorRecess = true;
        SchoolClasses.setMode(ctx.level(), key, SchoolClasses.Mode.CLASS);
        diary(ctx, "TEACHER alarm: calling the class back inside");
        state = State.TO_STAND;
        stateTicks = 0;
        walkTo(ctx, stand);
    }

    /** On the school's floor (or its doorway tile). */
    private boolean isIndoors(Context ctx) {
        BlockPos at = NavGraph.feetCell(ctx.npc());
        return school.getNavMeshBlocks().contains(at) || at.equals(school.entryTile());
    }

    private boolean isAtSchool(Context ctx) {
        return school.getNavMeshBlocks().contains(NavGraph.feetCell(ctx.npc()))
                || isAt(ctx, school.entryTile(), 2);
    }

    private static boolean isAt(Context ctx, BlockPos where, int r) {
        BlockPos at = ctx.npc().blockPosition();
        return Math.abs(at.getX() - where.getX()) <= r && Math.abs(at.getZ() - where.getZ()) <= r
                && Math.abs(at.getY() - where.getY()) <= 1;
    }

    private static UUID me(Context ctx) {
        return ctx.model().npcId;
    }

    private static ProfessionSettings settings(Context ctx) {
        return ProfessionSettings.of(ctx.npc(), TeacherSettingsSchema.SCHEMA);
    }

    private static int countShelves(Context ctx, SchoolBuilding school) {
        java.util.Set<BlockPos> shelves = new java.util.HashSet<>();
        for (BlockPos tile : school.getNavMeshBlocks()) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos pos = tile.relative(d).above(dy);
                    if (ctx.level().getBlockState(pos).is(Blocks.BOOKSHELF)) shelves.add(pos);
                }
            }
            if (shelves.size() >= TeacherBalance.MAX_SHELVES) break;
        }
        return shelves.size();
    }

    /** No new class for a while, longer each time in a row it happens. */
    private static void restAWhile(Context ctx, String why) {
        long wait = SchoolClasses.quietAfterEmpty(ctx.level(), ctx.model().npcId, QUIET_AFTER_EMPTY_TICKS);
        diary(ctx, "TEACHER " + why + ", no class for " + wait / 20 + " s");
    }

    /** Could not get somewhere: a short break that does not grow, then it tries again. */
    private static void pauseAWhile(Context ctx, String why) {
        SchoolClasses.quietFor(ctx.level(), ctx.model().npcId, PAUSE_AFTER_FAILED_TICKS);
        diary(ctx, "TEACHER " + why + ", trying again in " + PAUSE_AFTER_FAILED_TICKS / 20 + " s");
    }

    private static long today(Context ctx) {
        return EveningSchedule.dayIndex(ctx.level().getOverworldClockTime());
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    // =========================================================================
    // Village queries
    // =========================================================================

    /**
     * Cheap pre-check for brain scoring: the teacher is switched on and has a
     * lectern it can reach, and either it is school time with a child who can
     * come to class, or today's marking (lesson preparation, with no
     * children) is still to do.
     */
    public static boolean hasWork(Context ctx) {
        String reason = noWorkReason(ctx);
        if (SchoolClasses.noteNoWork(ctx.level(), ctx.model().npcId, reason)) {
            diary(ctx, "TEACHER no work: " + reason);
        }
        return reason == null;
    }

    /**
     * Why this teacher has no work right now, in a few words; null when it has.
     * Claims a lectern on the way, so a new teacher belongs to a school at once.
     */
    @Nullable
    public static String noWorkReason(Context ctx) {
        // First, so the teacher holds a lectern even while switched off or resting.
        SchoolClasses.ClassKey key = SchoolClasses.resolveTeacherClass(ctx, true);
        if (!settings(ctx).getBool(TeacherSettingsSchema.WORK_ENABLED)) return no(WorkReason.WORK_SWITCHED_OFF, "switched off");
        if (key == null) return no(WorkReason.NO_FREE_LECTERN, "no free lectern in any school");
        SchoolBuilding school = SchoolClasses.usableSchool(ctx, key);
        if (school == null) return no(WorkReason.WORK_UNREACHABLE, "cannot reach its school from ") + ctx.npc().blockPosition().toShortString();
        if (SchoolClasses.isQuiet(ctx.level(), ctx.model().npcId)) return "resting after the last try";
        SchoolDay.Phase phase = SchoolDay.phase(ctx.level().getOverworldClockTime(),
                settings(ctx).getBool(TeacherSettingsSchema.RECESS));
        boolean pupils = SchoolClasses.anyPupilFor(ctx, school, key);
        if (phase.atSchool() && pupils) return null;
        if (SchoolClasses.preparedOn(ctx.npc(), today(ctx))) return no(pupils ? WorkReason.DONE_FOR_TODAY : WorkReason.NO_PUPILS, "lessons already prepared today");
        if (!pupils || phase == SchoolDay.Phase.AFTER) return null;
        return no(WorkReason.OFF_DUTY, "not school time (" + phase.name().toLowerCase(Locale.ROOT) + ")");
    }

    /** Marks the villager screen's reason (round 13) and gives back the diary words. */
    private static String no(WorkReason reason, String words) {
        WorkTrouble.because(reason);
        return words;
    }

    /**
     * School time with children to teach and the class not open yet: worth
     * leaving a stroll for, so the bell rings on time.
     */
    public static boolean hasUrgentWork(Context ctx) {
        if (!settings(ctx).getBool(TeacherSettingsSchema.WORK_ENABLED)) return false;
        SchoolDay.Phase phase = SchoolDay.phase(ctx.level().getOverworldClockTime(),
                settings(ctx).getBool(TeacherSettingsSchema.RECESS));
        if (!phase.atSchool() || SchoolClasses.isQuiet(ctx.level(), ctx.model().npcId)) return false;
        // Also for a new teacher with no lectern yet: it takes one now.
        SchoolClasses.ClassKey key = SchoolClasses.resolveTeacherClass(ctx, true);
        if (key == null || SchoolClasses.teacherOf(ctx.level(), key) != null) return false;
        SchoolBuilding school = SchoolClasses.usableSchool(ctx, key);
        return school != null && SchoolClasses.anyPupilFor(ctx, school, key);
    }
}
