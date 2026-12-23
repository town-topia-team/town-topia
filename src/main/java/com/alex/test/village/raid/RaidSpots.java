package com.alex.test.village.raid;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.visitors.NomadArrivalSites;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Raiders reach the village, round 1 (12-21, switch {@code raidwayin}): where a raid comes from. Only
 * ground its raiders can walk in from ({@link WayIn#places}), and of that, as nomads and merchants
 * arrive, the edge of the players' simulation distance with two chunks to spare
 * ({@link NomadArrivalSites#maxSpawnChunks}), or the edge of the village map where that comes first.
 * {@link RaidSpotRules} ranks it; this class looks at the ground itself. Server thread.
 */
final class RaidSpots {

    /** Never this near a player, in chunks, while there is anywhere else; and the least ever. */
    private static final int RING_LEAST = 4;
    private static final int RING_LAST_RESORT = 2;
    /** A walk this long at least, while there is anywhere else (then {@link WayIn#WALK_LEAST}). */
    private static final int WALK_WANTED = 32;
    /** Sides of one raid keep this far apart (squared), while there is anywhere else. */
    private static final double APART_SQ = 48.0 * 48.0;
    /** Room kept from the nearest build in a town that fills its whole map (else as a camp keeps, 6). */
    private static final int ROOM_LAST_RESORT = 2;
    /**
     * Blocks one look over the ranked places may read round those as good but for their side (a clear spot takes
     * 2205); then the next best are looked at, up to this many in all.
     */
    private static final int READS = 60_000;
    private static final int READS_IN_ALL = 3 * READS;

    private record Ranked(WayIn.Place place, int rank, double toNear) {}

    private RaidSpots() {}

    /**
     * The best place now, or null when none will do.
     *
     * @param angle    the side asked for, seen from the middle of the built-up village (radians, 0 = east)
     * @param camp     a camp goes up there: flat natural ground first
     * @param apart    the raid's other sides: this one keeps 48 blocks from them, or there is none
     * @param near     not null: as near this as the edge allows, instead of the side asked for
     * @param anywhere waited long enough: ground among the houses or near the players too, rather than none. Else
     *                 only outside the houses: a player in the middle of a big town may walk on in a moment
     */
    @Nullable
    static RaidCamp.Spot pick(ServerLevel level, VillageManager village, WayIn way, double angle, boolean camp,
                              List<BlockPos> apart, @Nullable BlockPos near, boolean anywhere) {
        RaidCamp.Spot spot = look(level, village, way, angle, camp, apart, near, !anywhere, false, false);
        if (!anywhere) return spot;
        // Nothing for the first side: nearer the players and the houses, then a street or covered ground too.
        if (spot == null && apart.isEmpty()) spot = look(level, village, way, angle, camp, apart, near, false, true, false);
        if (spot == null && apart.isEmpty()) spot = look(level, village, way, angle, camp, apart, near, false, true, true);
        return spot;
    }

    @Nullable
    private static RaidCamp.Spot look(ServerLevel level, VillageManager village, WayIn way, double angle, boolean camp,
                                      List<BlockPos> apart, @Nullable BlockPos near, boolean outsideOnly,
                                      boolean lastResort, boolean anyGround) {
        BlockPos centre = RaidCamp.builtCentre(village);
        if (centre == null) return null;
        int mostRing = NomadArrivalSites.maxSpawnChunks(level);
        int leastRing = Math.min(lastResort ? RING_LAST_RESORT : RING_LEAST, mostRing);
        int leastWalk = lastResort ? WayIn.WALK_LEAST : WALK_WANTED;

        it.unimi.dsi.fastutil.objects.ObjectArrayList<Ranked> ranked = new it.unimi.dsi.fastutil.objects.ObjectArrayList<>();
        for (WayIn.Place place : way.places()) {
            BlockPos feet = place.feet();
            if (place.walk() < leastWalk || outsideOnly && !place.outside()) continue;
            int ring = NomadArrivalSites.nearestPlayerChunkDistance(level, feet);
            if (ring > mostRing || ring < leastRing) continue;
            boolean crowded = false;
            for (BlockPos other : apart) crowded |= other.distSqr(feet) < APART_SQ;
            if (crowded) continue;
            double off = near != null ? 0
                    : Math.atan2(feet.getZ() - centre.getZ(), feet.getX() - centre.getX()) - angle;
            ranked.add(new Ranked(place,
                    RaidSpotRules.rank(place.fair(), place.outside(), ring, mostRing, place.mapEdge(), off),
                    near == null ? 0 : near.distSqr(feet)));
        }
        // Shuffled, then sorted (which keeps the order of equals): any of the equally good places.
        Util.shuffle(ranked, level.random);
        ranked.sort(Comparator.comparingInt((Ranked r) -> -r.rank()).thenComparingDouble(Ranked::toNear));

        VillageManagerRegistry villages = VillageManagerRegistry.get(level.getServer());
        RaidCamp.Spot flat = null;
        int flatRank = 0;
        int flatRoom = 0;
        RaidCamp.Spot uneven = null;
        int unevenTier = 0;
        int leastRoom = anyGround ? ROOM_LAST_RESORT : RaidCamp.CLEAR_MIN;
        int reads = 0;
        int readsBefore = 0;
        int tier = Integer.MAX_VALUE;
        for (Ranked r : ranked) {
            if (flat != null && r.rank() < flatRank) break;
            if (flat == null && uneven != null && RaidSpotRules.tier(r.rank()) < unevenTier) break;
            if (RaidSpotRules.tier(r.rank()) < tier) {
                tier = RaidSpotRules.tier(r.rank());
                readsBefore = reads;
            }
            if (reads > READS_IN_ALL) break;
            if (reads - readsBefore > READS) continue;
            BlockPos feet = r.place().feet();
            if (!stands(level, village, villages, feet, !anyGround)) continue;
            boolean isFlat = camp && RaidCamp.isFlat(level, feet) && RaidCamp.isNatural(level.getBlockState(feet.below()));
            if (camp && !isFlat && uneven != null) continue;
            int room = RaidCamp.buildDistance(level, feet);
            int across = 2 * Math.min(room, RaidCamp.CLEAR_BEST) + 1;
            reads += 5 * across * across;
            if (room <= leastRoom) continue;
            if (!camp) return new RaidCamp.Spot(feet, false, true);
            if (!isFlat) {
                uneven = new RaidCamp.Spot(feet, false, true);
                unevenTier = RaidSpotRules.tier(r.rank());
            } else if (room > RaidCamp.CLEAR_BEST) {
                return new RaidCamp.Spot(feet, true, true);
            } else if (flat == null || room > flatRoom) {
                flat = new RaidCamp.Spot(feet, true, true);
                flatRank = r.rank();
                flatRoom = room;
            }
        }
        return flat != null ? flat : uneven;
    }

    /** Raiders put here now would move, stand free and dry, and be in nobody else's village. */
    private static boolean stands(ServerLevel level, VillageManager village, VillageManagerRegistry villages,
                                  BlockPos feet, boolean openSky) {
        if (!level.hasChunkAt(feet) || !level.isPositionEntityTicking(feet)) return false;
        if (!level.getWorldBorder().isWithinBounds(feet)) return false;
        if (openSky && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ()) > feet.getY()) {
            return false;
        }
        if (!RaidSpawner.standsFree(level, feet)) return false;
        VillageManager other = villages.findVillageAt(level, feet);
        return other == null || other == village;
    }
}
