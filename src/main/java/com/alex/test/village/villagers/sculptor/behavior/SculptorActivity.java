package com.alex.test.village.villagers.sculptor.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.waking.GolemWaking;
import com.alex.test.village.villagers.sculptor.SculptorSkill;
import com.alex.test.village.villagers.sculptor.Workshops;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Golem Sculptor's working day. One session is one errand: it picks what matters most now, does it and ends,
 * and the brain asks again.
 *
 * <ol>
 *   <li>Mend a hurt golem that waits at the workshop ({@link GolemMending}).</li>
 *   <li>Have a finished statue woken, when a Druid or a Mage has the time ({@link GolemWaking}).</li>
 *   <li>Go on with a golem statue, or make a new golem on the plinth ({@link GolemMaking}).</li>
 *   <li>Neither: cut practice stone at the stonecutter.</li>
 * </ol>
 *
 * <p>One Sculptor holds one workshop for as long as the errand lasts.
 */
public final class SculptorActivity extends WorkActivity {

    private static final String TAG_BAD_BENCH = "SculptorBadBench";
    private static final String TAG_BAD_STATUE = "SculptorBadStatue";
    private static final String TAG_BAD_MEND = "SculptorBadMend";
    /** How long a stonecutter it found no way to, or a statue it could not work at, is left alone. */
    private static final int RETRY_TICKS = 1_200;
    /** One turn of cutting practice stone, and how often the saw is heard in it. */
    private static final int PRACTICE_TICKS = 900, SAW_EVERY = 60;

    private enum Errand { MEND, MAKE, PRACTICE }

    private enum Step { CHOOSE, WALK, WORK }

    private Step step = Step.CHOOSE;
    private Errand errand = Errand.PRACTICE;
    @Nullable private Workshops.Bench bench;
    @Nullable private GolemMaking making;
    @Nullable private MoveActivity move;
    @Nullable private Activity sub;
    @Nullable private CraftingStation station;
    private boolean settled;
    private int timer;
    @Nullable private GolemMending mending;
    private boolean hurtOneWaits;
    /** His level when this session began. */
    private int ctxLevel;
    private static final int LOOKS_FOR_HURT = 100;

    // =========================================================================
    // What it does now, for the workshop's window
    // =========================================================================

    /** NOTHING_YET: it chooses, or puts its load away. */
    public enum Now { NOTHING_YET, MENDING, CARVING, PRACTISING }

    public Now now() {
        if (bench == null || step == Step.CHOOSE || sub != null) return Now.NOTHING_YET;
        return switch (errand) {
            case MEND -> Now.MENDING;
            case MAKE -> Now.CARVING;
            case PRACTICE -> Now.PRACTISING;
        };
    }

    /** The token's frame of the workshop it works in, or null while it has none. */
    @Nullable
    public java.util.UUID workshop() { return bench == null ? null : bench.workshop().getItemFrameId(); }

    /** The golem it mends, or null. */
    @Nullable
    public java.util.UUID mends() { return errand == Errand.MEND && mending != null ? mending.golem() : null; }

    // =========================================================================
    // Is there work
    // =========================================================================

    public static boolean hasWork(Context ctx) {
        if (!SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.WORK_ENABLED)) {
            // Switched off: what it carries still goes back to storage.
            return DepositActivity.countDepositable(ctx) > 0 || WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        }
        return switch (Workshops.search(ctx, badPlaces(ctx, TAG_BAD_BENCH)).trouble()) {
            case NONE -> true;
            case NO_WORKSHOP -> WorkTrouble.because(WorkReason.NO_WORKPLACE);
            case ALL_TAKEN -> WorkTrouble.because(WorkReason.STATION_BUSY);
            case NO_WAY -> WorkTrouble.because(WorkReason.WORK_UNREACHABLE);
        };
    }

    // =========================================================================
    // The session
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        if (sub != null) {
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            sub.stop(ctx);
            sub = null;
            return status;
        }
        return switch (step) {
            case CHOOSE -> choose(ctx);
            case WALK -> walk(ctx);
            case WORK -> {
                if (!workshopStands(ctx)) yield bank(ctx);
                yield switch (errand) {
                    case MEND -> mend(ctx);
                    case MAKE -> make(ctx);
                    case PRACTICE -> practice(ctx);
                };
            }
        };
    }

    private Status choose(Context ctx) {
        ProfessionSettings settings = SculptorSettingsSchema.of(ctx.npc());
        if (!settings.getBool(SculptorSettingsSchema.WORK_ENABLED)) return bank(ctx);
        // What cannot be done in one workshop may go well in the next: a statue that nobody can wake yet must not hold up both.
        List<Workshops.Bench> benches = Workshops.search(ctx, badPlaces(ctx, TAG_BAD_BENCH)).benches();
        if (benches.isEmpty() || !take(ctx, benches.getFirst())) return Status.FAILED;
        ctxLevel = ctx.brain().sculptorSkillLevel();
        WorkReason mendLacks = WorkReason.NONE;
        if (settings.getBool(SculptorSettingsSchema.MEND_GOLEMS)) for (Workshops.Bench one : benches) {
            GolemMending.Plan mend = GolemMending.begin(ctx, one.workshop(), badPlaces(ctx, TAG_BAD_MEND));
            if (mend.mending() != null && take(ctx, one)) {
                mending = mend.mending();
                return atOnce(ctx, Errand.MEND, "mend golem");
            }
            if (mendLacks == WorkReason.NONE) mendLacks = mend.missing();
        }
        if (GolemFitting.tryBegin(ctx, benches)) return bank(ctx);
        Set<BlockPos> badStatues = badPlaces(ctx, TAG_BAD_STATUE);
        if (GolemWaking.tryBegin(ctx, SculptorSettingsSchema.waker(settings), badStatues)) return bank(ctx);
        WorkReason makeLacks = WorkReason.NONE;
        // The rest of a statue stands in one of them: that one first, or it would stand there while a whole new one is made next door.
        List<Workshops.Bench> toMakeIn = new ArrayList<>(benches);
        if (toMakeIn.size() > 1) toMakeIn.sort(Comparator.comparingInt(one -> GolemMaking.isBegunIn(ctx.level(), one.workshop()) ? 0 : 1));
        for (Workshops.Bench one : toMakeIn) {
            GolemMaking.Plan plan = GolemMaking.begin(ctx, one.workshop(),
                    kind -> SculptorSettingsSchema.wanted(settings, kind), badStatues);
            if (makeLacks == WorkReason.NONE) makeLacks = plan.missing();
            if (plan.making() == null) continue;
            making = plan.making();
            makeLacks = WorkReason.NONE;
            if (!take(ctx, one)) return Status.FAILED;
            break;
        }
        WorkReason waking = GolemWaking.whyWaiting(ctx, SculptorSettingsSchema.waker(settings));
        WorkReason upgrade = GolemFitting.whyWaiting(ctx);
        noteWhatIsMissing(ctx, mendLacks != WorkReason.NONE ? mendLacks : waking != WorkReason.NONE ? waking : upgrade != WorkReason.NONE ? upgrade : makeLacks);
        if (making != null) return atOnce(ctx, Errand.MAKE, "make golem");
        return setOut(ctx, Errand.PRACTICE, "cut stone");
    }

    /** This bench is his from now on, and only this one. */
    private boolean take(Context ctx, Workshops.Bench one) {
        if (bench != null && bench.stonecutter().equals(one.stonecutter())) return true;
        if (!ctx.mgr().getClaims().claim(one.stonecutter(), ctx.model().npcId)) return false;
        if (bench != null) ctx.mgr().getClaims().release(bench.stonecutter(), ctx.model().npcId);
        bench = one;
        return true;
    }

    /** Straight to the storage or the golem: the stonecutter is only his by claim meanwhile. */
    private Status atOnce(Context ctx, Errand what, String label) {
        errand = what;
        step = Step.WORK;
        ctx.npc().setActivityLabel(label);
        return Status.RUNNING;
    }

    /** It goes on working without iron, so the player is told here why no golem gets made. */
    private static void noteWhatIsMissing(Context ctx, WorkReason missing) {
        if (missing == WorkReason.NONE) WorkTrouble.clear(ctx.npc());
        else if (WorkTrouble.noted(ctx.npc()) != missing) WorkTrouble.note(ctx, missing, "SCULPTOR no golem: " + missing.name());
    }

    private Status setOut(Context ctx, Errand what, String label) {
        errand = what;
        ctx.npc().setActivityLabel(label);
        if (NavGraph.feetCell(ctx.npc()).equals(bench.stand())) return arrive(ctx);
        move = new MoveActivity(bench.stand(), VillagerModel.WALK_SPEED, true);
        step = Step.WALK;
        return Status.RUNNING;
    }

    /** Whether the workshop still stands and works. A token taken down leaves the old building behind, looking fine. */
    private boolean workshopStands(Context ctx) {
        return bench.workshop().isValid()
                && ctx.mgr().getBuilding(bench.workshop().getItemFrameId()) == bench.workshop();
    }

    private Status walk(Context ctx) {
        if (!workshopStands(ctx)) return bank(ctx);
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        if (status == Status.FAILED) {
            diary(ctx, "SCULPT could not reach the stonecutter " + bench.stonecutter().toShortString());
            rememberBadPlace(ctx, TAG_BAD_BENCH, bench.stonecutter());
            return Status.FAILED;
        }
        return arrive(ctx);
    }

    private Status arrive(Context ctx) {
        ctx.model().stopMoving();
        station = new CraftingStation(bench.stonecutter());
        settled = false;
        timer = 0;
        step = Step.WORK;
        return Status.RUNNING;
    }

    // =========================================================================
    // Mending
    // =========================================================================

    private Status mend(Context ctx) {
        Status status = mending.tick(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        if (status == Status.FAILED) {
            mending.gaveUp(RETRY_TICKS);
            if (!mending.isOnTheSpot()) rememberBadPlace(ctx, TAG_BAD_MEND, mending.seat());
        }
        return bank(ctx);
    }

    /** With enough practice he goes on hammering when the bell rings: a golem on its feet is worth more than a closed door. */
    @Override
    public boolean sheltersInPlace() {
        return mending != null && mending.isAtGolem() && !mending.isOnTheSpot() && SculptorBalance.mendsDuringRaid(ctxLevel);
    }

    // =========================================================================
    // Making
    // =========================================================================

    private Status make(Context ctx) {
        // A hurt golem goes before a new one. Between two moves only, never with a block in his arms.
        if (++timer % LOOKS_FOR_HURT == 0) hurtOneWaits = isAHurtOneWaiting(ctx);
        if (hurtOneWaits && making.canPause()) return bank(ctx);
        Status status = making.tick(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        if (making.badPlace() != null) rememberBadPlace(ctx, TAG_BAD_STATUE, making.badPlace());
        return bank(ctx);
    }

    // =========================================================================
    // Nothing to make or mend: practice at the stonecutter
    // =========================================================================

    private Status practice(Context ctx) {
        if (!settled) {
            settled = station.settle(ctx, bench.stand());
            if (!settled) return Status.RUNNING;
            CraftingStation.face(ctx.npc(), bench.stonecutter());
            ctx.npc().startWorkAnimation(VillagerAnimationState.CRAFT_TABLE, 1f);
        }
        ctx.npc().holdStillForAnimation();
        if (++timer % SAW_EVERY == 0) {
            ctx.level().playSound(null, bench.stonecutter(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.NEUTRAL,
                    0.35f, 0.9f + ctx.level().random.nextFloat() * 0.2f);
        }
        // A golem has sat down to be mended meanwhile: the stone can wait.
        if (timer % LOOKS_FOR_HURT == 0 && isAHurtOneWaiting(ctx)) return bank(ctx);
        if (timer < PRACTICE_TICKS) return Status.RUNNING;
        DiaryWork.count(ctx, "CARVED", 1);
        ctx.brain().onSculptorWork(ctx, SculptorSkill.POINTS_PRACTICE);
        return bank(ctx);
    }

    // =========================================================================
    // Ending
    // =========================================================================

    /** Whatever does not belong to the work goes back to storage before the session ends. */
    private Status bank(Context ctx) {
        if (move != null) { move.stop(ctx); move = null; }
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        putDown(ctx);
        if (DepositActivity.countDepositable(ctx) <= 0) return Status.DONE;
        sub = new DepositActivity();
        return Status.RUNNING;
    }

    /** Night, danger, a meal, a new job or death: everything is let go here. */
    @Override
    protected void doStop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        putDown(ctx);
        step = Step.CHOOSE;
        timer = 0;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() { return move != null || making != null && making.isMoving() || mending != null && mending.isMoving(); }

    private void putDown(Context ctx) {
        if (making != null) { making.stop(ctx); making = null; }
        if (mending != null) { mending.stop(ctx); mending = null; }
        hurtOneWaits = false;
        timer = 0;
        if (bench != null) ctx.mgr().getClaims().release(bench.stonecutter(), ctx.model().npcId);
        bench = null;
        station = null;
        settled = false;
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /** In any workshop he could go to, his own first. */
    private boolean isAHurtOneWaiting(Context ctx) {
        if (!SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.MEND_GOLEMS)) return false;
        Set<BlockPos> bad = badPlaces(ctx, TAG_BAD_MEND);
        if (GolemMending.begin(ctx, bench.workshop(), bad).mending() != null) return true;
        for (Workshops.Bench one : Workshops.search(ctx, badPlaces(ctx, TAG_BAD_BENCH)).benches())
            if (one.workshop() != bench.workshop() && GolemMending.begin(ctx, one.workshop(), bad).mending() != null) return true;
        return false;
    }

    /**
     * The stonecutters it found no way to, or the statues it could not work at, while that is fresh. All of them: with only the last one in mind he
     * would go from one workshop to the other and back all day.
     */
    private static Set<BlockPos> badPlaces(Context ctx, String tag) {
        // Pairs: the place, and until when.
        long[] saved = ctx.npc().getBrainData().getLongArray(tag);
        if (saved.length == 0) return Set.of();
        Set<BlockPos> places = new HashSet<>();
        for (int i = 0; i + 1 < saved.length; i += 2) if (isFresh(ctx, saved[i + 1])) places.add(BlockPos.of(saved[i]));
        if (places.isEmpty()) ctx.npc().getBrainData().remove(tag);
        return places;
    }

    /** A world clock set back must not write a place off for ever. */
    private static boolean isFresh(Context ctx, long until) {
        long left = until - ctx.level().getGameTime();
        return left > 0 && left <= RETRY_TICKS;
    }

    private static void rememberBadPlace(Context ctx, String tag, BlockPos place) {
        long[] saved = ctx.npc().getBrainData().getLongArray(tag);
        List<Long> now = new ArrayList<>();
        for (int i = 0; i + 1 < saved.length; i += 2) {
            if (saved[i] == place.asLong() || !isFresh(ctx, saved[i + 1])) continue;
            now.add(saved[i]);
            now.add(saved[i + 1]);
        }
        now.add(place.asLong());
        now.add(ctx.level().getGameTime() + RETRY_TICKS);
        ctx.npc().getBrainData().putLongArray(tag, now);
    }

    private static void diary(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + line);
    }
}
