package com.alex.test.village.building;

import com.alex.test.village.NavGraph;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.PitShape;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dig Site: a pit with a ring and a gate, where Relic Hunters brush the soil
 * away for its blocks and finds (see villagers/relichunter and
 * docs/features/relic-hunter).
 *
 * <p>Two things are fixed when the site is first registered and saved with it
 * (in the saved marker's work spot, x and z of the ladder, y of the dig line):
 * <ul>
 *   <li>the ladder column: the pit column beside the rim ground nearest the
 *       gate; the Relic Hunter hangs its ladder there and digs it like the rest, a rung a block;</li>
 *   <li>the dig line: the deepest pit floor at registration. Druids grow earth
 *       back up to it and no higher, so the site always stays a pit.</li>
 * </ul>
 * Everything else (which columns are pit, how deep) is measured again on every
 * rebuild, so a deeper pit is simply a deeper pit.
 */
public final class DigSiteBuilding extends EnclosureBuilding {

    public static final String SAVED_TYPE = "dig_site";

    private long ladderColumn;
    private int digLineY;
    private boolean fixed;

    private Map<Long, Integer> groundY = Map.of();
    private Set<Long> pitCells = Set.of();
    private Set<Long> holeCells = Set.of();
    private Set<BlockPos> rimTiles = Set.of();
    @Nullable private PitShape.Result shape;
    @Nullable private BlockPos craftingTable;
    @Nullable private BlockPos furnace;
    /** Optional (2026-12-21): where the Relic Hunter grinds stone. A site without one is still whole. */
    @Nullable private BlockPos grindstone;

    /**
     * @param savedSpot the saved ladder column and dig line (x, dig line, z),
     *                  or null for a new site
     */
    public DigSiteBuilding(UUID itemFrameId, BlockPos gatePos, BlockPos itemFramePos,
                           Direction interiorDirection, Set<BlockPos> initialTiles,
                           @Nullable BlockPos savedSpot) {
        super(itemFrameId, gatePos, itemFramePos, interiorDirection, initialTiles);
        if (savedSpot != null) {
            ladderColumn = Columns.key(savedSpot.getX(), savedSpot.getZ());
            digLineY = savedSpot.getY();
            fixed = true;
        }
    }

    /** Takes in a scan made outside (registration, restore); rebuilds call it themselves. */
    public void adopt(PitScanner.Result scan) {
        if (!scan.found()) return;
        groundY = Map.copyOf(scan.groundY());
        pitCells = Set.copyOf(scan.pitCells());
        holeCells = Set.copyOf(scan.holeCells());
        rimTiles = Set.copyOf(scan.rimTiles());
        shape = scan.shape();
    }

    /**
     * Fixes the ladder column and the dig line of a new site.
     *
     * @return false when no pit column touches the rim ground: no place for a ladder
     */
    public boolean fixLadderAndDigLine() {
        if (fixed) return true;
        if (pitCells.isEmpty()) return false;
        int deepest = Integer.MAX_VALUE;
        for (long cell : pitCells) deepest = Math.min(deepest, groundY.get(cell));
        BlockPos entry = entryTile();
        long best = 0;
        long bestDistance = Long.MAX_VALUE;
        boolean found = false;
        for (long cell : pitCells) {
            if (rimNeighbour(cell) == null) continue;
            long dx = Columns.x(cell) - entry.getX(), dz = Columns.z(cell) - entry.getZ();
            long distance = dx * dx + dz * dz;
            if (!found || distance < bestDistance || distance == bestDistance && cell < best) {
                best = cell;
                bestDistance = distance;
                found = true;
            }
        }
        if (!found) return false;
        ladderColumn = best;
        digLineY = deepest;
        fixed = true;
        return true;
    }

    /** The rim side the ladder hangs on: the rim column beside {@code cell}, or null. */
    @Nullable
    private Direction rimNeighbour(long cell) {
        int rim = rimY() - 1;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            long next = Columns.key(Columns.x(cell) + dir.getStepX(), Columns.z(cell) + dir.getStepZ());
            Integer y = groundY.get(next);
            if (y != null && y == rim) return dir;
        }
        return null;
    }

    @Override
    protected Set<BlockPos> scanRoomBlocks(ServerLevel level, NavGraph navGraph,
                                           Collection<BlockPos> rivalEntries) {
        PitScanner.Result scan = PitScanner.scan(level, getDoorPos(), getInteriorDirection(),
                fixed ? Long.valueOf(ladderColumn) : null);
        if (!scan.found()) return null;
        // One Dig Site per ring: a second token on this ring makes both invalid
        // until one is taken out (registration refuses a new one outright).
        if (PitScanner.rivalInside(scan, rivalEntries) != null) return null;
        adopt(scan);
        return scan.tiles();
    }

    @Override
    protected boolean scanFunctionalBlocks(ServerLevel level) {
        craftingTable = null;
        furnace = null;
        grindstone = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (BlockPos tile : rimTiles) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                pos.setWithOffset(tile, dir);
                BlockState state = level.getBlockState(pos);
                if (craftingTable == null && state.getBlock() instanceof CraftingTableBlock) {
                    craftingTable = pos.immutable();
                    functionalBlocks.add(craftingTable);
                } else if (furnace == null && state.getBlock() instanceof FurnaceBlock) {
                    furnace = pos.immutable();
                    functionalBlocks.add(furnace);
                } else if (grindstone == null && state.getBlock() instanceof GrindstoneBlock) {
                    grindstone = pos.immutable();
                    functionalBlocks.add(grindstone);
                }
            }
        }
        // The grindstone is optional: it is not part of the answer.
        return craftingTable != null && furnace != null;
    }

    // ---- what the Relic Hunter and the druids read -------------------------

    /** Feet height at the gate; the rim's own ground is one below. */
    public int rimY() { return getDoorPos().getY(); }

    /** Druids fill up to this y and no higher. */
    public int digLineY() { return digLineY; }

    /** Nothing below this y is brushed. */
    public int digLimitY() { return rimY() - 1 - RelicHunterBalance.DIG_LIMIT; }

    public long ladderColumn() { return ladderColumn; }

    public int ladderX() { return Columns.x(ladderColumn); }

    public int ladderZ() { return Columns.z(ladderColumn); }

    /** The way the ladder faces (away from the wall it hangs on), or null if the rim beside it is gone. */
    @Nullable
    public Direction ladderFacing() {
        Direction toRim = rimNeighbour(ladderColumn);
        return toRim == null ? null : toRim.getOpposite();
    }

    /** Something stands on the rim ground beside the ladder's top, or that ground is gone (as of the last scan): nothing below the rim can be dug. */
    public boolean ladderBlocked() { return shape != null && rimNeighbour(ladderColumn) == null; }

    /** The rim tile beside the top of the ladder, where a Relic Hunter steps on and off. */
    @Nullable
    public BlockPos ladderTop() {
        Direction toRim = rimNeighbour(ladderColumn);
        return toRim == null ? null : new BlockPos(ladderX() + toRim.getStepX(), rimY(), ladderZ() + toRim.getStepZ());
    }

    public Set<Long> pitCells() { return pitCells; }

    public Set<BlockPos> rimTiles() { return rimTiles; }

    /** Every rim ground column, also where the roof is too low to stand (the screen draws them all). */
    public java.util.List<Long> rimColumns() {
        int rim = rimY() - 1;
        return groundY.entrySet().stream().filter(entry -> entry.getValue() == rim)
                .map(Map.Entry::getKey).sorted().toList();
    }

    public boolean isPitCell(int x, int z) { return pitCells.contains(Columns.key(x, z)); }

    /** Every below-rim column in the ring, the pit's and other holes'. */
    public Set<Long> holeCells() { return holeCells; }

    /** Any hole in the ring, the pit or another one (strolls keep out of all of them). */
    public boolean isRingHole(int x, int z) { return holeCells.contains(Columns.key(x, z)); }

    /** Top solid block's y in a column, or null outside the site (as of the last scan). */
    @Nullable
    public Integer groundY(long column) { return groundY.get(column); }

    @Nullable
    public PitShape.Result shape() { return shape; }

    public int hunterSlots() { return shape == null ? 0 : shape.hunterSlots(); }

    @Nullable public BlockPos craftingTable() { return craftingTable; }

    @Nullable public BlockPos furnace() { return furnace; }

    public boolean hasWorkshop() { return craftingTable != null && furnace != null; }

    /** The grindstone beside the rim, or null: optional, the site works without it. */
    @Nullable public BlockPos grindstone() { return grindstone; }

    public boolean hasGrindstone() { return grindstone != null; }

    /** What is saved in the marker's work spot. */
    @Nullable
    public BlockPos savedSpot() {
        return fixed ? new BlockPos(ladderX(), digLineY, ladderZ()) : null;
    }

    @Override
    public String getDisplayName() {
        return "Dig Site";
    }
}
