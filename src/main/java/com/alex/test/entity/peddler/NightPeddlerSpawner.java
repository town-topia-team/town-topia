package com.alex.test.entity.peddler;

import com.alex.test.Config;
import com.alex.test.DynamicVillages;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.visitors.NightPeddlerState;
import com.alex.test.village.visitors.VisitorArrivalSites;
import com.alex.test.village.walk.OwnNavigation;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Brings the Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md R2): after dusk, once a night per
 * village, one night in {@link PeddlerWares#ONE_NIGHT_IN}, to a village of {@link PeddlerWares#MIN_VILLAGERS} or more
 * with a player near, no raid on, the world setting on. He comes from beyond the edge and walks to a dark spot there.
 */
public final class NightPeddlerSpawner {

    private NightPeddlerSpawner() {}

    /** Looked at once in this many ticks, between sunset ({@link NightPeddlerEntity#DUSK}) and {@link #LAST_ROLL}. */
    static final int EVERY = 100;
    /** No new visit after this time of day (players can sleep from 12542, so the window starts at sunset). */
    static final long LAST_ROLL = 14000;
    /** A player this near the village's gathering spot (blocks): someone may meet him. */
    static final double PLAYER_NEAR = 96;
    /** A spot this dark or darker (block light) is his. */
    static final int DARK = 7;
    /** How far out he appears (blocks), tried in this order, and the turns (degrees) off straight out. */
    private static final int[] FROM_DISTANCES = {14, 18, 10, 6, 4};
    private static final int[] FROM_TURNS = {0, 25, -25, 50, -50, 80, -80};

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimensionType().hasFixedTime()) return;
        if (level.getGameTime() % EVERY != 0 || !Config.nightPeddler()) return;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        if (t < NightPeddlerEntity.DUSK || t >= LAST_ROLL) return;
        long day = level.getDayTime() / 24000L;
        NightPeddlerState state = NightPeddlerState.get(level.getServer());
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (village.getLevel() != level || village.isDormantOrReconciling()) continue;
            BlockPos gate = village.getVisitorGatheringSpot();
            if (gate == null || level.getNearestPlayer(gate.getX(), gate.getY(), gate.getZ(), PLAYER_NEAR, false) == null) continue;
            if (!state.firstLookTonight(village.getVillageId(), day)) continue;
            if (village.getVillagers().size() < PeddlerWares.MIN_VILLAGERS || village.raids().isBusy()) continue;
            if (level.getRandom().nextInt(PeddlerWares.ONE_NIGHT_IN) != 0) continue;
            spawn(level, village);
        }
    }

    /** Brings him to {@code village} now; null when no dark spot was found or he is already there. */
    @Nullable
    public static NightPeddlerEntity spawn(ServerLevel level, VillageManager village) { return spawn(level, village, false); }

    /** {@code test} (the command): any edge spot will do, and he stays by day until sent off. */
    @Nullable
    public static NightPeddlerEntity spawn(ServerLevel level, VillageManager village, boolean test) {
        BlockPos gate = village.getVisitorGatheringSpot();
        if (gate == null) return null;
        // only loaded peddlers are seen here; one left unloaded from an earlier night ends itself when it loads again
        if (!level.getEntitiesOfClass(NightPeddlerEntity.class, new AABB(gate).inflate(160),
                p -> village.getVillageId().equals(p.villageId())).isEmpty()) return null;
        BlockPos spot = darkSpot(level, village);
        if (spot == null && test) spot = VisitorArrivalSites.any(level, village, level.getRandom());
        if (spot == null) return null;
        // from further out, so he walks in out of the dark; else he appears at his spot and stands a moment first
        BlockPos from = fromSpot(level, village, gate, spot);
        NightPeddlerEntity p = DynamicVillages.NIGHT_PEDDLER.get().create(level);
        if (p == null) return null;
        float yaw = from.equals(spot) ? level.getRandom().nextFloat() * 360f
                : (float) (Mth.atan2(spot.getZ() - from.getZ(), spot.getX() - from.getX()) * Mth.RAD_TO_DEG) - 90f;
        p.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, yaw, 0f);
        p.setYHeadRot(yaw);
        p.yBodyRot = yaw;
        p.begin(level, village, spot);
        p.setTest(test);
        level.addFreshEntity(p);
        return p;
    }

    /** Where he appears: a few blocks beyond {@code spot}, away from the village, on open natural ground; else the spot. */
    private static BlockPos fromSpot(ServerLevel level, VillageManager village, BlockPos gate, BlockPos spot) {
        Vec3 out = Vec3.atCenterOf(spot).subtract(Vec3.atCenterOf(gate)).multiply(1, 0, 1);
        if (out.lengthSqr() < 1e-3) return spot;
        out = out.normalize();
        // Not from behind a cliff or a river: he would still be on his way round it when he should be sitting there.
        NavGraph map = WalkFeel.ownWalkPeddler ? OwnNavigation.mapAt(level, village, spot) : null;
        Long2IntMap steps = map == null ? null : AStarPathfinder.stepsTo(map, spot, RouteRules.OPENS_NOTHING, NightPeddlerEntity.LOOKED_AT);
        for (int dist : FROM_DISTANCES) {
            for (int turn : FROM_TURNS) {
                Vec3 o = out.yRot(turn * Mth.DEG_TO_RAD).scale(dist);
                BlockPos at = standingSpot(level, spot.getX() + Mth.floor(o.x + 0.5), spot.getZ() + Mth.floor(o.z + 0.5), spot.getY());
                if (at != null && (map == null || !OwnNavigation.isWithin(map, at) || NightPeddlerEntity.isWalk(map, steps, at, dist))) return at;
            }
        }
        return spot;
    }

    /**
     * Feet cell of a spot he may appear on in column (x, z): the top block (leaves ignored) is natural ground, not a
     * roof, a tree trunk or water; two clear cells above it; within 7 blocks of {@code nearY}; null when not.
     */
    @Nullable
    static BlockPos standingSpot(ServerLevel level, int x, int z, int nearY) {
        BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, nearY, z));
        if (Math.abs(feet.getY() - nearY) >= 8 || !level.isPositionEntityTicking(feet)) return null;
        BlockState ground = level.getBlockState(feet.below());
        if (!naturalGround(ground) || !ground.isFaceSturdy(level, feet.below(), Direction.UP)) return null;
        for (BlockPos c : new BlockPos[] {feet, feet.above()}) {
            if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty() || !level.getFluidState(c).isEmpty()) return null;
        }
        return feet;
    }

    private static boolean naturalGround(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    /**
     * A dark spot at the village edge he can walk to: off paths and fields, no lamp near. One with open ground in
     * front (towards the village, the way he faces when he sits) is picked first: his blanket lies there.
     */
    @Nullable
    static BlockPos darkSpot(ServerLevel level, VillageManager village) {
        List<BlockPos> sites = VisitorArrivalSites.candidates(level, village, level.getRandom());
        BlockPos gate = village.getVisitorGatheringSpot();
        BlockPos fallback = null;
        for (BlockPos feet : sites) {
            var ground = level.getBlockState(feet.below());
            if (ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.FARMLAND) || ground.is(BlockTags.WOOL_CARPETS)) continue;
            if (!level.canSeeSky(feet)) continue;
            if (level.getBrightness(LightLayer.BLOCK, feet) > DARK) continue;
            if (gate == null || openInFront(level, feet, gate)) return feet;
            if (fallback == null) fallback = feet;
        }
        return fallback;                                      // null: every edge is lit, he stays away tonight
    }

    /** The two cells in front of {@code feet}, towards {@code gate}, are free at his feet and stood on. */
    private static boolean openInFront(ServerLevel level, BlockPos feet, BlockPos gate) {
        Vec3 dir = Vec3.atCenterOf(gate).subtract(Vec3.atCenterOf(feet)).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-3) return true;
        dir = dir.normalize();
        for (int i = 1; i <= 2; i++) {
            BlockPos c = BlockPos.containing(feet.getX() + 0.5 + dir.x * i, feet.getY(), feet.getZ() + 0.5 + dir.z * i);
            if (!level.isLoaded(c) || !level.getBlockState(c).getCollisionShape(level, c).isEmpty()
                    || !level.getFluidState(c).isEmpty() || level.getBlockState(c.below()).getCollisionShape(level, c.below()).isEmpty())
                return false;
        }
        return true;
    }
}
