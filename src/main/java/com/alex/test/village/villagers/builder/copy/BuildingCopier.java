package com.alex.test.village.villagers.builder.copy;

import com.alex.test.village.villagers.builder.project.BuildingNames;
import net.minecraft.network.chat.Component;
import com.alex.test.Tr;
import com.alex.test.DynamicVillages;
import com.alex.test.block.ZalithPianoBlock;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.MineBuilding;
import com.alex.test.village.building.WatchtowerBuilding;
import com.alex.test.village.building.RoomScanner;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintKind;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.blueprint.SmallWater;
import com.alex.test.village.villagers.builder.project.BuildItems;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * Copies a building of the village into a vanilla structure file (the bytes of a
 * {@code .nbt}), for the Builder's desk. Server only; the desk saves the file on the
 * player's computer.
 *
 * <p>The outline comes from {@link BuildingShapeScanner}. A registered building with a room
 * starts from the floor its room scan found, with the walls and roof around it
 * ({@link BuildingShapeScanner#frame}); a mine, or a building whose room is gone right now,
 * from every built block in the box around its rooms. Inside the outline's box:
 * <ul>
 *   <li>the building's blocks are saved as they are (chest contents and loot left out);</li>
 *   <li>air inside the building (its rooms, and any space the walls close in) is saved
 *       as air, so a copy that is built clears its rooms;</li>
 *   <li>everything else is left out, which the structure format reads as "leave the
 *       world block alone", so building a copy never flattens trees or neighbours.</li>
 * </ul>
 * With a detected floor, nothing outside the floor and its walls at or below the floor under the
 * door is part of the building, so paths and yard paving stay out. What the search was kept from
 * comes back as one line for the player ({@link Result#cut}).
 * The player can grow or shrink each side of the box ({@code grow}): a grown side takes
 * every block in the new rows (ground included), a shrunk side cuts the building off.
 *
 * <p>Of all that is no block only armour stands come along, bare, as a list of places
 * ({@link BlueprintKind#stands}): a Barracks is none without. Item frames would duplicate job tokens.
 */
public final class BuildingCopier {
    private BuildingCopier() {}

    /** Grow order: west (-X), east (+X), down (-Y), up (+Y), north (-Z), south (+Z). */
    public static final int SIDES = 6;
    /** Name of the extra tag in the file; other tools ignore tags they do not know. */
    public static final String INFO_TAG = BlueprintReader.COPY_TAG;
    /** How far past its floor tiles (sideways; its room box when it has none) a building's outline may reach: eaves, porches. */
    static final int OWN_REACH = 6;

    /**
     * The copy, or why there is none. {@code origin} is the box's low corner in the world;
     * {@code grow} is what was applied after clamping. {@code cut}: one short line on what kept
     * part of the building out of the copy, "" when nothing did.
     */
    public record Result(@Nullable Component error, BlockPos origin, int sizeX, int sizeY, int sizeZ, int blocks,
                         Component cut, boolean noFloor, String label, int[] grow, byte[] bytes) {
        static Result failed(Component error) {
            return new Result(error, BlockPos.ZERO, 0, 0, 0, 0, Component.empty(), false, "", new int[SIDES], new byte[0]);
        }
    }

    /**
     * Copies the building with this frame id, or the building under {@code pick} (a column
     * the player clicked on the village map, y = the top they saw). Every copy leaves one
     * debug line, a failed one too.
     */
    public static Result copy(ServerLevel level, VillageManager village, @Nullable UUID buildingId,
                              @Nullable BlockPos pick, int[] grow) {
        long started = System.nanoTime();
        Result result = copyBuilding(level, village, buildingId, pick, grow, started);
        if (result.error() != null) {
            DynamicVillages.LOGGER.debug("BUILDER copy of {} failed after {} ms: {}",
                    buildingId != null ? "building " + buildingId : "the click at " + (pick == null ? "nothing" : pick.toShortString()),
                    (System.nanoTime() - started) / 1_000_000, result.error().getString());
        }
        return result;
    }

    /** The answer when the player picks one of the buildings that are never copied. */
    private static Component notCopyable() {
        return Tr.c("chat.dynamicvillages.builder.copy_never", "Mines, watchtowers and guard posts can't be copied.");
    }

    /** Mines and watchtowers are never copied (user 10-23); guard posts are no buildings, see {@link #copyBuilding}. */
    public static boolean copyable(String buildingClassName) {
        return !buildingClassName.equals(MineBuilding.class.getSimpleName())
                && !buildingClassName.equals(WatchtowerBuilding.class.getSimpleName());
    }

    private static Result copyBuilding(ServerLevel level, VillageManager village, @Nullable UUID buildingId,
                                       @Nullable BlockPos pick, int[] grow, long started) {
        Building building = null;
        if (buildingId != null) {
            for (Building b : village.getBuildings()) {
                if (buildingId.equals(b.getItemFrameId())) building = b;
            }
            if (building == null) return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_gone", "That building is gone. Pick another one."));
            if (!copyable(building.getClass().getSimpleName())) return Result.failed(notCopyable());
        }
        if (building == null && pick == null) return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_pick", "Pick a building first."));

        // A click inside a registered building copies that building, with its name and rooms.
        BlockPos seed = null;
        if (building == null) {
            // Finding the clicked block: every building counts, the click may be on any roof.
            BuildingShapeScanner finder = new BuildingShapeScanner(level, area(level, village, null, pick, false, null));
            seed = finder.findSeed(pick.getX(), pick.getY(), pick.getZ());
            if (seed == null) {
                return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_natural", "That looks like natural ground. Click a wall or a roof."));
            }
            building = clicked(village, seed);
            if (building != null && !copyable(building.getClass().getSimpleName())) return Result.failed(notCopyable());
            // A guard post is a token in a frame, not a building: a click on (or right by) one copies nothing.
            if (building == null && com.alex.test.village.villagers.guard.behavior.GuardPostRegistry.get(level)
                    .nearestPostDistanceSqr(level, village, seed) <= 4) {
                return Result.failed(notCopyable());
            }
        }

        BlockPos centre = seed;
        if (building != null) {
            BlockPos lo = building.shellMin(), hi = building.shellMax();
            centre = new BlockPos((lo.getX() + hi.getX()) / 2, (lo.getY() + hi.getY()) / 2, (lo.getZ() + hi.getZ()) / 2);
        }
        // A registered building starts from the floor its room scan found, not from the box
        // around it. Not a mine: its floor runs on into the mountain.
        Set<BlockPos> tiles = building != null && !(building instanceof MineBuilding)
                ? building.getNavMeshBlocks() : Set.of();
        boolean byFloor = !tiles.isEmpty();
        boolean noFloor = building != null && !byFloor && !(building instanceof MineBuilding);
        BuildingShapeScanner.Area area = area(level, village, building, centre, true, byFloor ? tiles : null);
        BuildingShapeScanner scanner = new BuildingShapeScanner(level, area);
        // Stone, dirt or sand in a wall above the floor: placed or the world's? (10-23; never a mine)
        CopyLand.Setup land = byFloor ? CopyLand.prepare(level, village, building, tiles, scanner, area) : null;
        if (land != null) scanner.useLandTest(land.test());
        List<BlockPos> seeds = new ArrayList<>();
        LongOpenHashSet frame = null;
        LongOpenHashSet roomAir = new LongOpenHashSet();
        if (byFloor) {
            frame = scanner.frame(tiles);
        } else if (building != null) {
            BlockPos lo = building.shellMin(), hi = building.shellMax();
            for (BlockPos pos : BlockPos.betweenClosed(lo, hi)) {
                if (scanner.isBuilt(pos.getX(), pos.getY(), pos.getZ())) seeds.add(pos.immutable());
            }
        }
        if (building != null) {
            for (BlockPos feet : building.getNavMeshBlocks()) {
                for (int up = 0; up <= RoomScanner.MAX_CEILING_DIST; up++) {
                    BlockState state = scanner.state(feet.getX(), feet.getY() + up, feet.getZ());
                    if (state == null) break;
                    // A carpet or a shut floor trapdoor lies on the floor; the room's air starts above it.
                    if (up == 0 && (state.getBlock() instanceof CarpetBlock || state.getBlock() instanceof TrapDoorBlock)) {
                        continue;
                    }
                    if (!state.isAir()) break;
                    roomAir.add(BlockPos.asLong(feet.getX(), feet.getY() + up, feet.getZ()));
                }
            }
        }
        // The floor decides what the building is; a click on its box adds nothing of its own.
        if (seed != null && !byFloor) seeds.add(seed);
        BuildingShapeScanner.Shape shape = scanner.scan(seeds, frame);
        if (shape.isEmpty()) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_nothing", "No building blocks were found there. Click a wall or a roof."));
        }

        int[] g = clampGrow(shape, grow);
        int x0 = shape.minX - g[0], x1 = shape.maxX + g[1];
        int y0 = shape.minY - g[2], y1 = shape.maxY + g[3];
        int z0 = shape.minZ - g[4], z1 = shape.maxZ + g[5];
        int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
        BitSet outside = outsideAir(shape);
        LongPredicate built = at -> shape.blocks.contains(at) || shape.plants.contains(at);
        Taken taken = (x, y, z, state) -> {
            if (built.test(BlockPos.asLong(x, y, z))) return true;
            // Closed in by the walls, or a room the building knows: part of the inside.
            if (x >= shape.minX && x <= shape.maxX && y >= shape.minY && y <= shape.maxY && z >= shape.minZ && z <= shape.maxZ) {
                return !outside.get(shapeIndex(shape, x, y, z)) || roomAir.contains(BlockPos.asLong(x, y, z));
            }
            // A row the player added: every block in it, but no air, water or other buildings.
            return !state.isAir() && !(state.getBlock() instanceof LiquidBlock) && area.allows(x, y, z);
        };
        BitSet water = water(x0, y0, z0, sx, sy, sz, scanner::state, taken);

        Map<BlockState, Integer> palette = new HashMap<>();
        ListTag paletteTag = new ListTag();
        ListTag blocks = new ListTag();
        int count = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    BlockState state = scanner.state(x, y, z);
                    if (state == null) continue;
                    // The piano and its bench are never copied: several blocks placed as one, which the
                    // Builder cannot place (ZalithPianoBlock.isPianoOrBench).
                    if (ZalithPianoBlock.isPianoOrBench(state)) state = Blocks.AIR.defaultBlockState();
                    if (!taken.test(x, y, z, state) && !water.get(((y - y0) * sz + z - z0) * sx + x - x0)) continue;
                    long at = BlockPos.asLong(x, y, z);
                    if (shape.plants.contains(at)) state = WallPlants.trimmed(state, at, built, scanner::state);
                    if (++count > BlueprintLimits.MAX_NON_VOID) {
                        return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_many", "This copy has too many blocks. Make the box smaller."));
                    }
                    Integer index = palette.get(state);
                    if (index == null) {
                        index = palette.size();
                        palette.put(state, index);
                        paletteTag.add(NbtUtils.writeBlockState(state));
                    }
                    CompoundTag block = new CompoundTag();
                    block.put("pos", ints(x - x0, y - y0, z - z0));
                    block.putInt("state", index);
                    if (state.hasBlockEntity()) {
                        BlockEntity entity = level.getBlockEntity(pos.set(x, y, z));
                        if (entity != null) {
                            CompoundTag nbt = entity.saveWithId(level.registryAccess());
                            nbt.remove("x");
                            nbt.remove("y");
                            nbt.remove("z");
                            BlueprintReader.stripContents(nbt);
                            block.put("nbt", nbt);
                        }
                    }
                    blocks.add(block);
                }
            }
        }
        if (count == 0) return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_empty", "Nothing is left in the box. Make it bigger."));
        if (paletteTag.size() > BlueprintLimits.MAX_PALETTE) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_kinds", "This copy uses too many different blocks. Make the box smaller."));
        }

        String label = building != null ? building.getDisplayName() : "Building";
        CompoundTag root = new CompoundTag();
        root.put("blocks", blocks);
        root.put("palette", paletteTag);
        root.put("entities", new ListTag());
        root.put("size", ints(sx, sy, sz));
        int floor = building != null ? building.getDoorPos().getY() - 1
                : CopyGround.around(scanner::state, built, x0, y0, z0, x1, y1, z1, doors(shape, scanner));
        CompoundTag info = info(building, label, x0, y0, z0, sy, floor);
        BlueprintKind.writeStands(info, stands(level, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1),
                at -> taken.test(at.getX(), at.getY(), at.getZ(), level.getBlockState(at))));
        root.put(INFO_TAG, info);
        NbtUtils.addCurrentDataVersion(root);

        byte[] bytes;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.writeCompressed(root, out);
            bytes = out.toByteArray();
        } catch (IOException e) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_not_packed", "The copy could not be packed."));
        }
        if (bytes.length > BlueprintLimits.MAX_FILE_BYTES) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_too_big", "This copy is too big to save. Make the box smaller."));
        }
        if (tooMuch(bytes, count)) return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_many", "This copy has too many blocks. Make the box smaller."));
        Component cut = withLine(withLine(cutLine(shape, area, building != null), CopyLand.untrustedLine(land)),
                leftLine(shape, scanner, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1), taken));
        DynamicVillages.LOGGER.debug("BUILDER copy of {}: {} blocks in {}x{}x{}, {} KB, {} ms{}{}", label, count,
                sx, sy, sz, bytes.length / 1024, (System.nanoTime() - started) / 1_000_000, cutCounts(shape, area),
                CopyLand.summary(land));
        return new Result(null, new BlockPos(x0, y0, z0), sx, sy, sz, count, cut, noFloor, label, g, bytes);
    }

    /**
     * The building a click was meant for. Several can have it in their box, whose roof is looked for far up: flats above
     * each other. Then it is the one with the highest floor under the click right there. Null: none has it.
     */
    @Nullable
    private static Building clicked(VillageManager village, BlockPos seed) {
        Building best = null;
        int highest = Integer.MIN_VALUE;
        for (Building building : village.getBuildings()) {
            if (!BuildingShapeScanner.Area.inBox(roofBox(building), seed.getX(), seed.getY(), seed.getZ())) continue;
            int floor = Integer.MIN_VALUE;
            for (BlockPos tile : building.getNavMeshBlocks()) {
                // One to the side: a click on its wall. One up: a click on the floor itself.
                if (tile.getY() > floor && tile.getY() <= seed.getY() + 1 && Math.abs(tile.getX() - seed.getX()) <= 1
                        && Math.abs(tile.getZ() - seed.getZ()) <= 1) floor = tile.getY();
            }
            if (floor < highest) continue;
            best = building;
            highest = floor;
        }
        return best;
    }

    /** The lower halves of the doors in the copy. */
    private static List<BlockPos> doors(BuildingShapeScanner.Shape shape, BuildingShapeScanner scanner) {
        List<BlockPos> doors = new ArrayList<>();
        for (long at : shape.blocks) {
            BlockPos pos = BlockPos.of(at);
            BlockState state = scanner.state(pos.getX(), pos.getY(), pos.getZ());
            if (state != null && state.getBlock() instanceof DoorBlock
                    && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) doors.add(pos);
        }
        return doors;
    }

    /** Fewest blocks of one kind of cut worth telling the player about: a lone lantern past the reach is not. */
    private static final int MIN_CUT = 3;
    /** For the log. */
    private static final String[] CUT_SIDES = {"West", "East", "North", "South"};

    /**
     * The blocks the search was kept from, counted per group: why ({@link BuildingShapeScanner.Area#why})
     * times 8, plus the side (west, east, north, south, seen from the middle of the copy) for cuts at
     * the sides of the area.
     */
    private static Int2IntOpenHashMap cutGroups(BuildingShapeScanner.Shape shape) {
        Int2IntOpenHashMap groups = new Int2IntOpenHashMap();
        double cx = (shape.minX + shape.maxX) / 2.0, cz = (shape.minZ + shape.maxZ) / 2.0;
        for (Long2IntMap.Entry cut : shape.cuts.long2IntEntrySet()) {
            int why = cut.getIntValue();
            int side = 0;
            if (why == BuildingShapeScanner.Area.FAR || why == BuildingShapeScanner.Area.BORDER) {
                double dx = BlockPos.getX(cut.getLongKey()) - cx, dz = BlockPos.getZ(cut.getLongKey()) - cz;
                side = Math.abs(dx) >= Math.abs(dz) ? (dx < 0 ? 0 : 1) : (dz < 0 ? 2 : 3);
            }
            groups.addTo(why * 8 + side, 1);
        }
        return groups;
    }

    /**
     * One short line for the player on what kept part of the building out, or "" when nothing worth
     * telling did: a cap first, else the biggest group of blocks kept out. {@code known}: a registered
     * building, whose limits are measured from its rooms (a clicked one's from the click).
     */
    private static Component cutLine(BuildingShapeScanner.Shape shape, BuildingShapeScanner.Area area, boolean known) {
        if (shape.cap == BuildingShapeScanner.Shape.BLOCK_CAP) {
            return Tr.c("chat.dynamicvillages.builder.cut_blocks", "Hit the %s block limit: part may be missing.", String.format(Locale.ROOT, "%,d", BuildingShapeScanner.MAX_BLOCKS));
        }
        if (shape.cap == BuildingShapeScanner.Shape.SIDE_CAP) {
            return Tr.c("chat.dynamicvillages.builder.cut_side", "Hit the %s block side limit: part may be missing.", BuildingShapeScanner.MAX_SIDE);
        }
        int best = -1, most = MIN_CUT - 1;
        for (Int2IntMap.Entry group : cutGroups(shape).int2IntEntrySet()) {
            if (group.getIntValue() > most) {
                best = group.getIntKey();
                most = group.getIntValue();
            }
        }
        if (best < 0) return Component.empty();
        int why = best / 8, side = best % 8;
        // Far is measured from the rooms of a building the village knows, else from the click.
        return switch (why) {
            case BuildingShapeScanner.Area.FAR -> switch (side) {
                case 0 -> known ? Tr.c("chat.dynamicvillages.builder.cut_west", "West part left out: too far from the rooms.") : Tr.c("chat.dynamicvillages.builder.cut_west_click", "West part left out: too far from where you clicked.");
                case 1 -> known ? Tr.c("chat.dynamicvillages.builder.cut_east", "East part left out: too far from the rooms.") : Tr.c("chat.dynamicvillages.builder.cut_east_click", "East part left out: too far from where you clicked.");
                case 2 -> known ? Tr.c("chat.dynamicvillages.builder.cut_north", "North part left out: too far from the rooms.") : Tr.c("chat.dynamicvillages.builder.cut_north_click", "North part left out: too far from where you clicked.");
                default -> known ? Tr.c("chat.dynamicvillages.builder.cut_south", "South part left out: too far from the rooms.") : Tr.c("chat.dynamicvillages.builder.cut_south_click", "South part left out: too far from where you clicked.");
            };
            case BuildingShapeScanner.Area.BORDER -> switch (side) {
                case 0 -> Tr.c("chat.dynamicvillages.builder.cut_west_border", "West part left out: past the village border.");
                case 1 -> Tr.c("chat.dynamicvillages.builder.cut_east_border", "East part left out: past the village border.");
                case 2 -> Tr.c("chat.dynamicvillages.builder.cut_north_border", "North part left out: past the village border.");
                default -> Tr.c("chat.dynamicvillages.builder.cut_south_border", "South part left out: past the village border.");
            };
            case BuildingShapeScanner.Area.ABOVE -> known ? Tr.c("chat.dynamicvillages.builder.cut_top", "Top cut off: too high above the rooms.")
                    : Tr.c("chat.dynamicvillages.builder.cut_top_click", "Top cut off: too high above where you clicked.");
            case BuildingShapeScanner.Area.BELOW -> known ? Tr.c("chat.dynamicvillages.builder.cut_bottom", "Bottom cut off: too deep under the rooms.")
                    : Tr.c("chat.dynamicvillages.builder.cut_bottom_click", "Bottom cut off: too deep under where you clicked.");
            default -> Tr.c("chat.dynamicvillages.builder.cut_other", "Left out where the %s starts.", BuildingNames.of(area.otherNames().get(why - BuildingShapeScanner.Area.OTHER)));
        };
    }

    /**
     * "Left outside: 12 Oak Planks and 3 Stone Stairs.": the steps and decks that count as ground, but for those a side made
     * bigger took along. Null when there are none.
     */
    @Nullable
    private static Component leftLine(BuildingShapeScanner.Shape shape, BuildingShapeScanner scanner, BlockPos low, BlockPos high,
                                      Taken taken) {
        Map<Item, Integer> left = new LinkedHashMap<>();
        boolean allBeside = true;
        for (long at : scanner.leftOutside(shape)) {
            int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
            BlockState state = scanner.state(x, y, z);
            if (state == null) continue;
            boolean inBox = x >= low.getX() && x <= high.getX() && y >= low.getY() && y <= high.getY() && z >= low.getZ() && z <= high.getZ();
            if (inBox && taken.test(x, y, z, state)) continue;
            allBeside &= !inBox;
            Item item = state.getBlock().asItem();
            if (item != Items.AIR) left.merge(item, 1, Integer::sum);
        }
        if (left.isEmpty()) return null;
        Component list = BuildOrders.listed(left);
        // What lies in a corner of the copy's own box can't be had by making a side bigger.
        return allBeside ? Tr.c("chat.dynamicvillages.builder.left_outside", "Left outside: %s. Make the copy bigger on that side to take them along.", list)
                : Tr.c("chat.dynamicvillages.builder.left_outside_only", "Left outside: %s.", list);
    }

    /** The player's line plus one more, kept short enough to read (256 characters); the first wins. */
    private static Component withLine(Component line, @Nullable Component more) {
        if (more == null) return line;
        String first = line.getString();
        if (first.isEmpty()) return more;
        return first.length() + 1 + more.getString().length() <= 256 ? Component.empty().append(line).append(" ").append(more) : line;
    }

    /** Every cut for the log, like " (left out: far East 12, in Storage Room 4)"; "" when none. */
    private static String cutCounts(BuildingShapeScanner.Shape shape, BuildingShapeScanner.Area area) {
        List<String> parts = new ArrayList<>();
        if (shape.cap == BuildingShapeScanner.Shape.BLOCK_CAP) parts.add("block cap");
        if (shape.cap == BuildingShapeScanner.Shape.SIDE_CAP) parts.add("side cap");
        for (Int2IntMap.Entry group : cutGroups(shape).int2IntEntrySet()) {
            int why = group.getIntKey() / 8, side = group.getIntKey() % 8;
            String kind = switch (why) {
                case BuildingShapeScanner.Area.FAR -> "far " + CUT_SIDES[side];
                case BuildingShapeScanner.Area.BORDER -> "border " + CUT_SIDES[side];
                case BuildingShapeScanner.Area.ABOVE -> "above";
                case BuildingShapeScanner.Area.BELOW -> "below";
                default -> "in " + area.otherNames().get(why - BuildingShapeScanner.Area.OTHER);
            };
            parts.add(kind + " " + group.getIntValue());
        }
        return parts.isEmpty() ? "" : " (left out: " + String.join(", ", parts) + ")";
    }

    /**
     * A copy has a small tag for each block: a big one unpacks to more than a file may hold, so it could be saved but never
     * read again. Only a big one is tried.
     */
    private static boolean tooMuch(byte[] bytes, int count) {
        if (count < 50_000) return false;
        try {
            BlueprintReader.readNbt(bytes);
            return false;
        } catch (BlueprintException e) {
            return true;
        }
    }

    /** A box copy is at most this many blocks each way. */
    public static final int MAX_BOX_AXIS = 48;

    /**
     * Copies every block between two corners the player clicked, ground and air too,
     * sides grown or shrunk by {@code grow} (west, east, bottom, top, north, south).
     */
    public static Result copyBox(ServerLevel level, VillageManager village, BlockPos a, BlockPos b, int[] grow) {
        int[] g = java.util.Arrays.copyOf(grow, SIDES);
        int x0 = Math.min(a.getX(), b.getX()) - g[0], x1 = Math.max(a.getX(), b.getX()) + g[1];
        int y0 = Math.min(a.getY(), b.getY()) - g[2], y1 = Math.max(a.getY(), b.getY()) + g[3];
        int z0 = Math.min(a.getZ(), b.getZ()) - g[4], z1 = Math.max(a.getZ(), b.getZ()) + g[5];
        if (x1 < x0 || y1 < y0 || z1 < z0) return Result.failed(Tr.c("chat.dynamicvillages.builder.box_small", "The box is too small."));
        int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
        if (sx > MAX_BOX_AXIS || sy > MAX_BOX_AXIS || sz > MAX_BOX_AXIS) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.box_big", "The box is too big: at most %s blocks each way.", MAX_BOX_AXIS));
        }
        if (y0 < level.getMinBuildHeight() || y1 >= level.getMaxBuildHeight()) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.box_world", "The box goes out of the world."));
        }
        AABB border = village.borderBounds();
        if (border == null || x0 < Math.floor(border.minX) || x1 > Math.floor(border.maxX)
                || z0 < Math.floor(border.minZ) || z1 > Math.floor(border.maxZ)) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.box_border", "The box must stay inside the village border."));
        }
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) return Result.failed(Tr.c("chat.dynamicvillages.builder.box_not_loaded", "Part of the box is not loaded. Go closer."));
            }
        }
        Map<BlockState, Integer> palette = new HashMap<>();
        ListTag paletteTag = new ListTag();
        ListTag blocks = new ListTag();
        int count = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BitSet water = water(x0, y0, z0, sx, sy, sz, (x, y, z) -> level.getBlockState(pos.set(x, y, z)),
                (x, y, z, state) -> !(state.getBlock() instanceof LiquidBlock));
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (state.getBlock() instanceof LiquidBlock && !water.get(((y - y0) * sz + z - z0) * sx + x - x0)) continue;
                    if (ZalithPianoBlock.isPianoOrBench(state)) state = Blocks.AIR.defaultBlockState();
                    count++;
                    Integer index = palette.get(state);
                    if (index == null) {
                        index = palette.size();
                        palette.put(state, index);
                        paletteTag.add(NbtUtils.writeBlockState(state));
                    }
                    CompoundTag block = new CompoundTag();
                    block.put("pos", ints(x - x0, y - y0, z - z0));
                    block.putInt("state", index);
                    if (state.hasBlockEntity()) {
                        BlockEntity entity = level.getBlockEntity(pos);
                        if (entity != null) {
                            CompoundTag nbt = entity.saveWithId(level.registryAccess());
                            nbt.remove("x");
                            nbt.remove("y");
                            nbt.remove("z");
                            BlueprintReader.stripContents(nbt);
                            block.put("nbt", nbt);
                        }
                    }
                    blocks.add(block);
                }
            }
        }
        if (paletteTag.size() > BlueprintLimits.MAX_PALETTE) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.box_kinds", "This box uses too many different blocks. Make it smaller."));
        }
        CompoundTag root = new CompoundTag();
        root.put("blocks", blocks);
        root.put("palette", paletteTag);
        root.put("entities", new ListTag());
        root.put("size", ints(sx, sy, sz));
        int ground = CopyGround.around((x, y, z) -> level.isLoaded(pos.set(x, y, z)) ? level.getBlockState(pos) : null,
                at -> false, x0, y0, z0, x1, y1, z1, List.of());
        CompoundTag info = info(null, "Box", x0, y0, z0, sy, ground);
        BlueprintKind.writeStands(info, stands(level, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1), at -> true));
        root.put(INFO_TAG, info);
        NbtUtils.addCurrentDataVersion(root);
        byte[] bytes;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.writeCompressed(root, out);
            bytes = out.toByteArray();
        } catch (IOException e) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_not_packed", "The copy could not be packed."));
        }
        if (bytes.length > BlueprintLimits.MAX_FILE_BYTES) {
            return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_too_big", "This copy is too big to save. Make the box smaller."));
        }
        if (tooMuch(bytes, count)) return Result.failed(Tr.c("chat.dynamicvillages.builder.copy_many", "This copy has too many blocks. Make the box smaller."));
        return new Result(null, new BlockPos(x0, y0, z0), sx, sy, sz, count, Component.empty(), false, "Box", g, bytes);
    }

    /**
     * The search area: the village border, at most {@link BuildingShapeScanner#MAX_REACH} from {@code centre}.
     * With {@code tiles} (a building's detected floor) only columns within {@link #OWN_REACH} of a tile count,
     * and outside the tiles and the walls around them nothing at or below the floor under the door is taken.
     */
    static BuildingShapeScanner.Area area(ServerLevel level, VillageManager village,
                                          @Nullable Building building, BlockPos centre, boolean fenceOthers,
                                          @Nullable Set<BlockPos> tiles) {
        int reach = BuildingShapeScanner.MAX_REACH;
        int minX = centre.getX() - reach, maxX = centre.getX() + reach;
        int minZ = centre.getZ() - reach, maxZ = centre.getZ() + reach;
        AABB border = village.borderBounds();
        int[] borderBox = null;
        if (border != null) {
            borderBox = new int[] {(int) Math.floor(border.minX), (int) Math.floor(border.minZ),
                    (int) Math.floor(border.maxX), (int) Math.floor(border.maxZ)};
            minX = Math.max(minX, borderBox[0]);
            minZ = Math.max(minZ, borderBox[1]);
            maxX = Math.min(maxX, borderBox[2]);
            maxZ = Math.min(maxZ, borderBox[3]);
        }
        int minY = Math.max(level.getMinBuildHeight(), centre.getY() - reach);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, centre.getY() + reach);
        if (building != null) {
            // A known building stays near its rooms, so nothing it touches can drag the search away.
            BlockPos lo = building.shellMin(), hi = building.shellMax();
            minX = Math.max(minX, lo.getX() - OWN_REACH);
            maxX = Math.min(maxX, hi.getX() + OWN_REACH);
            minZ = Math.max(minZ, lo.getZ() - OWN_REACH);
            maxZ = Math.min(maxZ, hi.getZ() + OWN_REACH);
            minY = Math.max(minY, lo.getY() - 3);
            maxY = Math.min(maxY, hi.getY() + ROOF_ABOVE_SHELL + 3);
        }
        List<int[]> others = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Building> fenced = new ArrayList<>();
        for (Building b : village.getBuildings()) {
            if (fenceOthers && b != building) {
                fenced.add(b);
                others.add(roofBox(b));
                names.add(b.getDisplayName());
            }
        }
        boolean byFloor = tiles != null && building != null;
        return new BuildingShapeScanner.Area(minX, minY, minZ, maxX, maxY, maxZ, others, names,
                building == null ? null : shell(building),
                tiles == null ? null : near(tiles, minX, minZ, maxX, maxZ, OWN_REACH), borderBox,
                // The tiles and the walls around them, corners too.
                byFloor ? near(tiles, minX, minZ, maxX, maxZ, 1) : null,
                byFloor ? building.getDoorPos().getY() - 1 : Integer.MIN_VALUE,
                byFloor ? stacked(building, tiles, fenced, near(tiles, minX, minZ, maxX, maxZ, EAVES)) : null);
    }

    /** How far past its rooms an upper flat's roof may reach over the lower one. */
    private static final int EAVES = 2;

    /** Which of the others have rooms right over or under this building's; null when none has. */
    @Nullable
    private static BuildingShapeScanner.Area.Stacked stacked(Building building, Set<BlockPos> tiles, List<Building> others,
                                                             @Nullable boolean[] rooms) {
        LongOpenHashSet columns = new LongOpenHashSet();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (BlockPos tile : tiles) {
            columns.add(BlockPos.asLong(tile.getX(), 0, tile.getZ()));
            low = Math.min(low, tile.getY());
            high = Math.max(high, tile.getY());
        }
        int[] from = new int[others.size()];
        boolean[] over = new boolean[others.size()];
        boolean any = false;
        for (int i = 0; i < from.length; i++) {
            from[i] = Integer.MAX_VALUE;
            boolean shares = false;
            int otherLow = Integer.MAX_VALUE, otherHigh = Integer.MIN_VALUE;
            for (BlockPos tile : others.get(i).getNavMeshBlocks()) {
                shares |= columns.contains(BlockPos.asLong(tile.getX(), 0, tile.getZ()));
                otherLow = Math.min(otherLow, tile.getY());
                otherHigh = Math.max(otherHigh, tile.getY());
            }
            if (!shares) continue;
            if (otherHigh < low) from[i] = low - 1;
            else if (otherLow > high) over[i] = true;
            else continue;
            any = true;
        }
        return any && rooms != null ? new BuildingShapeScanner.Area.Stacked(from, over, rooms) : null;
    }

    /**
     * Columns of the box (X fastest) within {@code reach} of a floor tile. With {@link #OWN_REACH}:
     * eaves, porches and chimneys fit, the far corner of an L-shaped house's box does not.
     */
    @Nullable
    private static boolean[] near(Set<BlockPos> tiles, int minX, int minZ, int maxX, int maxZ, int reach) {
        int w = maxX - minX + 1, d = maxZ - minZ + 1;
        if (w <= 0 || d <= 0) return null;
        boolean[] tileColumn = new boolean[w * d];
        for (BlockPos tile : tiles) {
            int x = tile.getX() - minX, z = tile.getZ() - minZ;
            if (x >= 0 && x < w && z >= 0 && z < d) tileColumn[z * w + x] = true;
        }
        boolean[] near = new boolean[w * d];
        for (int z = 0; z < d; z++) {
            for (int x = 0; x < w; x++) {
                if (!tileColumn[z * w + x]) continue;
                for (int nz = Math.max(0, z - reach); nz <= Math.min(d - 1, z + reach); nz++) {
                    Arrays.fill(near, nz * w + Math.max(0, x - reach), nz * w + Math.min(w - 1, x + reach) + 1, true);
                }
            }
        }
        return near;
    }

    /** The shell's top is 3 above the room; the room scan looks for a roof up to MAX_CEILING_DIST. */
    private static final int ROOF_ABOVE_SHELL = RoomScanner.MAX_CEILING_DIST - 3;

    /** Another building's walls and its whole roof (as high as its room scan looks), off limits. */
    static int[] roofBox(Building building) {
        int[] box = shell(building);
        box[4] += ROOF_ABOVE_SHELL;
        return box;
    }

    private static int[] shell(Building building) {
        BlockPos lo = building.shellMin(), hi = building.shellMax();
        return new int[] {lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()};
    }

    /** Keeps every side between 1 and {@link BuildingShapeScanner#MAX_SIDE} blocks long. */
    static int[] clampGrow(BuildingShapeScanner.Shape shape, int[] grow) {
        int[] g = new int[SIDES];
        for (int i = 0; i < SIDES && i < grow.length; i++) g[i] = grow[i];
        clampAxis(g, 0, 1, shape.maxX - shape.minX + 1);
        clampAxis(g, 2, 3, shape.maxY - shape.minY + 1);
        clampAxis(g, 4, 5, shape.maxZ - shape.minZ + 1);
        return g;
    }

    private static void clampAxis(int[] g, int low, int high, int size) {
        int max = BuildingShapeScanner.MAX_SIDE;
        g[low] = Math.max(-(size - 1), Math.min(max - size, g[low]));
        g[high] = Math.max(-(size - 1), Math.min(max - size, g[high]));
        // Both sides together: never longer than the cap, never shorter than one block.
        while (size + g[low] + g[high] > max) {
            if (g[high] > 0) g[high]--; else g[low]--;
        }
        while (size + g[low] + g[high] < 1) {
            if (g[high] < 0) g[high]++; else g[low]++;
        }
    }


    /** Whether this block belongs to the copy, water aside. */
    private interface Taken {
        boolean test(int x, int y, int z, BlockState state);
    }

    /**
     * Water that comes along though no wall is around it from all sides: a well, a fountain, the holes in a field. Closed in
     * by blocks of the copy, and no more than the Builder pours ({@link SmallWater}); a lake at the door stays out. What runs
     * right beside it comes too: without that the copy would call the place open, and he would not dare to pour.
     */
    private static BitSet water(int x0, int y0, int z0, int sx, int sy, int sz, CopyGround.Cells cells, Taken taken) {
        BitSet still = new BitSet(), running = new BitSet(), floor = new BitSet(), open = new BitSet();
        for (int i = 0, y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, i++) {
                    BlockState state = cells.at(x0 + x, y0 + y, z0 + z);
                    if (state == null) open.set(i);
                    else if (BuildItems.isWater(state)) still.set(i);
                    else if (state.is(Blocks.WATER)) running.set(i);
                    else {
                        // The land holds it from below, but not from the side: there it would take any pond along.
                        if (state.isSolid()) floor.set(i);
                        if (!taken.test(x0 + x, y0 + y, z0 + z, state)) open.set(i);
                    }
                }
            }
        }
        if (still.isEmpty()) return still;
        SmallWater.Found found = SmallWater.find(sx, sy, sz, still, floor, open, true);
        BitSet out = found.pour();
        out.or(found.comes());
        BitSet beside = new BitSet();
        for (int i = out.nextSetBit(0); i >= 0; i = out.nextSetBit(i + 1)) {
            // Never past the edge: water there was left out.
            for (int next : new int[] {i - 1, i + 1, i - sx, i + sx, i - sx * sz}) if (next >= 0 && running.get(next)) beside.set(next);
        }
        out.or(beside);
        return out;
    }

    /**
     * Cells of the shape's box that open air from the box's edge reaches, walking through
     * anything that is not the building (6 ways, so a gap at a corner does not count as open).
     * The rest, closed in by the building, is its inside.
     */
    private static BitSet outsideAir(BuildingShapeScanner.Shape shape) {
        int sx = shape.maxX - shape.minX + 1, sy = shape.maxY - shape.minY + 1, sz = shape.maxZ - shape.minZ + 1;
        BitSet reached = new BitSet(sx * sy * sz);
        int[] stack = new int[sx * sy * sz];
        int top = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    boolean edge = x == 0 || y == 0 || z == 0 || x == sx - 1 || y == sy - 1 || z == sz - 1;
                    if (!edge) continue;
                    int i = (y * sz + z) * sx + x;
                    if (reached.get(i) || shape.contains(shape.minX + x, shape.minY + y, shape.minZ + z)) continue;
                    reached.set(i);
                    stack[top++] = i;
                }
            }
        }
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (top > 0) {
            int i = stack[--top];
            int x = i % sx, z = (i / sx) % sz, y = i / (sx * sz);
            for (int[] step : steps) {
                int nx = x + step[0], ny = y + step[1], nz = z + step[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) continue;
                int n = (ny * sz + nz) * sx + nx;
                if (reached.get(n) || shape.contains(shape.minX + nx, shape.minY + ny, shape.minZ + nz)) continue;
                reached.set(n);
                stack[top++] = n;
            }
        }
        return reached;
    }

    private static int shapeIndex(BuildingShapeScanner.Shape shape, int x, int y, int z) {
        int sx = shape.maxX - shape.minX + 1, sz = shape.maxZ - shape.minZ + 1;
        return ((y - shape.minY) * sz + (z - shape.minZ)) * sx + (x - shape.minX);
    }

    /**
     * The extra tag: what the building was, and where its door and token frame were, in box coordinates.
     * {@code floor} is the height of the floor under the door, or of the land around a copy without a known one: its row
     * is saved, so a placed copy can stand that row level with the ground.
     */
    private static CompoundTag info(@Nullable Building building, String label, int x0, int y0, int z0, int sizeY, int floor) {
        CompoundTag info = new CompoundTag();
        info.putString("kind", "copy");
        info.putString("name", label);
        if (building != null) {
            info.putString("type", building.getClass().getSimpleName());
            BlockPos door = building.getDoorPos();
            info.put("door", ints(door.getX() - x0, door.getY() - y0, door.getZ() - z0));
            info.putString("inside", building.getInteriorDirection().getName());
            BlockPos frame = building.getItemFramePos();
            info.put("token", ints(frame.getX() - x0, frame.getY() - y0, frame.getZ() - z0));
        }
        if (floor >= y0 && floor < y0 + sizeY) info.putInt(BlueprintReader.FLOOR_KEY, floor - y0);
        return info;
    }

    /** The armour stands from {@code low} to {@code high} whose cell the copy takes; those only a command can make are left out. */
    private static List<BlueprintKind.Stand> stands(ServerLevel level, BlockPos low, BlockPos high, Predicate<BlockPos> takes) {
        List<BlueprintKind.Stand> out = new ArrayList<>();
        for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, AABB.encapsulatingFullBlocks(low, high),
                stand -> stand.isAlive() && !stand.isMarker() && !stand.isInvisible())) {
            BlockPos at = stand.blockPosition(), cell = at.subtract(low);
            if (cell.getX() < 0 || cell.getY() < 0 || cell.getZ() < 0 || at.getX() > high.getX() || at.getY() > high.getY()
                    || at.getZ() > high.getZ() || BlueprintKind.standsAt(level.getBlockState(at)) < 0 || !takes.test(at)) continue;
            out.add(new BlueprintKind.Stand(cell, stand.getDirection()));
        }
        out.sort(Comparator.comparing(BlueprintKind.Stand::at, Vec3i::compareTo));
        return out;
    }

    private static ListTag ints(int a, int b, int c) {
        ListTag list = new ListTag();
        list.add(IntTag.valueOf(a));
        list.add(IntTag.valueOf(b));
        list.add(IntTag.valueOf(c));
        return list;
    }
}
