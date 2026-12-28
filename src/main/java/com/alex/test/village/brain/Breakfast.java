package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;

import java.util.UUID;

/**
 * The first meal of the day at home: at the table where somebody of the house already sits, and with a sleepy moment
 * before the first bite. {@link EatActivity} asks; the numbers are here so they can be tested without the game.
 */
final class Breakfast {

    /** From getting up until this time of the day a meal at home is breakfast. */
    static final int UNTIL = 3_000;
    /** A chair near a housemate may be this much further than the nearest one. */
    static final double FURTHER = 4;
    /** That near (flat, squared) they sit at one table. */
    static final double TOGETHER_SQ = 3.2 * 3.2;
    private static final ShortMove[] SLEEPY = {ShortMove.MORNING_SLUMP, ShortMove.MORNING_RUB, ShortMove.MORNING_YAWN};

    private Breakfast() {}

    static boolean isMorning(long timeOfDay) {
        return timeOfDay >= EveningSchedule.WAKE_TIME || timeOfDay < UNTIL;
    }

    /** What a chair counts as, the smallest is taken: its distance, {@link #FURTHER} less beside a housemate. */
    static double cost(double blocks, boolean besideHousemate) {
        return besideHousemate ? blocks - FURTHER : blocks;
    }

    /** This morning's sleepy moment: a different one every day, all of them equally often. */
    static ShortMove sleepy(UUID villager, long day) {
        return SLEEPY[(int) Math.floorMod(villager.hashCode() + day, (long) SLEEPY.length)];
    }
}
