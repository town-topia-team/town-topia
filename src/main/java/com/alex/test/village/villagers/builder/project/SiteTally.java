package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintKind;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * What one order still has to do and which blocks it still needs, counted from the world and not from how
 * far the Builder's marker got (Builder plan round 3). One per order, in memory: counted once, a part a
 * tick, then kept up to date by his own work ({@link #changed}) and by a slow count every minute.
 *
 * <p>Work is counted in steps: something to clear away is one, a block to place is one. The bar is the
 * steps done of those there were at the first count ({@code Project.toDo}), so ground that already lies
 * right doesn't fill it, and it goes down only when there is more to do again.
 *
 * <p>It also says what a pass over the leftovers visits: after each pass he looks the whole site over
 * ({@link #lookOver}), and the next one goes only to cells that are wrong ({@link #gather}).
 * Server thread only.
 */
public final class SiteTally {
    /** Bits per cell; the first two are {@link BuildSite#work}'s. SEEN: looked at since the server started. */
    private static final int STEPS = BuildSite.TO_CLEAR | BuildSite.TO_PLACE, SEEN = 4;
    /** Cells looked at in a tick: the first count and a look over the site; the slow count; how often that comes. */
    private static final int COUNT_PER_TICK = 4096, AGAIN_PER_TICK = 512, AGAIN_TICKS = 1200;
    /** Most cells gone past in a tick, those the blueprint leaves alone included. */
    private static final int WALK_PER_TICK = 65_536;
    /** Not asked about for this long (1 minute): no slow count. */
    private static final int ASKED_TICKS = 1200;
    /** A block placed this often that is gone again each time (leaves that wither, ice that melts) is left. */
    private static final int MAX_TRIES = 4;

    private static final Map<UUID, SiteTally> TALLIES = new LinkedHashMap<>();

    /**
     * The frame for the token in the order's slot: one more item he needs, though no block of the blueprint and no step on
     * the bar (round 14). Without it the building doesn't count, so he does not call it finished.
     */
    public static final Item FRAME = Items.ITEM_FRAME;

    private final BuildProjects.Project project;
    private final Blueprint blueprint;
    /** The switches the items were counted with; another setting counts anew. */
    private final int rules;
    /** Per palette entry: its item, how many one block takes (0: never placed on its own), and the plant that goes in a pot. */
    private final Item[] items, plants;
    private final int[] each;
    private final boolean[] solid;
    private final byte[] cells;
    private final Object2IntOpenHashMap<Item> missing = new Object2IntOpenHashMap<>();
    private int steps, unseen;
    /** The count under way: its next cell; whether the first one is done; server tick of the next. */
    private int at, againAt, askedAt;
    private boolean counted;
    /** The look over the site under way: its next cell, or -1. */
    private int look = -1;
    /** The cells this pass over the leftovers visits; null until gathered (a restart). */
    @Nullable private BitSet left;
    /** How often he placed the block of a cell. */
    private final Int2IntOpenHashMap tries = new Int2IntOpenHashMap();
    /** The bar as the desks last heard it. */
    private int sent;
    /** The spots that need a player are others than the clients were told (the outlines). */
    private boolean asksChanged;
    /** Server tick from which they may be told again (a room in the way is hundreds of cells, one a tick). */
    private int asksAt;
    private static final int ASKS_TICKS = 20;
    /** One of them was seen to since the last {@link #gather}. */
    private boolean freed;

    private SiteTally(BuildProjects.Project project, Blueprint blueprint) {
        this.project = project;
        this.blueprint = blueprint;
        this.rules = rules();
        this.sent = project.progress;
        int kinds = blueprint.palette().size();
        items = new Item[kinds];
        plants = new Item[kinds];
        each = new int[kinds];
        solid = new boolean[kinds];
        for (int p = 0; p < kinds; p++) {
            BlockState state = blueprint.palette().get(p);
            solid[p] = BuildSite.solid(state);
            items[p] = BuildItems.of(state);
            plants[p] = BuildItems.plant(state);
            each[p] = items[p] == Items.AIR ? 0 : BlueprintMaterials.itemsPerBlock(state);
        }
        // Until a cell was looked at (its chunk may not be loaded) its block counts as missing.
        cells = new byte[blueprint.volume()];
        for (int cell = 0; cell < cells.length; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID || !project.within(cell)) continue;
            int work = project.takeDown ? BuildSite.TO_CLEAR
                    : each[p] > 0 ? BuildSite.TO_PLACE : project.putOff.containsKey(cell) ? BuildSite.TO_CLEAR : 0;
            cells[cell] = (byte) work;
            unseen++;
            if (work != 0) steps++;
            if (work == BuildSite.TO_PLACE) lacks(p, 1);
        }
    }

    /** So many more blocks of this kind are missing. */
    private void lacks(int p, int blocks) {
        lacks(items[p], blocks * each[p]);
        if (plants[p] != Items.AIR) lacks(plants[p], blocks);
    }

    private void lacks(Item item, int more) {
        missing.addTo(item, more);
        if (missing.getInt(item) <= 0) missing.removeInt(item);
    }

    /** One of {@code kinds} goes into a block of this kind. */
    private boolean takes(int p, Predicate<Item> kinds) {
        return kinds.test(items[p]) || plants[p] != Items.AIR && kinds.test(plants[p]);
    }

    private static int rules() {
        return (WalkFeel.buildGround ? 1 : 0) | (WalkFeel.buildLive ? 2 : 0) | (WalkFeel.buildDirtGrass ? 4 : 0);
    }

    // =========================================================================
    // Asked by the Builder, the desk and the player's hand
    // =========================================================================

    /** This order's tally, made now if need be; null while its blueprint is being read. */
    @Nullable
    public static SiteTally of(MinecraftServer server, BuildProjects.Project project) {
        SiteTally tally = TALLIES.get(project.id);
        if (tally == null || tally.project != project || tally.rules != rules()) {
            Blueprint blueprint = ProjectBlueprints.get(server, project.fileHash);
            if (blueprint == null) return null;
            tally = new SiteTally(project, blueprint);
            TALLIES.put(project.id, tally);
            // An order from before there were token slots: the desks hear of it on the next tick.
            if (!project.takeDown && project.token.learn(blueprint)) {
                BuildProjects.get(server).touched();
                tally.asksChanged = true;
            }
        }
        tally.askedAt = server.getTickCount();
        return tally;
    }

    /** As {@link #of}, but null too until the first count is done: its numbers can be told. */
    @Nullable
    public static SiteTally ready(MinecraftServer server, BuildProjects.Project project) {
        SiteTally tally = of(server, project);
        return tally != null && tally.counted ? tally : null;
    }

    /** The one there is, never a new one. */
    @Nullable
    public static SiteTally known(BuildProjects.Project project) {
        SiteTally tally = TALLIES.get(project.id);
        return tally != null && tally.project == project ? tally : null;
    }

    public boolean counted() {
        return counted;
    }

    /** The items still to be placed, those of cells put off too, the frame for its token and its armour stands; a copy. */
    public Map<Item, Integer> missing() {
        Map<Item, Integer> out = new HashMap<>(missing);
        if (project.token.held()) out.merge(FRAME, 1, Integer::sum);
        int stands = project.stands.open(project, blueprint);
        if (stands > 0) out.merge(OrderStands.ITEM, stands, Integer::sum);
        return out;
    }

    public int missing(Item item) {
        return missing.getInt(item) + (item == FRAME && project.token.held() ? 1 : 0)
                + (item == OrderStands.ITEM ? project.stands.open(project, blueprint) : 0);
    }

    /** {@link #missing} for a spot nothing was ordered on yet, counted at once. */
    public static Map<Item, Integer> missingAt(Level level, BlockPos origin, Blueprint blueprint) {
        Map<Item, Integer> out = new HashMap<>();
        for (int cell = 0; cell < blueprint.volume(); cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID) continue;
            BlockState wanted = blueprint.palette().get(p);
            Item item = BuildItems.of(wanted), plant = BuildItems.plant(wanted);
            int each = item == Items.AIR ? 0 : BlueprintMaterials.itemsPerBlock(wanted);
            if (each == 0) continue;
            BlockPos pos = origin.offset(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
            if (!level.hasChunkAt(pos) || (BuildSite.work(level, pos, wanted) & BuildSite.TO_PLACE) != 0) {
                out.merge(item, each, Integer::sum);
                if (plant != Items.AIR) out.merge(plant, 1, Integer::sum);
            }
        }
        for (BlueprintKind.Stand stand : blueprint.kind().stands()) {
            BlockPos pos = origin.offset(stand.at());
            if (!level.hasChunkAt(pos) || !OrderStands.there(level, pos)) out.merge(OrderStands.ITEM, 1, Integer::sum);
        }
        return out;
    }

    /** The bar: 0 to 99, 100 is never shown. As it was while part of the site was not seen since the server started. */
    private int percent() {
        if (!counted || unseen > 0) return project.progress;
        // More to do than there ever was (somebody filled the site): that much is the whole of it now.
        if (project.toDo < steps) project.toDo = steps;
        return project.toDo <= 0 ? 99 : Math.min(99, (int) (100L * (project.toDo - steps) / project.toDo));
    }

    /** Puts the bar on the order; open desks hear of it every 5 percent, everybody at once of a spot that needs a player. */
    public void publish(MinecraftServer server) {
        int before = project.toDo, now = percent();
        if (now != project.progress || before != project.toDo) {
            project.progress = now;
            BuildProjects.get(server).touched();
        }
        boolean asks = asksChanged && server.getTickCount() >= asksAt;
        if (asks || Math.abs(now - sent) >= 5) {
            asksChanged = false;
            asksAt = server.getTickCount() + ASKS_TICKS;
            sent = now;
            BuildOrders.changed(server, project.villageId);
        }
    }

    /** The desks were just sent this order's line, bar included. */
    public void sentNow() {
        sent = project.progress;
    }

    // =========================================================================
    // His work
    // =========================================================================

    /** This pass goes to the cell: one the blueprint wants something of, and among the leftovers only a wrong one. */
    public boolean visits(int cell) {
        return blueprint.paletteIndex(cell) != Blueprint.VOID && (!project.takeDown || project.within(cell))
                && (!project.leftovers || left != null && left.get(cell));
    }

    /**
     * What stands in this cell came after he had cleared the site: a chest in the half-built house, a wall
     * somebody made of other blocks. It stays. Not so what he had wanted to clear and couldn't, nor what he put there
     * himself and takes down again.
     */
    public boolean theirs(Level level, int cell) {
        int p = blueprint.paletteIndex(cell);
        return p != Blueprint.VOID && theirs(level, project, blueprint, cell, pos(cell), blueprint.palette().get(p));
    }

    /**
     * In his first time round only what is surely somebody's: another block in a cell he had filled, and a door, bed or
     * window in one he hasn't come to yet. The rest may be the world's (snow, sand, a sapling) and is his to clear.
     */
    private static boolean theirs(Level level, BuildProjects.Project project, Blueprint blueprint, int cell, BlockPos pos,
                                  BlockState wanted) {
        if (project.takeDown || PutOff.blocked(project.putOff.getOrDefault(cell, (byte) 0))) return false;
        if (project.leftovers) return true;
        boolean cleared = project.phase != BuildProjects.Project.CLEAR;
        if (cleared && wanted.isAir()) return true;
        BlockState there = level.getBlockState(pos);
        // What fell in where his block was taken out is nobody's.
        if (filled(project, blueprint, cell, wanted)) return !(there.getBlock() instanceof FallingBlock);
        return cleared && BuildSite.furnishing(there);
    }

    /** He put his block in this cell, or in the one of its other half: of a door only the foot is noted, of a bed too. */
    private static boolean filled(BuildProjects.Project project, Blueprint blueprint, int cell, BlockState wanted) {
        if (project.placed.has(cell)) return true;
        int x = blueprint.xOf(cell), y = blueprint.yOf(cell), z = blueprint.zOf(cell);
        if (wanted.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && wanted.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            y--;
        } else if (wanted.hasProperty(BlockStateProperties.BED_PART) && wanted.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && wanted.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            Direction facing = wanted.getValue(BlockStateProperties.HORIZONTAL_FACING);
            x -= facing.getStepX();
            z -= facing.getStepZ();
        } else {
            return false;
        }
        if (!blueprint.contains(x, y, z)) return false;
        int other = blueprint.index(x, y, z), p = blueprint.paletteIndex(other);
        return p != Blueprint.VOID && blueprint.palette().get(p).is(wanted.getBlock()) && project.placed.has(other);
    }

    /**
     * Somebody's door, bed or window where he has not put the blueprint's block yet, of another kind than that: it stays,
     * and is on the list of what the building is without ({@link PutOff#YOURS}).
     */
    private static boolean instead(Level level, BuildProjects.Project project, Blueprint blueprint, int cell, BlockPos pos,
                                   BlockState wanted) {
        BlockState there = level.getBlockState(pos);
        return !there.is(wanted.getBlock()) && BuildSite.furnishing(there) && BuildSite.placedOnItsOwn(wanted)
                && (project.leftovers || project.phase != BuildProjects.Project.CLEAR)
                && theirs(level, project, blueprint, cell, pos, wanted) && !filled(project, blueprint, cell, wanted)
                && (BuildSite.work(level, pos, wanted) & BuildSite.TO_CLEAR) != 0;
    }

    /** The blueprint's block is missing here and he will still put it in; what somebody has there instead stays. */
    public static boolean toCome(Level level, BuildProjects.Project project, Blueprint blueprint, BlockPos pos) {
        BlockPos local = pos.subtract(project.origin);
        BlockState wanted = BuildSite.wanted(blueprint, local);
        return wanted != null && (work(level, project, blueprint, blueprint.index(local.getX(), local.getY(), local.getZ()),
                pos, wanted) & BuildSite.TO_PLACE) != 0;
    }

    private boolean blocked(int cell) {
        return PutOff.blocked(project.putOff.getOrDefault(cell, (byte) 0));
    }

    /** He could not do this cell now; {@link BuildProjects.Project#putOff} keeps it, why, and whether something stood there. */
    public void putOff(Level level, int phase, int index, PutOff why) {
        int cell = BuildSite.cell(blueprint, phase, index);
        int p = blueprint.paletteIndex(cell);
        if (p == Blueprint.VOID) return;
        BlockPos pos = pos(cell);
        boolean inTheWay = !level.hasChunkAt(pos) || project.takeDown
                || (BuildSite.work(level, pos, blueprint.palette().get(p)) & BuildSite.TO_CLEAR) != 0;
        asksChanged |= why.needsPlayer() != project.reason(cell).needsPlayer();
        project.putOff.put(cell, why.save(inTheWay));
        see(level, cell);
    }

    /** One of the cells that wait for a player waits no more: nothing to clear there, or {@code held} says no. */
    public boolean freed(Level level, Predicate<BlockPos> held) {
        if (freed) {
            freed = false;
            return true;
        }
        for (int cell : project.askedCells()) {
            int p = blueprint.paletteIndex(cell);
            BlockPos pos = pos(cell);
            if (p == Blueprint.VOID || !level.hasChunkAt(pos)) continue;
            if ((BuildSite.work(level, pos, blueprint.palette().get(p)) & BuildSite.TO_CLEAR) == 0 || !held.test(pos)) return true;
        }
        return false;
    }

    /** A block of the blueprint is still to be put here. */
    public boolean toPlace(BlockPos pos) {
        int x = pos.getX() - project.origin.getX(), y = pos.getY() - project.origin.getY(), z = pos.getZ() - project.origin.getZ();
        return blueprint.contains(x, y, z) && (cells[blueprint.index(x, y, z)] & BuildSite.TO_PLACE) != 0;
    }

    /** A block changed here: this cell and those beside it (a torch goes with its wall) are looked at again. */
    public void changed(Level level, BlockPos pos) {
        see(level, pos);
        for (Direction side : Direction.values()) see(level, pos.relative(side));
    }

    /** He placed a block here. */
    public void placed(Level level, BlockPos pos) {
        BlockPos local = pos.subtract(project.origin);
        tries.addTo(blueprint.index(local.getX(), local.getY(), local.getZ()), 1);
        changed(level, pos);
    }

    /** He came by and found nothing to do: when this says otherwise (somebody else did it), it is looked at again. */
    public void passed(Level level, int cell) {
        if ((cells[cell] & STEPS) != 0) see(level, cell);
    }

    // =========================================================================
    // Blocks he is out of
    // =========================================================================

    /** A block of this pass is missing here, and he has not given the cell up. */
    private boolean gap(int cell) {
        return (cells[cell] & BuildSite.TO_PLACE) != 0 && visits(cell) && tries.get(cell) < MAX_TRIES;
    }

    /**
     * The lowest layer with a gap one of {@code kinds} goes in, among the solid blocks or among the rest; -1 when there
     * is none. Cells put off don't count: he comes to those by themselves.
     */
    public int lowestGap(boolean amongSolid, Predicate<Item> kinds) {
        boolean[] fits = new boolean[items.length];
        boolean any = false;
        for (int p = 0; p < items.length; p++) any |= fits[p] = each[p] > 0 && solid[p] == amongSolid && takes(p, kinds);
        if (!any) return -1;
        for (int cell = 0; cell < cells.length; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p != Blueprint.VOID && fits[p] && gap(cell) && !project.putOff.containsKey(cell)) return blueprint.yOf(cell);
        }
        return -1;
    }

    /** The fewest of this item that fill a gap (2 when only double slabs are missing); 0 when nothing misses it. */
    public int fewest(Item item) {
        if (item == FRAME && project.token.held()) return 1;
        if (item == OrderStands.ITEM && project.stands.open(project, blueprint) > 0) return 1;
        int fewest = 0;
        for (int cell = 0; cell < cells.length && fewest != 1; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID || items[p] != item && plants[p] != item || !gap(cell)) continue;
            int takes = (items[p] == item ? each[p] : 0) + (plants[p] == item ? 1 : 0);
            fewest = fewest == 0 ? takes : Math.min(fewest, takes);
        }
        return fewest;
    }

    /** How many of the cells just gathered wait for a player: one of {@code kinds} is missing there, or he can't clear it. */
    public int held(Predicate<Item> kinds) {
        int count = 0;
        if (project.takeDown) return count;
        for (int cell = left.nextSetBit(0); cell >= 0; cell = left.nextSetBit(cell + 1)) {
            if (gap(cell) && takes(blueprint.paletteIndex(cell), kinds) || project.reason(cell).needsPlayer()) count++;
        }
        return count;
    }

    /** Of the cells just gathered that are not {@link #held}: how many lack only a block he does not wait for. */
    public int forgone(Predicate<Item> waited, Predicate<Item> without) {
        int count = 0;
        if (project.takeDown) return count;
        for (int cell = left.nextSetBit(0); cell >= 0; cell = left.nextSetBit(cell + 1)) {
            int p = blueprint.paletteIndex(cell);
            if (gap(cell) && takes(p, without) && !takes(p, waited) && !project.reason(cell).needsPlayer()) count++;
        }
        return count;
    }

    /** Of the cells just gathered that are not {@link #held}: how many he found no place to do from. */
    public int unreached(Predicate<Item> kinds) {
        int count = 0;
        for (int cell = left.nextSetBit(0); cell >= 0; cell = left.nextSetBit(cell + 1)) {
            if (project.reason(cell) == PutOff.OUT_OF_REACH && !(gap(cell) && takes(blueprint.paletteIndex(cell), kinds))) count++;
        }
        return count;
    }

    /**
     * A look over the whole site, a part each call; true once it is through. With two Builders both look,
     * each call a part further.
     */
    public boolean lookOver(Level level) {
        look = count(level, Math.max(0, look), COUNT_PER_TICK);
        if (look < cells.length) return false;
        look = -1;
        return true;
    }

    /**
     * Right after {@link #lookOver}: the cells that are wrong now are what the next pass visits. How many. Farmland that
     * dried out comes along when the crop on it is missing; bare, it is no fault: it would only dry out again. Where
     * something of the player's stands there is nothing to do: it is only on the list in the end ({@link #wrong}).
     */
    public int gather(Level level) {
        left = new BitSet(cells.length);
        freed = false;
        int found = 0, below = blueprint.sizeX() * blueprint.sizeZ();
        for (int cell = 0; cell < cells.length; cell++) {
            int work = cells[cell] & STEPS;
            if (work == 0 && (!project.putOff.containsKey(cell) || project.reason(cell) == PutOff.YOURS)) continue;
            // Placed again and again, and gone again each time: given up.
            if (tries.get(cell) >= MAX_TRIES) continue;
            left.set(cell);
            found++;
            int ground = cell - below;
            if (work != BuildSite.TO_PLACE || ground < 0 || blueprint.paletteIndex(ground) == Blueprint.VOID) continue;
            BlockPos pos = pos(ground);
            if (level.hasChunkAt(pos) && turns(level, pos, blueprint.palette().get(blueprint.paletteIndex(ground)))) {
                left.set(ground);
                if (project.within(ground)) continue;
                project.only.add(ground);
                unseen++;
            }
        }
        return found;
    }

    /** Right after {@link #gather}, when he leaves it at that: every cell that is wrong, those that would not stay too. */
    public int[] wrong() {
        IntArrayList out = new IntArrayList();
        for (int cell = 0; cell < cells.length; cell++) {
            if ((cells[cell] & STEPS) == 0 && !project.putOff.containsKey(cell)) continue;
            if (tries.get(cell) >= MAX_TRIES) project.putOff.put(cell, PutOff.WONT_STAY.save(blocked(cell)));
            else if (!project.putOff.containsKey(cell) && gap(cell) && takes(blueprint.paletteIndex(cell), project.shortOf::containsKey)) {
                project.putOff.put(cell, PutOff.NONE_HAD.save(false));
            }
            out.add(cell);
        }
        return out.toIntArray();
    }

    /** Of the cells a finished order left out, those that are still wrong; one whose chunk is not loaded counts as it did. */
    static int[] stillWrong(Level level, BuildProjects.Project project, Blueprint blueprint) {
        return Arrays.stream(project.missed).filter(cell -> {
            BlockPos pos = project.pos(cell);
            if (!level.hasChunkAt(pos)) return true;
            if (project.stands.why(cell) != null) return project.stands.stillLeft(level, project, cell);
            BlockState wanted = blueprint.palette().get(blueprint.paletteIndex(cell));
            return work(level, project, blueprint, cell, pos, wanted) != 0
                    || project.putOff.containsKey(cell) && !project.takeDown && turns(level, pos, wanted)
                    || project.reason(cell) == PutOff.YOURS && instead(level, project, blueprint, cell, pos, wanted);
        }).toArray();
    }

    /** False after a restart in the middle of a pass over the leftovers: what it visits has to be gathered again. */
    public boolean gathered() {
        return left != null;
    }


    // =========================================================================
    // Counting
    // =========================================================================

    private BlockPos pos(int cell) {
        return project.origin.offset(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
    }

    /** Looks at up to {@code most} cells from {@code from} on; the cell to go on with. */
    private int count(Level level, int from, int most) {
        int end = Math.min(cells.length, from + WALK_PER_TICK), cell = from;
        for (; cell < end && most > 0; cell++) {
            if (blueprint.paletteIndex(cell) == Blueprint.VOID || !project.within(cell)) continue;
            most--;
            see(level, cell);
        }
        return cell;
    }

    private void see(Level level, BlockPos pos) {
        int x = pos.getX() - project.origin.getX(), y = pos.getY() - project.origin.getY(), z = pos.getZ() - project.origin.getZ();
        if (blueprint.contains(x, y, z)) see(level, blueprint.index(x, y, z));
    }

    /** What the cell needs now; one whose chunk is not loaded stays as it was last seen. */
    private void see(Level level, int cell) {
        int p = blueprint.paletteIndex(cell);
        if (p == Blueprint.VOID || !project.within(cell)) return;
        BlockPos pos = pos(cell);
        if (!level.hasChunkAt(pos)) return;
        BlockState wanted = blueprint.palette().get(p);
        int work = work(level, project, blueprint, cell, pos, wanted);
        // Dirt he could not get at to make a path or farmland of it is no step, but stays on the list of what was put off.
        // The chest is gone: from now on the cell is like any other whose block is missing.
        PutOff reason = project.reason(cell);
        boolean seenTo = reason.needsPlayer() && (work & BuildSite.TO_CLEAR) == 0;
        if (seenTo) asksChanged = freed = true;
        if (work == 0 && instead(level, project, blueprint, cell, pos, wanted)) {
            if (reason != PutOff.YOURS) project.putOff.put(cell, PutOff.YOURS.save(false));
        } else if (seenTo || reason == PutOff.YOURS
                || work == 0 && project.putOff.containsKey(cell) && (project.takeDown || !turns(level, pos, wanted))) {
            project.putOff.remove(cell);
        }
        int was = cells[cell], now = work | SEEN;
        if (was == now) return;
        if ((was & SEEN) == 0) unseen--;
        steps += Integer.bitCount(work) - Integer.bitCount(was & STEPS);
        int more = (now & BuildSite.TO_PLACE) - (was & BuildSite.TO_PLACE);
        if (more != 0) lacks(p, more > 0 ? 1 : -1);
        cells[cell] = (byte) now;
    }

    /** {@link BuildSite#work} for this order as far as it is. */
    private static int work(Level level, BuildProjects.Project project, Blueprint blueprint, int cell, BlockPos pos,
                            BlockState wanted) {
        if (project.takeDown) return project.placed.has(cell) && TakeDown.stands(level, pos, wanted) ? BuildSite.TO_CLEAR : 0;
        int work = BuildSite.work(level, pos, wanted);
        return (work & BuildSite.TO_CLEAR) != 0 && theirs(level, project, blueprint, cell, pos, wanted) ? 0 : work;
    }

    private static boolean turns(Level level, BlockPos pos, BlockState wanted) {
        return BuildSite.need(level, pos, wanted, BuildProjects.Project.SOLID) == BuildSite.Need.TURN;
    }

    @Nullable
    private ServerLevel level(MinecraftServer server) {
        ResourceLocation id = ResourceLocation.tryParse(project.dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** One order's count goes on a tick: a first count before any slow one, and of those the one longest due. */
    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (TALLIES.isEmpty()) return;
        MinecraftServer server = event.getServer();
        BuildProjects projects = BuildProjects.get(server);
        TALLIES.values().removeIf(tally -> projects.byId(tally.project.id) != tally.project);
        // A copy: telling the open desks may begin the count of another order, which joins the map.
        for (SiteTally tally : List.copyOf(TALLIES.values())) if (tally.asksChanged) tally.publish(server);
        int now = server.getTickCount();
        SiteTally turn = null;
        for (SiteTally tally : TALLIES.values()) {
            if (tally.counted && (now < tally.againAt || now - tally.askedAt > ASKED_TICKS)) continue;
            if (tally.level(server) == null) continue;
            if (turn == null || turn.counted && (!tally.counted || tally.againAt < turn.againAt)) turn = tally;
        }
        if (turn == null) return;
        turn.at = turn.count(turn.level(server), turn.at, turn.counted ? AGAIN_PER_TICK : COUNT_PER_TICK);
        if (turn.at >= turn.cells.length) {
            turn.at = 0;
            turn.counted = true;
            turn.againAt = now + AGAIN_TICKS;
        }
        turn.publish(server);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TALLIES.clear();
    }
}
