package com.alex.test.village.golem.copper;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** The small things it does between two walks: every one as likely as the next, none twice in a row. A player who comes near gets a wave. */
public final class CopperIdleGoal extends Goal {

    private static final int SHORTEST_PAUSE = 100, LONGEST_PAUSE = 320, WAVES_AGAIN = 2400;
    private static final double SEES = 6;

    private final CopperGolemEntity golem;
    private final List<CopperMove> round = new ArrayList<>();
    private CopperMove last = CopperMove.NONE;
    private int nextAt, wavesAt;

    public CopperIdleGoal(CopperGolemEntity golem) {
        this.golem = golem;
        nextAt = golem.tickCount + SHORTEST_PAUSE;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return golem.tickCount >= nextAt && golem.getNavigation().isDone() && golem.onGround() && !golem.isInWater()
                && golem.move() == CopperMove.NONE && golem.getMainHandItem().isEmpty();
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
        Player near = golem.tickCount < wavesAt ? null : golem.level().getNearestPlayer(golem.getX(), golem.getY(), golem.getZ(), SEES, false);
        if (near != null && golem.hasLineOfSight(near)) {
            wavesAt = golem.tickCount + WAVES_AGAIN;
            float yaw = (float) Math.toDegrees(Math.atan2(golem.getX() - near.getX(), near.getZ() - golem.getZ()));
            golem.setYRot(yaw);
            golem.setYBodyRot(yaw);
            golem.setYHeadRot(yaw);
            golem.play(CopperMove.WAVE);
            return;
        }
        golem.play(next());
    }

    private CopperMove next() {
        if (round.isEmpty()) {
            for (CopperMove move : CopperMove.values())
                if (move.kind == CopperMove.Kind.IDLE && (move != CopperMove.STIFF || golem.age().isStiff())) round.add(move);
            for (int i = round.size() - 1; i > 0; i--) round.set(i, round.set(golem.getRandom().nextInt(i + 1), round.get(i)));
            if (round.getFirst() == last) round.add(round.removeFirst());
        }
        last = round.removeFirst();
        // Scraped since this round was dealt.
        if (last == CopperMove.STIFF && !golem.age().isStiff()) last = CopperMove.LOOK_ROUND;
        return last;
    }

    @Override
    public boolean canContinueToUse() {
        return golem.move().kind == CopperMove.Kind.IDLE || golem.move() == CopperMove.WAVE;
    }

    @Override
    public void stop() {
        // Cut short by something that matters more.
        if (canContinueToUse()) golem.play(CopperMove.NONE);
        nextAt = golem.tickCount + SHORTEST_PAUSE + golem.getRandom().nextInt(LONGEST_PAUSE - SHORTEST_PAUSE);
    }
}
