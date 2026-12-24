package com.alex.test.util;

import net.minecraft.server.level.ServerLevel;

/**
 * Day time as 1.21.1 kept it. On 26.3 this mapped the mod's day time onto 26.1's world clocks; 1.21.11 still has one
 * day time per level, so it only keeps the one call the ports share.
 */
public final class LegacyTime {
    private LegacyTime() {
    }

    /** 1.21.1 {@code /time set}: every dimension gets the time, as the command's loop over levels did. */
    public static void setDayTime(ServerLevel level, long time) {
        for (ServerLevel each : level.getServer().getAllLevels()) {
            each.setDayTime(time);
        }
    }
}
