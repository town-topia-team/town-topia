package com.alex.test.village.golem.day;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.SnowTargetPayload;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.golem.SnowMove;
import com.alex.test.village.golem.VillageSnowGolem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A snow golem and two children throw snowballs at a target, then at each other, the way {@link SnowContest} has written down. The target is no block,
 * the clients draw it. The balls are Minecraft's, marked ({@link #isOfAGame}): they hurt nobody, slow nobody and touch no block.
 */
public final class SnowballContest extends GolemGame {

    /** On a ball's own data, saved with it: one that a stopped server left in the air is as harmless when it comes back. */
    private static final String MARK = "dynamicvillages_golem_game";
    /** Golem and children at the line, the target, and where the children run. On the strip, blocks. */
    static final int LINE = 1, ACROSS = 6, TARGET_AT = 8;
    private static final int GATHER_TICKS = 1300, SETS_OFF_WITHIN = 240, SAYS_EVERY = 40, START_DELAY = 10;
    private static final SnowMove[] THROWS = {SnowMove.THROW_OVER, SnowMove.THROW_TURN, SnowMove.THROW_UNDER};

    static final class Kid {
        final NpcEntity npc;
        final int nth;
        boolean there, gone;
        long seen;

        Kid(NpcEntity npc, int nth, long now) {
            this.npc = npc;
            this.nth = nth;
            seen = now;
        }

        /** One on either side of the golem. */
        int left() { return nth == 0 ? 1 : -1; }
    }

    /** A ball in the air, and what it will do. */
    private record Flying(Snowball ball, SnowContest.Ball plan, Vec3 to) {}

    private final SnowGolem golem;
    private final List<Kid> kids = new ArrayList<>();
    private final List<Flying> flying = new ArrayList<>();
    final SnowContest contest;
    private boolean golemThere;
    private long startAt = -1, golemSeen;
    private int struck;

    SnowballContest(ServerLevel level, UUID village, GameStrip strip, SnowGolem golem, List<NpcEntity> children) {
        super(level, village, strip);
        this.golem = golem;
        golemSeen = since;
        for (NpcEntity npc : children) kids.add(new Kid(npc, kids.size(), since));
        contest = new SnowContest(level.random.nextLong());
    }

    @Nullable
    public static SnowballContest of(SnowGolem golem) {
        for (GolemGame game : all()) if (game instanceof SnowballContest snow && snow.golem == golem) return snow;
        return null;
    }

    public static boolean isOfAGame(Entity ball) { return ball.getType() == EntityType.SNOWBALL && ball.getPersistentData().getBoolean(MARK); }

    SnowGolem golem() { return golem; }
    List<Kid> kids() { return kids; }

    // =========================================================================
    // Where everybody is
    // =========================================================================

    /** Ticks since all were there; a lot less than 0 while they gather. */
    public int clock() { return startAt < 0 ? -1000 : (int) (level.getGameTime() - startAt); }

    public BlockPos golemTile() { return strip.tile(LINE, 0); }

    BlockPos tileOf(Kid kid) { return strip.tile(SnowContest.isAcross(clock()) ? ACROSS : LINE, kid.left()); }

    /** What the golem looks at: the target, later the one it throws at or who throws at it. */
    public Vec3 golemLooksAt() {
        int clock = clock();
        if (!SnowContest.isAcross(clock)) return target();
        SnowContest.Ball next = null;
        for (SnowContest.Ball ball : contest.balls) if (ball.lands() + 6 >= clock && ball.whom() != SnowContest.TARGET) {
            next = ball;
            break;
        }
        int child = next == null ? 0 : next.who() == SnowContest.GOLEM ? next.whom() : next.who();
        return kids.get(child).gone ? strip.at(ACROSS, 0) : kids.get(child).npc.position();
    }

    Vec3 looksAt() { return SnowContest.isAcross(clock()) ? golem.position() : target(); }

    private Vec3 target() { return strip.at(TARGET_AT, 0); }

    /** The move this child is in now, or null: it stands there. */
    @Nullable
    SnowContest.Part partOf(Kid kid) { return startAt < 0 ? null : contest.partOf(kid.nth, clock()); }

    static VillagerAnimationState shows(SnowContest.Move move) {
        return switch (move) {
            case SCOOP -> VillagerAnimationState.SNOW_SCOOP;
            case OVER -> VillagerAnimationState.SNOW_OVER;
            case UNDER -> VillagerAnimationState.SNOW_UNDER;
            case DODGE -> VillagerAnimationState.SNOW_DODGE;
            case HIT -> VillagerAnimationState.SNOW_HIT;
            case HOP -> VillagerAnimationState.SNOW_HOP;
        };
    }

    @Nullable
    Kid kidOf(NpcEntity npc) {
        for (Kid kid : kids) if (kid.npc == npc && !kid.gone) return kid;
        return null;
    }

    /** From the golem's goal, every tick it is at it. */
    public void golemIsThere(boolean onItsSpot) {
        golemSeen = level.getGameTime();
        golemThere |= onItsSpot;
    }

    public void golemLeaves(String why) {
        if (isOver() || playedOut()) return;
        if (!golemThere) GolemDay.didNotCome(village, golem);
        end("the snow golem " + why);
    }

    /** Once it is decided it counts as played, whatever calls the golem away while they still cheer. True: then it is over now. */
    private boolean playedOut() {
        if (startAt < 0 || clock() < SnowContest.DECIDED) return false;
        for (Kid kid : kids) if (!kid.gone) thank(kid.npc, DiaryMoments.What.SNOWBALLS);
        finish("the contest is over, hits " + contest.hits(0) + " " + contest.hits(1) + " " + contest.hits(2));
        return true;
    }

    void leave(Kid kid) {
        if (kid.gone) return;
        kid.gone = true;
        if (!isOver()) enough();
    }

    /** Two to begin with; one goes on alone. Once it is decided nobody is needed any more. */
    private boolean enough() {
        if (clock() >= SnowContest.DECIDED) return true;
        int left = players().size();
        if (left >= (startAt < 0 ? SnowContest.CHILDREN : 1)) return true;
        end("the children have gone");
        return false;
    }

    // =========================================================================
    // While it lasts
    // =========================================================================

    @Override
    void tick() {
        long now = level.getGameTime();
        if (now % 10 == 0) {
            holdStrip();
            for (Kid kid : kids) if (!kid.gone) StandClaims.claim(level, tileOf(kid), kid.npc.getUUID());
        }
        if (!golem.isAlive() || golem.isRemoved() || now - golemSeen > (startAt < 0 ? SETS_OFF_WITHIN : 20)) {
            if (playedOut()) return;
            GolemDay.didNotCome(village, golem);
            end("the snow golem is gone or busy");
            return;
        }
        for (Kid kid : kids) if (!kid.gone && hasLeft(kid.npc, kid.seen, startAt < 0)) kid.gone = true;
        if (!enough()) return;
        if (now % SAYS_EVERY == 0) say();
        if (startAt < 0) {
            if (golemThere && kids.stream().allMatch(kid -> kid.there && !isAway(kid.seen))) startAt = now + START_DELAY;
            else if (isLate(GATHER_TICKS)) {
                if (!golemThere) GolemDay.didNotCome(village, golem);
                end("somebody never came");
            }
            return;
        }
        int clock = clock();
        for (SnowContest.Ball ball : contest.balls) {
            if (ball.who() == SnowContest.GOLEM) {
                SnowMove move = ball.under() ? SnowMove.THROW_UNDER : THROWS[ball.at() / 2 % 2];
                if (clock == ball.at() - move.does && isWorthThrowing(ball)) VillageSnowGolem.of(golem).play(move);
            }
            if (clock == ball.at() && isWorthThrowing(ball)) release(ball);
        }
        for (Flying one : List.copyOf(flying)) if (clock >= one.plan.lands()) land(one);
        if (clock == SnowContest.DECIDED) cheer();
        if (clock >= SnowContest.END) playedOut();
    }

    /** Not by or at a child that has left. */
    private boolean isWorthThrowing(SnowContest.Ball ball) {
        return (ball.who() == SnowContest.GOLEM || !kids.get(ball.who()).gone) && (ball.whom() == SnowContest.TARGET || ball.whom() == SnowContest.GOLEM || !kids.get(ball.whom()).gone);
    }

    private void release(SnowContest.Ball plan) {
        LivingEntity who = plan.who() == SnowContest.GOLEM ? golem : kids.get(plan.who()).npc;
        double size = who == golem ? 1 : who.getBbHeight() / 1.95;
        Vec3 ahead = Vec3.directionFromRotation(0, who.getYRot()), from = who.position().add(who == golem ? ahead.scale(0.45) : ahead.scale(0.42 * size).add(-ahead.z * 0.3 * size, 0, ahead.x * 0.3 * size))
                .add(0, who == golem ? 1.45 : (plan.under() ? 1.25 : 1.6) * size, 0);
        Vec3 to = aim(plan, from);
        Snowball ball = new Snowball(level, from.x, from.y, from.z);
        ball.getPersistentData().putBoolean(MARK, true);
        ball.setDeltaMovement(SnowFlight.speed(to.x - from.x, SnowContest.FLIES, 0), SnowFlight.speed(to.y - from.y, SnowContest.FLIES, ball.getGravity()), SnowFlight.speed(to.z - from.z, SnowContest.FLIES, 0));
        level.addFreshEntity(ball);
        flying.add(new Flying(ball, plan, to));
        sound(from, who == golem ? SoundEvents.SNOW_GOLEM_SHOOT : SoundEvents.SNOWBALL_THROW, 0.5F, 0.5F + level.random.nextFloat() * 0.2F);
    }

    /** Right on it, or past it: over a child that ducks, beside the target or the golem. */
    private Vec3 aim(SnowContest.Ball plan, Vec3 from) {
        double aside = (level.random.nextDouble() - 0.5) * 0.4;
        if (plan.whom() == SnowContest.TARGET) {
            Vec3 on = strip.at(TARGET_AT - 0.52, plan.hits() ? aside : aside < 0 ? -0.75 + aside : 0.75 + aside);
            return on.add(0, plan.hits() ? 0.35 + level.random.nextDouble() * 0.4 : 0.55 + level.random.nextDouble() * 0.5, 0);
        }
        LivingEntity whom = plan.whom() == SnowContest.GOLEM ? golem : kids.get(plan.whom()).npc;
        double high = whom.getBbHeight();
        Vec3 way = whom.position().subtract(from).multiply(1, 0, 1).normalize(), at = whom.position().subtract(way.scale(plan.hits() ? whom.getBbWidth() / 2 : 0));
        if (plan.hits()) return at.add(0, high * 0.62, 0);
        return whom == golem ? at.add(-way.z * (aside < 0 ? -0.8 : 0.8), high * 0.7, way.x * (aside < 0 ? -0.8 : 0.8)) : at.add(0, high * 0.95, 0);
    }

    /** It is there: with a puff if it hits, else it flies on and falls to the ground by itself. */
    private void land(Flying one) {
        flying.remove(one);
        if (!one.plan.hits() || one.ball.isRemoved()) return;
        Vec3 at = one.to;
        puff(level, at);
        one.ball.discard();
        if (one.plan.whom() == SnowContest.TARGET) {
            struck++;
            sound(at, SoundEvents.SNOW_BREAK, 0.9F, 0.9F);
            say();
            if (level.random.nextInt(3) == 0) cheer();
            return;
        }
        sound(at, SoundEvents.SNOW_HIT, 0.8F, 1.1F);
        cheer();
        // The golem shakes it off.
        if (one.plan.whom() == SnowContest.GOLEM) VillageSnowGolem.of(golem).play(SnowMove.MENDED);
        else {
            NpcEntity npc = kids.get(one.plan.whom()).npc;
            sound(npc.position(), SoundEvents.VILLAGER_YES, 0.5F, 1.5F);
        }
    }

    private static void puff(ServerLevel level, Vec3 at) {
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SNOWBALL)), at.x, at.y, at.z, 10, 0.08, 0.08, 0.08, 0.08);
    }

    /** From the impact of any marked ball: it goes through whoever stands there, and breaks on a block without touching it (a bell, a pot). */
    public static void breaks(Snowball ball, @Nullable Vec3 onABlock) {
        if (onABlock == null || !(ball.level() instanceof ServerLevel level)) return;
        puff(level, onABlock);
        ball.discard();
    }

    private void sound(Vec3 at, SoundEvent what, float loud, float pitch) {
        level.playSound(null, at.x, at.y, at.z, what, SoundSource.NEUTRAL, loud, pitch);
    }

    /** Where the target is and how often it was hit, for the players near by. Said again and again: whoever comes by late sees it too. */
    private void say() {
        Vec3 at = target();
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, 96, new SnowTargetPayload(id, at, strip.along().getOpposite().toYRot(), struck, isOver()));
    }

    @Override
    void closed() {
        flying.forEach(one -> one.ball.discard());
        flying.clear();
        freeStrip();
        for (Kid kid : kids) for (int ahead : new int[]{LINE, ACROSS}) StandClaims.release(level, strip.tile(ahead, kid.left()), kid.npc.getUUID());
        say();
    }

    @Override
    boolean isOn() { return startAt >= 0 && clock() >= 0; }

    @Override
    Vec3 lookAt() { return SnowContest.isAcross(clock()) ? strip.middle() : strip.at(5, 0); }

    @Override
    List<NpcEntity> players() { return kids.stream().filter(kid -> !kid.gone).map(kid -> kid.npc).toList(); }

    /** The child that hit the target most often, or null; not one that left before the end. */
    @Nullable
    NpcEntity winner() { return contest.best() >= 0 && contest.best() < SnowContest.CHILDREN && !kids.get(contest.best()).gone ? kids.get(contest.best()).npc : null; }

    boolean golemWon() { return contest.best() == SnowContest.GOLEM; }

    /** For a test. */
    public String describe() {
        return "snow clock " + clock() + ", golem there " + golemThere + ", children " + players().size() + ", there " + kids.stream().filter(k -> k.there && !k.gone).count()
                + ", hits " + contest.hits(0) + " " + contest.hits(1) + " " + contest.hits(2) + ", struck " + struck + ", in the air " + flying.size() + ", watching " + watchers() + (isOver() ? ", over: " + why() : "");
    }
}
