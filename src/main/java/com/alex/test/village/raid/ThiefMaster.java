package com.alex.test.village.raid;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Whose thief a {@link RaidThief} is: the raid of a village ({@link RaidThieves}) or the Toller ({@link com.alex.test.village.raid.toller.TollerThief}).
 * {@link ThiefGoal} asks here where to steal, where to take it and when it is over. Server only.
 */
public interface ThiefMaster {

    /** A container to rob, and the building it stands in. */
    record Aim(Building room, BlockPos chest) {}

    /** The village it steals from. */
    VillageManager village();

    /** It is over for this thief: it runs home and comes no more. */
    boolean isRetreating();

    /** Where it runs with a full bag; null: nowhere known. */
    @Nullable BlockPos homeOf(RaidThief thief);

    /** Nowhere to sit and wait between two trips: with nothing to steal it is gone, and looks again later. */
    boolean hasNoCamp();

    /** It is home. True: its master has seen to what comes next; false: it waits there for its next trip. */
    boolean home(ServerLevel level, RaidThief thief);

    /** All was over while it sat waiting. True: it is gone from the world; false: it runs. */
    boolean leaveCamp(RaidThief thief);

    /** It leaves on a trip (or is on one already). */
    void setsOff(RaidThief thief);

    /** It has made all its trips. */
    boolean isDone(RaidThief thief);

    /** What it should rob next, never what {@code skip} says no to; null when there is nothing. */
    @Nullable Aim pick(ServerLevel level, RaidThief thief, Predicate<BlockPos> skip);

    /** The next container in that room; null when there is none (left). */
    @Nullable Aim pickIn(ServerLevel level, RaidThief thief, Building room, Predicate<BlockPos> skip);

    boolean worthRobbing(ServerLevel level, BlockPos chest);

    /** One grab into the container at {@code chest}. False: there was nothing for it. */
    boolean pocket(ServerLevel level, RaidThief thief, BlockPos chest);

    boolean isCarrying(RaidThief thief);

    /** No more goes in its bag. */
    boolean isFull(RaidThief thief);

    /** Found out on its way. */
    void noteSpotted(ServerLevel level, RaidThief thief);

    /** Disturbed at a container with something in the bag already. */
    void noteRuns(ServerLevel level, RaidThief thief);

    /** That one is no reason to draw the knife or to run, whatever it does. */
    default boolean ignores(LivingEntity who) {
        return false;
    }

    /** On tiptoe now, so many blocks from the nearest house? {@code sneaking}: it is already. */
    default boolean sneaks(RaidThief thief, double toHouses, boolean sneaking) {
        return ThiefMath.sneaks(toHouses, sneaking);
    }

    /** So long (ticks) it leaves a room alone that it did not get into; {@code usual} as a rule. */
    default int leavesAlone(int usual) {
        return usual;
    }

    /** Asked every tick while it runs home. True: it gets nowhere, and its master has taken it out of the world. */
    default boolean givesUp(ServerLevel level, RaidThief thief, boolean onRoute) {
        return false;
    }

    // Only for a master of its own ({@link RaidThief#serve}); a village's raid hears of these things by the raiders' tag.

    /** It was killed. */
    default void fell(ServerLevel level, RaidThief thief) {}

    /** It was taken out of the world for good, by whatever. */
    default void gone(ServerLevel level, RaidThief thief) {}

    /** Only the land under it went to sleep, or the world was closed. */
    default void landGone(RaidThief thief) {}

    // What a master outside this folder needs of it.

    /** A line about a thief in the village's chat. {@code good}: for the village. */
    static void tell(VillageManager village, ServerLevel level, boolean good, Component text, @Nullable BlockPos at) {
        RaidMessages.important(village, level, good ? RaidMessages.MARK_WIN : RaidMessages.MARK_ATTACK,
                good ? ChatFormatting.GREEN : ChatFormatting.RED, text, at);
    }

    /** Somebody who would raise the alarm. */
    static boolean couldNotice(LivingEntity who) {
        return ThiefGoal.couldNotice(who);
    }

    /** There is a floor tile in the room from which it gets a hand into the container. */
    static boolean canStandBy(Building room, BlockPos chest) {
        return RaidThieves.canStandBy(room, chest);
    }
}
