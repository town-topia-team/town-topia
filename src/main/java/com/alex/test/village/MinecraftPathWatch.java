package com.alex.test.village;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;

import java.util.Map;
import java.util.TreeMap;

/**
 * Everything of ours is to walk by our own maps (docs/features/walking/2026-12-30-own-pathfinding-everywhere.plan.md). This
 * counts, in Minecraft's path search itself, every search one of our bodies still asks for, so no place can be forgotten:
 * once a minute a {@code [MinecraftPath]} line, nothing at all while there are none. With {@code -Dtowntopia.pathwatch=true}
 * it says from where in our code (a walk through the stack, too dear for every game). Server thread only.
 */
public final class MinecraftPathWatch {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long LINE_TICKS = 1200;
    private static final boolean SAYS_WHERE = Boolean.getBoolean("towntopia.pathwatch");
    private static final StackWalker STACK = StackWalker.getInstance();
    private static final String OURS = "com.alex.test.";

    private static final Map<String, Integer> COUNTS = new TreeMap<>(), ALL = new TreeMap<>();
    private static long windowStart = Long.MIN_VALUE, total;

    private MinecraftPathWatch() {}

    public static void searched(Mob mob) {
        // Minecraft's own animals and monsters walk as Minecraft has them walk; golems of a village are ours by their navigation.
        if (!mob.getClass().getName().startsWith(OURS) && !mob.getNavigation().getClass().getName().startsWith(OURS)) return;
        long now = mob.level().getGameTime();
        if (COUNTS.isEmpty() || now < windowStart) windowStart = now;
        String who = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
        if (SAYS_WHERE) {
            who += "@" + where();
            ALL.merge(who, 1, Integer::sum);
        }
        COUNTS.merge(who, 1, Integer::sum);
        total++;
        if (now - windowStart < LINE_TICKS) return;
        LOGGER.info("[MinecraftPath] searches of Minecraft for bodies of ours in the last {} s: {}", (now - windowStart) / 20, COUNTS);
        COUNTS.clear();
    }

    /** How many since the game started, for a test. */
    public static long total() {
        return total;
    }

    /** All of them and from where, for a test; empty without {@code towntopia.pathwatch}. */
    public static String all() {
        return ALL.toString();
    }

    private static String where() {
        return STACK.walk(frames -> frames.filter(f -> f.getClassName().startsWith(OURS) && !f.getClassName().contains("PathWatch"))
                .filter(f -> !f.getClassName().endsWith("RaidLegs") && !f.getClassName().endsWith("Navigation")).findFirst()
                .map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber())
                .orElse("a goal of Minecraft"));
    }
}
