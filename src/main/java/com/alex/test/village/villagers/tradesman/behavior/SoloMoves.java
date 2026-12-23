package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * What the Tradesman does alone while a player is near: at a barrel of the merchant's stall ({@link BarrelAct}), as he
 * sets off with his load, while he waits, after a haul that sold. Here is only which move and when; nothing of it moves
 * a good. No Minecraft classes, so the JUnit tests can reach it.
 */
final class SoloMoves {

    /** DIVE: head first into a barrel with its lid up. KNEEL: on his knees before one that lies, its lid towards him. */
    enum Way { DIVE, KNEEL }

    private static final int BLEND = VillagerAnimationState.GESTURE_BLEND_TICKS;
    /** Ticks from a move's start, its blend in included: the good comes out at 1.70 s, the last emerald is in at 1.50 s. */
    private static final int GOODS_OUT = BLEND + 34, EMERALDS_IN = BLEND + 30;
    /** A move is not worth more steps than this (blocks) on top of the way he has anyhow. */
    static final double DETOUR = 4.0;
    /** Something he has begun may still end when the merchant gets free, if it takes no longer than this. */
    static final int SOON = 20;
    /** The merchant leaves or goes to his camp within this: no moves alone any more, only the sale. */
    static final int HURRY = 600;

    private SoloMoves() {}

    /**
     * One of the four cells beside a barrel, free and within reach.
     *
     * @param x          which side of the barrel, with {@code z}: 1, 0 or -1
     * @param floor      its floor over the barrel's, in blocks
     * @param headroom   free blocks from his feet up, counted to 3
     * @param roomBehind nothing solid behind his back there: his legs fly out that way
     * @param roomBeside nothing solid left or right of the cell: on his knees his elbows stick out of it
     * @param away       how far he has to go, in blocks
     */
    record Cell(int x, int z, double floor, int headroom, boolean roomBehind, boolean roomBeside, double away) {}

    record Stand(Way way, Cell cell) {}

    /**
     * How he works at a barrel, and from where. Players put these barrels down, any way round.
     *
     * @param lidX      where its lid faces, with {@code lidY} (1 up, -1 down) and {@code lidZ}
     * @param airAbove  free blocks above it, counted to 2
     * @param inTheWay  something is where the move would go: goods on it, a picture frame on the lid
     * @param plainAway how far he has to go without a move, in blocks
     * @return null: without a move, from anywhere he can reach it
     */
    @Nullable
    static Stand stand(boolean watched, int lidX, int lidY, int lidZ, int airAbove, boolean inTheWay, List<Cell> cells,
                       double plainAway) {
        if (!watched || inTheWay || lidY < 0) return null;
        Way way = lidY > 0 ? Way.DIVE : Way.KNEEL;
        if (airAbove < (way == Way.DIVE ? 2 : 1)) return null;
        Cell best = null;
        for (Cell cell : cells) {
            if (Math.abs(cell.floor()) > 0.01 || cell.away() > plainAway + DETOUR) continue;
            if (way == Way.DIVE ? cell.headroom() < 3
                    : cell.headroom() < 2 || !cell.roomBeside() || cell.x() != lidX || cell.z() != lidZ) continue;
            if (best == null || cell.roomBehind() && !best.roomBehind()
                    || cell.roomBehind() == best.roomBehind() && cell.away() < best.away()) best = cell;
        }
        return best == null ? null : new Stand(way, best);
    }

    /** His move at a barrel: taking goods out, or paying emeralds in. */
    static VillagerAnimationState clip(Way way, boolean paying) {
        return switch (way) {
            case DIVE -> paying ? VillagerAnimationState.TRADE_PAYIN : VillagerAnimationState.TRADE_RUMMAGE;
            case KNEEL -> paying ? VillagerAnimationState.TRADE_PAYIN_LOW : VillagerAnimationState.TRADE_RUMMAGE_LOW;
        };
    }

    /** Ticks into it when the goods or the emeralds really change places. */
    static int handOver(boolean paying) { return paying ? EMERALDS_IN : GOODS_OUT; }

    /** Ticks a move takes, its blend in included. */
    static int ticks(VillagerAnimationState clip) { return BLEND + VillagerAnimationState.cycleTicks(clip); }

    /** Ticks he stands with folded arms before he goes through his goods (again): 8 to 24 s, so there is no beat to it. */
    static int untilNextSort(RandomGenerator random) { return 160 + random.nextInt(321); }
}
