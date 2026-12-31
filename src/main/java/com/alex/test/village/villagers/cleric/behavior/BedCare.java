package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.EatActivity;
import com.alex.test.village.brain.SickBedActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.rescue.SickBedRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The cleric at a sick bed ({@link SickBedActivity}): on both knees it cools the patient's forehead and looks after him
 * (one round is worth two of its bandage), or it hands him food and he eats it lying there. The two clips are made for
 * one another and begin on the same tick, so the cleric has to be on its exact place first ({@link SickBedRules#beside}).
 */
final class BedCare implements ClericMove {

    /** Where the cleric is for it, and the tile it walks to. */
    record Place(Vec3 at, float yaw, SickBedRules.Side side, BlockPos tile) {}

    /** Not in place, or the patient not ready, this long after it got there: left out. */
    private static final int LATEST_START = 60;
    private static final int PULSE_TICKS = 10;
    /** The cloth is on his forehead from here on, and until this long before the end. */
    private static final int CARE_FROM = 20, CARE_END = 30;
    private static final double BREAK_OFF_DIST = 4.0;
    private static final int LOOK_TICKS = 5;
    /** At most this many helpings, one a bite, until he is no longer hungry. */
    private static final int[] BITES = {ClericMoves.FEED_BITE, ClericMoves.FEED_BITE + 18, ClericMoves.FEED_BITE + 36};

    private final NpcEntity cleric, patient;
    private final SickBedActivity bed;
    private final Place place;
    private final int level;
    /** What it brings him; empty: it looks after his wounds. */
    private final ItemStack gift;
    private final boolean cures;
    private final int patientHurtAt, clericHurtAt;
    private int ticks;
    private boolean working, over, fed;
    private float healed;
    /** What he eats of it, from the first bite on. */
    @Nullable private EatActivity meal;
    private VillagerAnimationState shows = VillagerAnimationState.IDLE;
    private String endedBy = "";

    BedCare(Activity.Context ctx, NpcEntity patient, SickBedActivity bed, Place place, int level, ItemStack gift) {
        this.cleric = ctx.npc();
        this.patient = patient;
        this.bed = bed;
        this.place = place;
        this.level = level;
        this.gift = gift;
        this.cures = ClericCare.potion(level, false).cleanse();
        this.patientHurtAt = patient.getLastHurtByMobTimestamp();
        this.clericHurtAt = cleric.getLastHurtByMobTimestamp();
        ctx.model().stopMoving();
        cleric.setRunning(false);
        cleric.setAnimation(VillagerAnimationState.IDLE);
        if (!gift.isEmpty()) cleric.setCookProp(gift);
    }

    /** The nearest place beside his bed that is free, reachable and has nothing in the way; from the foot end only if neither side is. */
    @Nullable
    static Place find(Activity.Context ctx, SickBedActivity bed, boolean feeding) {
        BlockPos head = bed.bed();
        NavGraph graph = ctx.mgr().getGraph();
        if (head == null || graph == null) return null;
        ServerLevel world = ctx.level();
        Direction pillow = SickBeds.pillowSide(world, head);
        if (pillow == null) return null;
        Place best = null;
        double least = Double.MAX_VALUE;
        for (SickBedRules.Side side : SickBedRules.Side.values()) {
            if (side == SickBedRules.Side.FOOT_END && best != null) break;
            double[] p = SickBedRules.beside(head.getX(), head.getZ(), pillow.getStepX(), pillow.getStepZ(), side, feeding);
            Vec3 at = new Vec3(p[0], head.getY(), p[1]);
            BlockPos tile = BlockPos.containing(at);
            NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node == null || !node.isRoutable() || node.climb || !Tending.isFree(world, ctx.npc(), at)) continue;
            double way = at.distanceToSqr(ctx.npc().position());
            if (way < least) {
                best = new Place(at, (float) p[2], side, tile);
                least = way;
            }
        }
        return best;
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        ticks++;
        long now = ctx.level().getGameTime();
        endedBy = whatEndsIt(ctx, now);
        if (!endedBy.isEmpty()) return true;
        ClericCare.claim(cleric, patient, now);
        Tending.place(cleric, place.at(), place.yaw());
        if (!working) {
            if (Tending.isInPlace(cleric, place.at(), place.yaw()) && bed.beginVisit(patient, patientClip())) begin();
            else if (ticks > LATEST_START) {
                endedBy = "it did not come to it";
                return true;
            }
            return false;
        }
        int at = ticks - ClericMoves.BLEND;
        if (gift.isEmpty()) {
            int last = ClericMoves.ticks(shows) - CARE_END;
            if (at >= CARE_FROM && at < last && (at - CARE_FROM) % PULSE_TICKS == 0) care(ctx, at == CARE_FROM, (last - CARE_FROM + PULSE_TICKS - 1) / PULSE_TICKS);
        } else {
            if (at == ClericMoves.FEED_GONE) {
                fed = CareTalk.handOver(cleric, patient, gift);
                cleric.setCookProp(ItemStack.EMPTY);
                if (fed) ClericCare.markFed(patient, now);
            }
            for (int bite : BITES) if (fed && at == bite) eat(ctx);
        }
        over = at >= ClericMoves.ticks(shows);
        return over;
    }

    /** May be left for somebody on the ground. A meal it hands over first: that is short. */
    boolean canWait() { return gift.isEmpty(); }

    private void begin() {
        working = true;
        ticks = 0;
        shows = !gift.isEmpty() ? VillagerAnimationState.CLERIC_BED_FEED : switch (place.side()) {
            case PILLOW_LEFT -> VillagerAnimationState.CLERIC_BED_TEND_L;
            case PILLOW_RIGHT -> VillagerAnimationState.CLERIC_BED_TEND_R;
            case FOOT_END -> VillagerAnimationState.CLERIC_BED_TEND_F;
        };
        cleric.startWorkAnimation(shows, 1f);
        if (!gift.isEmpty()) patient.setCookProp(gift);
    }

    private VillagerAnimationState patientClip() {
        boolean feeds = !gift.isEmpty();
        return switch (place.side()) {
            case PILLOW_LEFT -> feeds ? VillagerAnimationState.PATIENT_BED_FED_L : VillagerAnimationState.PATIENT_BED_TENDED_L;
            case PILLOW_RIGHT -> feeds ? VillagerAnimationState.PATIENT_BED_FED_R : VillagerAnimationState.PATIENT_BED_TENDED_R;
            case FOOT_END -> feeds ? VillagerAnimationState.PATIENT_BED_FED_F : VillagerAnimationState.PATIENT_BED_TENDED_F;
        };
    }

    /** One small step of the healing; the first one also cures and counts as one heal of a starving villager. */
    private void care(Activity.Context ctx, boolean first, int steps) {
        if (first) {
            ClericCare.countHeal(ctx.mgr(), patient, "looked after in bed by " + ClericCare.nameOf(cleric), ctx.level());
            if (cures) com.alex.test.entity.HealingBottleEntity.cleanse(patient);
        }
        float before = patient.getHealth();
        patient.heal(SickBedRules.VISIT_IN_BANDAGES * ClericBalance.tendShare(level) * patient.getMaxHealth() / steps);
        healed += patient.getHealth() - before;
        if (patient.getHealth() > before) {
            ctx.level().sendParticles(ParticleTypes.HEART, patient.getX(), patient.getY() + 0.7, patient.getZ(), 1, 0.25, 0.1, 0.25, 0.0);
        }
    }

    /** One bite, one helping, while he is still hungry. */
    private void eat(Activity.Context ctx) {
        VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), patient);
        ctx.level().playSound(null, patient.getX(), patient.getY() + 0.5, patient.getZ(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.5f,
                0.95f + patient.getRandom().nextFloat() * 0.15f);
        if (brain == null) return;
        if (meal == null) meal = EatActivity.inBed();
        meal.helping(hisOwn(ctx, brain));
    }

    private Activity.Context hisOwn(Activity.Context ctx, VillagerBrain brain) {
        return new Activity.Context(brain, ctx.mgr().getModel(patient.getNpcId()), ctx.mgr(), ctx.level(), patient);
    }

    /** Why it cannot go on, or "". */
    private String whatEndsIt(Activity.Context ctx, long now) {
        if (!patient.isAlive() || patient.isRemoved()) return "the patient is gone";
        if (SickBedActivity.of(patient) != bed || !patient.isSleeping()) return "the patient got up";
        if (patient.getLastHurtByMob() != null && patient.getLastHurtByMobTimestamp() != patientHurtAt) return "the patient was hit";
        if (cleric.getLastHurtByMob() != null && cleric.getLastHurtByMobTimestamp() != clericHurtAt) return "the cleric was hit";
        if (cleric.getAnimation() != shows) return "the cleric has something else to do (" + cleric.getAnimation() + ")";
        if (now % LOOK_TICKS == 0 && ClericCallOut.nearestMonster(ctx.level(), cleric, BREAK_OFF_DIST) != null) return "a monster is on them";
        return "";
    }

    @Override
    public void stop(Activity.Context ctx) {
        if (cleric.getAnimation() == shows) cleric.setAnimation(VillagerAnimationState.IDLE);
        if (!gift.isEmpty()) cleric.setCookProp(ItemStack.EMPTY);
        VillagerBrain his = meal == null ? null : ClericCare.brainOf(ctx.mgr(), patient);
        if (his != null) meal.stop(hisOwn(ctx, his));
        String name = ClericCare.nameOf(patient);
        if (cleric.isAlive()) {
            if (healed > 0f) {
                ctx.brain().onClericCare(ctx, healed / 2f * ClericBalance.POINTS_PER_HEART, String.format("looked after %s in bed, %.1f hp", name, healed));
                ThrowBottle.noteForDiary(ctx, patient);
            }
            if (fed) {
                com.alex.test.village.brain.DiaryWork.count(ctx, "CARED", 1);
                ctx.brain().onClericCare(ctx, ClericBalance.POINTS_FOOD_DELIVERED, "brought food to " + name + " in bed");
            }
        }
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + String.format(" CLERIC at the sick bed of %s (%s): %s%s", name, place.side(),
                gift.isEmpty() ? String.format("+%.1f hp (%.1f/%.1f)", healed, patient.getHealth(), patient.getMaxHealth()) : fed ? "brought food" : "no food given",
                over ? "" : ", broken off: " + (endedBy.isEmpty() ? "the cleric was called away" : endedBy)));
    }
}
