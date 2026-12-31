package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.cleric.behavior.SickBeds;
import com.alex.test.village.villagers.cleric.rescue.SickBedRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hurt, to a bed in the Infirmary: he walks there, gets in over its edge, lies awake while his health comes back
 * (half a heart in five seconds), and gets up well. One a cleric saved from death stays until the next morning and
 * sleeps there. {@link SickBeds} decides who goes and gives out the beds, {@link SickBedRules} has the numbers.
 *
 * <p>He lies with Minecraft's own sleeping body ({@code isSleeping()}), so that all that leaves a sleeper alone leaves
 * him alone, and a hit, a broken bed or a new home gets him up; but his eyes are open (the PATIENT_BED states) and
 * this is no {@link GoHomeActivity}, so a monster, the bell and a guard's alert get him out like anybody awake
 * ({@link VillagerBrain}). However it ends, {@link #stop} stands him up.
 */
public final class SickBedActivity extends Activity {

    private enum Step { WALK, ON, LYING, ASLEEP, OUT, UP }

    /** Another bed or tile is looked for this often before he gives it up for a while. */
    private static final int TRIES = 3;
    private static final int KEEP_TICKS = 10;
    private static final double MAX_STEP = 0.6;
    /** Between two visits he lies there on his own for a moment. */
    private static final int VISIT_REST_TICKS = 40;
    /** The cleric sets off for his bed once he is this close to it himself. */
    private static final double NEARLY_THERE = 12.0;
    /** The only side he can get out on is taken, by the cleric most often: he lies on for so many looks, then sits there for so long. */
    private static final int LIES_ON = 6, LIES_ON_ASLEEP = 20, SITS_TICKS = 100;

    private static final Map<NpcEntity, SickBedActivity> PATIENTS = new WeakHashMap<>();

    private Step step = Step.WALK;
    private int ticks, lain, healTicks, hungryTicks, tries, liesOn, sinceVisit = VISIT_REST_TICKS;
    @Nullable private SickBeds.Spot spot;
    private Direction pillow = Direction.NORTH;
    @Nullable private BedEdge edge;
    private float yaw = Float.NaN;
    private boolean child, nearly, leaving, visited;
    private final ClericMoves.Deck deck = ClericMoves.Deck.ofLyingAwake();
    private VillagerAnimationState shows = VillagerAnimationState.IDLE;
    private BedMoves.Wake wake = BedMoves.Wake.NORMAL;

    /** The bed rest of {@code npc}, from setting off to standing beside the bed again; null: none. Server only. */
    @Nullable
    public static SickBedActivity of(NpcEntity npc) {
        if (PATIENTS.isEmpty() || npc.level().isClientSide) return null;
        return PATIENTS.get(npc);
    }

    public static void clearAll() { PATIENTS.clear(); }

    @Override public String name() { return "sick_bed"; }

    /** Under a player's screen he stands still on his way there; in bed he goes on lying. */
    @Override public boolean carriesOnWithScreenOpen() { return step != Step.WALK; }

    public boolean isWalking() { return step == Step.WALK; }

    /** Asleep for the night, as in his own bed. */
    public boolean isAsleep() { return step == Step.ASLEEP; }

    @Nullable public BlockPos bed() { return spot == null ? null : spot.bed(); }

    public Direction pillow() { return pillow; }

    /** Lying there, and not with the cleric at him or just out of its hands. */
    public boolean mayBeVisited() {
        return step == Step.LYING && canBeVisited() && !leaving && !visited && shows != VillagerAnimationState.PATIENT_BED_IN
                && sinceVisit >= VISIT_REST_TICKS;
    }

    /** Whether a cleric that sets off now finds him in bed, or nearly. */
    public boolean isWorthComing() {
        return canBeVisited() && !leaving && (step == Step.LYING || step == Step.ON || step == Step.WALK && nearly);
    }

    /** Nobody can work beside a bed with a block right above it, and the moves fit no child. */
    public boolean canBeVisited() { return spot != null && !spot.low() && !child; }

    public boolean isVisited() { return visited; }

    /** The cleric begins its work on him: his half of it, on the same tick. False: not now. */
    public boolean beginVisit(NpcEntity me, VillagerAnimationState clip) {
        if (!mayBeVisited()) return false;
        show(me, clip);
        visited = true;
        return true;
    }

    /**
     * Hungry in bed, asked every tick. With food in his pack he gets up and eats; with none he waits a while for the
     * cleric to bring him some, then goes for the village's, but only when he is very hungry.
     */
    void hungry(boolean hasFood, boolean mayFetch) {
        // Being fed: the bread is in his pack a moment before the first bite. On his way there he does not wait yet.
        if (visited || step == Step.WALK) return;
        if (hasFood || mayFetch && ++hungryTicks > SickBedRules.WAITS_FOR_FOOD_TICKS) leaving = true;
        if (!mayFetch) hungryTicks = 0;
    }

    @Override
    protected void start(Context ctx) {
        child = ctx.npc().getProfession() == Profession.CHILD;
        PATIENTS.put(ctx.npc(), this);
        note(ctx, String.format("to a sick bed (hp %.1f/%.1f%s)", ctx.npc().getHealth(), ctx.npc().getMaxHealth(),
                KnockedDown.fellToday(ctx.npc()) ? ", saved today" : ""));
    }

    @Override
    protected Status tick(Context ctx) {
        ticks++;
        // A new body for the same villager (its chunk was loaded again).
        PATIENTS.putIfAbsent(ctx.npc(), this);
        return switch (step) {
            case WALK -> walk(ctx);
            case ON -> getOn(ctx);
            case LYING, ASLEEP -> lie(ctx);
            case OUT -> getOut(ctx);
            case UP -> {
                if (ticks >= wake.upTicks(edge)) yield Status.DONE;
                hold(ctx.npc());
                yield Status.RUNNING;
            }
        };
    }

    // ------------------------------------------------------------------ in

    private Status walk(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (spot == null || !SickBeds.keep(ctx.level(), spot.bed(), npc)) {
            if (spot != null) ctx.model().stopMoving();
            spot = tries++ < TRIES ? SickBeds.find(ctx) : null;
            resetMove();
            if (spot == null || !SickBeds.keep(ctx.level(), spot.bed(), npc)) {
                SickBeds.notFor(npc, SickBedRules.NO_WAY_TICKS);
                note(ctx, "found no sick bed it could get to");
                return Status.FAILED;
            }
        }
        nearly = npc.blockPosition().distSqr(spot.bed()) < NEARLY_THERE * NEARLY_THERE;
        if (!moveTo(ctx, spot.tile(), VillagerModel.WALK_SPEED)) return Status.RUNNING;
        Direction toPillow = SickBeds.pillowSide(ctx.level(), spot.bed());
        BlockPos bed = spot.bed(), at = npc.blockPosition();
        int[] in = toPillow == null || Math.abs(npc.getY() - bed.getY()) > MAX_STEP ? null
                : BedMoves.towardBed(bed.getX(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(), at.getX(), at.getZ());
        edge = in == null ? null : BedEdge.at(bed.getX(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(), at.getX(), at.getZ());
        if (edge == null || spot.low() && !edge.low()) {
            // Not beside it: the way was cut short, or somebody stood on the tile.
            SickBeds.release(ctx.level(), bed, npc);
            spot = null;
            return Status.RUNNING;
        }
        pillow = toPillow;
        ctx.model().stopMoving();
        turn(npc, BedMoves.yawOfStep(in[0], in[1]));
        next(Step.ON);
        npc.setAnimation(VillagerAnimationState.bedOn(edge, spot.low()));
        return Status.RUNNING;
    }

    /** Sits down on the edge and swings his legs up; then, in one tick, he is in the bed. */
    private Status getOn(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!SickBeds.keep(ctx.level(), spot.bed(), npc) || SickBeds.pillowSide(ctx.level(), spot.bed()) != pillow) return Status.FAILED;
        if (ticks < BedMoves.onTicks(child, spot.low())) {
            hold(npc);
            return Status.RUNNING;
        }
        turn(npc, pillow.getOpposite().toYRot());
        ctx.model().stopMoving();
        resetMove();
        npc.startBedSleep(spot.bed());
        next(Step.LYING);
        show(npc, spot.low() ? VillagerAnimationState.bedSleep(SleepStyle.Pose.BACK) : VillagerAnimationState.PATIENT_BED_IN);
        note(ctx, "in sick bed " + spot.bed().toShortString());
        return Status.RUNNING;
    }

    // ------------------------------------------------------------------ lying there

    private Status lie(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!npc.isSleeping()) {
            // A hit, the bed broken under him, a new home: Minecraft or the village stood him up.
            SickBeds.notFor(npc, SickBedRules.DRIVEN_OUT_TICKS);
            note(ctx, "out of its sick bed");
            return Status.FAILED;
        }
        if (ticks % KEEP_TICKS == 0) SickBeds.keep(ctx.level(), spot.bed(), npc);
        lain++;
        sinceVisit++;
        heal(ctx);
        if (step == Step.ASLEEP) {
            if (leaving || !VillagerBrain.isNight(ctx) && !VillagerBrain.heldAsleepAfterSkip(ctx)) {
                if (ticks % KEEP_TICKS != 0 || liesOn < LIES_ON_ASLEEP && !hasWayOut(ctx) && ++liesOn > 0) return Status.RUNNING;
                if (!leaving) {
                    ctx.brain().onWokeAfterFullSleep();
                    // He wakes a little before the new day counts: until then he would still be "somebody who fell today" and lie down again.
                    SickBeds.notFor(npc, SickBedRules.UP_FOR_THE_DAY_TICKS);
                }
                startOut(ctx);
            }
            return Status.RUNNING;
        }
        // One move after the other, each to its end; under a low ceiling he just lies there.
        if (!spot.low() && ticks < shownFor) return Status.RUNNING;
        if (visited) {
            visited = false;
            sinceVisit = 0;
            npc.setCookProp(ItemStack.EMPTY);
        }
        boolean fell = KnockedDown.fellToday(npc);
        if (leaving || !SickBedRules.stays(npc.getHealth(), npc.getMaxHealth(), fell, lain)) {
            if (!spot.low() && liesOn < LIES_ON && !hasWayOut(ctx)) {
                liesOn++;
                show(npc, deck.next(npc.getRandom()::nextInt));
                return Status.RUNNING;
            }
            if (!leaving && npc.getHealth() < npc.getMaxHealth()) SickBeds.notFor(npc, SickBedRules.NOT_AGAIN_TICKS);
            startOut(ctx);
        } else if (fell && VillagerBrain.isNight(ctx)) {
            next(Step.ASLEEP);
            npc.setAnimation(VillagerAnimationState.bedSleep(SleepStyle.Pose.BACK));
            ctx.brain().markSleptInBedTonight();
            DiaryBook.fellAsleep(npc, ctx.level().getDayTime());
            DiaryBook.liesInSickBed(npc);
        } else if (!spot.low()) {
            show(npc, deck.next(npc.getRandom()::nextInt));
        }
        return Status.RUNNING;
    }

    /** What the rest gives him; the cleric's work comes on top. Starving, nothing heals. */
    private void heal(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.getHealth() >= npc.getMaxHealth() || ctx.brain().isStarving()) return;
        if (++healTicks < SickBedRules.HEAL_TICKS) return;
        healTicks = 0;
        npc.heal(1f);
    }

    // ------------------------------------------------------------------ out

    /** Sits up; from sleep, or from under a low ceiling, as from any bed in the morning. */
    private void startOut(Context ctx) {
        boolean asleep = step == Step.ASLEEP;
        next(Step.OUT);
        wake = spot.low() ? BedMoves.Wake.LOW : BedMoves.Wake.NORMAL;
        if (asleep || spot.low()) {
            shownFor = wake.lyingTicks();
            ctx.npc().setAnimation(VillagerAnimationState.bedWake(wake));
        } else {
            show(ctx.npc(), VillagerAnimationState.PATIENT_BED_OUT);
        }
        note(ctx, String.format("getting up from its sick bed after %d s (hp %.1f/%.1f)", lain / 20, ctx.npc().getHealth(), ctx.npc().getMaxHealth()));
    }

    /** The one tick from sitting in the bed to sitting on its edge with his place on the tile beside it (as GoHomeActivity). */
    private Status getOut(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!npc.isSleeping()) return Status.DONE;
        if (ticks < shownFor) return Status.RUNNING;
        BedExit.Exit exit = BedExit.find(npc, ctx.mgr().getGraph(), spot.bed(), pillow, edge, spot.low());
        // Somebody stepped there while he sat up: a moment more in that pose, before he hops out over him.
        if (exit == null && ticks < shownFor + SITS_TICKS) return Status.RUNNING;
        standUp(npc);
        if (exit == null) return Status.DONE;
        edge = exit.edge();
        int[] out = edge.out(pillow.getStepX(), pillow.getStepZ());
        npc.setPos(exit.place());
        npc.setOldPosAndRot();
        turn(npc, spot.low() ? pillow.getOpposite().toYRot() : BedMoves.yawOfStep(out[0], out[1]));
        next(Step.UP);
        npc.setAnimation(VillagerAnimationState.bedUp(wake, edge));
        return Status.RUNNING;
    }

    private boolean hasWayOut(Context ctx) {
        return BedExit.find(ctx.npc(), ctx.mgr().getGraph(), spot.bed(), pillow, edge, spot.low()) != null;
    }

    private static void standUp(NpcEntity npc) {
        if (npc.isSleeping()) npc.stopSleeping();
        // Always: GeckoLib lays the body down for this pose whatever clip plays.
        npc.setPose(Pose.STANDING);
        npc.setAnimation(VillagerAnimationState.IDLE);
    }

    @Override
    public void stop(Context ctx) {
        NpcEntity npc = ctx.npc();
        PATIENTS.remove(npc, this);
        if (step == Step.WALK) ctx.model().stopMoving();
        standUp(npc);
        if (visited) npc.setCookProp(ItemStack.EMPTY);
        if (spot != null) SickBeds.release(ctx.level(), spot.bed(), npc);
    }

    // ------------------------------------------------------------------ small things

    /** How long the clip of now lasts, its blend included, counted by {@link #ticks}. */
    private int shownFor;

    private void show(NpcEntity npc, VillagerAnimationState state) {
        shownFor = ClericMoves.whole(shows, state);
        shows = state;
        ticks = 0;
        npc.setAnimation(state);
    }

    private void next(Step to) {
        step = to;
        ticks = 0;
    }

    /** At once, the tick before as well: nobody sees him turn, the clip does it. */
    private void turn(NpcEntity npc, float to) {
        yaw = to;
        hold(npc);
        npc.yRotO = to;
        npc.yBodyRotO = to;
        npc.yHeadRotO = to;
    }

    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    private static void note(Context ctx, String what) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " SICKBED " + what);
    }
}
