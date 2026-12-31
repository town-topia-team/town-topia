package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What a blueprint is known to be: the building it was copied from or its theme pack names, the
 * door its token hangs by, and its armour stands. It lies in the file's {@link BlueprintReader#COPY_TAG}, so it goes along
 * when a plan is sent, stored and turned. Files of other tools have none of it ({@link #NONE}).
 *
 * @param told   something says what it is; if not, {@link BlueprintRoomGuess#type} guesses
 * @param type   the building; null when nothing says it, or it was told to be none (a farm)
 * @param door   the cell of the door's lower half, or null when not known
 * @param inside from the door into the room; null when the door is not known
 * @param stands where armour stands go (a Barracks is none without)
 */
public record BlueprintKind(boolean told, @Nullable TokenType type, @Nullable BlockPos door, @Nullable Direction inside,
                            List<Stand> stands) {
    /** An armour stand is no block, so no cell can say it: the cell it stands in, and the way it looks. */
    public record Stand(BlockPos at, Direction facing) {}

    public static final BlueprintKind NONE = new BlueprintKind(false, null, null, null, List.of());

    private static final String TYPE_KEY = "type", DOOR_KEY = "door", INSIDE_KEY = "inside";
    private static final String STANDS_KEY = "stands", AT_KEY = "at", FACING_KEY = "facing";
    /** More armour stands than this a file has none of (a hand-made one could name thousands). */
    public static final int MOST_STANDS = 64;
    /** What copies write for every house, whatever its token. */
    private static final String ANY_HOUSE = "HouseBuilding";
    /** No building with a token, whatever it looks like. */
    private static final String NO_BUILDING = "none";

    /** The same door, and the building with this id ("kitchen", "none"); as it was when there is no such id. */
    public BlueprintKind as(String id) {
        TokenType other = byId(id);
        return other == null && !id.equals(NO_BUILDING) ? this : new BlueprintKind(true, other, door, inside, stands);
    }

    /** {@link #as} knows this id. */
    public static boolean knows(String id) {
        return id.equals(NO_BUILDING) || byId(id) != null;
    }

    /** The type with this saved id ("kitchen"), or null. */
    @Nullable
    public static TokenType byId(String id) {
        for (TokenType type : TokenType.values()) {
            if (type.savedBuildingType().equals(id)) return type;
        }
        return null;
    }

    /** From a file's own tag. A door that is no door in {@code blueprint} (an edited file) is left out. */
    static BlueprintKind read(CompoundTag info, Blueprint blueprint) {
        String saved = info.getString(TYPE_KEY);
        TokenType type = type(saved, blueprint);
        boolean told = type != null || saved.equals(NO_BUILDING);
        BlockPos door = null;
        Direction inside = null;
        ListTag at = info.getList(DOOR_KEY, Tag.TAG_INT);
        if (at.size() == 3 && isDoor(blueprint.stateAt(at.getInt(0), at.getInt(1), at.getInt(2)))) {
            inside = Direction.byName(info.getString(INSIDE_KEY));
            if (inside != null && inside.getAxis().isHorizontal()) {
                door = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            } else {
                inside = null;
            }
        }
        return new BlueprintKind(told, type, door, inside, readStands(info, blueprint));
    }

    /** The armour stands of a file; one in a wall, in water or in a cell the blueprint leaves alone is left out. */
    private static List<Stand> readStands(CompoundTag info, Blueprint blueprint) {
        List<Stand> out = new ArrayList<>();
        for (Tag each : info.getList(STANDS_KEY, Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            ListTag at = one.getList(AT_KEY, Tag.TAG_INT);
            Direction facing = Direction.byName(one.getString(FACING_KEY));
            if (at.size() != 3 || facing == null || !facing.getAxis().isHorizontal()) continue;
            BlockPos cell = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            BlockState there = blueprint.stateAt(cell.getX(), cell.getY(), cell.getZ());
            if (there == null || standsAt(there) < 0) continue;
            if (out.size() == MOST_STANDS) break;
            if (out.stream().noneMatch(stand -> stand.at().equals(cell))) out.add(new Stand(cell, facing));
        }
        return List.copyOf(out);
    }

    /** How high over the cell's floor an armour stand's feet are with this block there: on a carpet, a slab. -1: no room for one. */
    public static double standsAt(BlockState state) {
        VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        double top = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        return top > 0.5 || !state.getFluidState().isEmpty() ? -1 : top;
    }

    /** What {@link #readStands} reads. */
    private static ListTag saveStands(List<Stand> stands) {
        ListTag out = new ListTag();
        for (Stand stand : stands) {
            CompoundTag one = new CompoundTag();
            one.put(AT_KEY, ints(stand.at()));
            one.putString(FACING_KEY, stand.facing().getName());
            out.add(one);
        }
        return out;
    }

    /** Armour stands into a file's own tag; for the copier, which has no blueprint yet. */
    public static void writeStands(CompoundTag info, List<Stand> stands) {
        if (!stands.isEmpty()) info.put(STANDS_KEY, saveStands(stands));
    }

    private static ListTag ints(BlockPos pos) {
        ListTag out = new ListTag();
        out.add(IntTag.valueOf(pos.getX()));
        out.add(IntTag.valueOf(pos.getY()));
        out.add(IntTag.valueOf(pos.getZ()));
        return out;
    }

    /** Orders are saved with the type's id; copies with the building's class name, one for all houses: those go by their beds. */
    @Nullable
    private static TokenType type(String saved, Blueprint blueprint) {
        if (saved.isEmpty()) return null;
        if (saved.equals(ANY_HOUSE)) return BlueprintRoomGuess.house(BlueprintRoomGuess.beds(blueprint));
        TokenType byId = byId(saved);
        if (byId != null) return byId;
        for (TokenType type : TokenType.values()) {
            if (saved.equals(BlueprintRoomGuess.buildingClassName(type))) return type;
        }
        return null;
    }

    /** Into a file's own tag. */
    void write(CompoundTag info) {
        if (told) info.putString(TYPE_KEY, type == null ? NO_BUILDING : type.savedBuildingType());
        writeStands(info, stands);
        if (door == null || inside == null) return;
        info.put(DOOR_KEY, ints(door));
        info.putString(INSIDE_KEY, inside.getName());
    }

    /** Mirrored, then turned, like the cells round it. */
    BlueprintKind transformed(BlueprintTransform t, Rotation rotation, Mirror mirror) {
        List<Stand> turned = stands.stream().map(stand -> new Stand(moved(t, stand.at()), rotation.rotate(mirror.mirror(stand.facing()))))
                .toList();
        boolean doored = door != null && inside != null;
        return new BlueprintKind(told, type, doored ? moved(t, door) : null,
                doored ? rotation.rotate(mirror.mirror(inside)) : null, turned);
    }

    private static BlockPos moved(BlueprintTransform t, BlockPos cell) {
        return new BlockPos(t.mapX(cell.getX(), cell.getZ()), cell.getY(), t.mapZ(cell.getX(), cell.getZ()));
    }

    /** The same with this many rows put under the building ({@link Foundation}). */
    BlueprintKind raised(int rows) {
        return new BlueprintKind(told, type, door == null ? null : door.above(rows), inside,
                stands.stream().map(stand -> new Stand(stand.at().above(rows), stand.facing())).toList());
    }

    /** The lower half of a door. */
    public static boolean isDoor(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof DoorBlock
                && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
    }
}
