package com.alex.test.animation;

import com.alex.test.DynamicVillages;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Client: the loops of the ways to lie in a bed ({@link VillagerAnimationState#bedLoopClip}, made by tools/bed), as far
 * as the game has them. A game without one of them (an older resource pack, or before the clips are packed) shows the
 * one old loop for it, so every way to lie then looks the same and nothing is asked of GeckoLib that it cannot find.
 *
 * <p>Also the moves around the bed that are played once ({@link VillagerAnimationState#bedMoveClip}: waking up lying
 * in the bed, the stretch standing beside it; getting ready beside the bed and hopping in; startled upright and lying
 * back down; the moments at home in the evening). A game without one of those gets null from {@link #move} and shows
 * what was there before the moves existed: one lying in its bed lies on as it slept (on its back if it only just lay
 * down), one standing just stands.
 *
 * <p>And the floor sleep with the legs out ({@link #floor}): three clips that are shown together or not at all. The
 * same for the awake seat by the campfire ({@link #camp}).
 */
public final class BedClips {

    public static final String FILE = "animations/bed.animation.json";
    /** Every clip of that file starts with this. */
    public static final String PREFIX = "bed_";
    /** Turning over, from one way to lie to another: the blend, in ticks. */
    public static final int TURN_TICKS = 20;
    /**
     * Waking up, from the sleeping loop into the wake move: the blend, in ticks. The server waits it out too. Also
     * the way back, for one that stirred and sleeps on. The step from the bed to the tile beside it has none at all.
     */
    public static final int WAKE_BLEND_TICKS = com.alex.test.village.brain.BedMoves.WAKE_BLEND;
    /** Startled upright, from the sleeping loop into the jolt: the blend, in ticks. The server waits it out too. */
    public static final int JOLT_BLEND_TICKS = com.alex.test.village.brain.BedMoves.JOLT_BLEND;
    /** Hopped into bed, from the tile beside it into the move played lying there: a cut, no blend at all. */
    public static final int IN_BLEND_TICKS = com.alex.test.village.brain.BedMoves.IN_BLEND;
    /**
     * From one move played lying in the bed into the next, where the two meet in a pose they share (startled upright,
     * then lying back down): the blend, in ticks (tools/bed/CONTRACT.md, 7).
     */
    public static final int JOIN_TICKS = com.alex.test.village.brain.BedMoves.JOIN;

    /**
     * The yawn on the walk to bed (bed plan round 7): torso, head and arms only, played once over the walk on the
     * gesture track and held on its last picture until that track lets go of it (village/brain/YawnWalk).
     */
    private static final RawAnimation YAWN = RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.YawnWalk.CLIP);
    /** Whether the loaded file has it. */
    private static boolean yawnThere;

    /**
     * Asleep sitting on a floor with the legs out (bed plan round 11): sitting down, the loop, getting up, for the
     * states SITDOWN, SLEEP_SITTING_DOWN and SITUP. The three join in one pose of their own, so they are shown only
     * when the loaded file has all three ({@link #floor}); else those states play the clips there were before.
     */
    private static final RawAnimation FLOOR_SITDOWN =
            RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.BedMoves.FLOOR_SITDOWN_CLIP);
    private static final RawAnimation FLOOR_SLEEP =
            RawAnimation.begin().thenLoop(com.alex.test.village.brain.BedMoves.FLOOR_SLEEP_CLIP);
    private static final RawAnimation FLOOR_SITUP =
            RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.BedMoves.FLOOR_SITUP_CLIP);
    /** Whether the loaded file has all three. */
    private static boolean floorThere;
    /** Into the floor sit-down from the stand, and into the get-up: the blend, in ticks. The server waits it out too. */
    public static final int FLOOR_BLEND_TICKS = com.alex.test.village.brain.BedMoves.FLOOR_BLEND;
    /** From the floor sit-down into the loop asleep, which starts in the pose the sit-down ends in: the blend, in ticks. */
    public static final int FLOOR_JOIN_TICKS = com.alex.test.village.brain.BedMoves.FLOOR_JOIN;

    /**
     * Awake by the campfire (bed plan round 11): sitting down, the loop sitting there, getting up, for the states
     * CAMP_SITDOWN, CAMP_SIT and CAMP_SITUP. The three join in the camp seat's own pose, so they are shown only when
     * the loaded file has all three ({@link #camp}); else those states play the sit-down and the get-up there were
     * before, with the eyes kept open (client/CampEyes).
     */
    private static final RawAnimation BY_FIRE_SITDOWN =
            RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.BedMoves.CAMP_SITDOWN_CLIP);
    private static final RawAnimation BY_FIRE_SIT =
            RawAnimation.begin().thenLoop(com.alex.test.village.brain.BedMoves.CAMP_SIT_CLIP);
    private static final RawAnimation BY_FIRE_SITUP =
            RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.BedMoves.CAMP_SITUP_CLIP);
    /** Whether the loaded file has all three. */
    private static boolean campThere;
    /** Into the camp sit-down from the stand, and into the get-up from the loop: the blend, in ticks. The server waits it out too. */
    public static final int CAMP_BLEND_TICKS = com.alex.test.village.brain.BedMoves.CAMP_BLEND;
    /** From the camp sit-down into the loop, which starts in the pose the sit-down ends in: the blend, in ticks. */
    public static final int CAMP_JOIN_TICKS = com.alex.test.village.brain.BedMoves.CAMP_JOIN;

    private static final ResourceLocation LOCATION = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, FILE);
    /** The Cleric's file, with the clips of those lying awake in a sick bed. */
    private static final ResourceLocation CARE = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "animations/cleric.animation.json");
    /** The loop there was before there were ways to lie (base_villager.animation.json). */
    private static final RawAnimation OLD_LOOP = RawAnimation.begin().thenLoop("sleep_lying_down");

    /** Each way's own loop, made once: a track looks first whether it is handed the very clip it plays. */
    private static final Map<VillagerAnimationState, RawAnimation> OWN = new EnumMap<>(VillagerAnimationState.class);
    private static final RawAnimation[] OWN_LOOPS;

    static {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            String clip = state.bedLoopClip();
            if (clip != null) OWN.put(state, RawAnimation.begin().thenLoop(clip));
        }
        OWN_LOOPS = OWN.values().toArray(new RawAnimation[0]);
    }

    /** Each move that is played once and held on its last picture, made once as the loops are. */
    private static final Map<VillagerAnimationState, RawAnimation> MOVES = new EnumMap<>(VillagerAnimationState.class);

    static {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            String clip = state.bedMoveClip();
            // Awake in a sick bed: the Cleric's file has those.
            if (state.isPatientInBed()) clip = state.name().toLowerCase(java.util.Locale.ROOT);
            if (clip != null) MOVES.put(state, RawAnimation.begin().thenPlayAndHold(clip));
        }
    }

    /** The other ways of a move over the bed's edge ({@link com.alex.test.village.brain.BedWays}), by way and state; {@link #waysThere} has those the loaded file has. */
    private static final Map<com.alex.test.village.brain.BedWays.Way, Map<VillagerAnimationState, RawAnimation>> WAYS =
            new EnumMap<>(com.alex.test.village.brain.BedWays.Way.class);
    private static final Set<RawAnimation> WAY_CLIPS = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static final Set<RawAnimation> WAYS_THERE = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    static {
        Map<String, Integer> known = com.alex.test.village.brain.BedMoves.clipTicks();
        for (var way : com.alex.test.village.brain.BedWays.Way.values()) {
            if (way == com.alex.test.village.brain.BedWays.Way.PLAIN) continue;
            Map<VillagerAnimationState, RawAnimation> clips = new EnumMap<>(VillagerAnimationState.class);
            for (VillagerAnimationState state : VillagerAnimationState.values()) {
                if (state.bedEdge() == null || !known.containsKey(way.clip(state.bedMoveClip()))) continue;
                RawAnimation clip = RawAnimation.begin().thenPlayAndHold(way.clip(state.bedMoveClip()));
                clips.put(state, clip);
                WAY_CLIPS.add(clip);
            }
            WAYS.put(way, clips);
        }
    }

    /** The other way of a guard's moves with its armor, shield and sword ({@link #otherClip}); {@link #WAYS_THERE} has those the loaded file has. */
    private static final Map<VillagerAnimationState, RawAnimation> ARMOR_OTHER = new EnumMap<>(VillagerAnimationState.class);

    static {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isBedsideMove()) continue;
            RawAnimation clip = RawAnimation.begin().thenPlayAndHold(otherClip(state));
            ARMOR_OTHER.put(state, clip);
            WAY_CLIPS.add(clip);
        }
    }

    private static String otherClip(VillagerAnimationState state) {
        return state.gearKind() != null ? com.alex.test.village.brain.BedsideGear.otherClip(state.gearKind(), state.putsGearDown())
                : com.alex.test.village.brain.ArmorDressing.otherClip(state.armorPiece(), state.takesArmorOff());
    }

    /** Lying back for one that dropped into bed (BedWays.Way.DROPS), and whether the loaded file has it. */
    private static final RawAnimation FLOP = RawAnimation.begin().thenPlayAndHold(com.alex.test.village.brain.BedMoves.FLOP_CLIP);
    private static boolean flopThere;

    /** The ways to lie whose own loop the loaded file has, and the moves whose clip it has. */
    private static final Set<VillagerAnimationState> THERE = EnumSet.noneOf(VillagerAnimationState.class);
    /** What {@link #THERE} was read from: GeckoLib makes a new map of its files at every resource reload. */
    @Nullable private static Object from;

    private BedClips() {}

    /**
     * The loop to show for somebody asleep in a bed; null for a state that is not one of the ways to lie. Asked every
     * frame for every villager drawn: the file is looked into only once per resource load.
     */
    @Nullable
    public static RawAnimation loop(VillagerAnimationState state) {
        RawAnimation own = OWN.get(state);
        if (own == null) return null;
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) read(files);
        return THERE.contains(state) ? own : OLD_LOOP;
    }

    /** Whether a track's clip is one {@link #loop} gives out: its sleeper lay in bed last frame. */
    public static boolean isLoop(@Nullable RawAnimation clip) {
        if (clip == null) return false;
        if (clip == OLD_LOOP) return true;
        for (RawAnimation own : OWN_LOOPS) if (own == clip) return true;
        return false;
    }

    /**
     * The move of a state that is played once around the bed, held on its last picture: one played lying in the bed
     * ({@link VillagerAnimationState#isBedLyingMove}: waking up, hopping in, startled upright, lying back down), one
     * played standing ({@link VillagerAnimationState#isBedStandingMove}: the stretch beside the bed, getting ready
     * for bed, a moment at home). Null for any other state,
     * and null while the loaded file lacks the clip: the caller then shows what there was before (see the class
     * note) and GeckoLib is never asked for a clip it cannot find. Asked every frame, as {@link #loop} is.
     */
    @Nullable
    public static RawAnimation move(VillagerAnimationState state) {
        RawAnimation own = MOVES.get(state);
        if (own == null) return null;
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) read(files);
        return THERE.contains(state) ? own : null;
    }

    /** {@link #move}, done this way. A file without that way's clip: the plain one. */
    @Nullable
    public static RawAnimation move(VillagerAnimationState state, com.alex.test.village.brain.BedWays.Way way) {
        RawAnimation plain = move(state);
        Map<VillagerAnimationState, RawAnimation> clips = WAYS.get(way);
        RawAnimation own = clips == null ? null : clips.get(state);
        return own != null && WAYS_THERE.contains(own) ? own : plain;
    }

    /** A piece of armor off or on, shield and sword put down or taken up; {@code other}: the other way of it. A file without that one: the first. Null as {@link #move}. */
    @Nullable
    public static RawAnimation armor(VillagerAnimationState state, boolean other) {
        RawAnimation plain = move(state);
        RawAnimation own = other ? ARMOR_OTHER.get(state) : null;
        return own != null && WAYS_THERE.contains(own) ? own : plain;
    }

    /** Lying back from sitting in the bed; {@code drops}: it dropped into bed tonight and falls back the same way. Null as {@link #move}. */
    @Nullable
    public static RawAnimation lieBack(boolean drops) {
        RawAnimation plain = move(VillagerAnimationState.BED_LIE_BACK);
        return drops && flopThere ? FLOP : plain;
    }

    /** Whether a track's clip is one {@link #move} or {@link #lieBack} gives out: a move around the bed was on it last frame. */
    public static boolean isMove(@Nullable RawAnimation clip) {
        if (clip == null) return false;
        if (clip == FLOP || WAY_CLIPS.contains(clip)) return true;
        for (RawAnimation own : MOVES.values()) if (own == clip) return true;
        return false;
    }

    /**
     * Whether a track's clip is a move that ends lying flat on the back with the eyes shut, as a sleeper lies (hopped
     * into bed, lain back down after a fright, a patient awake in a sick bed): tonight's way to lie follows it as a turn-over, over
     * {@link #TURN_TICKS}. A wake move does not: one that stirred and sleeps on eases back faster.
     */
    public static boolean endsLying(@Nullable RawAnimation clip) {
        return clip != null && (clip == FLOP || clip == MOVES.get(VillagerAnimationState.BED_IN)
                || clip == MOVES.get(VillagerAnimationState.BED_LIE_BACK) || clip == MOVES.get(VillagerAnimationState.BED_KID_DREAM)
                || isPatient(clip));
    }

    /** Whether a track's clip is one of somebody awake in a sick bed. */
    public static boolean isPatient(@Nullable RawAnimation clip) {
        if (clip != null) for (var own : MOVES.entrySet()) if (own.getValue() == clip) return own.getKey().isPatientInBed();
        return false;
    }

    /**
     * The yawn over the walk; null while the loaded file lacks the clip: then nobody yawns on the way to bed and
     * GeckoLib is never asked for it. Asked every frame of a yawn, as {@link #move} is.
     */
    @Nullable
    public static RawAnimation yawn() {
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) read(files);
        return yawnThere ? YAWN : null;
    }

    /** Whether a track's clip is the yawn {@link #yawn} gives out. */
    public static boolean isYawn(@Nullable RawAnimation clip) {
        return clip == YAWN;
    }

    /**
     * The new clip of a state of the floor sleep with the legs out: SITDOWN the sit-down (held on its last picture),
     * SLEEP_SITTING_DOWN the loop, SITUP the get-up (held). Null for any other state, and null for all three while
     * the loaded file lacks even one of them: the caller then plays the clips there were before, all three, never a
     * mix. Asked every frame, as {@link #loop} is.
     */
    @Nullable
    public static RawAnimation floor(VillagerAnimationState state) {
        RawAnimation own = switch (state) {
            case SITDOWN -> FLOOR_SITDOWN;
            case SLEEP_SITTING_DOWN -> FLOOR_SLEEP;
            case SITUP -> FLOOR_SITUP;
            default -> null;
        };
        if (own == null) return null;
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) read(files);
        return floorThere ? own : null;
    }

    /** Whether a track's clip is the floor sit-down {@link #floor} gives out: the loop asleep then joins it in a shared pose. */
    public static boolean isFloorSitdown(@Nullable RawAnimation clip) {
        return clip == FLOOR_SITDOWN;
    }

    /**
     * The new clip of a state of the awake seat by the campfire: CAMP_SITDOWN the sit-down (held on its last
     * picture), CAMP_SIT the loop, CAMP_SITUP the get-up (held). Null for any other state, and null for all three
     * while the loaded file lacks even one of them: the caller then plays the sit-down and the get-up there were
     * before, never a mix. Asked every frame, as {@link #loop} is.
     */
    @Nullable
    public static RawAnimation camp(VillagerAnimationState state) {
        RawAnimation own = switch (state) {
            case CAMP_SITDOWN -> BY_FIRE_SITDOWN;
            case CAMP_SIT -> BY_FIRE_SIT;
            case CAMP_SITUP -> BY_FIRE_SITUP;
            default -> null;
        };
        if (own == null) return null;
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) read(files);
        return campThere ? own : null;
    }

    /** Whether a track's clip is the camp sit-down {@link #camp} gives out: the loop then joins it in a shared pose. */
    public static boolean isCampSitdown(@Nullable RawAnimation clip) {
        return clip == BY_FIRE_SITDOWN;
    }

    private static void read(@Nullable Map<ResourceLocation, BakedAnimations> files) {
        THERE.clear();
        WAYS_THERE.clear();
        yawnThere = false;
        flopThere = false;
        floorThere = false;
        campThere = false;
        from = files;
        BakedAnimations care = files == null ? null : files.get(CARE);
        if (care != null) for (VillagerAnimationState state : MOVES.keySet()) {
            if (state.isPatientInBed() && care.getAnimation(state.name().toLowerCase(java.util.Locale.ROOT)) != null) THERE.add(state);
        }
        BakedAnimations baked = files == null ? null : files.get(LOCATION);
        if (baked == null) return;
        yawnThere = baked.getAnimation(com.alex.test.village.brain.YawnWalk.CLIP) != null;
        flopThere = baked.getAnimation(com.alex.test.village.brain.BedMoves.FLOP_CLIP) != null;
        floorThere = baked.getAnimation(com.alex.test.village.brain.BedMoves.FLOOR_SITDOWN_CLIP) != null
                && baked.getAnimation(com.alex.test.village.brain.BedMoves.FLOOR_SLEEP_CLIP) != null
                && baked.getAnimation(com.alex.test.village.brain.BedMoves.FLOOR_SITUP_CLIP) != null;
        campThere = baked.getAnimation(com.alex.test.village.brain.BedMoves.CAMP_SITDOWN_CLIP) != null
                && baked.getAnimation(com.alex.test.village.brain.BedMoves.CAMP_SIT_CLIP) != null
                && baked.getAnimation(com.alex.test.village.brain.BedMoves.CAMP_SITUP_CLIP) != null;
        for (VillagerAnimationState state : OWN.keySet()) {
            if (baked.getAnimation(state.bedLoopClip()) != null) THERE.add(state);
        }
        for (VillagerAnimationState state : MOVES.keySet()) {
            if (!state.isPatientInBed() && baked.getAnimation(state.bedMoveClip()) != null) THERE.add(state);
        }
        WAYS.forEach((way, clips) -> clips.forEach((state, clip) -> {
            if (baked.getAnimation(way.clip(state.bedMoveClip())) != null) WAYS_THERE.add(clip);
        }));
        ARMOR_OTHER.forEach((state, clip) -> {
            if (baked.getAnimation(otherClip(state)) != null) WAYS_THERE.add(clip);
        });
    }
}
