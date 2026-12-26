package com.alex.test.animation;

import com.alex.test.DynamicVillages;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Client: the villagers' own walks ({@link WalkStyle}) as far as the loaded file has them; a missing one is today's walk. */
public final class WalkClips {

    private static final ResourceLocation LOCATION = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, WalkStyle.FILE);
    /** The same object each time, or GeckoLib starts the clip anew. */
    private static final RawAnimation[] LOOPS = new RawAnimation[WalkStyle.values().length];
    private static final Set<WalkStyle> THERE = EnumSet.noneOf(WalkStyle.class);
    @Nullable private static Object from;

    private WalkClips() {}

    /** {@code style}, or the plain one while its clip is not loaded. */
    public static WalkStyle shown(WalkStyle style) {
        if (style == WalkStyle.PLAIN) return style;
        Map<ResourceLocation, BakedAnimations> files = GeckoLibCache.getBakedAnimations();
        if (files != from) {
            from = files;
            THERE.clear();
            BakedAnimations file = files == null ? null : files.get(LOCATION);
            if (file != null) for (WalkStyle s : WalkStyle.values()) if (file.animations().containsKey(s.clip)) THERE.add(s);
        }
        return THERE.contains(style) ? style : WalkStyle.PLAIN;
    }

    public static RawAnimation loop(WalkStyle style) {
        RawAnimation loop = LOOPS[style.ordinal()];
        return loop != null ? loop : (LOOPS[style.ordinal()] = RawAnimation.begin().thenLoop(style.clip));
    }
}
