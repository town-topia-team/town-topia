package com.alex.test.village.raid;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.toller.Toller;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Whether somebody has come to raid the village: a raider, or the Toller on his march. He is no monster to the rest of the mod
 * (no {@code Enemy}), so that nobody hacks at him; whoever asks "is that a raider?" about villagers' fear and alarm asks here.
 */
public final class RaidFoe {

    /** Villagers know him from this far off when nothing is in the way: he is tall and he tolls. */
    private static final double KNOWN_FROM = 20;
    private static final int LOOK_TICKS = 10;

    private RaidFoe() {}

    public static boolean is(VillageManager village, @Nullable Entity one) {
        return one != null && (village.raids().isRaider(one) || one instanceof Toller && one == TollerRaid.tollerOf(village)
                || one instanceof RaidThief thief && thief.servesAgainst(village)
                || one instanceof com.alex.test.village.raid.toller.Risen risen && risen.servesAgainst(village));
    }

    /** The Toller when he is above the ground and this near to {@code at}, else null. */
    @Nullable
    public static Toller tollerNear(VillageManager village, ServerLevel level, Vec3 at, double far) {
        Toller toller = TollerRaid.tollerOf(village);
        return toller != null && toller.level() == level && !toller.clip().isInGround() && toller.position().distanceToSqr(at) <= far * far ? toller : null;
    }

    /** The Toller when {@code npc} sees him; it looks twice a second. */
    @Nullable
    public static Toller tollerSeenBy(VillageManager village, ServerLevel level, NpcEntity npc) {
        if (Math.floorMod(level.getGameTime() + npc.getId(), LOOK_TICKS) != 0 || npc.isSleeping()) return null;
        Toller toller = tollerNear(village, level, npc.position(), KNOWN_FROM);
        return toller != null && npc.hasLineOfSight(toller) ? toller : null;
    }
}
