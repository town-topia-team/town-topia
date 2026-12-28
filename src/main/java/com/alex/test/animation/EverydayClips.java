package com.alex.test.animation;

import com.alex.test.DynamicVillages;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Client: the moves everybody shares (standing, sitting, small moments, eating), made by tools/everyday, as far as the
 * loaded file has them. A clip it lacks (an older resource pack) is null here, and the caller shows what was there before.
 */
public final class EverydayClips {

    public static final String FILE = "animations/everyday.animation.json";
    /** The seated twin of a clip that exists both ways. */
    public static final String SEATED = "_sit";
    /** Looking at a building: nods up along it, or a step back to see it whole ({@code AdmireTownActivity}). */
    public static final String ADMIRE_NOD = "admire_nod", ADMIRE_BACK = "admire_back";
    /** The plain ways onto a chair and off it again; all of them: {@link ChairWay}. */
    public static final String CHAIR_DOWN = "chair_down", CHAIR_UP = "chair_up";

    /** Whether a clip is one of those that begin on the feet beside a chair. */
    public static boolean sitsDown(String clip) {
        return clip.startsWith(CHAIR_DOWN) || clip.startsWith("chair_kid_down");
    }

    private static final ResourceLocation LOCATION = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, FILE);

    /** Every clip asked for so far; the same object each time, or GeckoLib starts it anew. */
    private static final Map<String, RawAnimation> LOOPS = new HashMap<>(), ONCE = new HashMap<>();
    /** The names in the loaded file, looked up once per resource load. */
    private static final Set<String> THERE = new HashSet<>();
    @Nullable private static Object from;

    private EverydayClips() {}

    /** Whether a clip of this name is one of this file's ({@code stand_from_chair} is an old one of base_villager's). */
    public static boolean isName(String clip) {
        if (clip.equals("stand_from_chair")) return false;
        for (String begins : BEGINS) if (clip.startsWith(begins)) return true;
        return false;
    }

    private static final String[] BEGINS = {"stand_", "moment_", "sit_", "eat_", "admire_", "chair_", "notice_", "rain_",
            "thunder_", "won_", "mourn_", "seat_", "morning_", "night_", "home_", "story_"};

    /** That clip played over and over, or null when the file lacks it. */
    @Nullable
    public static RawAnimation loop(String clip) {
        return has(clip) ? LOOPS.computeIfAbsent(clip, name -> RawAnimation.begin().thenLoop(name)) : null;
    }

    /** That clip played once and held on its last picture, or null when the file lacks it. */
    @Nullable
    public static RawAnimation once(String clip) {
        return has(clip) ? ONCE.computeIfAbsent(clip, name -> RawAnimation.begin().thenPlayAndHold(name)) : null;
    }

    /** The way this food is eaten, on a chair or standing. */
    @Nullable
    public static RawAnimation eat(EatStyle style, boolean seated) {
        return once(seated ? style.clip + SEATED : style.clip);
    }

    private static boolean has(String clip) {
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) {
            from = files;
            THERE.clear();
            BakedAnimations file = files == null ? null : files.get(LOCATION);
            if (file != null) THERE.addAll(file.animations().keySet());
        }
        return THERE.contains(clip);
    }
}
