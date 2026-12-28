package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Gets somebody up who was knocked down ({@link KnockedDown}): on its knees
 * behind him, both hands on his chest, then up by the arm. Two clips of one
 * length for the two bodies, so the cleric stands exactly where its hands meet
 * him. It goes on under arrows and blows; only its own life ends it.
 */
final class RescueMove implements ClericMove {

    private static final int WORK_TICKS = ClericMoves.whole(VillagerAnimationState.IDLE, VillagerAnimationState.CLERIC_RESCUE_WORK);
    private static final int UP_TICKS = ClericMoves.whole(VillagerAnimationState.CLERIC_RESCUE_WORK, VillagerAnimationState.CLERIC_RESCUE_UP);
    /** Not in place after this long: it starts all the same if it is near enough. */
    private static final int LATEST = 14;
    /** Still this far from its place or a step too low it goes on trying for so long; farther off than {@link #TOO_FAR} it does not begin at all. */
    private static final double NEAR_ENOUGH = 0.8, TOO_LOW = 0.6, TOO_FAR = 1.6;
    private static final int LAST_TRY = LATEST * 3;
    private static final int LAST_BIT = 25;

    private enum Step { TO_HIM, WORK, UP }

    private final NpcEntity cleric;
    private final KnockedDown fallen;
    private final Vec3 at;
    private final float yaw;
    private Step step = Step.TO_HIM;
    private int ticks;
    private boolean over, noWay;
    private VillagerAnimationState shows;

    RescueMove(Activity.Context ctx, KnockedDown fallen, Vec3 at) {
        this.cleric = ctx.npc();
        this.fallen = fallen;
        this.at = at;
        this.yaw = fallen.kneelYaw();
        ctx.model().stopMoving();
        cleric.setRunning(false);
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        ticks++;
        if (step != Step.UP && !fallen.isWaiting()) return true;
        if (shows != null && cleric.getAnimation() != shows) return true;
        Tending.place(cleric, at, yaw);
        switch (step) {
            case TO_HIM -> {
                fallen.claim(cleric);
                // The edge of a crater between them: up it, or it kneels a step below him.
                if (ticks % 8 == 2 && cleric.horizontalCollision && cleric.onGround()) cleric.jumpFromGround();
                if (!fallen.hasFallen()) return false;
                if (!Tending.isInPlace(cleric, at, yaw)) {
                    double off = Math.hypot(at.x - cleric.getX(), at.z - cleric.getZ());
                    boolean badly = off > NEAR_ENOUGH || Math.abs(at.y - cleric.getY()) > TOO_LOW;
                    if (ticks < (badly ? LAST_TRY : LATEST)) return false;
                    // Beside him or a step below is good enough to save him; from behind something it is not.
                    if (off > TOO_FAR) {
                        noWay = true;
                        return true;
                    }
                }
                step = Step.WORK;
                ticks = 0;
                show(VillagerAnimationState.CLERIC_RESCUE_WORK);
            }
            case WORK -> {
                fallen.claim(cleric);
                // He joins two ticks into a clip the cleric needs eight for: the two begin together.
                if (ticks >= ClericMoves.PAIR_LAG) fallen.tend(cleric);
                if (ticks % 24 == 12) {
                    ctx.level().playSound(null, cleric.getX(), cleric.getY(), cleric.getZ(), SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 0.35f, 1.2f);
                }
                if (ticks < WORK_TICKS) return false;
                step = Step.UP;
                ticks = 0;
                show(VillagerAnimationState.CLERIC_RESCUE_UP);
                fallen.rise(ctx.level(), cleric);
                ctx.brain().onClericCare(ctx, ClericBalance.POINTS_RESCUE, "got " + ClericCare.nameOf(fallen.body()) + " up again");
                com.alex.test.village.brain.DiaryWork.count(ctx, "CARED", 1);
            }
            case UP -> {
                if (ticks < UP_TICKS) return false;
                over = true;
                return true;
            }
        }
        return false;
    }

    private void show(VillagerAnimationState state) {
        shows = state;
        cleric.startWorkAnimation(state, 1f);
    }

    /** Something kept it from its place beside him. */
    boolean foundNoWay() { return noWay; }

    /** Kneeling, and not so near the end that it is quicker to get him up than to run. */
    boolean canStillLeave() { return step == Step.TO_HIM || step == Step.WORK && ticks < WORK_TICKS - LAST_BIT; }

    @Override
    public void stop(Activity.Context ctx) {
        if (shows != null && cleric.getAnimation() == shows) cleric.setAnimation(VillagerAnimationState.IDLE);
        if (!over && step != Step.UP) {
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC rescue of " + ClericCare.nameOf(fallen.body()) + " broken off");
        }
    }
}
