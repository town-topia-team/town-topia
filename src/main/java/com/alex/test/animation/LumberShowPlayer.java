package com.alex.test.animation;

import com.alex.test.entity.NpcEntity;
import java.util.Arrays;
import java.util.List;
import software.bernie.geckolib.core.animation.RawAnimation;

/**
 * Client: plays one lumberjack's {@link LumberShow} on the work track. It keeps its own clock, which follows the
 * game's (the show's start is in the synced number) but bends back to it slowly, so a late packet or a slow server
 * never shows as a jump; a villager first seen halfway through a tree is halfway through it. The track draws the
 * clip and the moment this clock says ({@link PhaseKeepingController.Drive}), and the thunks, chips and cracks
 * ({@link LumberSights}) run off the same clock, so they stay on the blows. One per villager, idle for the others.
 */
public final class LumberShowPlayer implements PhaseKeepingController.Drive {

    private static final RawAnimation[] CLIPS = Arrays.stream(LumberMove.values())
            .map(m -> RawAnimation.begin().thenPlayAndHold(m.clip)).toArray(RawAnimation[]::new);
    /** Off by more than this (ticks), the clock jumps instead of catching up. */
    private static final float JUMP = 40f;
    /** A show younger than this when first seen has just begun: he eases in from how he stands. */
    private static final float JUST_BEGUN = 6f;

    private final NpcEntity npc;
    private final LumberSights sights;
    private LumberShow show;
    private int number;
    private float speed;
    /** Goes up by one with each show played, so whoever draws can tell a new one has begun. */
    private int showId;
    /** The clock before and after this tick, and as drawn this frame (work ticks since the show began). */
    private float before, now, shown;
    private LumberShow.Step step;
    /** The first of the show's moments that has not come yet. */
    private int next;

    public LumberShowPlayer(NpcEntity npc) {
        this.npc = npc;
        this.sights = new LumberSights(npc);
    }

    /** Client, every tick: moves the clock on and shows what lands. */
    public void tick() {
        if (!follow()) return;
        before = now;
        float pace = LumberShow.pace(number) * tempo();
        float target = target();
        float off = target - now - pace;
        if (Math.abs(off) > JUMP) {
            before = now = target;
            catchUp();
            return;
        }
        now += pace + Math.max(-0.5f * pace, Math.min(off * 0.1f, 0.6f));
        List<LumberShow.Moment> moments = show.moments();
        while (next < moments.size() && moments.get(next).at() <= now) sights.show(moments.get(next++));
    }

    /** Lets go: he does something else, or is gone. */
    public void stop() {
        if (show == null) return;
        show = null;
        step = null;
        sights.clear();
    }

    /** Takes over the show the synced number stands for; false (and lets go) when he is not at a tree. */
    private boolean follow() {
        if (!npc.playsLumberShow()) {
            stop();
            return false;
        }
        int synced = npc.lumberShowNumber();
        float axe = npc.getWorkAnimationSpeed();
        if (show != null && synced == number && axe == speed) return true;
        boolean fresh = show == null || synced != number;
        number = synced;
        speed = axe;
        show = LumberShow.of(number, npc.getId(), LumberShow.demo(number) ? 1f : axe);
        if (fresh) {
            showId++;
            float target = target();
            before = now = shown = target < JUST_BEGUN ? 0f : target;
        }
        step = show.stepAt(now);
        catchUp();
        return true;
    }

    /** Skips what is past without showing it, but for the cracks it left in the trunk. */
    private void catchUp() {
        List<LumberShow.Moment> moments = show.moments();
        next = 0;
        while (next < moments.size() && moments.get(next).at() <= now) next++;
        sights.cracks(now >= show.fall() || next == 0 ? 0f : moments.get(next - 1).cut());
    }

    /** Where the game's clock says the show is. */
    private float target() {
        return LumberShow.elapsed(number, npc.level().getGameTime()) * tempo();
    }

    /** The preview's show runs whole at the speed asked for; a real one has the axe's speed in its moves. */
    private float tempo() {
        return LumberShow.demo(number) ? speed : 1f;
    }

    // ---- the work track ----------------------------------------------------------------------------------------

    @Override
    public boolean frame(float partialTick) {
        if (!follow()) return false;
        shown = before + (now - before) * partialTick;
        step = show.stepAt(shown);
        return true;
    }

    @Override
    public boolean easingIn() {
        return shown < LumberShow.LEAD_IN;
    }

    @Override
    public double tick(double easeTicks) {
        return easingIn() ? shown * easeTicks / LumberShow.LEAD_IN : step.clipTick(shown);
    }

    /** The clip on now. */
    public RawAnimation clip() {
        if (step == null && !follow()) return CLIPS[LumberMove.SIDE.ordinal()];
        return CLIPS[step.move().ordinal()];
    }

    // ---- for the axe in his hand (HeldItemGeoLayer) ------------------------------------------------------------

    /** The show on now, a new number for each; read it with {@link #easedIn}. */
    public int showId() {
        return showId;
    }

    /** 0 to 1: how far he has eased from how he stood into the first move. 1 with no show on. */
    public float easedIn() {
        return show == null ? 1f : Math.max(0f, Math.min(shown / LumberShow.LEAD_IN, 1f));
    }

    /** The move he eases into; meaningful while {@link #easedIn} is below 1. */
    public LumberMove firstMove() {
        return show == null ? LumberMove.SIDE : show.steps().get(0).move();
    }
}
