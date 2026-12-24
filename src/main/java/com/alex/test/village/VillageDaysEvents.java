package com.alex.test.village;

import com.alex.test.util.LegacyTime;

import net.minecraft.world.level.saveddata.SavedDataType;

import com.alex.test.util.LegacySavedData;

import com.alex.test.DynamicVillages;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Runs the {@link VillageDays} calendar: loads it with the overworld, shows it
 * the clock at the start of every overworld tick (before villagers and
 * villages read the day), saves it with the world, and treats a night skipped
 * by turning the clock back like a night slept through.
 */
public final class VillageDaysEvents {
    private VillageDaysEvents() {}

    /** The overworld clock at the start of the last tick, for 26.3's forward {@code /time set} (see {@link #onLevelTick}). */
    private static long lastClock = -1L;

    /** First, so villages loading with the overworld already read village days. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Data data = Data.get(level);
        VillageDays.install(data.days);
        data.days.observe(level.getOverworldClockTime(), level.getGameTime());
        if (data.days.takeDirty()) data.setDirty();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            VillageDays.reset();
            lastClock = -1L;
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        VillageDays.reset();
        lastClock = -1L;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelTick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Data data = Data.get(level);
        if (VillageDays.current() != data.days) VillageDays.install(data.days);
        long now = level.getOverworldClockTime();
        long playedToday = data.days.ticksIntoToday(level.getGameTime());
        long skipped = data.days.observe(now, level.getGameTime());
        if (skipped == VillageDays.NO_SKIP) skipped = forwardSkip(level, lastClock, now, playedToday);
        lastClock = now;
        if (data.days.takeDirty()) data.setDirty();
        if (skipped == VillageDays.NO_SKIP || DynamicVillages.isServerStopping()) return;
        DynamicVillages.LOGGER.info("[VillageDays] Clock set to morning: village day {} begins "
                        + "(night of {} ticks skipped, treated like sleeping).",
                data.days.day(level.getOverworldClockTime()), skipped);
        VillageSleepEvents.nightSkipped(level, skipped, level.getOverworldClockTime());
    }

    /**
     * 1.21.1's {@code /time set day} (or noon) turned the clock back, which {@link VillageDays#observe} reads as a
     * skipped night. 26.1 made those commands move the clock on to the next such time instead, so from the evening
     * or night it now jumps ahead to the morning: taken as the same skipped night, with the same minute of play
     * that day first. A sleep lands on the wake-up time, not on these, and is counted by VillageSleepEvents.
     */
    private static long forwardSkip(ServerLevel level, long before, long now, long playedToday) {
        if (before < 0 || now - before <= 1) return VillageDays.NO_SKIP;
        long previousClock = Math.floorMod(before, VillageDays.DAY_TICKS);
        long clock = Math.floorMod(now, VillageDays.DAY_TICKS);
        if (previousClock < VillageDays.EVENING_CLOCK || clock >= VillageDays.EVENING_CLOCK
                || now - before >= VillageDays.DAY_TICKS || playedToday < VillageDays.NIGHT_SKIP_MIN_PLAY) {
            return VillageDays.NO_SKIP;
        }
        var clockHolder = LegacyTime.overworldClock(level).orElse(null);
        if (clockHolder == null) return VillageDays.NO_SKIP;
        var clocks = level.getServer().clockManager();
        @SuppressWarnings("unchecked")
        var holder = (net.minecraft.core.Holder<net.minecraft.world.clock.WorldClock>) clockHolder;
        if (!clocks.isAtTimeMarker(holder, net.minecraft.world.clock.ClockTimeMarkers.DAY)
                && !clocks.isAtTimeMarker(holder, net.minecraft.world.clock.ClockTimeMarkers.NOON)) {
            return VillageDays.NO_SKIP;
        }
        return VillageDays.DAY_TICKS - previousClock + clock;
    }

    /** The calendar's save, kept with the overworld. */
    static final class Data extends SavedData {
        private static final String DATA_NAME = "dynamicvillages_village_days";
        private static final SavedDataType<Data> FACTORY =
            LegacySavedData.type(DATA_NAME, Data::new, Data::load, Data::save);

        final VillageDays days = new VillageDays();

        static Data get(ServerLevel overworld) {
            return LegacySavedData.get(overworld, FACTORY);
        }

        private static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data data = new Data();
            if (tag.contains("Offset")) {
                data.days.restore(tag.getLongOr("Offset", 0L), tag.getLongOr("DayStart", 0L),
                        tag.getLongOr("StillSince", 0L), tag.getLongOr("StillSinceTime", 0L),
                        tag.getLongOr("Furthest", 0L), tag.getLongOr("Run", 0L));
            }
            return data;
        }

        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putLong("Offset", days.offset());
            tag.putLong("DayStart", days.dayStartGameTime());
            tag.putLong("StillSince", days.stillSinceGameTime());
            tag.putLong("StillSinceTime", days.stillSinceVillageTime());
            tag.putLong("Furthest", days.furthestVillageTime());
            tag.putLong("Run", days.run());
            return tag;
        }
    }
}
