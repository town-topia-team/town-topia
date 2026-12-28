package com.alex.test.client;

import com.alex.test.animation.BedClips;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.function.Function;

/**
 * Open eyes for whoever sits awake by a campfire while the game has no clips of its own for that seat.
 *
 * <p>The awake seat (CAMP_SITDOWN, CAMP_SIT, CAMP_SITUP; bed plan round 11) then plays the sleepers' old sit-down and
 * get-up ({@code sitdown}, {@code situp} in base_villager.animation.json), and those squash the eye sticker
 * ({@code eyes_bg}) to nothing: they are made for somebody who falls asleep sitting. Here the sticker is put back to
 * its full size after GeckoLib has posed the bones, every frame the seat shows, so the traveller looks at the fire
 * with its eyes open. Nothing in any animation file changes for it.
 *
 * <p>Once bed.animation.json has the three camp clips ({@link BedClips#camp}) this does nothing: those keep the eyes
 * open themselves, and a blink keyed in them must show.
 */
public final class CampEyes {

    /** The eye sticker in front of the head (geo/base_villager.json and the nomads' copies of that rig). */
    private static final String EYES = "eyes_bg";

    private CampEyes() {}

    /** Called once a frame from the model, after GeckoLib has posed the bones. */
    public static void apply(NpcEntity npc, Function<String, GeoBone> bones) {
        VillagerAnimationState seat = npc.getAnimation();
        if (!seat.isCampSeat() || BedClips.camp(seat) != null) return;
        GeoBone eyes = bones.apply(EYES);
        if (eyes == null) return;
        var rest = eyes.getInitialSnapshot();
        eyes.updateScale(rest.getScaleX(), rest.getScaleY(), rest.getScaleZ());
        // The setters mark the bone "animated this frame", and only GeckoLib's posing clears that. Left on, the next
        // one posed on these shared bones would skip easing its own eyes (see AimWalkLegs).
        eyes.resetStateChanges();
    }
}
