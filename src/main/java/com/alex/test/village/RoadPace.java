package com.alex.test.village;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.RoadGround;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

/**
 * Villagers walk a little faster on the village's roads (Cartographer round 9, {@link WalkFeel#roadPace}).
 *
 * <p>Only {@link FollowWalk} asks, for one tick at a time, and only the number handed to Minecraft's move control
 * changes: everything that tells a walk from a run by the walk's own speed goes on seeing the normal one.
 */
public final class RoadPace {

    /**
     * Speed number on a road. A body's pace goes with its square, so 0.59 for 0.55 is 15% faster. From 0.6 the
     * game takes it for a run (no gentle starts, running jumps), so this is as fast as a walk gets.
     */
    public static final float ROAD_SPEED = 0.59F;
    /** How much faster that is, for the legs. */
    public static final double FASTER = (ROAD_SPEED / VillagerModel.WALK_SPEED) * (ROAD_SPEED / VillagerModel.WALK_SPEED);
    /** Slower than a normal walk is slow for a reason: an animal on a lead, a raised shield, a tune being played. */
    private static final float NORMAL_FROM = VillagerModel.WALK_SPEED - 0.01F, NORMAL_TO = VillagerModel.WALK_SPEED + 0.01F;

    private RoadPace() {}

    /** Whether this body, going at this speed, would go faster on a road. */
    static boolean mayHurry(PathfinderMob body, float speed) {
        return WalkFeel.roadPace && walksNormally(body, speed);
    }

    private static boolean walksNormally(PathfinderMob body, float speed) {
        return speed >= NORMAL_FROM && speed <= NORMAL_TO && body instanceof NpcEntity npc && !npc.isRunning();
    }

    /** The road tiles a walk at this speed looks for and keeps to (round 10): none for runs, slow walks and raiders. */
    static RoadTiles roadsFor(NavGraph graph, PathfinderMob body, float speed) {
        return WalkFeel.roadChoice && WalkFeel.climbCost && walksNormally(body, speed) ? graph.roadTiles() : RoadTiles.NONE;
    }

    /** Whether it stands on a road of its village that is still there: a dug up or built over one is just ground. */
    static boolean onRoad(PathfinderMob body, ServerLevel level) {
        if (!(body instanceof NpcEntity npc) || !npc.onGround()) return false;
        VillageManager village = npc.resolveVillageManager(level);
        if (village == null) return false;
        MapRoads roads = village.mapOrders().roads();
        if (roads.isEmpty()) return false;
        BlockPos under = npc.getOnPos();
        MapRoads.Kind kind = roads.laidAt(under.getX(), under.getY(), under.getZ());
        return kind != null && level.getBlockState(under).is(RoadGround.block(kind));
    }
}
