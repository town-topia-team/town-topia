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
    // Is there work
    // =========================================================================

    public static boolean hasWork(Context ctx) {
        if (!SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.WORK_ENABLED)) {
            // Switched off: what it carries still goes back to storage.
            return DepositActivity.countDepositable(ctx) > 0 || WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        }
        return switch (Workshops.search(ctx, badBench(ctx)).trouble()) {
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
        Workshops.Search search = Workshops.search(ctx, badBench(ctx));
        if (search.bench() == null || !ctx.mgr().getClaims().claim(search.bench().stonecutter(), ctx.model().npcId)) {
            return Status.FAILED;
        }
        bench = search.bench();
        ctxLevel = ctx.brain().sculptorSkillLevel();
        WorkReason mendLacks = WorkReason.NONE;
        if (settings.getBool(SculptorSettingsSchema.MEND_GOLEMS)) {
            GolemMending.Plan mend = GolemMending.begin(ctx, bench.workshop(), badPlace(ctx, TAG_BAD_MEND));
            if (mend.mending() != null) {
                mending = mend.mending();
                return atOnce(ctx, Errand.MEND, "mend golem");
            }
            mendLacks = mend.missing();
        }
        if (GolemFitting.tryBegin(ctx, bench.workshop(), bench.stand())) return bank(ctx);
        if (GolemWaking.tryBegin(ctx, SculptorSettingsSchema.waker(settings), badPlace(ctx, TAG_BAD_STATUE))) return bank(ctx);
        GolemMaking.Plan plan = GolemMaking.begin(ctx, bench.workshop(),
                kind -> SculptorSettingsSchema.wanted(settings, kind), badPlace(ctx, TAG_BAD_STATUE));
        WorkReason waking = GolemWaking.whyWaiting(ctx, SculptorSettingsSchema.waker(settings));
        WorkReason upgrade = GolemFitting.whyWaiting(ctx);
        noteWhatIsMissing(ctx, mendLacks != WorkReason.NONE ? mendLacks : waking != WorkReason.NONE ? waking : upgrade != WorkReason.NONE ? upgrade : plan.missing());
        if (plan.making() != null) {
            making = plan.making();
            return atOnce(ctx, Errand.MAKE, "make golem");
        }
        return setOut(ctx, Errand.PRACTICE, "cut stone");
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
        if (++timer % LOOKS_FOR_HURT == 0) hurtOneWaits = SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.MEND_GOLEMS)
                && GolemMending.begin(ctx, bench.workshop(), badPlace(ctx, TAG_BAD_MEND)).mending() != null;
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
        if (timer % LOOKS_FOR_HURT == 0 && SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.MEND_GOLEMS)
                && GolemMending.begin(ctx, bench.workshop(), badPlace(ctx, TAG_BAD_MEND)).mending() != null) return bank(ctx);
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

    @Nullable
    private static BlockPos badBench(Context ctx) { return badPlace(ctx, TAG_BAD_BENCH); }

    /** The stonecutter it found no way to, or the statue it could not work at, while that is fresh. */
    @Nullable
    private static BlockPos badPlace(Context ctx, String tag) {
        var data = ctx.npc().getBrainData();
        if (!data.contains(tag)) return null;
        long left = data.getLong(tag + "Until") - ctx.level().getGameTime();
        // A world clock set back must not write a place off for ever.
        if (left <= 0 || left > RETRY_TICKS) {
            data.remove(tag);
            data.remove(tag + "Until");
            return null;
        }
        return BlockPos.of(data.getLong(tag));
    }

    private static void rememberBadPlace(Context ctx, String tag, BlockPos place) {
        var data = ctx.npc().getBrainData();
        data.putLong(tag, place.asLong());
        data.putLong(tag + "Until", ctx.level().getGameTime() + RETRY_TICKS);
    }

    private static void diary(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + line);
    }
}
