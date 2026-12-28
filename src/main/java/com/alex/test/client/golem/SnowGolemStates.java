package com.alex.test.client.golem;

import com.alex.test.network.SnowGolemPayload;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.SnowMove;
import com.google.common.collect.MapMaker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.animal.SnowGolem;

import javax.annotation.Nullable;
import java.util.Map;

/** What the server told this player about each village's snow golem. One never told of is Minecraft's own and drawn like it. */
public final class SnowGolemStates {

    /** Over this many ticks it goes from whatever it was doing into its next move. */
    private static final float EASE = 3;
    private static final Map<SnowGolem, Seen> KNOWN = new MapMaker().weakKeys().makeMap();

    /** One of them, with the pose it was last drawn in. */
    static final class Seen {
        GolemWaker waker = GolemWaker.NONE;
        SnowMove move = SnowMove.NONE;
        private float began, eases;
        private final float[] last = new float[SnowGolemPoses.SIZE], from = new float[SnowGolemPoses.SIZE];
        private boolean drawn;

        float ticks(float age) {
            return age - began;
        }

        /** The pose at this age. Drawn twice in one frame (shaders, the window) it comes out the same. */
        float[] pose(float age, float walked, float walks) {
            if (move != SnowMove.NONE && move != SnowMove.PATTED && ticks(age) >= move.ticks) move = SnowMove.NONE;
            float[] out = new float[SnowGolemPoses.SIZE];
            SnowGolemPoses.stand(age, walked, walks, out);
            SnowGolemPoses.add(move, ticks(age), out);
            float eased = (age - eases) / EASE;
            if (eased >= 0 && eased < 1) for (int i = 0; i < out.length; i++) out[i] = from[i] + (out[i] - from[i]) * eased;
            System.arraycopy(out, 0, last, 0, out.length);
            drawn = true;
            return out;
        }
    }

    private SnowGolemStates() {}

    public static void apply(SnowGolemPayload said) {
        if (Minecraft.getInstance().level == null || !(Minecraft.getInstance().level.getEntity(said.entityId()) instanceof SnowGolem golem)) return;
        Seen seen = KNOWN.computeIfAbsent(golem, one -> new Seen());
        seen.waker = said.waker() >= 0 && said.waker() < GolemWaker.values().length ? GolemWaker.values()[said.waker()] : GolemWaker.NONE;
        seen.move = SnowMove.byNumber(said.move());
        seen.began = golem.tickCount - said.elapsed();
        if (seen.drawn) {
            seen.eases = golem.tickCount;
            System.arraycopy(seen.last, 0, seen.from, 0, seen.from.length);
        } else seen.eases = Float.NEGATIVE_INFINITY;
    }

    @Nullable
    static Seen of(SnowGolem golem) {
        return KNOWN.get(golem);
    }
}
