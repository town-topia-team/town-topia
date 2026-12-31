package com.alex.test.village.economy.away;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.villagers.relichunter.DigGrid;
import com.alex.test.village.villagers.relichunter.DigOrder;
import com.alex.test.village.villagers.relichunter.DigSites;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.RefillOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The village's Dig Sites for one catch-up, shared by the Relic Hunters
 * ({@code jobs/RelicHunterAway}): every block they dug away and every rung
 * they hung so far. Day 2 brushes on from where day 1 stopped: {@link #state}
 * answers from those changes first, then from the real block, and never from a
 * chunk that is not loaded (null). As a {@link DigGrid} it is the live
 * {@code DigWorld}'s rules over that view, so the away order is the live one.
 *
 * <p>Druids refill dug-out pits here too ({@link #druidRefill}, from {@code AwayFarm}'s
 * druid turn, before the day's crops as live), and the rungs they grow over go
 * back to storage as ladders ({@code AwayRun}).
 *
 * <p>WRITE: the brushed blocks first (each only if still the block first seen),
 * then rungs and refilled earth from the bottom up (only into air or the block
 * first seen, a rung only with a wall to hang on, never on anybody).
 */
public final class AwayDigSites implements DigGrid {

    private final ServerLevel level;
    private final VillageManager mgr;
    private final List<DigSiteBuilding> sites = new ArrayList<>();
    /** The block now wanted, by position. */
    private final Map<Long, BlockState> now = new HashMap<>();
    /** The block first seen there, in the order first touched. */
    private final Map<Long, BlockState> seen = new LinkedHashMap<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int brushed;
    private int rungs;
    private int filled;
    private int laddersBack;
    // WRITE
    private int written;
    private int skipped;

    private AwayDigSites(ServerLevel level, VillageManager mgr) {
        this.level = level;
        this.mgr = mgr;
    }

    /** @param sleptAt the game time the village fell asleep at */
    static AwayDigSites read(ServerLevel level, VillageManager mgr, long sleptAt) {
        AwayDigSites result = new AwayDigSites(level, mgr);
        for (Building building : mgr.getBuildings()) {
            if (building instanceof DigSiteBuilding site && site.isValid()) {
                result.sites.add(site);
                if (DigSites.stoneIsCut(mgr, site, sleptAt)) result.stoneCutAtRead = true;
            }
        }
        if (!result.stoneCutAtRead) result.stoneCutAtRead = DigSites.mayCutStone(mgr);
        return result;
    }

    /**
     * A Relic Hunter was cutting stone when the village fell asleep, or is let to and may yet fetch a pickaxe:
     * counts for the first day, whose druids go before it.
     */
    private boolean stoneCutAtRead;
    /** The last away day (its index) each Relic Hunter had a pickaxe for stone, or could get one. */
    private final Map<UUID, Integer> cutters = new HashMap<>();

    /** Told after each Relic Hunter's day: whether it cuts stone ({@code PickaxeSupply}). */
    public void cutsStone(UUID hunter, int day, boolean cuts) {
        if (cuts) cutters.put(hunter, day);
    }

    /** The live {@link DigSites#stoneIsCut}: somebody cut stone today or yesterday. */
    private boolean stoneIsCut(int day) {
        if (stoneCutAtRead && day <= 1) return true;
        for (int last : cutters.values()) {
            if (day - last <= 1) return true;
        }
        return false;
    }

    /** Valid Dig Sites at READ. */
    public List<DigSiteBuilding> sites() { return sites; }

    /** The block at {@code pos} as the Relic Hunters left it so far; null in a chunk that is not loaded. */
    @Nullable
    public BlockState state(BlockPos pos) {
        BlockState changed = now.get(pos.asLong());
        if (changed != null) return changed;
        return level.isLoaded(pos) ? level.getBlockState(pos) : null;
    }

    @Nullable
    private BlockState state(int x, int y, int z) {
        return state(cursor.set(x, y, z));
    }

    private void set(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        if (!seen.containsKey(key)) {
            BlockState was = level.getBlockState(pos);
            if (was == state) return;
            seen.put(key, was);
        }
        now.put(key, state);
    }

    /** A Relic Hunter dug {@code pos} away. */
    public void brush(BlockPos pos) {
        set(pos.immutable(), Blocks.AIR.defaultBlockState());
        brushed++;
    }

    /**
     * A druid's away visit to dug-out pits (live {@code DigSiteRefill} on a site with
     * nothing left to dig): the lowest open cell first, the land's soil or stone for its
     * depth ({@link DigWorld#refillBlock}), never above the dig line. A pit still
     * being dug is left to its Relic Hunters, as live.
     *
     * @param day the away day's index
     * @return blocks grown, at most {@code blocks}
     */
    public int druidRefill(int blocks, int day) {
        int grown = 0;
        boolean stoneCut = stoneIsCut(day);
        DigGrid diggers = tools(true, stoneCut);
        for (DigSiteBuilding site : sites) {
            if (grown >= blocks) break;
            if (DigOrder.next(diggers, site.pitCells(), site.pitCells(), site.rimY(), DigSites.brushLimitY(mgr, site),
                    0, 0, DigWorld.ladder(level, site)).isPresent()) continue;
            for (int[] cell : RefillOrder.order(this, site.pitCells(), site.digLineY(), site.digLimitY())) {
                if (grown >= blocks) break;
                BlockPos pos = new BlockPos(cell[0], cell[1], cell[2]);
                BlockState here = state(pos);
                if (here == null) continue;
                if (here.getBlock() instanceof LadderBlock) laddersBack++;
                set(pos, DigWorld.refillBlock(level, site, pos, stoneCut,
                        open(pos.getX(), pos.getY() - 1, pos.getZ())));
                filled++;
                grown++;
            }
        }
        return grown;
    }

    /** Rungs grown over since the last call, as ladders for storage (live: the druid carries them back). */
    int takeLaddersBack() {
        int back = laddersBack;
        laddersBack = 0;
        return back;
    }

    /** A rung hung at {@code pos} on {@code site}'s ladder. */
    public void rung(DigSiteBuilding site, BlockPos pos) {
        Direction facing = site.ladderFacing();
        if (facing == null) return;
        set(pos.immutable(), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing));
        rungs++;
    }

    // ---- DigGrid: the live DigWorld's rules over this view ------------------------

    @Override
    public boolean soil(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && DigWorld.isSoil(state);
    }

    @Override
    public boolean open(int x, int y, int z) {
        BlockState state = state(x, y, z);
        if (state == null) return false;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.getBlock() instanceof LadderBlock) return true;
        return state.getCollisionShape(level, cursor.set(x, y, z)).isEmpty();
    }

    @Override
    public boolean hazard(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && !state.getFluidState().isEmpty();
    }

    @Override
    public boolean ground(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && (DigWorld.isSoil(state) || DigWorld.isStone(level, cursor.set(x, y, z), state));
    }

    @Override
    public boolean floor(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && DigWorld.isFloor(state.getCollisionShape(level, cursor.set(x, y, z)), state);
    }

    @Override
    public boolean falls(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && state.getBlock() instanceof net.minecraft.world.level.block.Fallable;
    }

    @Override
    public int standBelow(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && !DigWorld.isSoil(state) ? DigWorld.STONE_STAND_BELOW : DigWorld.EARTH_STAND_BELOW;
    }

    /** This view to somebody with these tools, as {@code new DigWorld(level, brush, pickaxe)} live. */
    public DigGrid tools(boolean brush, boolean pickaxe) {
        AwayDigSites all = this;
        return new DigGrid() {
            @Override
            public boolean soil(int x, int y, int z) {
                BlockState state = all.state(x, y, z);
                return state != null && (brush && DigWorld.isSoil(state)
                        || pickaxe && DigWorld.isStone(level, cursor.set(x, y, z), state));
            }

            @Override public boolean ground(int x, int y, int z) { return all.ground(x, y, z); }
            @Override public boolean open(int x, int y, int z) { return all.open(x, y, z); }
            @Override public boolean hazard(int x, int y, int z) { return all.hazard(x, y, z); }
            @Override public boolean falls(int x, int y, int z) { return all.falls(x, y, z); }
            @Override public boolean floor(int x, int y, int z) { return all.floor(x, y, z); }
            @Override public int standBelow(int x, int y, int z) { return all.standBelow(x, y, z); }
        };
    }

    /** The live {@code DigWorld.missingRungs} over this view: ladder cells to hang, top first. */
    public List<BlockPos> missingRungs(DigSiteBuilding site) {
        List<BlockPos> missing = new ArrayList<>();
        Direction facing = site.ladderFacing();
        if (facing == null) return missing;
        int x = site.ladderX(), z = site.ladderZ();
        int floor = DigOrder.topBlock(this, x, z, site.rimY() - 1, site.digLimitY() - 1);
        if (floor == Integer.MIN_VALUE) return missing;
        for (int y = site.rimY() - 1; y > floor; y--) {
            BlockPos cell = new BlockPos(x, y, z);
            BlockState here = state(cell);
            if (here == null) return missing;
            if (here.getBlock() instanceof LadderBlock) continue;
            BlockPos wall = cell.relative(facing.getOpposite());
            BlockState wallState = state(wall);
            if (wallState == null || !wallState.isFaceSturdy(level, wall, facing)) break;
            if (!here.isAir() && !here.canBeReplaced()) break;
            missing.add(cell);
        }
        return missing;
    }

    /** A find made away, noted on its Dig Site at WRITE (never in a preview). */
    private record Find(java.util.UUID site, long day, String item, int count, boolean rare, String who) {}

    private final List<Find> finds = new ArrayList<>();
    /** Blocks brushed so deep that a piece of the old golem could have lain there. */
    private int deep;

    /** A block dug away, {@code depth} below the rim's ground. */
    public void noteDepth(int depth) {
        if (com.alex.test.village.golem.AncientFinds.isDeepEnough(depth)) deep++;
    }

    /** A Relic Hunter's find away, for the Dig Site screen's finds list. */
    public void noteFind(DigSiteBuilding site, long day, net.minecraft.world.item.ItemStack find, boolean rare, String who) {
        finds.add(new Find(site.getItemFrameId(), day,
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(find.getItem()).toString(),
                find.getCount(), rare, who));
    }

    /** WRITE: the finds into the Dig Site book, the brushed blocks, then the rungs. */
    void writeTo(AwayWorld world) {
        for (Find find : finds) {
            mgr.digSiteBook().recordFind(find.site(), find.day(), find.item(), find.count(), find.rare(), find.who());
        }
        if (!finds.isEmpty()) mgr.markPersistentDataDirty();
        finds.clear();
        if (deep > 0 && com.alex.test.village.WalkFeel.ancientGolem) {
            com.alex.test.village.golem.GolemBook.get(level.getServer()).dugDeepAway(mgr.getVillageId(), deep);
        }
        deep = 0;
        for (int pass = 0; pass < 2; pass++) {
            List<Long> keys = new ArrayList<>();
            for (Map.Entry<Long, BlockState> entry : seen.entrySet()) {
                BlockState wanted = now.get(entry.getKey());
                if (wanted == null || wanted == entry.getValue()) continue;
                if ((wanted.isAir() ? 0 : 1) == pass) keys.add(entry.getKey());
            }
            // Rungs and the druids' earth from the bottom up: refilled sand
            // never goes in over a cell not yet filled.
            if (pass == 1) keys.sort(java.util.Comparator.comparingInt(BlockPos::getY));
            for (long key : keys) world.add(new SiteBlock(BlockPos.of(key), seen.get(key), now.get(key)));
        }
    }

    /** For the {@code [AwayRun]} lines and the preview. */
    public String describe() {
        String text = sites.size() + " dig site(s): dug " + brushed + " block(s), " + rungs + " rung(s), "
                + filled + " refilled by druids";
        if (written > 0 || skipped > 0) text += "; written " + written + ", " + skipped + " no longer as seen";
        return text;
    }

    /** One changed block at WRITE: only if it still looks as first seen. */
    private final class SiteBlock implements AwayWorld.Change {
        private final BlockPos pos;
        private final BlockState was;
        private final BlockState wanted;

        SiteBlock(BlockPos pos, BlockState was, BlockState wanted) {
            this.pos = pos;
            this.was = was;
            this.wanted = wanted;
        }

        @Override
        public boolean stillHolds(ServerLevel level) {
            boolean holds = holds(level);
            if (!holds) skipped++;
            return holds;
        }

        private boolean holds(ServerLevel level) {
            if (!level.isLoaded(pos)) return false;
            BlockState current = level.getBlockState(pos);
            if (current == wanted) return false;
            if (wanted.isAir()) return current == was;
            // A rung or the druids' earth: into air (or what was there) only, a rung
            // with its wall, never on anybody.
            if (!(current.isAir() || current == was) || !wanted.canSurvive(level, pos)) return false;
            return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).deflate(0.05),
                    entity -> entity.isAlive() && !entity.isSpectator()).isEmpty();
        }

        @Override
        public void apply(ServerLevel level) {
            if (wanted.isAir()) {
                // A flower or grass tuft on top goes with it, as live removeBrushed.
                BlockPos above = pos.above();
                BlockState top = level.getBlockState(above);
                if (!top.isAir() && !(top.getBlock() instanceof LadderBlock) && top.getFluidState().isEmpty()
                        && top.getCollisionShape(level, above).isEmpty() && top.canBeReplaced()) {
                    level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
                com.alex.test.village.villagers.miner.PlacedOre.noteRemoved(level, pos);
            }
            level.setBlock(pos, wanted, Block.UPDATE_ALL);
            mgr.noteBlockChanged(pos);
            written++;
        }

        @Override
        public String describe() {
            return "dig site block at " + pos.toShortString() + " " + was + " -> " + wanted;
        }
    }
}
