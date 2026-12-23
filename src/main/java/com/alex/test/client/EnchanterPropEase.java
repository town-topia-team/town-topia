package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Carries a villager's things over from one clip to the next while the body eases across: a thing in both clips moves
 * from where it was last drawn to where the new clip has it, a new one grows, one that is gone shrinks away. Without it
 * the enchanter's book would jump whenever a clip is left half way (a trance starts at any moment). One per enchanter,
 * client only, in the slot the Teacher keeps his {@link PropEase} in; {@link CookProps} asks it.
 */
final class EnchanterPropEase {

    /** Not drawn for longer than this (off screen, or no such clip): nothing to carry over. */
    private static final int STALE_TICKS = 5;

    /** The clip drawn last, and which one of all it has shown that was ({@link NpcEntity#enchanterClipNumber}). */
    private VillagerAnimationState clip;
    private int number;
    /** That clip came after itself. */
    private boolean follows;
    private int drawnTick = Integer.MIN_VALUE / 2;
    private float lastClock;
    /** What was drawn last, and, while a new clip eases in, what was drawn when it began. */
    private Thing[] last = {}, before = {};
    private int lastCount, beforeCount;
    private float clockBefore;

    /** One prop as drawn, in the villager's root frame. */
    static final class Thing {
        int model;
        boolean glow, matched;
        final Vector3f position = new Vector3f(), stretch = new Vector3f(1f);
        final Quaternionf turn = new Quaternionf();
        float size;
    }

    static EnchanterPropEase of(NpcEntity worker) {
        if (worker.propEase instanceof EnchanterPropEase ease) return ease;
        EnchanterPropEase ease = new EnchanterPropEase();
        worker.propEase = ease;
        return ease;
    }

    /**
     * Ask before {@link #ease}: 1, or how far a clip that follows itself (a new line of writing) has eased in. Its clock ends
     * where it began then, so that does not tell.
     */
    float again(NpcEntity worker, VillagerAnimationState state, float partialTick) {
        if (state != clip || number == worker.enchanterClipNumber() && !follows) return 1f;
        int blend = Math.max(1, worker.enchanterClipBlend());
        double shown = worker.enchanterClipTicks() + blend + partialTick * worker.workClipSpeed();
        return (float) Mth.clamp(shown / blend, 0.0, 1.0);
    }

    /**
     * Eases {@code placed} (the new clip's first frame) in from what was drawn before; {@code clock} runs from its value
     * back then to {@code mark}, or see {@link #again}. With {@code in}, the clip runs already: nothing to ease.
     */
    void ease(NpcEntity worker, VillagerAnimationState state, float clock, float mark, boolean in, float again,
              CookPropTracks.Prop[] props, CookPropTracks.Placed[] placed) {
        if (state != clip || number != worker.enchanterClipNumber()) {
            follows = state == clip;
            number = worker.enchanterClipNumber();
            boolean fresh = worker.tickCount - drawnTick <= STALE_TICKS;
            Thing[] swap = before;
            before = last;
            last = swap;
            beforeCount = fresh ? lastCount : 0;
            clockBefore = fresh ? lastClock : 0f;
            clip = state;
        }
        if (in) {
            beforeCount = 0;
        } else {
            float span = mark - clockBefore;
            float u = again < 1f ? again : Math.abs(span) < 0.01f ? 1f : Mth.clamp((clock - clockBefore) / span, 0f, 1f);
            for (int i = 0; i < beforeCount; i++) before[i].matched = false;
            for (int i = 0; i < props.length; i++) {
                CookPropTracks.Placed at = placed[i];
                Thing was = at.size > 0f ? find(props[i].model(), at.position) : null;
                if (was == null) {
                    at.size *= u;
                    continue;
                }
                was.position.lerp(at.position, u, at.position);
                was.stretch.lerp(at.stretch, u, at.stretch);
                was.turn.nlerp(at.turn, u, at.turn);
                at.size = Mth.lerp(u, was.size, at.size);
            }
            left = 1f - u;
        }
        keep(worker, clock, props, placed);
    }

    private float left;

    /** How many things of the clip before are still going; {@link #leaving} gives each, or null when it is in the new one. */
    int leavingCount() {
        return beforeCount;
    }

    Thing leaving(int i) {
        return before[i].matched ? null : before[i];
    }

    /** What is left of the size of the {@link #leaving} ones. */
    float leavingSize() {
        return left;
    }

    /** The nearest one of this model not taken yet: the torn pages round it, left half way, would else cross over each other. */
    private Thing find(int model, Vector3f to) {
        Thing nearest = null;
        for (int i = 0; i < beforeCount; i++) {
            Thing thing = before[i];
            if (thing.model != model || thing.matched) continue;
            if (nearest == null || thing.position.distanceSquared(to) < nearest.position.distanceSquared(to)) nearest = thing;
        }
        if (nearest != null) nearest.matched = true;
        return nearest;
    }

    private void keep(NpcEntity worker, float clock, CookPropTracks.Prop[] props, CookPropTracks.Placed[] placed) {
        drawnTick = worker.tickCount;
        lastClock = clock;
        if (last.length < props.length) {
            int had = last.length;
            last = java.util.Arrays.copyOf(last, props.length);
            for (int i = had; i < last.length; i++) last[i] = new Thing();
        }
        lastCount = 0;
        for (int i = 0; i < props.length; i++) {
            CookPropTracks.Placed at = placed[i];
            if (at.size <= 0f) continue;
            Thing thing = last[lastCount++];
            thing.model = props[i].model();
            thing.glow = props[i].glow();
            thing.position.set(at.position);
            thing.stretch.set(at.stretch);
            thing.turn.set(at.turn);
            thing.size = at.size;
        }
    }
}
