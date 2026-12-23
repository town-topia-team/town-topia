package com.alex.test.village;

import com.alex.test.DynamicVillages;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;

/**
 * Runs the {@link VillageDays} calendar: loads it with the overworld, shows it
 * the clock at the start of every overworld tick (before villagers and
 * villages read the day), saves it with the world, and treats a night skipped
 * by turning the clock back like a night slept through.
 */
public final class VillageDaysEvents {
    private VillageDaysEvents() {}

    /** First, so villages loading with the overworld already read village days. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Data data = Data.get(level);
        VillageDays.install(data.days);
        data.days.observe(level.getDayTime(), level.getGameTime());
        if (data.days.takeDirty()) data.setDirty();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            VillageDays.reset();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        VillageDays.reset();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (!(event.level instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Data data = Data.get(level);
        if (VillageDays.current() != data.days) VillageDays.install(data.days);
        long skipped = data.days.observe(level.getDayTime(), level.getGameTime());
        if (data.days.takeDirty()) data.setDirty();
        if (skipped == VillageDays.NO_SKIP || DynamicVillages.isServerStopping()) return;
        DynamicVillages.LOGGER.info("[VillageDays] Clock turned back to morning: village day {} begins "
                        + "(night of {} ticks skipped, treated like sleeping).",
                data.days.day(level.getDayTime()), skipped);
        VillageSleepEvents.nightSkipped(level, skipped, level.getDayTime());
    }

    /** The calendar's save, kept with the overworld. */
    static final class Data extends SavedData {
        private static final String DATA_NAME = "dynamicvillages_village_days";
        private static final com.alex.test.compat.Saved.Factory<Data> FACTORY =
                new com.alex.test.compat.Saved.Factory<>(Data::new, Data::load, null);

        final VillageDays days = new VillageDays();

        static Data get(ServerLevel overworld) {
            return com.alex.test.compat.Saved.computeIfAbsent(overworld.getDataStorage(), FACTORY, DATA_NAME);
        }

        private static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data data = new Data();
            if (tag.contains("Offset")) {
                data.days.restore(tag.getLong("Offset"), tag.getLong("DayStart"),
                        tag.getLong("StillSince"), tag.getLong("StillSinceTime"),
                        tag.getLong("Furthest"), tag.getLong("Run"));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
        net.minecraft.core.HolderLookup.Provider registries = com.alex.test.compat.Saved.registries();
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
