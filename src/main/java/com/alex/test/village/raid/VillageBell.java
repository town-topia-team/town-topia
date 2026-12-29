package com.alex.test.village.raid;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.villagers.guard.behavior.GuardThreatEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** A bell inside a village has rung ({@code BellBlockRungMixin}): the one place that says what comes of it. */
public final class VillageBell {

    private VillageBell() {}

    /** {@code by}: who rang it, a shooter for an arrow; null for redstone and arrows of nobody's. */
    public static void rung(ServerLevel level, BlockPos at, @Nullable Entity by) {
        if (level.getServer() == null) return;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, at);
        if (village == null) return;
        Toller toller = TollerRaid.tollerOf(village);
        if (toller != null) toller.hearsBell();
        // Guards and lookouts sound the alarm themselves, each in their own way.
        if (by instanceof ServerPlayer player) GuardThreatEvents.onBellRung(level, village, at, player);
    }
}
