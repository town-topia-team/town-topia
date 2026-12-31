package com.alex.test.village.golem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A golem that is still blocks: the real blocks in the world plus this entry in {@link GolemBook}. Always upright:
 * magic runs through it from the feet up and the golem stands where its legs stood, which a lying shape has no room for.
 *
 * @param base     the legs block; the golem will stand in it
 * @param front    the way it looks; the arms are to its sides
 * @param madeBy   the villager or player who made it, or null (a dispenser with nobody near)
 * @param finished false while the Sculptor is still stacking it
 * @param shaped   how far it is carved ({@link GolemCarving}); all of it before it can be woken
 * @param core     the fallen golem it is put together from again, or null for a new one
 * @param name     what a player called it with a name tag, "" for nothing
 * @param helper   the job asked to lend a hand; the golem takes after it once one has ({@code helps} above 0)
 * @param helps    how often one has
 * @param kind     what it is made of
 */
public record GolemStatue(UUID id, UUID village, ResourceKey<Level> dimension, BlockPos base, Direction front,
                          @Nullable UUID madeBy, boolean finished, int shaped, @Nullable UUID core, String name, GolemHelper helper, int helps,
                          GolemKind kind) {

    public GolemStatue(UUID id, UUID village, ResourceKey<Level> dimension, BlockPos base, Direction front, @Nullable UUID madeBy, boolean finished, int shaped, GolemKind kind) {
        this(id, village, dimension, base, front, madeBy, finished, shaped, null, "", GolemHelper.NONE, 0, kind);
    }

    /** Whole and carved: all it needs now is the magic. */
    public boolean isReady() {
        return finished && shaped >= GolemCarving.WHOLE;
    }

    public BlockPos at(GolemPart part) {
        int x = front.getStepX(), z = front.getStepZ();
        return base.offset(part.x(x, z), part.up, part.z(x, z));
    }

    /** Its spots, legs first; for an unfinished one also those still empty. */
    public List<BlockPos> blocks() {
        List<BlockPos> out = new ArrayList<>(kind.parts.size());
        for (GolemPart part : kind.parts) out.add(at(part));
        return out;
    }

    public boolean covers(BlockPos pos) {
        if (Math.abs(pos.getX() - base.getX()) > 1 || Math.abs(pos.getZ() - base.getZ()) > 1) return false;
        return blocks().contains(pos);
    }

    boolean sharesBlockWith(GolemStatue other) {
        if (!dimension.equals(other.dimension)) return false;
        for (BlockPos pos : other.blocks()) if (covers(pos)) return true;
        return false;
    }

    /** All its chunks are there to be looked at. */
    public boolean isLoaded(Level level) {
        for (BlockPos pos : blocks()) if (!level.isLoaded(pos)) return false;
        return true;
    }

    /** The next block to put down, or null when all of them are there. Only for a loaded statue. */
    @Nullable
    public GolemPart missing(LevelReader level) {
        return missing(level, kind, base, front);
    }

    @Nullable
    static GolemPart missing(LevelReader level, GolemKind kind, BlockPos base, Direction front) {
        return GolemPart.missing(kind, front.getStepX(), front.getStepZ(), cells(level, base));
    }

    /**
     * The way the finished golem shape under this pumpkin looks, or null when there is none standing upright.
     */
    @Nullable
    static Direction frontUnder(LevelReader level, GolemKind kind, BlockPos head) {
        BlockState pumpkin = level.getBlockState(head);
        if (cell(pumpkin) != GolemPart.Cell.PUMPKIN) return null;
        Direction face = pumpkin.getValue(CarvedPumpkinBlock.FACING);
        int[] front = GolemPart.frontOf(kind, face.getStepX(), face.getStepZ(), cells(level, head.below(kind.head().up)));
        return front == null ? null : Direction.fromDelta(front[0], 0, front[1]);
    }

    private static GolemPart.Cells cells(LevelReader level, BlockPos base) {
        return (x, y, z) -> cell(level.getBlockState(base.offset(x, y, z)));
    }

    private static GolemPart.Cell cell(BlockState state) {
        if (state.is(Blocks.IRON_BLOCK)) return GolemPart.Cell.IRON;
        if (state.is(Blocks.SNOW_BLOCK)) return GolemPart.Cell.SNOW;
        if (CopperBlocks.isOne(state)) return GolemPart.Cell.COPPER;
        if (state.is(Blocks.CARVED_PUMPKIN) || state.is(Blocks.JACK_O_LANTERN)) return GolemPart.Cell.PUMPKIN;
        return state.isAir() ? GolemPart.Cell.AIR : GolemPart.Cell.OTHER;
    }

    public static boolean fits(LevelReader level, GolemKind kind, BlockPos pos, GolemPart part) {
        return part.fits(kind, cell(level.getBlockState(pos)));
    }

    /** Whether such a block can be one of this statue's: a stray one of another kind stands in the way, no more. */
    boolean isPartBlock(BlockState state) {
        GolemPart.Cell cell = cell(state);
        return kind.parts.stream().anyMatch(part -> part.fits(kind, cell));
    }

    GolemStatue asFinished() {
        return finished ? this : new GolemStatue(id, village, dimension, base, front, madeBy, true, shaped, core, name, helper, helps, kind);
    }

    GolemStatue turnedTo(Direction way) {
        return new GolemStatue(id, village, dimension, base, way, madeBy, finished, shaped, core, name, helper, helps, kind);
    }

    GolemStatue carvedTo(int amount) {
        return new GolemStatue(id, village, dimension, base, front, madeBy, finished, amount, core, name, helper, helps, kind);
    }

    GolemStatue from(@Nullable UUID fallen) {
        return new GolemStatue(id, village, dimension, base, front, madeBy, finished, shaped, fallen, name, helper, helps, kind);
    }

    GolemStatue called(String newName) {
        return new GolemStatue(id, village, dimension, base, front, madeBy, finished, shaped, core, newName, helper, helps, kind);
    }

    /** The player asks another job to lend a hand; too late once one has. */
    GolemStatue askedFor(GolemHelper job) {
        return helps > 0 ? this : new GolemStatue(id, village, dimension, base, front, madeBy, finished, shaped, core, name, job, 0, kind);
    }

    GolemStatue helped() {
        return new GolemStatue(id, village, dimension, base, front, madeBy, finished, shaped, core, name, helper, helps + 1, kind);
    }

    /** The rest of a statue that had lost a block is built on: it keeps the name it was given and whoever has lent a hand with it. */
    GolemStatue goesOnFrom(GolemStatue before) {
        return new GolemStatue(id, village, dimension, base, front, madeBy, finished, shaped, core, before.name, before.helper, before.helps, kind);
    }

    /** Whom the finished golem takes after. */
    public GolemHelper takesAfter() {
        return helps > 0 ? helper : GolemHelper.NONE;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putString("Dimension", dimension.location().toString());
        tag.putLong("Base", base.asLong());
        tag.putString("Front", front.getName());
        if (madeBy != null) tag.putUUID("MadeBy", madeBy);
        tag.putBoolean("Finished", finished);
        tag.putInt("Shaped", shaped);
        if (core != null) tag.putUUID("Core", core);
        if (!name.isEmpty()) tag.putString("Name", name);
        if (helper != GolemHelper.NONE) tag.putString("Helper", helper.name());
        if (helps > 0) tag.putInt("Helps", helps);
        if (kind != GolemKind.IRON) tag.putString("Kind", kind.name());
        return tag;
    }

    /** Throws when the entry makes no sense; the book leaves it out then. */
    static GolemStatue load(UUID village, CompoundTag tag) {
        Direction front = Direction.byName(tag.getString("Front"));
        if (front == null || front.getAxis() == Direction.Axis.Y) throw new IllegalArgumentException("no front");
        if (!tag.contains("Base")) throw new IllegalArgumentException("no place");
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("Dimension")));
        return new GolemStatue(tag.getUUID("Id"), village, dimension, BlockPos.of(tag.getLong("Base")), front,
                tag.hasUUID("MadeBy") ? tag.getUUID("MadeBy") : null, tag.getBoolean("Finished"),
                Math.max(0, Math.min(GolemCarving.WHOLE, tag.getInt("Shaped"))),
                tag.hasUUID("Core") ? tag.getUUID("Core") : null, tag.getString("Name"),
                GolemHelper.byName(tag.getString("Helper")), Math.max(0, tag.getInt("Helps")), GolemKind.byName(tag.getString("Kind")));
    }
}
