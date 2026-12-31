package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which Lumberjack has a golem along to carry a trunk for him. While it is there he fells up to twice his usual load before he goes home; the logs
 * themselves stay in his pack. Never saved: with the golem gone, he goes home as he always did.
 */
public final class GolemLogs {

    /** He only takes more with room in his pack for it. */
    public static final int FREE_SLOTS = 3;
    /** The golem says every tick that it is still there. */
    private static final int STILL_THERE = 60;

    /** @param there near enough to carry for him, not still on its way */
    private record Help(UUID golem, VillageManager village, long at, boolean there) {}

    private static final ConcurrentHashMap<UUID, Help> HELPED = new ConcurrentHashMap<>();

    private GolemLogs() {}

    static void helps(UUID lumberjack, UUID golem, VillageManager village, long now, boolean there) {
        HELPED.put(lumberjack, new Help(golem, village, now, there));
    }

    static void noMore(@Nullable UUID lumberjack, UUID golem) {
        if (lumberjack != null) HELPED.computeIfPresent(lumberjack, (who, help) -> help.golem.equals(golem) ? null : help);
    }

    /** Whether another golem of the village is out with a Lumberjack: one at a time. */
    static boolean isOneOut(VillageManager village, long now) {
        HELPED.values().removeIf(help -> !isNow(help, now));
        return HELPED.values().stream().anyMatch(help -> help.village == village);
    }

    private static boolean isNow(Help help, long now) {
        return now >= help.at && now - help.at <= STILL_THERE;
    }

    /** Whether a golem is with him, or on its way to him, to carry his logs. */
    public static boolean isHelped(UUID lumberjack, long now) {
        Help help = HELPED.get(lumberjack);
        return help != null && isNow(help, now);
    }

    /** How many logs he carries before he goes to the storage, {@code usual} without a golem beside him. */
    public static int carryLimit(UUID lumberjack, int usual, int freeSlots, long now) {
        Help help = HELPED.get(lumberjack);
        return WalkFeel.golemLogs && help != null && help.there && isNow(help, now) && freeSlots >= FREE_SLOTS ? usual * 2 : usual;
    }

    public static void clear() {
        HELPED.clear();
    }
}
