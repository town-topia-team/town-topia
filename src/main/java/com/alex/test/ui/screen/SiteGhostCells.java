package com.alex.test.ui.screen;

import com.alex.test.block.ZalithPianoBlock;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.project.BlueprintStore;
import com.alex.test.village.villagers.builder.project.BuildItems;
import com.alex.test.village.villagers.builder.project.BuildSite;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Which blocks of an ordered building show see-through, and which of its cells are marked: all {@link SiteGhost} has to
 * know to draw it, without any drawing. A block shows until the Builder has nothing to place there any more, by his own
 * rule ({@link BuildSite#work}): dirt where grass is wanted is done, and so is a door that stands open. The world is looked
 * over a part a tick, again and again; what was never seen yet, too far off, does not show. The blocks come in pieces,
 * from the bottom up as he builds, so one block built means one small piece drawn anew.
 */
final class SiteGhostCells {
    /** Most blocks in a piece, and most cells marked in one colour. */
    static final int PIECE = 1_500, MAX_MARKED = 4_096;

    /**
     * Worked out from the file once, off the render thread. {@code cells}: the blocks of its outside he places, by their
     * number, lowest first; {@code byItem}: every cell a block or water goes in, by what it costs (a potted plant by both).
     */
    record Plan(BlueprintGhost.Shape shape, int[] cells, Map<Item, int[]> byItem) {
        static Plan read(byte[] bytes, String hash) throws BlueprintException {
            if (!BlueprintStore.hash(bytes).equals(hash)) throw new BlueprintException("The file did not arrive whole.");
            return of(BlueprintReader.read(bytes, hash));
        }

        static Plan of(Blueprint blueprint) {
            BlueprintGhost.Shape shape = BlueprintGhost.shape(blueprint, PlanWorldGhost.WORLD_MAX_REAL_BLOCKS);
            List<BlockState> palette = blueprint.palette();
            boolean[] shows = new boolean[palette.size()];
            Item[] items = new Item[palette.size()], plants = new Item[palette.size()];
            for (int p = 0; p < shows.length; p++) {
                shows[p] = shows(palette.get(p));
                items[p] = BuildSite.placedOnItsOwn(palette.get(p)) ? BuildItems.of(palette.get(p)) : Items.AIR;
                plants[p] = BuildItems.plant(palette.get(p));
            }
            int[] cells = shape.prepared().capped() ? new int[0]
                    : Arrays.stream(shape.prepared().cells()).filter(cell -> shows[blueprint.paletteIndex(cell)]).sorted().toArray();
            Map<Item, IntArrayList> lists = new IdentityHashMap<>();
            for (int cell = 0; cell < blueprint.volume(); cell++) {
                int p = blueprint.paletteIndex(cell);
                if (p == Blueprint.VOID || items[p] == Items.AIR) continue;
                lists.computeIfAbsent(items[p], item -> new IntArrayList()).add(cell);
                if (plants[p] != Items.AIR) lists.computeIfAbsent(plants[p], item -> new IntArrayList()).add(cell);
            }
            Map<Item, int[]> byItem = new HashMap<>();
            lists.forEach((item, list) -> byItem.put(item, list.toIntArray()));
            return new Plan(shape, cells, byItem);
        }

        /** A block he puts there: no air, no water, nothing without an item; a door's top and a bed's head come with their other half. */
        private static boolean shows(BlockState state) {
            if (state.isAir() || state.getBlock() instanceof LiquidBlock || ZalithPianoBlock.isPianoOrBench(state)) return false;
            return !BuildSite.placedOnItsOwn(state) || BuildItems.of(state) != Items.AIR;
        }
    }

    private final Plan plan;
    private final Blueprint blueprint;
    private final BlockPos origin;

    /** Ordered with "Try again": only these are the order's; empty: all. */
    private IntOpenHashSet only = new IntOpenHashSet();
    private int[] onlyTold = {};
    /** The blocks that show until they are built; the ones built (or not seen yet), by their place in it; the pieces to be drawn anew. */
    private int[] cells;
    private final BitSet built = new BitSet(), changed = new BitSet();
    private int at, round;
    private boolean looked;

    // The marks: cells that lack a block there is none of, and cells he left for later.
    private int[] lacking = {}, amber = {}, red = {};
    private int lackingAt;
    private final IntArrayList found = new IntArrayList();
    private boolean marksChanged;

    SiteGhostCells(Plan plan, BlockPos origin) {
        this.plan = plan;
        this.blueprint = plan.shape().blueprint();
        this.origin = origin;
        begin(plan.cells());
    }

    private void begin(int[] shown) {
        cells = shown;
        built.clear();
        built.set(0, cells.length);
        changed.clear();
        changed.set(0, pieces());
        at = 0;
        looked = cells.length == 0;
        round++;
    }

    /** What the server says is to be marked: blocks there are none of, cells put off, and the only cells of a second try. */
    void mark(Collection<Item> shortOf, int[] putOff, int[] onlyCells) {
        if (!Arrays.equals(onlyTold, onlyCells)) {
            onlyTold = onlyCells;
            only = new IntOpenHashSet(onlyCells);
            begin(only.isEmpty() ? plan.cells() : triedAgain(onlyCells));
        }
        int[] now = Arrays.stream(putOff).filter(this::wanted).limit(MAX_MARKED).toArray();
        if (!Arrays.equals(red, now)) {
            red = now;
            marksChanged = true;
        }
        lacking = shortOf.stream().map(plan.byItem()::get).filter(java.util.Objects::nonNull).flatMapToInt(Arrays::stream)
                .filter(cell -> only.isEmpty() || only.contains(cell)).sorted().distinct().toArray();
        lackingAt = 0;
        found.clear();
        if (lacking.length == 0) amber(new int[0]);
    }

    private boolean wanted(int cell) {
        return cell >= 0 && cell < blueprint.volume() && blueprint.paletteIndex(cell) != Blueprint.VOID;
    }

    /** All of them, inside ones too: there are few. With the other half of a door, which is never on the list itself. */
    private int[] triedAgain(int[] onlyCells) {
        IntOpenHashSet out = new IntOpenHashSet();
        for (int cell : onlyCells) {
            if (!wanted(cell)) continue;
            BlockState state = state(cell);
            if (!Plan.shows(state)) continue;
            out.add(cell);
            BlockPos other = BuildSite.partner(state, new BlockPos(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell)));
            if (other == null || !blueprint.contains(other.getX(), other.getY(), other.getZ())) continue;
            int half = blueprint.index(other.getX(), other.getY(), other.getZ());
            if (wanted(half) && Plan.shows(state(half))) out.add(half);
        }
        int[] sorted = out.toIntArray();
        Arrays.sort(sorted);
        return sorted;
    }

    private BlockState state(int cell) {
        return blueprint.palette().get(blueprint.paletteIndex(cell));
    }

    private BlockPos pos(int cell) {
        return origin.offset(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
    }

    /** Looks at up to {@code most} blocks and as many marks more; what is not {@code loaded} stays as it was last seen. */
    void look(Level level, Predicate<BlockPos> loaded, int most) {
        for (int left = Math.min(most, cells.length); left > 0; left--) {
            BlockPos pos = pos(cells[at]);
            if (loaded.test(pos)) {
                boolean now = built(level, pos, state(cells[at]));
                if (now != built.get(at)) {
                    built.set(at, now);
                    changed.set(at / PIECE);
                }
            }
            if (++at < cells.length) continue;
            at = 0;
            looked = true;
        }
        for (int left = Math.min(most, lacking.length); left > 0; left--) {
            int cell = lacking[lackingAt];
            BlockPos pos = pos(cell);
            if (found.size() < MAX_MARKED && loaded.test(pos) && !built(level, pos, state(cell))) found.add(cell);
            if (++lackingAt < lacking.length) continue;
            lackingAt = 0;
            amber(gaps(found.toIntArray()));
            found.clear();
        }
    }

    /**
     * Of these cells, lowest first, the ones he went past: he stops {@link BuildSite#GAP_LAYERS} over the lowest gap in the
     * walls. Without that a house he has hardly begun is amber up to its roof as soon as the planks are out.
     */
    private int[] gaps(int[] lack) {
        for (int cell : lack) {
            if (!BuildSite.solid(state(cell))) continue;
            int top = blueprint.yOf(cell) + BuildSite.GAP_LAYERS;
            return Arrays.stream(lack).filter(each -> blueprint.yOf(each) <= top).toArray();
        }
        return lack;
    }

    private void amber(int[] now) {
        if (Arrays.equals(amber, now)) return;
        amber = now;
        marksChanged = true;
    }

    /** He has nothing to place here (any more). */
    private static boolean built(Level level, BlockPos pos, BlockState wanted) {
        return BuildSite.placedOnItsOwn(wanted) ? (BuildSite.work(level, pos, wanted) & BuildSite.TO_PLACE) == 0
                : level.getBlockState(pos).is(wanted.getBlock());
    }

    BlueprintGhost.Shape shape() {
        return plan.shape();
    }

    /** Too many blocks to draw one by one: boxes stand for them. */
    boolean boxes() {
        return only.isEmpty() && plan.shape().prepared().capped();
    }

    /** Every block was looked at once, as far as it could be seen. */
    boolean looked() {
        return looked;
    }

    /** Another number once the blocks are others altogether: no piece of before is of use. */
    int round() {
        return round;
    }

    int pieces() {
        return (cells.length + PIECE - 1) / PIECE;
    }

    /** The lowest piece to be drawn anew, taken off the list; -1 when there is none. */
    int nextPiece() {
        int piece = changed.nextSetBit(0);
        if (piece >= 0) changed.clear(piece);
        return piece;
    }

    /** Every piece is to be drawn anew. */
    void drawAgain() {
        changed.set(0, pieces());
    }

    /** The blocks of this piece that are not built. */
    int[] left(int piece) {
        IntArrayList out = new IntArrayList();
        for (int i = piece * PIECE, end = Math.min(cells.length, i + PIECE); i < end; i++) if (!built.get(i)) out.add(cells[i]);
        return out.toIntArray();
    }

    /** Blocks that show now: seen, and still to come. */
    int left() {
        return cells.length - built.cardinality();
    }

    int shown() {
        return cells.length;
    }

    /** Cells that lack a block there is none of. */
    int[] amber() {
        return amber;
    }

    /** Cells he left for later. */
    int[] red() {
        return red;
    }

    /** The marks are others than at the last call. */
    boolean marksChanged() {
        boolean was = marksChanged;
        marksChanged = false;
        return was;
    }
}
