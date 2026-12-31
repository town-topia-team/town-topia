package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Fires that threaten a village, for its snow golems. Nobody searches for them: every fire tells of itself when it ticks ({@code FireBlockClaimMixin}). Not a
 * fireplace (fire that burns for ever on what is under it), not one out in the open: that is a player clearing land.
 */
public final class VillageFires {

    private static final int MOST = 256, ASKS = 200, JUDGED_ANEW = 200;

    private static final class Fire {
        long seenAt, judgedAt;
        /** Near a building or a field of a village. */
        boolean threatens;
    }

    /** Which flame a golem is at, and when it last said so. Its own list: a flame goes out while its golem is still at the fire. */
    private record At(ResourceKey<Level> dimension, BlockPos flame, long when) {}
    private static final Map<Integer, At> GOLEMS = new HashMap<>();

    private static final Map<ResourceKey<Level>, Map<BlockPos, Fire>> FIRES = new HashMap<>();
    /** When a snow golem last looked: without one nothing is kept. */
    private static long askedAt = Long.MIN_VALUE / 2;
    /** With the list full one new flame a tick is looked at, no more: a burning forest has hundreds. */
    private static long fullAt = Long.MIN_VALUE / 2;

    private VillageFires() {}

    public static void clear() {
        FIRES.clear();
        GOLEMS.clear();
        askedAt = fullAt = Long.MIN_VALUE / 2;
    }

    /** From each fire's own tick. */
    public static void burns(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        // Without fire spreading a flame stands for ever and does no harm: somebody wants it there.
        if (now - askedAt > ASKS || now < askedAt || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOFIRETICK)) return;
        Map<BlockPos, Fire> here = FIRES.computeIfAbsent(level.dimension(), key -> new HashMap<>());
        Fire fire = here.get(pos);
        if (fire == null) {
            if (here.size() >= MOST) {
                if (fullAt == now) return;
                fullAt = now;
                here.values().removeIf(one -> now - one.seenAt > FireRules.STILL_BURNS);
            }
            fire = new Fire();
            fire.judgedAt = now;
            fire.threatens = threatens(level, pos);
            // A whole forest burning must not push out the one flame at a house.
            if (here.size() >= MOST && !fire.threatens) return;
            here.put(pos.immutable(), fire);
        } else if (now - fire.judgedAt >= JUDGED_ANEW) {
            // Just after a world is loaded its houses are not known yet.
            fire.judgedAt = now;
            fire.threatens = threatens(level, pos);
        }
        fire.seenAt = now;
    }

    /** Burns for ever where it is, as in a fireplace. */
    private static boolean isKept(ServerLevel level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return below.is(level.dimensionType().infiniburn()) || below.is(BlockTags.SOUL_FIRE_BASE_BLOCKS);
    }

    private static boolean threatens(ServerLevel level, BlockPos pos) {
        if (isKept(level, pos)) return false;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos);
        if (village == null) return false;
        int near = FireRules.NEAR_BUILDING;
        for (Building building : village.getBuildings()) {
            if (!building.hasShell()) continue;
            BlockPos low = building.shellMin(), high = building.shellMax();
            // Roofs go up a good deal further than the room under them.
            if (pos.getX() >= low.getX() - near && pos.getX() <= high.getX() + near && pos.getZ() >= low.getZ() - near && pos.getZ() <= high.getZ() + near
                    && pos.getY() >= low.getY() - near && pos.getY() <= high.getY() + 2 * near) return true;
        }
        // A field goes by where its crops stand, one above the soil. Every other spot: no row of two is missed.
        for (int x = -near; x <= near; x++) for (int z = -near; z <= near; z++) for (int y = 0; y >= -1; y--)
            if ((x + z & 1) == 0 && village.farmers().fieldAt(pos.offset(x, y, z)) != null) return true;
        return false;
    }

    /** It still burns, and may be put out. */
    static boolean isOne(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Fire> here = FIRES.get(level.dimension());
        Fire fire = here == null ? null : here.get(pos);
        return fire != null && fire.threatens && level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.FIRE) && !isKept(level, pos);
    }

    /** The nearest one this golem may go for. */
    @Nullable
    static BlockPos nearest(ServerLevel level, VillageManager village, int golem, BlockPos from, Map<BlockPos, Long> letBe) {
        long now = level.getGameTime();
        askedAt = now;
        Map<BlockPos, Fire> here = FIRES.get(level.dimension());
        if (here == null || here.isEmpty()) return null;
        here.values().removeIf(fire -> now - fire.seenAt > FireRules.STILL_BURNS || now < fire.seenAt);
        GOLEMS.values().removeIf(at -> now - at.when > FireRules.LEFT || now < at.when);
        BlockPos best = null;
        for (Map.Entry<BlockPos, Fire> one : here.entrySet()) {
            BlockPos pos = one.getKey();
            if (!one.getValue().threatens || pos.distSqr(from) > FireRules.GOES * FireRules.GOES || best != null && best.distSqr(from) <= pos.distSqr(from)
                    || now < letBe.getOrDefault(pos, 0L) || !village.contains(pos) || !isOne(level, pos) || !FireRules.mayJoin(others(level, pos, golem))) continue;
            best = pos;
        }
        return best;
    }

    private static int others(ServerLevel level, BlockPos pos, int golem) {
        int there = 0;
        for (Map.Entry<Integer, At> one : GOLEMS.entrySet())
            if (one.getKey() != golem && one.getValue().dimension == level.dimension() && one.getValue().flame.distSqr(pos) <= FireRules.ONE_FIRE * FireRules.ONE_FIRE) there++;
        return there;
    }

    static void isAt(ServerLevel level, BlockPos pos, int golem) {
        GOLEMS.put(golem, new At(level.dimension(), pos, level.getGameTime()));
    }

    /** That one and those touching it; whether there was any. */
    static boolean putOut(ServerLevel level, BlockPos pos) {
        boolean any = false;
        for (BlockPos one : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (!level.getBlockState(one).is(Blocks.FIRE) || isKept(level, one)) continue;
            level.removeBlock(one, false);
            FIRES.getOrDefault(level.dimension(), Map.of()).remove(one.immutable());
            any = true;
        }
        return any;
    }
}
