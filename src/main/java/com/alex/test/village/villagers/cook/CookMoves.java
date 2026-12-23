package com.alex.test.village.villagers.cook;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Which of the cook's moves play in one batch, and when (docs/features/cook/
 * 2026-12-21-cook-animations-redo.plan.md). Only the looks: the batch takes
 * exactly as long as it always did, and the plan is laid inside it.
 *
 * <p>Tick 0 is the batch start, and something plays from there on.
 * <ul>
 *   <li>Table: the dish's move loops, on into the next batch too ({@link Running}).
 *       A stew is chopped in the first half of the visit and stirred in the second.</li>
 *   <li>Furnace and smoker: fuel in, food in, whole waits, food out on the last tick.</li>
 *   <li>Campfire: the pan is shaken, the food tossed over every few shakes, on into
 *       the next batch too.</li>
 * </ul>
 * A bonus dish opens the next batch with the chef's kiss, and a showpiece's last
 * batch ends with the dish held up. Short of time these two go first, the kiss
 * before the show, then the waits; then the rest plays faster, up to
 * {@link #MAX_SQUEEZE}; then the food in goes; then only the food out is left.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class CookMoves {
    public enum Station { TABLE, FURNACE, SMOKER, CAMPFIRE }

    /**
     * What a batch is planned from. A visit is the batches of one dish made one after
     * another at one station.
     *
     * @param dish the result's registry path
     * @param done batches of this visit made before this one
     * @param visit batches in the whole visit
     * @param fuel a fuel goes in, the station cold or not (furnace and smoker)
     * @param kiss the batch before came out one extra
     * @param clearTop nothing stands on the station, so a dish can be set down there and held up
     */
    public record Batch(Station station, String dish, int ticks, int done, int visit, boolean fuel, boolean kiss,
                        boolean clearTop) {
        public Batch(Station station, String dish, int ticks, int done, int visit, boolean fuel, boolean kiss) {
            this(station, dish, ticks, done, visit, fuel, kiss, true);
        }

        private boolean last() {
            return done + 1 >= visit;
        }
    }

    /**
     * One move: its clip, the tick of the batch it starts on, and how fast it plays.
     * {@code goesOn}: a loop that still plays from the batch before and is not started again.
     */
    public record Piece(VillagerAnimationState clip, int start, float speed, boolean goesOn) {}

    /** The loop still playing when a batch ends, {@code played} ticks after it started (its blend in included). */
    public record Running(VillagerAnimationState clip, float speed, int played) {}

    /**
     * The moves of one batch.
     *
     * @param pieces in time order, the first at tick 0
     * @param fuelInTick the tick the fuel goes into the mouth; -1 when none is shown going in
     * @param cookedTick campfire: the tick the food in the pan turns from raw to cooked, in the
     *                   air; -1 elsewhere
     * @param running the loop for the next batch to go on with; null when the batch ends on a once move
     */
    public record Plan(List<Piece> pieces, int fuelInTick, int cookedTick, @Nullable Running running) {
        public boolean plays(VillagerAnimationState clip) {
            return pieces.stream().anyMatch(piece -> piece.clip() == clip);
        }
    }

    /** The fastest a move is ever played to fit a batch, short of the last resort (only the food out, up to 3x). */
    public static final float MAX_SQUEEZE = 1.3f;

    /** A loop goes on into the next batch when that wants it at this speed or this much off it. */
    private static final float SAME_SPEED = 0.1f;

    /**
     * cook_polish holds the gold up to the light from the first of these clip ticks to the second. The show must not
     * cut it off there (the thing would vanish from the raised hand), so it is rubbed a little slower or faster.
     */
    private static final int POLISH_LIFT = 20, POLISH_LOW = 52;
    /** The slowest it is rubbed for that. */
    private static final float SLOWEST_POLISH = 0.75f;

    /** A table move is not started for less than this, its blend in included. */
    private static final int MIN_LOOP_TICKS = 28;

    /** Less time than this between food in and food out is no wait: the moves around it play a little slower. */
    private static final int MIN_WAIT_TICKS = 40;

    /** Waits are slowed to this at most; more time left over goes to arms folded, which loops. */
    private static final float SLOWEST_WAIT = 0.85f;

    /** Shakes of the pan between two tosses. */
    public static final int MIN_SHAKES = 2, MAX_SHAKES = 4;

    /** Where the food is highest in cook_pan_flip (0.60 s, turning over), in clip ticks. */
    private static final int TOSS_TICKS = 12;

    /** The food out on its own may go this fast in a batch too short for anything else. */
    private static final float MAX_FINAL_SPEED = 3f;

    /** The cook's dishes that end their last batch held up for show. */
    private static final Set<String> SHOWPIECES = Set.of(
            "cake", "golden_apple", "golden_carrot", "pumpkin_pie", "rabbit_stew");

    private static final Set<String> STEWS = Set.of("mushroom_stew", "beetroot_soup", "rabbit_stew");

    /** The waits at a furnace or smoker; the last one only at a smoker. */
    private static final List<VillagerAnimationState> HEAT_WAITS = List.of(
            VillagerAnimationState.COOK_HEAT_PEEK, VillagerAnimationState.COOK_HEAT_STAND,
            VillagerAnimationState.COOK_SMOKE_WAVE);

    private CookMoves() {}

    /** A move as it is planned: clip, speed and the ticks it is given. */
    private record Step(VillagerAnimationState clip, float speed, int ticks) {}

    /**
     * The table moves for a batch of a dish, by the result's registry path: one, or for a
     * stew made in a single batch both of its two. Anything unknown keeps the shared craft_table.
     */
    public static List<VillagerAnimationState> tableClips(String dish, int done, int visit) {
        if (dish == null) return List.of(VillagerAnimationState.CRAFT_TABLE);
        if (STEWS.contains(dish)) {
            if (visit <= 1) return List.of(VillagerAnimationState.COOK_STEW_CHOP, VillagerAnimationState.COOK_STEW_STIR);
            return List.of(done < visit / 2
                    ? VillagerAnimationState.COOK_STEW_CHOP : VillagerAnimationState.COOK_STEW_STIR);
        }
        return List.of(switch (dish) {
            case "bread" -> VillagerAnimationState.COOK_DOUGH_KNEAD;
            case "cookie", "pumpkin_pie", "sugar" -> VillagerAnimationState.COOK_DOUGH_ROLL;
            case "cake" -> VillagerAnimationState.COOK_STEW_STIR;
            case "golden_carrot", "golden_apple" -> VillagerAnimationState.COOK_POLISH;
            case "bowl" -> VillagerAnimationState.COOK_CARVE;
            default -> dish.endsWith("_planks")
                    ? VillagerAnimationState.COOK_CARVE : VillagerAnimationState.CRAFT_TABLE;
        });
    }

    /** Cake, golden apple, golden carrot, pumpkin pie, rabbit stew: the last batch ends with the dish held up. */
    public static boolean isShowpiece(String dish) {
        return dish != null && SHOWPIECES.contains(dish);
    }

    /**
     * Ticks one play of {@code clip} takes at {@code speed}, its blend in included:
     * ceil((WORK_BLEND_TICKS + cycleTicks) / speed). Rounded up from a hair under,
     * so float noise (56 / 1.4f is 40.0000007) does not add a tick.
     */
    public static int pieceTicks(VillagerAnimationState clip, float speed) {
        float ticks = VillagerAnimationState.WORK_BLEND_TICKS + VillagerAnimationState.cycleTicks(clip);
        return (int) Math.ceil(ticks / speed - 1e-3);
    }

    /** The moves for one batch; {@code running} is what the batch before it left playing, null for a visit's first. */
    public static Plan plan(Batch batch, @Nullable Running running, RandomGenerator random) {
        int total = Math.max(1, batch.ticks());
        List<Piece> pieces = switch (batch.station()) {
            case TABLE -> planTable(batch, total, running);
            case FURNACE, SMOKER -> planHeat(batch, total, random);
            case CAMPFIRE -> planPan(batch, total, running, random);
        };
        return new Plan(pieces, fuelInTick(pieces),
                batch.station() == Station.CAMPFIRE ? cookedTick(pieces, total) : -1,
                leftRunning(pieces, total, running));
    }

    /**
     * Kiss, the dish's move looped to the end (or up to the show), show. A loop still
     * playing goes on, and then needs no least time of its own. The hands go as fast as
     * the batch: a level 1 cook's at the clip's own speed, a master's a quarter faster.
     */
    private static List<Piece> planTable(Batch batch, int total, @Nullable Running running) {
        List<VillagerAnimationState> loops = tableClips(batch.dish(), batch.done(), batch.visit());
        float pace = com.alex.test.compat.J21.clamp(CookBalance.TABLE_TICKS / (float) total, 1f, MAX_SQUEEZE);
        boolean polish = loops.get(0) == VillagerAnimationState.COOK_POLISH;   // at a speed of its own: polishSpeed
        boolean goesOn = running != null && loops.size() == 1 && running.clip() == loops.get(0)
                && (polish || Math.abs(running.speed() - pace) <= SAME_SPEED * pace);

        Piece show = null;
        int end = total;
        if (batch.last() && isShowpiece(batch.dish())) {
            float speed = fitSpeed(VillagerAnimationState.COOK_SHOW_PLATE, goesOn ? total : total - MIN_LOOP_TICKS);
            if (speed == 0f && fitSpeed(VillagerAnimationState.COOK_SHOW_PLATE, total) > 0f) {
                // No time for the dish's move as well: the show fills the batch.
                return List.of(new Piece(VillagerAnimationState.COOK_SHOW_PLATE, 0,
                        pieceTicks(VillagerAnimationState.COOK_SHOW_PLATE, 1f) / (float) total, false));
            }
            if (speed > 0f) {
                end = total - pieceTicks(VillagerAnimationState.COOK_SHOW_PLATE, speed);
                show = new Piece(VillagerAnimationState.COOK_SHOW_PLATE, end, speed, false);
            }
        }

        List<Piece> pieces = new ArrayList<>();
        int start = 0;
        float kissSpeed = batch.kiss() ? fitSpeed(VillagerAnimationState.COOK_CHEFS_KISS, end - MIN_LOOP_TICKS) : 0f;
        if (kissSpeed > 0f) {
            pieces.add(new Piece(VillagerAnimationState.COOK_CHEFS_KISS, 0, kissSpeed, false));
            start = pieceTicks(VillagerAnimationState.COOK_CHEFS_KISS, kissSpeed);
            goesOn = false;
        }
        if (goesOn) {
            if (end > 0) pieces.add(new Piece(running.clip(), 0, running.speed(), true));
        } else {
            if (loops.size() > 1 && end - start < loops.size() * MIN_LOOP_TICKS) loops = List.of(com.alex.test.compat.J21.last(loops));
            if (polish) {
                int showTicks = show != null ? total - end
                        : pieceTicks(VillagerAnimationState.COOK_SHOW_PLATE, Math.max(1f, fitSpeed(VillagerAnimationState.COOK_SHOW_PLATE, total)));
                pace = polishSpeed(pace, (batch.visit() - batch.done()) * total - start - showTicks);
            }
            int at = start;
            for (int i = 0; i < loops.size(); i++) {
                pieces.add(new Piece(loops.get(i), at, pace, false));
                at += share(end - start, loops.size(), i);
            }
        }
        if (show != null) pieces.add(show);
        return pieces;
    }

    /** The speed nearest {@code pace} at which cook_polish has the gold low over the table {@code ticks} after it starts. */
    private static float polishSpeed(float pace, int ticks) {
        int cycle = VillagerAnimationState.cycleTicks(VillagerAnimationState.COOK_POLISH);
        for (int step = 0; step <= 60; step++) {
            for (int way = -1; way <= 1; way += 2) {
                float speed = pace + way * step * 0.01f;
                if (speed < SLOWEST_POLISH || speed > MAX_SQUEEZE) continue;
                float at = ticks * speed - VillagerAnimationState.WORK_BLEND_TICKS;
                if (at < 0 || at % cycle <= POLISH_LIFT || at % cycle >= POLISH_LOW) return speed;
            }
        }
        return pace;
    }

    /** Furnace or smoker: kiss, fuel in, food in, waits, food out, show. */
    private static List<Piece> planHeat(Batch batch, int total, RandomGenerator random) {
        VillagerAnimationState kiss = batch.kiss() ? VillagerAnimationState.COOK_CHEFS_KISS : null;
        VillagerAnimationState fuel = batch.fuel() ? VillagerAnimationState.COOK_FUEL_IN : null;
        VillagerAnimationState in = VillagerAnimationState.COOK_PEEL_IN;
        VillagerAnimationState out = VillagerAnimationState.COOK_PEEL_OUT;
        VillagerAnimationState show = batch.last() && batch.clearTop() && isShowpiece(batch.dish())
                ? VillagerAnimationState.COOK_SHOW_PLATE : null;

        if (onceTicks(kiss, fuel, in, out, show) > total) kiss = null;
        if (onceTicks(kiss, fuel, in, out, show) > total) show = null;
        int gap = total - onceTicks(kiss, fuel, in, out, show);
        if (gap >= MIN_WAIT_TICKS) {
            return layout(steps(1f, kiss, fuel, in), heatWaits(batch.station(), gap, random),
                    steps(1f, out, show), total);
        }
        // No time for a wait: the moves alone fill the batch, a little slower or faster.
        float speed = fillSpeed(total, kiss, fuel, in, out, show);
        if (speed <= MAX_SQUEEZE) {
            return layout(steps(speed, kiss, fuel, in), List.of(), steps(speed, out, show), total);
        }
        // Still too fast: the food in goes.
        if (fuel != null) {
            speed = fillSpeed(total, fuel, out);
            if (speed <= MAX_SQUEEZE) return layout(steps(speed, fuel), List.of(), steps(speed, out), total);
        }
        // Last resort: only the food out, at whatever speed fills the batch (slower or faster, up to 3x).
        speed = com.alex.test.compat.J21.clamp(pieceTicks(out, 1f) / (float) total, 0.25f, MAX_FINAL_SPEED);
        return List.of(new Piece(out, Math.max(0, total - pieceTicks(out, speed)), speed, false));
    }

    /**
     * Furnace or smoker waits filling {@code gap}: whole ones, slowed a little to fit, or a single
     * one up to {@link #MAX_SQUEEZE} faster (a skilled cook at a smoker). Where that would be more than
     * a little ({@link #SLOWEST_WAIT}), one of them is arms folded, at full speed and as long as it takes.
     * Never the same one twice in a row, the smoke wave only at a smoker.
     */
    private static List<Step> heatWaits(Station station, int gap, RandomGenerator random) {
        int wait = pieceTicks(VillagerAnimationState.COOK_HEAT_PEEK, 1f);
        int count = Math.max(1, gap / wait);
        float pace = count * wait / (float) gap;
        boolean fitted = pace >= SLOWEST_WAIT && pace <= MAX_SQUEEZE;
        // One wait is picked first and the others outwards from it, so there is always one left to pick.
        VillagerAnimationState[] clips = new VillagerAnimationState[count];
        int first = random.nextInt(count);
        clips[first] = fitted ? heatWait(station, null, random) : VillagerAnimationState.COOK_HEAT_STAND;
        for (int i = first - 1; i >= 0; i--) clips[i] = heatWait(station, clips[i + 1], random);
        for (int i = first + 1; i < count; i++) clips[i] = heatWait(station, clips[i - 1], random);
        List<Step> waits = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int ticks = fitted ? share(gap, count, i) : i == first ? gap - (count - 1) * wait : wait;
            waits.add(new Step(clips[i], fitted ? wait / (float) ticks : 1f, ticks));
        }
        return waits;
    }

    /** Any of the station's waits but {@code not}. */
    private static VillagerAnimationState heatWait(Station station, @Nullable VillagerAnimationState not,
                                                   RandomGenerator random) {
        int kinds = station == Station.SMOKER ? HEAT_WAITS.size() : HEAT_WAITS.size() - 1;
        int skipped = not == null ? -1 : HEAT_WAITS.indexOf(not);
        int pick = random.nextInt(skipped < 0 ? kinds : kinds - 1);
        return HEAT_WAITS.get(skipped >= 0 && pick >= skipped ? pick + 1 : pick);
    }

    /**
     * Campfire: kiss, then the pan shaken for {@link #MIN_SHAKES} to {@link #MAX_SHAKES} whole loops,
     * a toss, shaken again and so on, all at the clips' own speed. The shaking goes on
     * into the next batch; a toss never does, so the food is never in the air at a batch's end.
     * No dish is held up here: a fire has no top to set the plate on.
     */
    private static List<Piece> planPan(Batch batch, int total, @Nullable Running running, RandomGenerator random) {
        VillagerAnimationState shake = VillagerAnimationState.COOK_PAN_SHAKE;
        int least = pieceTicks(shake, 1f);
        int kissTicks = pieceTicks(VillagerAnimationState.COOK_CHEFS_KISS, 1f);
        int tossTicks = pieceTicks(VillagerAnimationState.COOK_PAN_FLIP, 1f);

        List<Piece> pieces = new ArrayList<>();
        int at = 0;
        boolean goesOn = running != null && running.clip() == shake;
        if (batch.kiss() && total - kissTicks >= least) {
            pieces.add(new Piece(VillagerAnimationState.COOK_CHEFS_KISS, 0, 1f, false));
            at = kissTicks;
            goesOn = false;
        }
        int since = goesOn ? -running.played() : at;
        while (at < total) {
            int toss = nextToss(since, at, total, tossTicks, random);
            if (toss > at) pieces.add(new Piece(shake, at, 1f, goesOn));
            if (toss >= total) break;
            pieces.add(new Piece(VillagerAnimationState.COOK_PAN_FLIP, toss, 1f, false));
            at = toss + tossTicks;
            since = at;
            goesOn = false;
        }
        return pieces;
    }

    /**
     * The tick of the next toss for a pan shaken since tick {@code since}: after whole shakes,
     * and either over by {@code end} or only due after it (the next batch then picks again).
     * More shakes than {@link #MAX_SHAKES} only when none of the usual numbers does.
     */
    private static int nextToss(int since, int at, int end, int tossTicks, RandomGenerator random) {
        int[] fits = new int[MAX_SHAKES - MIN_SHAKES + 1];
        int count = 0;
        for (int shakes = MIN_SHAKES; ; shakes++) {
            int tick = since + VillagerAnimationState.WORK_BLEND_TICKS
                    + shakes * VillagerAnimationState.cycleTicks(VillagerAnimationState.COOK_PAN_SHAKE);
            if (tick >= at && (tick >= end || tick + tossTicks <= end)) fits[count++] = tick;
            if (shakes >= MAX_SHAKES && count > 0) return fits[random.nextInt(count)];
        }
    }

    /** When the fuel goes into the mouth: the clip's moment, after the blend in, both at the piece's speed. */
    private static int fuelInTick(List<Piece> pieces) {
        for (Piece piece : pieces) {
            if (piece.clip() == VillagerAnimationState.COOK_FUEL_IN) {
                return clipTick(piece, VillagerAnimationState.COOK_FUEL_IN_AT_TICKS);
            }
        }
        return -1;
    }

    /** The middle of the toss nearest the batch's middle, the food in the air; without a toss the middle itself. */
    private static int cookedTick(List<Piece> pieces, int total) {
        int best = -1;
        for (Piece piece : pieces) {
            if (piece.clip() != VillagerAnimationState.COOK_PAN_FLIP) continue;
            int tick = clipTick(piece, TOSS_TICKS);
            if (best < 0 || Math.abs(2 * tick - total) < Math.abs(2 * best - total)) best = tick;
        }
        return best < 0 ? total / 2 : best;
    }

    /** The batch tick on which {@code piece} is {@code clipTicks} into its clip. */
    private static int clipTick(Piece piece, int clipTicks) {
        return piece.start() + (int) Math.ceil(
                (VillagerAnimationState.WORK_BLEND_TICKS + clipTicks) / piece.speed() - 1e-3);
    }

    /** The loop the batch ends in, for the next one to go on with; null after a once move. */
    @Nullable
    private static Running leftRunning(List<Piece> pieces, int total, @Nullable Running before) {
        Piece last = com.alex.test.compat.J21.last(pieces);
        if (!last.clip().isCookLoop() && last.clip() != VillagerAnimationState.CRAFT_TABLE) return null;
        int played = total - last.start() + (last.goesOn() && before != null ? before.played() : 0);
        return new Running(last.clip(), last.speed(), played);
    }

    /** The speed, 1 to {@link #MAX_SQUEEZE}, at which one play of {@code clip} fits {@code room} ticks; 0 when it cannot. */
    private static float fitSpeed(VillagerAnimationState clip, int room) {
        if (room <= 0) return 0f;
        float speed = Math.max(1f, pieceTicks(clip, 1f) / (float) room);
        return speed <= MAX_SQUEEZE ? speed : 0f;
    }

    /**
     * The one speed at which the given once moves (nulls skipped) fill {@code total} back to back. Each is
     * rounded up to whole ticks, so all but one of them get a tick off first: together they never run over.
     */
    private static float fillSpeed(int total, VillagerAnimationState... clips) {
        int count = steps(1f, clips).size();
        return onceTicks(clips) / (float) Math.max(1, total - (count - 1));
    }

    /** Part {@code i} of {@code ticks} cut into {@code parts} whole-tick shares that add up to it. */
    private static int share(int ticks, int parts, int i) {
        return ticks / parts + (i < ticks % parts ? 1 : 0);
    }

    /** Ticks the given once moves take back to back at full speed (nulls skipped). */
    private static int onceTicks(VillagerAnimationState... clips) {
        int sum = 0;
        for (VillagerAnimationState clip : clips) {
            if (clip != null) sum += pieceTicks(clip, 1f);
        }
        return sum;
    }

    /** The given once moves (nulls skipped) at {@code speed}. */
    private static List<Step> steps(float speed, VillagerAnimationState... clips) {
        List<Step> steps = new ArrayList<>(clips.length);
        for (VillagerAnimationState clip : clips) {
            if (clip != null) steps.add(new Step(clip, speed, pieceTicks(clip, speed)));
        }
        return steps;
    }

    /**
     * Head and middle back to back from tick 0; the tail pinned so its last move ends on
     * {@code total}. A tick or two between them is the head's last pose held.
     */
    private static List<Piece> layout(List<Step> head, List<Step> middle, List<Step> tail, int total) {
        List<Piece> pieces = new ArrayList<>();
        int at = 0;
        for (List<Step> part : List.of(head, middle)) {
            for (Step step : part) {
                pieces.add(new Piece(step.clip(), at, step.speed(), false));
                at += step.ticks();
            }
        }
        at = total;
        for (Step step : tail) at -= step.ticks();
        for (Step step : tail) {
            pieces.add(new Piece(step.clip(), at, step.speed(), false));
            at += step.ticks();
        }
        return pieces;
    }
}
