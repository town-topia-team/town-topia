package com.alex.test.api;

import com.alex.test.entity.NpcEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.RawAnimation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Villager clips of an add-on's own. TownTopia's moves are the {@link com.alex.test.animation.VillagerAnimationState}
 * enum and the animation files it ships; an add-on adds its files and moves here, once, at start-up (in its mod's
 * constructor or {@code FMLCommonSetupEvent}, on both sides: the server plays them, the client draws them).
 *
 * <pre>{@code
 * // At start-up. The file is assets/mymod/animations/beekeeper.animation.json (GeckoLib reads that folder).
 * VillagerAnimations.addFile(ResourceLocation.fromNamespaceAndPath("mymod", "animations/beekeeper.animation.json"));
 * static final VillagerAnimations.State SMOKE = VillagerAnimations.register(
 *         ResourceLocation.fromNamespaceAndPath("mymod", "smoke_hive"), "beekeeper_smoke", true, 0);
 * static final VillagerAnimations.State LIFT = VillagerAnimations.register(
 *         ResourceLocation.fromNamespaceAndPath("mymod", "lift_frame"), "beekeeper_lift", false, 48);
 *
 * // Server side, in the job's work code.
 * VillagerAnimations.play(npc, LIFT, 1f);   // plays once, back to standing after 48 ticks
 * VillagerAnimations.play(npc, SMOKE, 1f);  // loops until something else plays
 * VillagerAnimations.stop(npc);
 * }</pre>
 *
 * <p>A clip plays on the work track ({@code chop_controller}), over the walk and standing loop, like TownTopia's own work
 * clips: it wins on the bones it keys and the walk shows on the rest. Each {@link #play} starts it again from frame zero.
 * Anything TownTopia plays on the villager (a gesture, eating, a fight) replaces it. While it plays,
 * {@link NpcEntity#getAnimation} reads {@code IDLE}, so TownTopia's own code treats the villager as standing about.
 *
 * <p>Not covered: held props, sounds and effects timed to a clip's frames. Whatever is in the villager's hands is drawn
 * as usual (set it with {@code setItemInHand}); time sounds and effects in the add-on's own server code from when it
 * called {@link #play}.
 *
 * <p>Ids: each move's synced id comes from its key alone ({@link #idOf}), so the server and the client give it the same
 * number with no packet, whatever else each side has registered. A client that does not have the move draws the villager
 * standing, as for any id it does not know.
 */
public final class VillagerAnimations {

    /** Ids of registered moves start here, far above the enum's. */
    public static final int FIRST_ID = 1 << 16;

    /**
     * One registered move.
     *
     * @param key   the add-on's own name for it
     * @param clip  the animation's name in the add-on's animation file
     * @param loop  true: loops until something else plays; false: plays once and holds the last frame
     * @param ticks how long it lasts before the villager goes back to standing; 0 for until something else plays
     * @param id    the number synced to clients ({@link #idOf})
     */
    public record State(ResourceLocation key, String clip, boolean loop, int ticks, int id, RawAnimation animation) {}

    private static final List<ResourceLocation> FILES = new CopyOnWriteArrayList<>();
    private static final Map<ResourceLocation, State> BY_KEY = new ConcurrentHashMap<>();
    private static final Map<Integer, State> BY_ID = new ConcurrentHashMap<>();

    private VillagerAnimations() {}

    /**
     * Adds an animation file the villager model looks in after TownTopia's own: a clip name TownTopia's files have
     * already is played from TownTopia's, so give the clips names of the add-on's own.
     */
    public static void addFile(ResourceLocation file) {
        if (file != null && !FILES.contains(file)) FILES.add(file);
    }

    /**
     * Registers a move: {@code clip} in one of the files added with {@link #addFile}.
     *
     * @throws IllegalStateException when the key is registered already, or another key happens to get the same id
     */
    public static synchronized State register(ResourceLocation key, String clip, boolean loop, int ticks) {
        if (BY_KEY.containsKey(key)) throw new IllegalStateException("Villager animation " + key + " is registered already");
        int id = idOf(key);
        State clash = BY_ID.get(id);
        if (clash != null)
            throw new IllegalStateException("Villager animations " + key + " and " + clash.key() + " get the same id; rename one");
        RawAnimation animation = loop ? RawAnimation.begin().thenLoop(clip) : RawAnimation.begin().thenPlayAndHold(clip);
        State state = new State(key, clip, loop, Math.max(0, ticks), id, animation);
        BY_KEY.put(key, state);
        BY_ID.put(id, state);
        return state;
    }

    /** The move registered under this key, or null. */
    @Nullable
    public static State get(ResourceLocation key) {
        return BY_KEY.get(key);
    }

    /**
     * Server side: plays the move on the villager at {@code speed} (1 as made, 0.25 to 3). Does nothing on the client,
     * or while the villager is showing a job's moves in the Mayor's preview.
     */
    public static void play(NpcEntity npc, State state, float speed) {
        if (npc != null && state != null) npc.playRegisteredAnimation(state, speed);
    }

    /** Server side: ends a registered move the villager is playing, back to standing. */
    public static void stop(NpcEntity npc) {
        if (npc != null && !npc.level().isClientSide && playing(npc) != null)
            npc.setAnimation(com.alex.test.animation.VillagerAnimationState.IDLE);
    }

    /** The registered move the villager is playing now (either side), or null for one of TownTopia's own. */
    @Nullable
    public static State playing(NpcEntity npc) {
        return npc == null ? null : npc.registeredAnimation();
    }

    /** The synced id of a key: from its name alone, so it is the same on every side and in every game. */
    public static int idOf(ResourceLocation key) {
        return FIRST_ID + Math.floorMod(key.toString().hashCode(), Integer.MAX_VALUE - FIRST_ID);
    }

    /** The move with this synced id, or null (every id of TownTopia's own). */
    @Nullable
    public static State byId(int id) {
        return id < FIRST_ID || BY_ID.isEmpty() ? null : BY_ID.get(id);
    }

    /** The files added with {@link #addFile}, in the order added. */
    public static List<ResourceLocation> files() {
        return FILES;
    }
}
