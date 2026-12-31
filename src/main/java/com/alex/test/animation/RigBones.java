package com.alex.test.animation;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.object.BakedAnimations;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The bones of one baked rig in a fixed order, with what the posing step asks of them every frame: a number for a
 * bone's name, its rest values side by side, and which bones a clip moves. One per baked rig for the whole game (the
 * renderers' models share the baked bones), so what is kept by a bone's number stays right when a crowd switches rigs
 * from villager to villager. Render thread only.
 */
public final class RigBones {
    private static final Map<BakedGeoModel, RigBones> BY_RIG = new IdentityHashMap<>();

    public final GeoBone[] bones;
    /** Rest values, nine per bone: turned x y z, moved x y z, size x y z. */
    public final float[] rest;
    /**
     * The bones that can be off their rest values at all (12-25): those a loaded clip keys (23 of about 137), those our own
     * code turns after the clips ({@link #TURNED_BY_CODE}), and any other once it was found off its rest values. The posing
     * step puts only these back to rest; the others it only looks over, a few per villager ({@link #next}).
     */
    public final boolean[] loose;
    public int[] looseOnes;
    public int looseCount;
    private int look;
    /**
     * Bones turned or moved outside the clips: AimWalkLegs, BuilderThrow, EnchanterTranceLook, TalkGaze, GreetLayer, ClimbLayer, and the
     * things worn over a chest plate (VillagerGeoModel.applyVisibility). A new one belongs here.
     */
    private static final String[] TURNED_BY_CODE = {"body", "hips", "head", "right_arm", "left_arm", "left_leg", "left_shin",
            "right_leg", "right_shin", "left_forearm", "right_forearm", "bone", "bone2", "pick_item",
            "rus_guard3_shield", "vic_guard4_lantern", "vic_delver_lantern", "vic_delver2_lantern"};
    private final Object2IntOpenHashMap<String> numbers;
    private final Map<FlatClip, int[]> slots = new IdentityHashMap<>();

    private RigBones(Collection<GeoBone> all) {
        bones = all.toArray(new GeoBone[0]);
        rest = new float[bones.length * 9];
        numbers = new Object2IntOpenHashMap<>(bones.length);
        numbers.defaultReturnValue(-1);
        for (int i = 0; i < bones.length; i++) {
            numbers.put(bones[i].getName(), i);
            BoneSnapshot at = bones[i].getInitialSnapshot();
            int r = i * 9;
            rest[r] = at.getRotX();
            rest[r + 1] = at.getRotY();
            rest[r + 2] = at.getRotZ();
            rest[r + 3] = at.getOffsetX();
            rest[r + 4] = at.getOffsetY();
            rest[r + 5] = at.getOffsetZ();
            rest[r + 6] = at.getScaleX();
            rest[r + 7] = at.getScaleY();
            rest[r + 8] = at.getScaleZ();
        }
        loose = new boolean[bones.length];
        looseOnes = new int[bones.length];
        for (String name : TURNED_BY_CODE) loosen(number(name));
        for (BakedAnimations file : GeckoLibCache.getBakedAnimations().values()) {
            if (file.animations() == null) continue;
            for (Animation clip : file.animations().values()) {
                if (clip.boneAnimations() == null) continue;
                for (BoneAnimation keyed : clip.boneAnimations()) loosen(number(keyed.boneName()));
            }
        }
    }

    /** From now on this bone is put back to rest at every posing. */
    public void loosen(int bone) {
        if (bone < 0 || loose[bone]) return;
        loose[bone] = true;
        looseOnes[looseCount++] = bone;
    }

    /** The bones one after the other, round and round. */
    public int next() {
        if (++look >= bones.length) look = 0;
        return look;
    }

    /** The bones {@code registered} (by name) of {@code rig}; made once per baked rig. */
    public static RigBones of(BakedGeoModel rig, Map<String, GeoBone> registered) {
        RigBones known = BY_RIG.get(rig);
        if (known != null && known.bones.length == registered.size()
                && (known.bones.length == 0 || registered.get(known.bones[0].getName()) == known.bones[0]))
            return known;
        if (BY_RIG.size() > 256) BY_RIG.clear();                // rigs of past reloads
        known = new RigBones(registered.values());
        BY_RIG.put(rig, known);
        return known;
    }

    /** The models were read anew: the old rigs are gone. */
    public static void forget() {
        BY_RIG.clear();
    }

    /** The bone's number, -1 for a name this rig does not have. */
    public int number(String bone) {
        return numbers.getInt(bone);
    }

    /** Per bone {@code clip} keys, that bone's number here (-1: this rig lacks it). */
    int[] slots(FlatClip clip) {
        int[] known = slots.get(clip);
        if (known == null) {
            if (slots.size() > 2048) slots.clear();             // clips of past reloads
            known = new int[clip.bones.length];
            for (int i = 0; i < known.length; i++) known[i] = number(clip.bones[i]);
            slots.put(clip, known);
        }
        return known;
    }
}
