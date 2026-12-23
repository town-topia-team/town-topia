package com.alex.test.animation;

import com.alex.test.DynamicVillages;
import com.alex.test.village.brain.LibraryMoves;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/** Client: the clips of a reader's moves ({@link LibraryMoves}, tools/library), standing and on a chair, as far as the file has them. */
public final class LibraryClips {

    public static final String FILE = "animations/library.animation.json";
    private static final ResourceLocation LOCATION = new ResourceLocation(DynamicVillages.MODID, FILE);

    private static final Map<VillagerAnimationState, RawAnimation> STANDING = new EnumMap<>(VillagerAnimationState.class);
    private static final Map<VillagerAnimationState, RawAnimation> SEATED = new EnumMap<>(VillagerAnimationState.class);
    /** The loaded file the two maps are from; a resource reload brings another. */
    @Nullable private static BakedAnimations from;

    private LibraryClips() {}

    /** The clip for a move or for READ, or null while the file lacks it: then it just stands or sits. */
    @Nullable
    public static RawAnimation clip(VillagerAnimationState state, boolean seated) {
        if (!state.isLibraryMove() && state != VillagerAnimationState.READ) return null;
        var cache = GeckoLibCache.getBakedAnimations();
        BakedAnimations baked = cache == null ? null : cache.get(LOCATION);
        if (baked != from) read(baked);
        return (seated ? SEATED : STANDING).get(LibraryMoves.shown(state));
    }

    private static void read(@Nullable BakedAnimations baked) {
        STANDING.clear();
        SEATED.clear();
        from = baked;
        if (baked == null) return;
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isLibraryMove()) continue;
            if (LibraryMoves.hasStanding(state)) put(baked, STANDING, state, LibraryMoves.clip(state, false));
            if (LibraryMoves.hasSeated(state)) put(baked, SEATED, state, LibraryMoves.clip(state, true));
        }
    }

    private static void put(BakedAnimations baked, Map<VillagerAnimationState, RawAnimation> into, VillagerAnimationState state, String clip) {
        Animation read = baked.getAnimation(clip);
        if (read == null || !hasClock(read, state)) return;
        into.put(state, state.isLibraryLoop() ? RawAnimation.begin().thenLoop(clip) : RawAnimation.begin().thenPlayAndHold(clip));
    }

    /**
     * Whether the clip moves the clock the book goes by ({@code pick_item_r}, z = the state's id x 10). One that does not is
     * left out like one that is missing: the arms would move on while the book hangs in its first picture.
     */
    private static boolean hasClock(Animation clip, VillagerAnimationState state) {
        for (BoneAnimation bone : clip.boneAnimations()) {
            if (!bone.boneName().equals("pick_item_r")) continue;
            var mark = bone.positionKeyFrames().zKeyframes();
            return !mark.isEmpty() && Math.abs(mark.get(mark.size() - 1).endValue().get() - state.getId() * 10) < 0.01;
        }
        return false;
    }
}
