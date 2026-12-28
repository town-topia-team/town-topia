package com.alex.test.village.villagers.child.behavior;

import com.alex.test.animation.HurryGait;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.LeisureActivity;
import com.alex.test.village.brain.MineGround;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.teacher.PupilRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Random;

/**
 * Out of school, children play: chasing another child about, running round
 * by themselves, following the village's Colossus about, or standing and watching a villager at the job they like
 * best at school. One short game per leisure slice.
 */
public final class KidPlayActivity extends Activity {

    private static final int GAME_TICKS = 300;
    private static final double FRIEND_RANGE_SQ = 24.0 * 24.0;
    private static final double WATCH_RANGE_SQ = 24.0 * 24.0;
    private static final float RUN_SPEED = 0.65f;

    private enum Game { CHASE, WATCH, RUN_ABOUT, FOLLOW }

    private Game game = Game.RUN_ABOUT;
    @Nullable private NpcEntity other;
    @Nullable private IronGolem giant;
    /** Which side of it this child walks on. */
    private double beside;
    @Nullable private BlockPos spot;
    private static final int FOLLOWS_FOR = 700, MOST_AFTER_IT = 4;
    private static final double GIANT_RANGE = 32, BEHIND = 2.8, NEAR_IT_SQ = 3.8 * 3.8;
    private int ticks;
    private int repath;
    private final Random random = new Random();

    /** Whether a child could play here now: another child or a worker to watch nearby. */
    public static boolean worthPlaying(Context ctx) {
        return ctx.npc().getRandom().nextFloat() < 0.6f;
    }

    @Override
    protected void start(Context ctx) {
        random.setSeed(ctx.npc().getRandom().nextLong());
        NpcEntity friend = nearest(ctx, Profession.CHILD, FRIEND_RANGE_SQ);
        Profession loves = PupilRecord.favourite(ctx.npc().getBrainData());
        NpcEntity worker = loves != null ? nearest(ctx, loves, WATCH_RANGE_SQ) : null;
        // Watched from up here only: a child who loved mining followed the Miner down its tunnel.
        if (worker != null && MineGround.isDownAMine(ctx.mgr(), worker.blockPosition())) worker = null;
        giant = random.nextInt(100) < 55 ? giantNear(ctx) : null;
        if (giant != null) {
            game = Game.FOLLOW;
            beside = (random.nextInt(3) - 1) * 1.6;
            ctx.brain().showIcon(ThoughtIcon.EMOTE_ADMIRATION, 40, ctx.level());
            return;
        }
        int roll = random.nextInt(100);
        if (worker != null && roll < 30) {
            game = Game.WATCH;
            other = worker;
        } else if (friend != null && roll < 80) {
            game = Game.CHASE;
            other = friend;
            ctx.brain().showIcon(ThoughtIcon.EMOTE_LAUGHTER, 40, ctx.level());
        } else {
            game = Game.RUN_ABOUT;
        }
    }

    @Override
    protected Status tick(Context ctx) {
        if (++ticks > (game == Game.FOLLOW ? FOLLOWS_FOR : GAME_TICKS)) return Status.DONE;
        switch (game) {
            case CHASE -> {
                if (other == null || !other.isAlive()) return Status.DONE;
                ctx.npc().hurry(HurryGait.RUN);
                boolean chasing = ticks < GAME_TICKS / 2;
                if (--repath <= 0 || !ctx.model().isMoving()) {
                    repath = 15;
                    BlockPos goal = chasing ? other.blockPosition()
                            : randomStrollSpot(ctx, ctx.npc().blockPosition(), 8, 2, random);
                    if (goal == null) return Status.DONE;
                    ctx.model().requestMoveTo(ctx.mgr().getGraph(), goal, RUN_SPEED);
                }
            }
            case WATCH -> {
                if (other == null || !other.isAlive()) return Status.DONE;
                if (ctx.npc().distanceToSqr(other) > 16.0) {
                    if (--repath <= 0 || !ctx.model().isMoving()) {
                        repath = 40;
                        if (MineGround.isDownAMine(ctx.mgr(), other.blockPosition())) return Status.DONE;
                        ctx.model().requestMoveTo(ctx.mgr().getGraph(), other.blockPosition(), VillagerModel.WALK_SPEED);
                    }
                } else {
                    ctx.model().stopMoving();
                    ctx.npc().getLookControl().setLookAt(other, 20f, 20f);
                    if (ticks % 100 == 50 && random.nextInt(3) == 0) {
                        ctx.brain().showIcon(ThoughtIcon.EMOTE_ADMIRATION, 40, ctx.level());
                    }
                }
            }
            case FOLLOW -> {
                // Off to a fight, or to be mended: that is no game.
                if (giant == null || !mayFollow(ctx, giant)) return Status.DONE;
                if (ctx.npc().distanceToSqr(giant) > NEAR_IT_SQ) {
                    if (--repath <= 0 || !ctx.model().isMoving()) {
                        repath = 15;
                        Vec3 ahead = Vec3.directionFromRotation(0, giant.yBodyRot);
                        Vec3 at = giant.position().subtract(ahead.scale(BEHIND)).add(-ahead.z * beside, 0, ahead.x * beside);
                        ctx.model().requestMoveTo(ctx.mgr().getGraph(), BlockPos.containing(at.x, at.y + 0.2, at.z), ctx.npc().distanceToSqr(giant) > 64 ? RUN_SPEED : VillagerModel.WALK_SPEED);
                    }
                } else {
                    ctx.model().stopMoving();
                    ctx.npc().getLookControl().setLookAt(giant.getX(), giant.getEyeY(), giant.getZ(), 20f, 30f);
                    if (ticks % 120 == 60) ctx.brain().showIcon(random.nextBoolean() ? ThoughtIcon.EMOTE_ADMIRATION : ThoughtIcon.EMOTE_LAUGHTER, 40, ctx.level());
                }
            }
            case RUN_ABOUT -> {
                if (spot == null || !ctx.model().isMoving()) {
                    if (spot != null && random.nextInt(3) == 0
                            && ctx.npc().getAnimation() != VillagerAnimationState.DANCE) {
                        ctx.npc().setAnimation(VillagerAnimationState.DANCE);
                        spot = null;
                        return Status.RUNNING;
                    }
                    if (ctx.npc().getAnimation() == VillagerAnimationState.DANCE && ticks % 60 != 0) {
                        return Status.RUNNING;
                    }
                    ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                    spot = randomStrollSpot(ctx, ctx.npc().blockPosition(), 10, 2, random);
                    if (spot == null) return Status.DONE;
                    ctx.model().requestMoveTo(ctx.mgr().getGraph(), spot, RUN_SPEED);
                }
                ctx.npc().hurry(HurryGait.JOG);
            }
        }
        return Status.RUNNING;
    }

    @Override
    public void stop(Context ctx) {
        ctx.model().stopMoving();
        ctx.npc().stopHurry();
        if (ctx.npc().getAnimation() == VillagerAnimationState.DANCE) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
    }

    @Override
    public String name() {
        return "play";
    }

    /** The village's Colossus, when it is about and not too many children walk after it already. */
    @Nullable
    private static IronGolem giantNear(Context ctx) {
        for (IronGolem one : ctx.level().getEntitiesOfClass(IronGolem.class, ctx.npc().getBoundingBox().inflate(GIANT_RANGE, 6, GIANT_RANGE), one -> mayFollow(ctx, one))) {
            int after = 0;
            for (VillagerModel m : ctx.mgr().getVillagers()) if (of(m) instanceof KidPlayActivity play && play.giant == one) after++;
            if (after < MOST_AFTER_IT) return one;
        }
        return null;
    }

    /** What a child plays at this moment, or null; it plays as a part of its free time. */
    @Nullable
    public static KidPlayActivity of(VillagerModel model) {
        Activity now = model.brain().currentActivity();
        if (now instanceof LeisureActivity leisure) now = leisure.currentSub();
        return now instanceof KidPlayActivity play ? play : null;
    }

    public boolean isFollowing(IronGolem golem) {
        return giant == golem;
    }

    private static boolean mayFollow(Context ctx, IronGolem golem) {
        if (!golem.isAlive() || golem.getTarget() != null || !VillageGolem.isIronGolem(golem)) return false;
        VillageGolem own = VillageGolem.of(golem);
        return own.has(GolemUpgrade.COLOSSUS) && own.village() == ctx.mgr() && own.mendPlace() == null && ctx.mgr().contains(golem.blockPosition());
    }

    @Nullable
    private static NpcEntity nearest(Context ctx, Profession profession, double rangeSq) {
        NpcEntity best = null;
        double bestDist = rangeSq;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            if (m.brain().profession() != profession) continue;
            NpcEntity npc = m.puppet();
            if (npc == null || npc == ctx.npc() || !npc.isAlive() || npc.isSleeping()) continue;
            double d = npc.distanceToSqr(ctx.npc());
            if (d < bestDist) {
                bestDist = d;
                best = npc;
            }
        }
        return best;
    }
}
