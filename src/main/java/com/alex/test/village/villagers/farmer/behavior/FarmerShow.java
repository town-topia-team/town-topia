package com.alex.test.village.villagers.farmer.behavior;

import com.alex.test.animation.FarmMove;
import com.alex.test.animation.FarmShow;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.villagers.miner.MinerHit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The server's side of a farmer's {@link FarmShow}: it starts one that fills the job's time, knows when the job is done in it (what is
 * left he straightens up in), and has a melon or pumpkin thud and crack a little more with each blow of the axe.
 */
final class FarmerShow {

    /** Game ticks until he nods to a player again, and how near one must be (squared). */
    private static final int NOD_AGAIN = 900;
    private static final double NEAR_SQ = 6 * 6;
    private static final int NOON_FROM = 5000, NOON_TO = 8000, EVENING_FROM = 11000;
    private static final float HAPPY_FROM = 75f;

    @Nullable private FarmShow show;
    private boolean axe, sad, stay;
    private int next, landed, startedAt;
    /** How cracked the fruit already was when he took the axe up again after a pause. */
    private int cracksBefore;
    private long pausedBefore, noNodUntil;
    @Nullable private BlockPos cracked;

    boolean running() { return show != null; }

    /**
     * Starts the show that fills the {@code ticks} the job still takes; false when this work has none.
     *
     * @param low  he is still down on his knee from the last job on this tile
     * @param stay he stays down at the end, for the next one on it
     */
    boolean start(Activity.Context ctx, VillagerAnimationState animation, int ticks, boolean low, boolean stay) {
        NpcEntity npc = ctx.npc();
        FarmMove.Kind kind = animation.farmKind();
        if (kind == null || !FarmShow.has(kind)) return false;
        FarmMove.Mood mood = mood(ctx);
        sad = npc.isSad();
        int number = FarmShow.pack(ctx.level().getGameTime(), ticks, npc.nextFarmCount(), mood, low, stay);
        this.stay = stay;
        show = FarmShow.of(kind, number, FarmShow.ownNumber(npc.farmOwnId()));
        axe = kind == FarmMove.Kind.AXE;
        next = landed = 0;
        startedAt = Math.min(ticks, FarmShow.MAX_TICKS);
        pausedBefore = ctx.level().getGameTime() - ctx.clock();
        if (mood == FarmMove.Mood.NEAR && show.steps().getLast().move().mood() == mood) {
            noNodUntil = ctx.level().getGameTime() + NOD_AGAIN;
        }
        npc.startFarmShow(animation, number);
        return true;
    }

    /** He was paused in the middle of it, or his mood and with it his pace changed. */
    boolean interrupted(Activity.Context ctx) {
        return ctx.level().getGameTime() - ctx.clock() != pausedBefore || sad != ctx.npc().isSad();
    }

    /** One work tick, {@code left} still to go: true once the job is done in the show. */
    boolean done(Activity.Context ctx, VillagerAnimationState animation, BlockPos target, int left) {
        if (left <= 0) return true;
        if (interrupted(ctx)) {
            // a new one for the time that is left
            if (cracked != null) cracksBefore = Math.max(cracksBefore, MinerHit.cracks(landed, show.hits()));
            start(ctx, animation, left, false, stay);
            return false;
        }
        int into = startedAt - left;
        while (axe && next < show.moments().size() && FarmShow.tick(show.moments().get(next).at()) <= into) {
            if (show.moments().get(next++).cue().kind() != 'H' || ++landed >= show.hits()) continue;
            MinerHit.strike(ctx.level(), ctx.npc(), target);
            cracked = target.immutable();
            ctx.level().destroyBlockProgress(ctx.npc().getId(), target, Math.max(cracksBefore, MinerHit.cracks(landed, show.hits())));
        }
        return into >= FarmShow.tick(show.done());
    }

    /** The job is done or given up: the cracks go. */
    void end(Activity.Context ctx) {
        if (cracked != null) ctx.level().destroyBlockProgress(ctx.npc().getId(), cracked, -1);
        cracked = null;
        cracksBefore = 0;
        show = null;
    }

    private FarmMove.Mood mood(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.isSad()) return FarmMove.Mood.SAD;
        long time = ctx.level().getGameTime(), day = Math.floorMod(ctx.level().getDayTime(), 24000L);
        if (time >= noNodUntil && playerAhead(npc)) return FarmMove.Mood.NEAR;
        if (ctx.level().isRainingAt(npc.blockPosition().above())) return FarmMove.Mood.RAIN;
        if (day >= EVENING_FROM) return FarmMove.Mood.EVENING;
        if (ctx.brain().needs().wellbeing >= HAPPY_FROM && npc.getRandom().nextBoolean()) return FarmMove.Mood.HAPPY;
        return day >= NOON_FROM && day < NOON_TO ? FarmMove.Mood.NOON : FarmMove.Mood.PLAIN;
    }

    /** Someone to nod to, more or less in front of him. */
    private static boolean playerAhead(NpcEntity npc) {
        Player player = npc.level().getNearestPlayer(npc, 6);
        if (player == null || player.isSpectator() || player.isInvisible() || player.distanceToSqr(npc) > NEAR_SQ) return false;
        Vec3 to = player.position().subtract(npc.position()).multiply(1, 0, 1).normalize();
        return to.dot(Vec3.directionFromRotation(0, npc.getYRot())) > 0.4;
    }
}
