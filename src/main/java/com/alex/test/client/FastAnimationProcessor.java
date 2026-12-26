package com.alex.test.client;

import com.alex.test.animation.FastController;
import com.alex.test.animation.FastPose;
import com.alex.test.animation.RigBones;
import com.alex.test.entity.NpcEntity;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationProcessor;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimationQueue;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The posing step for villagers ({@link VillagerGeoModel#getAnimationProcessor}), plain
 * villager FPS plan V1. {@link #tickAnimation} is GeckoLib 4.8.4's own, copied, with two changes
 * that leave every bone where GeckoLib would put it:
 * <ul>
 *   <li>Easing back to rest: GeckoLib works the ease out for every bone of the model that no
 *       track moved this frame (74, three channels each), even the ones already at rest with
 *       nothing to ease. Here a channel already at rest, in its saved state too, and not just
 *       let go by a clip, is left as it is: GeckoLib would set it to the same rest values.</li>
 *   <li>The saved states are found once per villager by bone order, not by name three times
 *       per bone per frame.</li>
 *   <li>A playing clip's answers come as plain numbers (since 12-25, {@link FastController#applyFlat}).</li>
 * </ul>
 * Only for villagers whose tracks are all {@link FastController}s and only after their first
 * posed frame (GeckoLib's own handles that one); anything else, or {@link FastPose} off, is
 * GeckoLib's own processor. Bones are registered in GeckoLib's map too, so either way works.
 */
final class FastAnimationProcessor<T extends GeoAnimatable> extends AnimationProcessor<T> {

    /**
     * {@code /villagerfps rigs on|off} (12-25): each rig's bones by name are kept. London and Rustic have a rig per
     * outfit, so in a crowd the rig changes at nearly every villager, and GeckoLib lists all its bones anew each time.
     */
    static volatile boolean keepRigs = true;
    /** The bones by name of every rig drawn since the last reload; the renderers' models share the baked rigs. */
    private static final Map<BakedGeoModel, Map<String, GeoBone>> BONES = new IdentityHashMap<>();

    /** The textures and models were read anew: the old rigs are gone. */
    static void forget() {
        BONES.clear();
    }

    /** The registered bones by name, as GeckoLib keeps them (its map is private). One of {@link #BONES}, or our own. */
    private Map<String, GeoBone> boneMap = new Object2ObjectOpenHashMap<>();
    private RigBones rig;
    private BakedGeoModel activeModel;
    /** The rig GeckoLib's own map holds: filled only when its own posing step runs ({@link #tellGeckoLib}). */
    private BakedGeoModel geckoModel;
    private boolean boneListStale = true;

    FastAnimationProcessor(GeoModel<T> model) {
        super(model);
    }

    @Override
    public void setActiveModel(BakedGeoModel model) {
        this.boneListStale = true;
        this.activeModel = model;
        if (!keepRigs) {
            this.boneMap = new Object2ObjectOpenHashMap<>();
            this.geckoModel = model;
            super.setActiveModel(model);
            return;
        }
        Map<String, GeoBone> known = BONES.get(model);
        if (known == null) {
            if (BONES.size() > 256) BONES.clear();              // rigs of past reloads
            known = new Object2ObjectOpenHashMap<>();
            for (GeoBone bone : model.topLevelBones()) list(bone, known);
            BONES.put(model, known);
        }
        this.boneMap = known;
    }

    /** What GeckoLib's {@code registerGeoBone} does, into {@code into}. */
    private static void list(GeoBone bone, Map<String, GeoBone> into) {
        bone.saveInitialSnapshot();
        into.put(bone.getName(), bone);
        for (GeoBone child : bone.getChildBones()) list(child, into);
    }

    /** GeckoLib's own posing step is about to run: its own map must hold this rig's bones. */
    private void tellGeckoLib() {
        if (this.geckoModel == this.activeModel || this.activeModel == null) return;
        this.geckoModel = this.activeModel;
        super.setActiveModel(this.activeModel);
    }

    @Override
    public void registerGeoBone(GeoBone bone) {
        // GeckoLib's own registers the children through this same method.
        super.registerGeoBone(bone);
        this.boneMap.put(bone.getName(), bone);
        this.boneListStale = true;
    }

    @Override
    public GeoBone getBone(String boneName) {
        return this.boneMap.get(boneName);
    }

    @Override
    public Collection<GeoBone> getRegisteredBones() {
        return this.boneMap.values();
    }

    private RigBones rig() {
        if (this.boneListStale) {
            this.rig = RigBones.of(this.activeModel, this.boneMap);
            this.boneListStale = false;
        }
        return this.rig;
    }

    @Override
    public void tickAnimation(T animatable, GeoModel<T> model, AnimatableManager<T> animatableManager, double animTime,
                              AnimationState<T> state, boolean crashWhenCantFindBone) {
        // Safe and GeckoLib posing both run GeckoLib's own step; FastController filters the bones in safe.
        if (FastPose.mode() != FastPose.Mode.FULL || animatableManager.isFirstTick() || !(animatable instanceof NpcEntity npc)
                || !allFast(animatableManager)) {
            // GeckoLib writes the saved states itself: which of them are at rest is found out anew after this.
            if (animatable instanceof NpcEntity other) other.fastPoseCache = null;
            tellGeckoLib();
            super.tickAnimation(animatable, model, animatableManager, animTime, state, crashWhenCantFindBone);
            return;
        }
        try {
            fastTick(npc, animatable, model, animatableManager, animTime, state, crashWhenCantFindBone);
        } catch (LinkageError e) {
            FastPose.broken(e);
        } finally {
            FastController.rig = null;                      // GeckoLib's own posing step reads the queues
        }
    }

    private static boolean allFast(AnimatableManager<?> manager) {
        for (AnimationController<?> controller : manager.getAnimationControllers().values())
            if (!(controller instanceof FastController<?>))
                return false;
        return true;
    }

    /** GeckoLib 4.8.4's {@code tickAnimation}, line for line except where marked. */
    @SuppressWarnings("unchecked")
    private void fastTick(NpcEntity npc, T animatable, GeoModel<T> model, AnimatableManager<T> animatableManager,
                          double animTime, AnimationState<T> state, boolean crashWhenCantFindBone) {
        RigBones rig = rig();
        GeoBone[] bones = rig.bones;
        FastController.rig = rig;
        boolean checking = FastPose.checking();
        FastController.queuesToo = checking;                // the clock may run out in the middle of this villager
        Map<String, BoneSnapshot> boneSnapshots = animatableManager.getBoneSnapshotCollection();
        // Changed: GeckoLib's updateBoneSnapshots, plus each bone's saved state in bone order.
        SavedStates states = savedSnapshots(npc, bones, boneSnapshots);
        BoneSnapshot[] saved = states.states;
        boolean[] calm = states.calm;

        long tracks = ClientCostLog.partStart();
        // Plan W0: on a sampled villager the tracks' "what should play" checks are timed apart.
        FastController.timeChecks = tracks != 0L;
        long checksBefore = FastController.checkNanos;
        for (AnimationController<T> controller : animatableManager.getAnimationControllers().values()) {
            FastController<T> fast = (FastController<T>) controller;

            if (this.reloadAnimations) {
                controller.forceAnimationReset();
                controller.getBoneAnimationQueues().clear();
            }

            fast.justStarting(animatableManager.isFirstTick());

            state.withController(controller);
            controller.process(model, state, this.boneMap, boneSnapshots, animTime, crashWhenCantFindBone);

            // Changed: the answers as plain numbers go straight to the bones. While checking they are only compared.
            if (fast.hasFlat() && !checking) {
                fast.applyFlat(saved, calm);
                continue;
            }

            Map<String, BoneAnimationQueue> queues = controller.getBoneAnimationQueues();
            if (queues.isEmpty())
                continue;                                   // a stopped track: nothing to apply

            for (BoneAnimationQueue boneAnimation : queues.values()) {
                GeoBone bone = boneAnimation.bone();
                BoneSnapshot snapshot = boneSnapshots.get(bone.getName());
                BoneSnapshot initialSnapshot = bone.getInitialSnapshot();

                AnimationPoint rotXPoint = boneAnimation.rotationXQueue().poll();
                AnimationPoint rotYPoint = boneAnimation.rotationYQueue().poll();
                AnimationPoint rotZPoint = boneAnimation.rotationZQueue().poll();
                AnimationPoint posXPoint = boneAnimation.positionXQueue().poll();
                AnimationPoint posYPoint = boneAnimation.positionYQueue().poll();
                AnimationPoint posZPoint = boneAnimation.positionZQueue().poll();
                AnimationPoint scaleXPoint = boneAnimation.scaleXQueue().poll();
                AnimationPoint scaleYPoint = boneAnimation.scaleYQueue().poll();
                AnimationPoint scaleZPoint = boneAnimation.scaleZQueue().poll();
                EasingType easingType = fast.easingOverride();

                if (checking && fast.hasFlat()) {
                    checkFlat(fast, bone, 0, rotXPoint, rotYPoint, rotZPoint, easingType);
                    checkFlat(fast, bone, 1, posXPoint, posYPoint, posZPoint, easingType);
                    checkFlat(fast, bone, 2, scaleXPoint, scaleYPoint, scaleZPoint, easingType);
                }

                if (rotXPoint != null && rotYPoint != null && rotZPoint != null) {
                    bone.setRotX((float)EasingType.lerpWithOverride(rotXPoint, easingType) + initialSnapshot.getRotX());
                    bone.setRotY((float)EasingType.lerpWithOverride(rotYPoint, easingType) + initialSnapshot.getRotY());
                    bone.setRotZ((float)EasingType.lerpWithOverride(rotZPoint, easingType) + initialSnapshot.getRotZ());
                    snapshot.updateRotation(bone.getRotX(), bone.getRotY(), bone.getRotZ());
                    snapshot.startRotAnim();
                    bone.markRotationAsChanged();
                }

                if (posXPoint != null && posYPoint != null && posZPoint != null) {
                    bone.setPosX((float)EasingType.lerpWithOverride(posXPoint, easingType));
                    bone.setPosY((float)EasingType.lerpWithOverride(posYPoint, easingType));
                    bone.setPosZ((float)EasingType.lerpWithOverride(posZPoint, easingType));
                    snapshot.updateOffset(bone.getPosX(), bone.getPosY(), bone.getPosZ());
                    snapshot.startPosAnim();
                    bone.markPositionAsChanged();
                }

                if (scaleXPoint != null && scaleYPoint != null && scaleZPoint != null) {
                    bone.setScaleX((float)EasingType.lerpWithOverride(scaleXPoint, easingType));
                    bone.setScaleY((float)EasingType.lerpWithOverride(scaleYPoint, easingType));
                    bone.setScaleZ((float)EasingType.lerpWithOverride(scaleZPoint, easingType));
                    snapshot.updateScale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
                    snapshot.startScaleAnim();
                    bone.markScaleAsChanged();
                }
                int number = rig.number(bone.getName());
                calm[number] = false;
                rig.loosen(number);
                fast.noteApplied(number, snapshot);
            }
            // The check: put on the bones the new way too, right on top; every value must be there already.
            if (checking && fast.hasFlat()) fast.applyFlat(saved, calm);
        }
        ClientCostLog.partEnd(ClientCostLog.Part.ANIM_TRACKS, tracks);
        if (FastController.timeChecks) {
            ClientCostLog.addPart(ClientCostLog.Part.ANIM_CHECKS, FastController.checkNanos - checksBefore);
            FastController.timeChecks = false;
        }

        this.reloadAnimations = false;
        double resetTickLength = animatable.getBoneResetTime();

        long rest = ClientCostLog.partStart();
        float[] atRest = rig.rest;
        if (states.settled && FastPose.lean && FastPose.flat && !checking) {
            // Changed: the bones no clip and no code of ours moves are at rest, on the rig and in this villager's saved
            // states; four of them are looked at each time, and one found off its rest values is put back every time after.
            for (int k = 0; k < rig.looseCount; k++) backToRest(states, rig, rig.looseOnes[k], false, animTime, resetTickLength);
            for (int k = 0; k < 4 && bones.length > 0; k++) {
                int i = rig.next();
                if (rig.loose[i] || calm[i] && isAtRest(bones[i], atRest, i * 9)) continue;
                rig.loosen(i);
                backToRest(states, rig, i, false, animTime, resetTickLength);
            }
        } else {
            boolean settled = true;
            for (int i = 0; i < bones.length; i++) {
                // The check: a bone that is not gone through otherwise must have nothing to do.
                if (checking && states.settled && !rig.loose[i])
                    FastPose.checkedRest(calm[i] && isAtRest(bones[i], atRest, i * 9) ? 0 : 1);
                backToRest(states, rig, i, checking, animTime, resetTickLength);
                if (!isAtRest(bones[i], atRest, i * 9)) rig.loosen(i);
                settled &= calm[i] || rig.loose[i];
            }
            states.settled = settled;
        }
        ClientCostLog.partEnd(ClientCostLog.Part.ANIM_REST, rest);
        // GeckoLib's finishFirstTick is not reachable from here; the first frame goes GeckoLib's way.
    }

    /** One bone of the villager: whatever no track moved this frame goes back to rest, as GeckoLib eases it. */
    private void backToRest(SavedStates states, RigBones rig, int i, boolean checking, double animTime, double resetTickLength) {
        GeoBone bone = rig.bones[i];
        boolean[] calm = states.calm;
        float[] atRest = rig.rest;
        // Changed: a bone whose saved state is known to be at rest is only compared with its rest values, which lie side
        // by side. The bones are shared, so another villager's pose may still be on it.
        boolean nothing = calm[i] && FastPose.flat && isAtRest(bone, atRest, i * 9);
        if (nothing && !checking) {
            bone.resetStateChanges();
            return;
        }
        BoneSnapshot saveSnapshot = states.states[i];
        BoneSnapshot initialSnapshot = bone.getInitialSnapshot();

        if (!bone.hasRotationChanged()) {
            // Changed: a channel already at rest, saved at rest and not let go just now is left be.
            if (!saveSnapshot.isRotAnimInProgress() && rotationAtRest(bone, saveSnapshot, initialSnapshot)) {
                if (checking) checkRotation(bone, saveSnapshot, initialSnapshot, animTime, resetTickLength);
            } else {
                easeRotation(bone, saveSnapshot, initialSnapshot, animTime, resetTickLength);
            }
        }

        if (!bone.hasPositionChanged()) {
            if (!saveSnapshot.isPosAnimInProgress() && positionAtRest(bone, saveSnapshot, initialSnapshot)) {
                if (checking) FastPose.checkedRest(0);
            } else {
                easePosition(bone, saveSnapshot, initialSnapshot, animTime, resetTickLength);
            }
        }

        if (!bone.hasScaleChanged()) {
            if (!saveSnapshot.isScaleAnimInProgress() && scaleAtRest(bone, saveSnapshot, initialSnapshot)) {
                if (checking) FastPose.checkedRest(0);
            } else {
                easeScale(bone, saveSnapshot, initialSnapshot, animTime, resetTickLength);
            }
        }
        calm[i] = savedAtRest(saveSnapshot, atRest, i * 9);
        // The check: GeckoLib's way too must have left alone what is skipped otherwise.
        if (nothing) FastPose.checkedRest(calm[i] && isAtRest(bone, atRest, i * 9) ? 0 : 1);
        // GeckoLib's resetBoneTransformationMarkers, bone by bone: nothing above looks at another bone.
        bone.resetStateChanges();
    }

    /** A queue's answer eased as below, against the plain numbers' ({@code /villagerfps anim check}). */
    private static void checkFlat(FastController<?> fast, GeoBone bone, int group, AnimationPoint x, AnimationPoint y, AnimationPoint z,
                                  EasingType easing) {
        if (x != null && y != null && z != null)
            fast.checkFlat(bone, group, (float) EasingType.lerpWithOverride(x, easing), (float) EasingType.lerpWithOverride(y, easing),
                    (float) EasingType.lerpWithOverride(z, easing));
    }

    /** All nine values of {@code bone} are its rest values ({@code rest} from {@code at}). */
    private static boolean isAtRest(GeoBone bone, float[] rest, int at) {
        return bone.getRotX() == rest[at] && bone.getRotY() == rest[at + 1] && bone.getRotZ() == rest[at + 2]
                && bone.getPosX() == rest[at + 3] && bone.getPosY() == rest[at + 4] && bone.getPosZ() == rest[at + 5]
                && bone.getScaleX() == rest[at + 6] && bone.getScaleY() == rest[at + 7] && bone.getScaleZ() == rest[at + 8];
    }

    /** ... and so are the saved ones, with nothing just let go of. */
    private static boolean savedAtRest(BoneSnapshot saved, float[] rest, int at) {
        return !saved.isRotAnimInProgress() && !saved.isPosAnimInProgress() && !saved.isScaleAnimInProgress()
                && saved.getRotX() == rest[at] && saved.getRotY() == rest[at + 1] && saved.getRotZ() == rest[at + 2]
                && saved.getOffsetX() == rest[at + 3] && saved.getOffsetY() == rest[at + 4] && saved.getOffsetZ() == rest[at + 5]
                && saved.getScaleX() == rest[at + 6] && saved.getScaleY() == rest[at + 7] && saved.getScaleZ() == rest[at + 8];
    }

    // GeckoLib's ease back to rest, one channel at a time (unchanged; split out of tickAnimation).

    private void easeRotation(GeoBone bone, BoneSnapshot saveSnapshot, BoneSnapshot initialSnapshot,
                              double animTime, double resetTickLength) {
        if (saveSnapshot.isRotAnimInProgress())
            saveSnapshot.stopRotAnim(animTime);

        double percentageReset = resetTickLength == 0 ? 1 : Math.min((animTime - saveSnapshot.getLastResetRotationTick()) / resetTickLength, 1);
        float initialRotX = initialSnapshot.getRotX();
        float initialRotY = initialSnapshot.getRotY();
        float initialRotZ = initialSnapshot.getRotZ();
        float lastXRot = saveSnapshot.getRotX();
        float lastYRot = saveSnapshot.getRotY();
        float lastZRot = saveSnapshot.getRotZ();

        // Let's capture suspected full-rotations and prevent them from back-lerping
        if (percentageReset == 0) {
            if (lastXRot != initialRotX && isSuspectedCompletedRotation(lastXRot)) {
                lastXRot = initialRotX;
                percentageReset = 1;
            }

            if (lastYRot != initialRotY && isSuspectedCompletedRotation(lastYRot)) {
                lastYRot = initialRotY;
                percentageReset = 1;
            }

            if (lastZRot != initialRotZ && isSuspectedCompletedRotation(lastZRot)) {
                lastZRot = initialRotZ;
                percentageReset = 1;
            }
        }

        bone.setRotX((float)Mth.lerp(percentageReset, lastXRot, initialRotX));
        bone.setRotY((float)Mth.lerp(percentageReset, lastYRot, initialRotY));
        bone.setRotZ((float)Mth.lerp(percentageReset, lastZRot, initialRotZ));

        if (percentageReset >= 1)
            saveSnapshot.updateRotation(bone.getRotX(), bone.getRotY(), bone.getRotZ());
    }

    private void easePosition(GeoBone bone, BoneSnapshot saveSnapshot, BoneSnapshot initialSnapshot,
                              double animTime, double resetTickLength) {
        if (saveSnapshot.isPosAnimInProgress())
            saveSnapshot.stopPosAnim(animTime);

        double percentageReset = resetTickLength == 0 ? 1 : Math.min((animTime - saveSnapshot.getLastResetPositionTick()) / resetTickLength, 1);

        bone.setPosX((float)Mth.lerp(percentageReset, saveSnapshot.getOffsetX(), initialSnapshot.getOffsetX()));
        bone.setPosY((float)Mth.lerp(percentageReset, saveSnapshot.getOffsetY(), initialSnapshot.getOffsetY()));
        bone.setPosZ((float)Mth.lerp(percentageReset, saveSnapshot.getOffsetZ(), initialSnapshot.getOffsetZ()));

        if (percentageReset >= 1)
            saveSnapshot.updateOffset(bone.getPosX(), bone.getPosY(), bone.getPosZ());
    }

    private void easeScale(GeoBone bone, BoneSnapshot saveSnapshot, BoneSnapshot initialSnapshot,
                           double animTime, double resetTickLength) {
        if (saveSnapshot.isScaleAnimInProgress())
            saveSnapshot.stopScaleAnim(animTime);

        double percentageReset = resetTickLength == 0 ? 1 : Math.min((animTime - saveSnapshot.getLastResetScaleTick()) / resetTickLength, 1);

        bone.setScaleX((float)Mth.lerp(percentageReset, saveSnapshot.getScaleX(), initialSnapshot.getScaleX()));
        bone.setScaleY((float)Mth.lerp(percentageReset, saveSnapshot.getScaleY(), initialSnapshot.getScaleY()));
        bone.setScaleZ((float)Mth.lerp(percentageReset, saveSnapshot.getScaleZ(), initialSnapshot.getScaleZ()));

        if (percentageReset >= 1)
            saveSnapshot.updateScale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
    }

    /** GeckoLib's private {@code isSuspectedCompletedRotation}, unchanged. */
    private static boolean isSuspectedCompletedRotation(float lastRotation) {
        float rotations = Mth.abs(lastRotation / (360f * Mth.DEG_TO_RAD));
        float partialRotation = 1 - (rotations - (int)rotations);

        return partialRotation == 1 || partialRotation < 0.026 * rotations;
    }

    // At rest: the ease would set the bone to lerp(t, rest, rest) = rest, and the saved state to the
    // same rest values, so nothing changes. (Only the "moved this frame" marks would, and those
    // are all cleared at the end of the step anyway.)

    private static boolean rotationAtRest(GeoBone bone, BoneSnapshot saved, BoneSnapshot rest) {
        return bone.getRotX() == rest.getRotX() && bone.getRotY() == rest.getRotY() && bone.getRotZ() == rest.getRotZ()
                && saved.getRotX() == rest.getRotX() && saved.getRotY() == rest.getRotY() && saved.getRotZ() == rest.getRotZ();
    }

    private static boolean positionAtRest(GeoBone bone, BoneSnapshot saved, BoneSnapshot rest) {
        return bone.getPosX() == rest.getOffsetX() && bone.getPosY() == rest.getOffsetY() && bone.getPosZ() == rest.getOffsetZ()
                && saved.getOffsetX() == rest.getOffsetX() && saved.getOffsetY() == rest.getOffsetY()
                && saved.getOffsetZ() == rest.getOffsetZ();
    }

    private static boolean scaleAtRest(GeoBone bone, BoneSnapshot saved, BoneSnapshot rest) {
        return bone.getScaleX() == rest.getScaleX() && bone.getScaleY() == rest.getScaleY() && bone.getScaleZ() == rest.getScaleZ()
                && saved.getScaleX() == rest.getScaleX() && saved.getScaleY() == rest.getScaleY()
                && saved.getScaleZ() == rest.getScaleZ();
    }

    /** {@code /villagerfps anim check}: what GeckoLib's ease would have set a rotation left at rest to. */
    private static void checkRotation(GeoBone bone, BoneSnapshot saved, BoneSnapshot rest,
                                      double animTime, double resetTickLength) {
        double percentageReset = resetTickLength == 0 ? 1
                : Math.min((animTime - saved.getLastResetRotationTick()) / resetTickLength, 1);
        double dx = (float) Mth.lerp(percentageReset, saved.getRotX(), rest.getRotX()) - bone.getRotX();
        double dy = (float) Mth.lerp(percentageReset, saved.getRotY(), rest.getRotY()) - bone.getRotY();
        double dz = (float) Mth.lerp(percentageReset, saved.getRotZ(), rest.getRotZ()) - bone.getRotZ();
        FastPose.checkedRest(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))));
    }

    /**
     * GeckoLib's {@code updateBoneSnapshots} (a saved state for every bone, copied from its rest
     * state the first time), plus the saved states in bone order, kept on the villager until the
     * bones or the villager's saved states change.
     */
    private static SavedStates savedSnapshots(NpcEntity npc, GeoBone[] bones, Map<String, BoneSnapshot> snapshots) {
        if (npc.fastPoseCache instanceof SavedStates kept && kept.bones == bones && kept.map == snapshots
                && snapshots.size() == kept.size
                && (bones.length == 0 || snapshots.get(bones[0].getName()) == kept.states[0]))
            return kept;

        BoneSnapshot[] states = new BoneSnapshot[bones.length];
        for (int i = 0; i < bones.length; i++) {
            BoneSnapshot state = snapshots.get(bones[i].getName());
            if (state == null) {
                state = BoneSnapshot.copy(bones[i].getInitialSnapshot());
                snapshots.put(bones[i].getName(), state);
            }
            states[i] = state;
        }
        SavedStates kept = new SavedStates(bones, snapshots, snapshots.size(), states, new boolean[bones.length]);
        npc.fastPoseCache = kept;
        return kept;
    }

    /**
     * One villager's saved bone states in the order of his rig's bones. {@code calm}: that state is at rest and nothing
     * just let go of it, so only a track can change it ({@link #savedAtRest}, found out at the end of each posing).
     */
    private static final class SavedStates {
        final GeoBone[] bones;
        final Map<String, BoneSnapshot> map;
        final int size;
        final BoneSnapshot[] states;
        final boolean[] calm;
        /** Every bone that is not one of {@link RigBones#loose} is calm; only a track can end that, and it loosens the bone. */
        boolean settled;

        SavedStates(GeoBone[] bones, Map<String, BoneSnapshot> map, int size, BoneSnapshot[] states, boolean[] calm) {
            this.bones = bones;
            this.map = map;
            this.size = size;
            this.states = states;
            this.calm = calm;
        }
    }
}
