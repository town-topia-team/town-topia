package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingStation;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import javax.annotation.Nullable;

/**
 * How the Cartographer stands for one of its clips: on the middle of its tile, square to what it works at, still. The
 * clips are made for exactly that, or the hands miss. Counts the ticks since the clip began, its easing in included.
 */
final class WorkPose {

    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS;

    private final BlockPos stand;
    private CraftingStation spot;
    private boolean settled;
    @Nullable private VillagerAnimationState clip;
    private int ticks;

    WorkPose(BlockPos stand, BlockPos at) {
        this.stand = stand;
        spot = new CraftingStation(at);
    }

    /** Steps onto the middle of the tile and turns to the work; false while on the way there. */
    boolean settle(Activity.Context ctx) {
        if (!settled) settled = spot.settle(ctx, stand);
        return settled;
    }

    /** Turns to another place he reaches from the same tile; the clip goes on. */
    void turn(Activity.Context ctx, BlockPos at) {
        if (spot.table().equals(at)) return;
        spot = new CraftingStation(at);
        if (settled) CraftingStation.face(ctx.npc(), at);
    }

    /** Starts a clip from its beginning. */
    void play(Activity.Context ctx, VillagerAnimationState next) {
        clip = next;
        ticks = 0;
        CraftingStation.face(ctx.npc(), spot.table());
        ctx.npc().startWorkAnimation(next, 1f);
    }

    /** One tick of the clip that runs, standing still. */
    void tick(Activity.Context ctx) {
        ctx.npc().holdStillForAnimation();
        ticks++;
    }

    boolean plays(VillagerAnimationState one) { return clip == one; }

    /** Whether the clip is at this moment now, in every round of a clip that goes round. */
    boolean at(int clipTick) {
        int since = ticks - BLEND - clipTick;
        return since >= 0 && since % length() == 0;
    }

    /** The clip has just gone through once more. */
    boolean roundOver() { return ticks > BLEND && (ticks - BLEND) % length() == 0; }

    private int length() { return Math.max(1, (int) VillagerAnimationState.getDuration(clip)); }

    /** A sound the clip makes at this moment. */
    void sound(Activity.Context ctx, int clipTick, SoundEvent sound, float volume, float pitch) {
        if (at(clipTick)) ctx.level().playSound(null, spot.table(), sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
