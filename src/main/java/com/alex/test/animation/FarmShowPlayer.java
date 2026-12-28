package com.alex.test.animation;

import com.alex.test.client.FarmSights;
import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client: plays one farmer's {@link FarmShow} on the work track, as {@link LumberShowPlayer} does a lumberjack's. Its clock follows
 * the game's (the start is in the synced number) but bends back to it slowly, so a late packet never shows as a jump, and a farmer
 * first seen halfway through a tile is halfway through it. Soil, sounds and the things in his hands run off the same clock.
 */
public final class FarmShowPlayer implements PhaseKeepingController.Drive {

    private static final Map<String, RawAnimation> CLIPS = new HashMap<>();
    private static final float JUMP = 30f, JUST_BEGUN = 6f;

    private final NpcEntity npc;
    private FarmShow show;
    private FarmMove.Kind kind;
    private int number;
    private float before, now, shown;
    private FarmShow.Step step;
    private int next;

    public FarmShowPlayer(NpcEntity npc) { this.npc = npc; }

    /** Client, every tick: moves the clock on and shows what lands. */
    public void tick() {
        if (!follow()) return;
        before = now;
        float pace = FarmShow.pace(number) * npc.getWorkAnimationSpeed(), target = target(), off = target - now - pace;
        if (Math.abs(off) > JUMP) {
            before = now = target;
            skip();
            return;
        }
        now += pace + Math.max(-0.5f * pace, Math.min(off * 0.1f, 0.6f));
        List<FarmShow.Moment> moments = show.moments();
        while (next < moments.size() && moments.get(next).at() <= now) FarmSights.show(npc, kind, moments.get(next++).cue());
    }

    private boolean follow() {
        FarmMove.Kind doing = npc.farmShowKind();
        if (doing == null) {
            show = null;
            step = null;
            return false;
        }
        int synced = npc.workSequence();
        if (show != null && synced == number && doing == kind) return true;
        kind = doing;
        number = synced;
        show = FarmShow.of(kind, number, FarmShow.ownNumber(npc.farmOwnId()));
        float target = target();
        before = now = shown = target < JUST_BEGUN ? 0f : target;
        step = show.stepAt(now);
        skip();
        return true;
    }

    private void skip() {
        next = 0;
        while (next < show.moments().size() && show.moments().get(next).at() <= now) next++;
    }

    private float target() { return FarmShow.elapsed(number, npc.level().getGameTime()) * npc.getWorkAnimationSpeed(); }

    @Override
    public boolean frame(float partialTick) {
        if (!follow()) return false;
        shown = before + (now - before) * partialTick;
        step = show.stepAt(shown);
        return true;
    }

    @Override
    public boolean easingIn() { return shown < FarmShow.LEAD_IN; }

    @Override
    public double tick(double easeTicks) { return easingIn() ? shown * easeTicks / FarmShow.LEAD_IN : step.clipTick(shown); }

    /** The clip on now, or null when he does no farm work. */
    @javax.annotation.Nullable
    public RawAnimation clip() {
        if (step == null && !follow()) return null;
        return CLIPS.computeIfAbsent(step.move().clip(), name -> RawAnimation.begin().thenPlayAndHold(name));
    }

    // ---- for what he holds (CookProps)

    /** The piece drawn this frame, or null. */
    @javax.annotation.Nullable
    public FarmMove move() { return show == null || step == null ? null : step.move(); }

    /** Seconds into it. */
    public float seconds() { return easingIn() ? 0f : step.clipTick(shown) / 20f; }

    /** 0 to 1: how far he has eased into the first piece. */
    public float easedIn() { return Math.max(0f, Math.min(shown / FarmShow.LEAD_IN, 1f)); }
}
