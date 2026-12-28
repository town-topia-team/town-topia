package com.alex.test.village.villagers.sculptor.behavior;

import com.alex.test.animation.VillagerAnimationState;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Which move the Sculptor plays, and when its hits land. Every carving move of a height comes up equally often: they are
 * dealt out in shuffled rounds, never the same one twice running.
 */
final class SculptorMoves {

    enum Height { LOW, MID, HIGH }

    /**
     * One move, played once.
     *
     * @param hits the ticks at which the hammer meets the block; none for a look or a breath in between
     */
    record Move(VillagerAnimationState state, int ticks, int... hits) {
        boolean hitsAt(int tick) {
            for (int hit : hits) if (hit == tick) return true;
            return false;
        }
    }

    /** Heaving a block into place. {@code lands}: the tick it leaves his hands and stands in the world. */
    record Setting(VillagerAnimationState state, int ticks, int lands) {}

    /** Ticks a clip takes to blend in; its own time 0 comes after them. */
    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS;

    // The hits are the clips' own (tools/sculptor), in seconds of the clip.
    private static final List<Move> LOW = List.of(
            work(VillagerAnimationState.SCULPT_CARVE_LOW_A, .3, .45, .6, .8, 1.3, 1.475, 1.9, 2.45, 2.6, 2.75, 2.9),
            work(VillagerAnimationState.SCULPT_CARVE_LOW_B, .3, .425, .55, .675, .8, 1.35, 1.5, 1.65, 2.15),
            once(VillagerAnimationState.SCULPT_PAUSE_LOW));
    private static final List<Move> MID = List.of(
            work(VillagerAnimationState.SCULPT_CARVE_MID_A, .3, .475, .65, .825, 1.25, 1.425, 1.6, 1.95, 2.45, 2.6, 2.75, 2.9),
            work(VillagerAnimationState.SCULPT_CARVE_MID_B, .3, .45, .8, .95, 1.3, 1.45, 1.8, 1.95, 2.4, 2.75),
            work(VillagerAnimationState.SCULPT_CARVE_MID_C, .25, .4, .55, .7, .85, 1.5, 1.625, 1.75, 1.875, 2.4),
            once(VillagerAnimationState.SCULPT_PAUSE_MID));
    private static final List<Move> HIGH = List.of(
            work(VillagerAnimationState.SCULPT_CARVE_HIGH_A, .3, .475, .65, 1.35, 1.525, 2.3, 2.7),
            work(VillagerAnimationState.SCULPT_CARVE_HIGH_B, .25, .4, .55, .7, .85, 1.7, 1.85, 2.0, 2.5),
            once(VillagerAnimationState.SCULPT_PAUSE_HIGH));
    private static final List<Move> MEND = List.of(
            work(VillagerAnimationState.SCULPT_MEND_PLATE, .3, .45, .6, 1.05, 1.2, 1.35, 1.8, 1.95, 2.45),
            work(VillagerAnimationState.SCULPT_MEND_INGOT, .75));
    private static final List<Move> SNOW = List.of(
            work(VillagerAnimationState.SCULPT_SNOW_PAT, .35, .6, .85, 1.4, 1.65, 2.0),
            work(VillagerAnimationState.SCULPT_SNOW_SMOOTH, .5, 1.5));
    private static final List<Move> KNOCK = List.of(work(VillagerAnimationState.SCULPT_COPPER_KNOCK, .3, .5, .7, 1.2, 1.4, 1.9));
    private static final List<Move> SCRAPE = List.of(work(VillagerAnimationState.SCULPT_COPPER_SCRAPE, .35, .9, 1.45, 2.15, 2.7));
    private static final Move PAT = once(VillagerAnimationState.SCULPT_MEND_PAT), PROUD = once(VillagerAnimationState.SCULPT_PROUD);

    /** A loop, twice round: once would be over before one has seen it. */
    private static Move work(VillagerAnimationState state, double... seconds) {
        int round = VillagerAnimationState.cycleTicks(state);
        int[] hits = new int[seconds.length * 2];
        for (int i = 0; i < seconds.length; i++) {
            hits[i] = BLEND + (int) Math.round(seconds[i] * 20);
            hits[i + seconds.length] = hits[i] + round;
        }
        return new Move(state, BLEND + 2 * round, hits);
    }

    private static Move once(VillagerAnimationState state) {
        return new Move(state, BLEND + VillagerAnimationState.cycleTicks(state));
    }

    private final List<Move> round = new ArrayList<>();
    @Nullable private Height roundFor;
    private Move last;

    static Setting setting(Height height) {
        VillagerAnimationState state = switch (height) {
            case LOW -> VillagerAnimationState.SCULPT_SET_LOW;
            case MID -> VillagerAnimationState.SCULPT_SET_MID;
            case HIGH -> VillagerAnimationState.SCULPT_SET_HIGH;
        };
        return new Setting(state, BLEND + VillagerAnimationState.cycleTicks(state), BLEND + state.sculptorBlockTick());
    }

    /** Where the hammer lands on the sitting golem, in blocks: how high up, and how far beside its middle its fists lie. */
    static final double MEND_HEIGHT = 0.66, MEND_ASIDE = 0.4;

    static Move pat() {
        return PAT;
    }

    Move nextMend(RandomSource random) {
        return deal(MEND, null, random);
    }

    /** Where his hands meet a snow golem, in blocks above the floor. */
    static final double SNOW_HEIGHT = 0.95;

    Move nextSnow(RandomSource random) {
        return deal(SNOW, null, random);
    }

    /** Where each hit of a round lands on a copper golem: blocks to his right, above the floor, and from its middle toward him (tools/sculptor, "blows"). */
    private static final double[][] KNOCKED = {{.25, .85, .22}, {.25, .85, .22}, {.25, .85, .22}, {.25, .87, .19}, {.25, .87, .19}, {.25, .85, .21}};
    private static final double[][] SCRAPED = {{-.26, .94, .28}, {-.26, .85, .28}, {-.19, 1.01, .27}, {-.20, .48, .20}, {-.20, .39, .20}};

    static double[] onCopper(Move move, int tick) {
        double[][] spots = move.state() == VillagerAnimationState.SCULPT_COPPER_SCRAPE ? SCRAPED : KNOCKED;
        for (int i = 0; i < move.hits().length; i++) if (move.hits()[i] == tick) return spots[i % spots.length];
        return spots[0];
    }

    Move nextCopper(boolean scrapes, RandomSource random) {
        return deal(scrapes ? SCRAPE : KNOCK, null, random);
    }

    static Move proud() {
        return PROUD;
    }

    private static List<Move> carving(Height height) {
        return switch (height) {
            case LOW -> LOW;
            case MID -> MID;
            case HIGH -> HIGH;
        };
    }

    Move next(Height height, RandomSource random) {
        return deal(carving(height), height, random);
    }

    private Move deal(List<Move> all, @Nullable Height height, RandomSource random) {
        if (round.isEmpty() || roundFor != height) {
            round.clear();
            round.addAll(all);
            roundFor = height;
            for (int i = round.size() - 1; i > 0; i--) round.set(i, round.set(random.nextInt(i + 1), round.get(i)));
            if (round.size() > 1 && round.getFirst() == last) round.add(round.removeFirst());
        }
        last = round.removeFirst();
        return last;
    }
}
