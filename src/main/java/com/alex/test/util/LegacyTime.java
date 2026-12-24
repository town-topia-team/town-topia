package com.alex.test.util;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.ClockAdjustment;

/**
 * 1.21.1's day time on 26.1's world clocks. 1.21.1 had one day time for the whole server (the overworld's, which
 * {@code getDayTime} read everywhere); 26.3 keeps it as the overworld clock's total ticks, which
 * {@code Level.getOverworldClockTime} reads. These write and predict that same number.
 */
public final class LegacyTime {
    private LegacyTime() {
    }

    public static Optional<? extends Holder<WorldClock>> overworldClock(Level level) {
        return level.registryAccess().get(WorldClocks.OVERWORLD);
    }

    /** 1.21.1 {@code ServerLevel.setDayTime(time)}: the overworld clock, shared by every dimension. */
    public static void setDayTime(ServerLevel level, long time) {
        overworldClock(level).ifPresent(clock -> level.getServer().clockManager().setTotalTicks((Holder<WorldClock>) clock, time));
    }

    /**
     * 1.21.1 {@code SleepFinishedTimeEvent.getNewTime()}: the overworld day time the night skip is about to set.
     * 26.3's event holds an adjustment instead; this works out where it lands, the way
     * {@code ServerClockManager} applies it (a marker that is already reached leaves the clock where it is).
     */
    public static long timeAfter(ServerLevel level, ClockAdjustment adjustment) {
        long now = level.getOverworldClockTime();
        if (adjustment instanceof ClockAdjustment.Absolute absolute) {
            return absolute.ticks();
        }
        if (adjustment instanceof ClockAdjustment.Relative relative) {
            return now + relative.ticks();
        }
        if (adjustment instanceof ClockAdjustment.Marker marker) {
            ClockTimeMarker found = marker(level, marker.marker());
            if (found == null || found.occursAt(now)) return now;
            return found.resolveTimeToMoveTo(now);
        }
        return now;
    }

    /** The overworld clock's marker of that id, from the timelines (as {@code ServerClockManager.init} reads them). */
    private static ClockTimeMarker marker(ServerLevel level, ResourceKey<ClockTimeMarker> id) {
        Optional<? extends Holder<WorldClock>> clock = overworldClock(level);
        if (clock.isEmpty()) return null;
        ClockTimeMarker[] found = new ClockTimeMarker[1];
        level.registryAccess().lookupOrThrow(Registries.TIMELINE).listElements().forEach(timeline ->
                timeline.value().registerTimeMarkers((key, timeMarker) -> {
                    if (key.equals(id) && timeMarker.clock().is(clock.get())) found[0] = timeMarker;
                }));
        return found[0];
    }
}
