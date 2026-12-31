package com.alex.test.village.golem;

import net.minecraft.util.RandomSource;

/** Every way of throwing a snowball as often as the others, dealt out in shuffled rounds. */
final class SnowThrowRound {

    private final SnowMove[] round = {SnowMove.THROW_OVER, SnowMove.THROW_UNDER, SnowMove.THROW_TURN};
    private final RandomSource dice;
    private int left;

    SnowThrowRound(RandomSource dice) { this.dice = dice; }

    SnowMove next() {
        if (left == 0) {
            for (int i = round.length - 1; i > 0; i--) {
                int with = dice.nextInt(i + 1);
                SnowMove kept = round[i];
                round[i] = round[with];
                round[with] = kept;
            }
            left = round.length;
        }
        return round[--left];
    }
}
