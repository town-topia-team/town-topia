package com.alex.test.village.brain;

import com.alex.test.animation.ChairWay;
import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * The moves of somebody with a book from the library (tools/library; docs/features/village-life/
 * 2026-12-22-library-reading-animations.plan.md): what kind of book it is, how long each clip is, how one goes over into
 * the next, and which clip a villager on a chair shows. In what order they come: {@link BookReader}.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class LibraryMoves {

    /** What is in the book. One a villager a night, all equally likely; each has one move of its own. */
    public enum Kind {
        FUNNY(LIB_FUNNY), SCARY(LIB_SCARY), ADVENTURE(LIB_ADVENTURE), SAD(LIB_SAD), CLEVER(LIB_CLEVER), DULL(LIB_DULL);

        private final VillagerAnimationState act;

        Kind(VillagerAnimationState act) { this.act = act; }

        /** What it does when the book gets to it. */
        public VillagerAnimationState act() { return act; }

        /** By name in any case, or null. */
        @Nullable
        public static Kind named(@Nullable String name) {
            if (name == null) return null;
            for (Kind kind : values()) if (kind.name().equals(name.toUpperCase(Locale.ROOT))) return kind;
            return null;
        }
    }

    /** The moves that go with every book, all equally likely. */
    public static final List<VillagerAnimationState> GENERAL = List.of(LIB_DEEP, LIB_EASY, LIB_THINK, LIB_LOST, LIB_STRETCH,
            LIB_LINE, LIB_SHIFT, LIB_ROUND);
    /** The ones for homework, school and prayer. */
    public static final List<VillagerAnimationState> QUIET = List.of(LIB_DEEP, LIB_THINK, LIB_LOST, LIB_STRETCH);

    /** The blend between two moves that meet in the calm reading pose, and into everything else. */
    public static final int JOIN = 2, BLEND = WORK_BLEND_TICKS;
    /** Ticks a loop may be off its seam, or a move from its end, for the next to go on from there; and nearly (a lagging
     *  server, or somebody who came into view halfway): a short blend, or the two would never get back in step. */
    private static final double SLACK = 3.5, NEAR = 10;
    private static final int CATCH_UP = 4;

    /** The calm clip stands in the reading pose at its half too: a stretch of it is some of these. The page turns in the second half,
     *  with which LIB_CALM_LATE begins (the same clip from there on). */
    public static final int PAGE = 160;

    private static final long SALT_KIND = 0x11B_B00CL;

    /** The clips' lengths in ticks, standing and on a chair (0: there is none). LibraryClipsTest compares them with the file. */
    private static final Map<VillagerAnimationState, int[]> TICKS = new EnumMap<>(VillagerAnimationState.class);

    static {
        ticks(LIB_BROWSE, 96, 0);
        ticks(LIB_PULL_HIGH, 64, 0);
        ticks(LIB_PULL_LOW, 52, 0);
        ticks(LIB_PULL_STUCK, 90, 0);
        ticks(LIB_WRONG, 94, 0);
        ticks(LIB_PUT_HIGH, 56, 0);
        ticks(LIB_PUT_LOW, 64, 0);
        ticks(LIB_CARRY, 62, 0);
        ticks(LIB_SETTLE, 40, 84);
        ticks(LIB_CALM, 2 * PAGE, 2 * PAGE);
        ticks(LIB_CALM_LATE, 2 * PAGE, 2 * PAGE);
        ticks(LIB_DEEP, 160, 160);
        ticks(LIB_EASY, 160, 160);
        ticks(LIB_THINK, 100, 100);
        ticks(LIB_LOST, 120, 120);
        ticks(LIB_STRETCH, 110, 110);
        ticks(LIB_LINE, 120, 120);
        ticks(LIB_SHIFT, 80, 80);
        ticks(LIB_ROUND, 96, 96);
        ticks(LIB_FUNNY, 112, 112);
        ticks(LIB_SCARY, 132, 132);
        ticks(LIB_ADVENTURE, 132, 132);
        ticks(LIB_SAD, 132, 132);
        ticks(LIB_CLEVER, 136, 136);
        ticks(LIB_DULL, 136, 136);
        ticks(LIB_DONE, 80, 92);
        ticks(LIB_SHOW_L, 0, 112);
        ticks(LIB_SHOW_R, 0, 112);
        ticks(LIB_LEAN_L, 0, 112);
        ticks(LIB_LEAN_R, 0, 112);
        ticks(LIB_SHH_L, 56, 56);
        ticks(LIB_SHH_R, 56, 56);
    }

    private LibraryMoves() {}

    private static void ticks(VillagerAnimationState move, int standing, int seated) {
        TICKS.put(move, new int[]{standing, seated});
    }

    /** The move whose clip a state shows: READ (a book in the hand, nothing more is known) is calm reading. */
    public static VillagerAnimationState shown(VillagerAnimationState state) {
        return state == READ ? LIB_CALM : state;
    }

    /** Calm reading, from the start of its clip or from its half. */
    public static boolean isCalm(@Nullable VillagerAnimationState state) {
        return state == LIB_CALM || state == LIB_CALM_LATE || state == READ;
    }

    public static boolean hasStanding(VillagerAnimationState move) { return TICKS.get(shown(move))[0] > 0; }
    public static boolean hasSeated(VillagerAnimationState move) { return TICKS.get(shown(move))[1] > 0; }

    /** The clip's length in ticks, without the blend into it; the other one's where a move has only one. */
    public static int ticks(VillagerAnimationState move, boolean seated) {
        int[] ticks = TICKS.get(shown(move));
        if (ticks == null) return 0;
        return ticks[seated ? 1 : 0] > 0 ? ticks[seated ? 1 : 0] : ticks[seated ? 0 : 1];
    }

    /** The clip's name in the file: {@code lib_calm}, on a chair {@code lib_calm_sit}; only one name for a move that is only
     *  made on a chair ({@code lib_show_l}) or only on the feet. */
    public static String clip(VillagerAnimationState move, boolean seated) {
        return shown(move).name().toLowerCase(Locale.ROOT) + (seated && hasSeated(move) && hasStanding(move) ? "_sit" : "");
    }

    /** Begins in the calm reading pose, and is over in it. */
    private static boolean beginsReading(VillagerAnimationState move) { return shown(move).isReadingPose() && move != LIB_SETTLE || move == LIB_DONE; }
    private static boolean endsReading(VillagerAnimationState move) { return shown(move).isReadingPose(); }

    /** A move two readers make together, or an answer to another: always blended into alike, so that they stay in step. */
    private static boolean timed(VillagerAnimationState move) {
        return move == LIB_SHOW_L || move == LIB_SHOW_R || move == LIB_LEAN_L || move == LIB_LEAN_R || move == LIB_SHH_L || move == LIB_SHH_R;
    }

    /**
     * How many ticks {@code next} is blended into, after {@code last} has run for {@code ticks}, its own blend in of
     * {@code blend} included. Server and client work it out by this same rule.
     */
    public static int blendInto(VillagerAnimationState next, @Nullable VillagerAnimationState last, boolean seated, int blend, double ticks) {
        if (last == null || timed(next) || !beginsReading(next) || !endsReading(last)) return BLEND;
        double in = ticks - blend, length = ticks(last, seated), off = Math.max(0, length - in);
        if (isCalm(last) && in > 0) off = in % PAGE <= SLACK ? in % PAGE : PAGE - in % PAGE;
        return off <= SLACK ? JOIN : off <= NEAR ? CATCH_UP : BLEND;
    }

    /** Ticks a move that runs keeps its clip after its reader got up or sat down, and ticks at its very start when it still changes over. */
    private static final int KIND_KEPT = 10, KIND_OPEN = 3;

    /**
     * Client: whether a move {@code age} ticks old goes on with the clip it began with (standing, on a chair) though its reader is
     * {@code since} ticks off the chair, or on it. The chair is gone a tick before the next move comes in; at the start of a move
     * it is the other way round, the chair may come in after it.
     */
    public static boolean keepsKind(int age, int since) {
        return age > KIND_OPEN && since <= KIND_KEPT;
    }

    /** The kind of book this villager reads tonight. */
    public static Kind kindOf(UUID villager, long day) {
        return Kind.values()[EveningSchedule.sharedRoll(villager, day, SALT_KIND, Kind.values().length)];
    }

    /** What a neighbour does when one shows its page: the one on his left leans to his own right. */
    public static VillagerAnimationState leanFor(VillagerAnimationState show) {
        return show == LIB_SHOW_L ? LIB_LEAN_R : LIB_LEAN_L;
    }

    /**
     * Whether something at {@code dx, dz} from a villager whose body is turned to {@code yaw} (Minecraft's: 0 looks along
     * +z, 90 along -x) is on its left.
     */
    public static boolean isOnTheLeft(float yaw, double dx, double dz) {
        double r = Math.toRadians(yaw);
        // ahead = (-sin, cos), left = (cos, sin)
        return dx * Math.cos(r) + dz * Math.sin(r) > 0;
    }

    // ------------------------------------------------------------------ time

    /** Taking the book: turning to the shelf, one look along it, the wrong book first or a longer look, and the pull. */
    public static int fetchTicks(int looks, boolean wrong, boolean high) {
        return TURN + looks * (BLEND + ticks(LIB_BROWSE, false)) + (wrong ? BLEND + ticks(LIB_WRONG, false) : 0)
                + BLEND + ticks(high ? LIB_PULL_HIGH : LIB_PULL_LOW, false);
    }

    /** Ticks for turning round on the spot. */
    public static final int TURN = 12;
    /** Left over at the end, for a walk that takes longer than thought. */
    private static final int SPARE = 20;
    /** Off a chair with the book under its arm, the slowest way. */
    private static final int GET_UP = ChairWay.BLEND + Arrays.stream(ChairWay.values()).mapToInt(ChairWay::upTicks).max().orElse(0);

    /** How long before the end of the visit it has to stop reading: shutting it, getting up, {@code walk} ticks back, putting it away. */
    public static int finishTicks(int walk, boolean seated, boolean high) {
        return BLEND + ticks(LIB_DONE, seated) + (seated ? GET_UP : 0) + walk + TURN + BLEND + ticks(high ? LIB_PUT_HIGH : LIB_PUT_LOW, false) + SPARE;
    }
}
