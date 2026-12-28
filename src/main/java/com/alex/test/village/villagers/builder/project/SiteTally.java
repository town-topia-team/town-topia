package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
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
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

    private final BuildProjects.Project project;
    private final Blueprint blueprint;
    /** The switches the items were counted with; another setting counts anew. */
    private final int rules;
    /** Per palette entry: its item, and how many one block takes (0: never placed on its own). */
    private final Item[] items;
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
        each = new int[kinds];
        solid = new boolean[kinds];
        for (int p = 0; p < kinds; p++) {
            BlockState state = blueprint.palette().get(p);
            solid[p] = BuildSite.solid(state);
            items[p] = BuildItems.of(state);
            each[p] = items[p] == Items.AIR ? 0 : BlueprintMaterials.itemsPerBlock(state);
        }
        // Until a cell was looked at (its chunk may not be loaded) its block counts as missing.
        cells = new byte[blueprint.volume()];
        for (int cell = 0; cell < cells.length; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID || !project.within(cell)) continue;
            int work = each[p] > 0 ? BuildSite.TO_PLACE : project.putOff.containsKey(cell) ? BuildSite.TO_CLEAR : 0;
            cells[cell] = (byte) work;
            unseen++;
            if (work != 0) steps++;
            if (work == BuildSite.TO_PLACE) missing.addTo(items[p], each[p]);
        }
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

    /** The items still to be placed, those of cells put off too; a copy. */
    public Map<Item, Integer> missing() {
        return new HashMap<>(missing);
    }

    public int missing(Item item) {
        return missing.getInt(item);
    }

    /** {@link #missing} for a spot nothing was ordered on yet, counted at once. */
    public static Map<Item, Integer> missingAt(Level level, BlockPos origin, Blueprint blueprint) {
        Map<Item, Integer> out = new HashMap<>();
        for (int cell = 0; cell < blueprint.volume(); cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID) continue;
            BlockState wanted = blueprint.palette().get(p);
            Item item = BuildItems.of(wanted);
            int each = item == Items.AIR ? 0 : BlueprintMaterials.itemsPerBlock(wanted);
            if (each == 0) continue;
            BlockPos pos = origin.offset(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
            if (!level.hasChunkAt(pos) || (BuildSite.work(level, pos, wanted) & BuildSite.TO_PLACE) != 0) {
                out.merge(item, each, Integer::sum);
            }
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
        return blueprint.paletteIndex(cell) != Blueprint.VOID
                && (!project.leftovers || left != null && left.get(cell));
    }

    /**
     * What stands in this cell came after he had cleared the site: a chest in the half-built house, a wall
     * somebody made of other blocks. It stays. Not so what he had wanted to clear and couldn't.
     */
    public boolean theirs(int cell) {
        return project.leftovers && !blocked(cell);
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
        boolean inTheWay = !level.hasChunkAt(pos)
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
        for (int p = 0; p < items.length; p++) any |= fits[p] = each[p] > 0 && solid[p] == amongSolid && kinds.test(items[p]);
        if (!any) return -1;
        for (int cell = 0; cell < cells.length; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p != Blueprint.VOID && fits[p] && gap(cell) && !project.putOff.containsKey(cell)) return blueprint.yOf(cell);
        }
        return -1;
    }

    /** The fewest of this item that fill a gap (2 when only double slabs are missing); 0 when nothing misses it. */
    public int fewest(Item item) {
        int fewest = 0;
        for (int cell = 0; cell < cells.length && fewest != 1; cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID || items[p] != item || !gap(cell)) continue;
            fewest = fewest == 0 ? each[p] : Math.min(fewest, each[p]);
        }
        return fewest;
    }

    /** How many of the cells just gathered wait for a player: one of {@code kinds} is missing there, or he can't clear it. */
    public int held(Predicate<Item> kinds) {
        int count = 0;
        for (int cell = left.nextSetBit(0); cell >= 0; cell = left.nextSetBit(cell + 1)) {
            if (gap(cell) && kinds.test(items[blueprint.paletteIndex(cell)]) || project.reason(cell).needsPlayer()) count++;
        }
        return count;
    }

    /** Of the cells just gathered that are not {@link #held}: how many he found no place to do from. */
    public int unreached(Predicate<Item> kinds) {
        int count = 0;
        for (int cell = left.nextSetBit(0); cell >= 0; cell = left.nextSetBit(cell + 1)) {
            if (project.reason(cell) == PutOff.OUT_OF_REACH && !(gap(cell) && kinds.test(items[blueprint.paletteIndex(cell)]))) count++;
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
     * dried out comes along when the crop on it is missing; bare, it is no fault: it would only dry out again.
     */
    public int gather(Level level) {
        left = new BitSet(cells.length);
        freed = false;
        int found = 0, below = blueprint.sizeX() * blueprint.sizeZ();
        for (int cell = 0; cell < cells.length; cell++) {
            int work = cells[cell] & STEPS;
            if (work == 0 && !project.putOff.containsKey(cell)) continue;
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
            out.add(cell);
        }
        return out.toIntArray();
    }

    /** Of the cells a finished order left out, those that are still wrong; one whose chunk is not loaded counts as it did. */
    static int[] stillWrong(Level level, BuildProjects.Project project, Blueprint blueprint) {
        return Arrays.stream(project.missed).filter(cell -> {
            BlockPos pos = project.pos(cell);
            if (!level.hasChunkAt(pos)) return true;
            BlockState wanted = blueprint.palette().get(blueprint.paletteIndex(cell));
            return work(level, project, cell, pos, wanted) != 0
                    || project.putOff.containsKey(cell) && turns(level, pos, wanted);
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
        int work = work(level, project, cell, pos, wanted);
        // Dirt he could not get at to make a path or farmland of it is no step, but stays on the list of what was put off.
        // The chest is gone: from now on the cell is like any other whose block is missing.
        boolean seenTo = project.reason(cell).needsPlayer() && (work & BuildSite.TO_CLEAR) == 0;
        if (seenTo) asksChanged = freed = true;
        if (seenTo || work == 0 && project.putOff.containsKey(cell) && !turns(level, pos, wanted)) project.putOff.remove(cell);
        int was = cells[cell], now = work | SEEN;
        if (was == now) return;
        if ((was & SEEN) == 0) unseen--;
        steps += Integer.bitCount(work) - Integer.bitCount(was & STEPS);
        int more = (now & BuildSite.TO_PLACE) - (was & BuildSite.TO_PLACE);
        if (more != 0) {
            missing.addTo(items[p], more > 0 ? each[p] : -each[p]);
            if (missing.getInt(items[p]) <= 0) missing.removeInt(items[p]);
        }
        cells[cell] = (byte) now;
    }

    /** {@link BuildSite#work} for this order as far as it is. */
    private static int work(Level level, BuildProjects.Project project, int cell, BlockPos pos, BlockState wanted) {
        int work = BuildSite.work(level, pos, wanted);
        if ((work & BuildSite.TO_CLEAR) == 0 || PutOff.blocked(project.putOff.getOrDefault(cell, (byte) 0))) return work;
        // Empty cells are only cleared at the start; what stands there later is somebody's own (theirs).
        boolean over = project.leftovers || wanted.isAir() && project.phase != BuildProjects.Project.CLEAR;
        return over ? 0 : work;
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
        for (SiteTally tally : TALLIES.values()) if (tally.asksChanged) tally.publish(server);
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
