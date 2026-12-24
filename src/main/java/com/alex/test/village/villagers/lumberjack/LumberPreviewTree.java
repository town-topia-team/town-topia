package com.alex.test.village.villagers.lumberjack;

import com.alex.test.animation.LumberShow;
import com.alex.test.entity.NpcEntity;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The little oak in front of {@code /villager preview lumberjack}: there from his first look at it, gone at his last
 * blow, then a sapling, and the oak again when he starts over. Only empty cells are filled and only what it put down
 * is taken away. The show itself is the working lumberjack's own ({@link LumberShow}), every move once.
 */
public final class LumberPreviewTree {

    /** How the previewed trees end, one after the other: planting and not, plain and proud. */
    private static final int[] ENDINGS = {LumberShow.PLANT, LumberShow.REST | LumberShow.PROUD,
            LumberShow.PLANT | LumberShow.PROUD, LumberShow.REST};

    /** Ticks he stands about between two shows. */
    private static final int PAUSE = 30;
    /** From the trunk's centre to where he stands, as at work (ChopTreeActivity.STAND_DISTANCE). */
    public static final double STAND = 1.5;
    private static final int TRUNK = 5;

    private static final String FOOT = "Foot", OURS = "Ours";

    private final BlockPos foot;
    /** The cells it filled and has not taken back: nothing else is ever touched. */
    private final Set<BlockPos> ours = new LinkedHashSet<>();
    /** A trunk was standing there already: he works at that one and nothing is put down or taken away. */
    private final boolean given;
    private LumberShow show;

    private LumberPreviewTree(BlockPos foot, boolean given) {
        this.foot = foot;
        this.given = given;
    }

    /** The oak of a preview standing here, looking this way. */
    public static LumberPreviewTree inFrontOf(NpcEntity npc) {
        BlockPos foot = footOf(npc, Direction.fromYRot(npc.getYRot()));
        return new LumberPreviewTree(foot, npc.level().getBlockState(foot).is(BlockTags.LOGS));
    }

    /** Somebody put him in front of a trunk: that one will do. */
    public static boolean standsAtATree(NpcEntity npc, Direction facing) {
        return npc.level().getBlockState(footOf(npc, facing)).is(BlockTags.LOGS);
    }

    private static BlockPos footOf(NpcEntity npc, Direction facing) {
        return BlockPos.containing(npc.getX() + facing.getStepX() * STAND, npc.getY() + 0.01,
                npc.getZ() + facing.getStepZ() * STAND);
    }

    /** Saved with the preview, so that what it put down is still taken away after a reload. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong(FOOT, foot.asLong());
        if (!given) tag.putLongArray(OURS, ours.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    public static LumberPreviewTree load(CompoundTag tag) {
        LumberPreviewTree tree = new LumberPreviewTree(BlockPos.of(tag.getLongOr(FOOT, 0L)), !tag.contains(OURS));
        for (long cell : tag.getLongArray(OURS).orElse(new long[0])) tree.ours.add(BlockPos.of(cell));
        return tree;
    }

    /** The ending of the preview's tree with this index ({@code ProfessionAnimationPreview}'s clips). */
    public static int ending(int index) {
        return ENDINGS[Math.floorMod(index, ENDINGS.length)];
    }

    /** The number of a show that starts now ({@link NpcEntity#startLumberShow}), with this ending. */
    public int nextShow(NpcEntity npc, int ending) {
        int number = LumberShow.pack(LumberShow.demoFall(1f), false, true, ending, true, npc.level().getGameTime());
        show = LumberShow.of(number, npc.getId(), 1f);
        return number;
    }

    /** Game ticks a show with this ending takes at this speed, with a pause after it. */
    public static int ticks(int ending, float speed) {
        return (int) Math.ceil((LumberShow.demoFall(1f) + LumberShow.endingTicks(ending, 1f) + PAUSE) / speed);
    }

    /** Server, every tick of a preview: {@code elapsed} game ticks into the show. */
    public void tick(Level level, int elapsed, float speed) {
        if (show == null || given) return;
        if (elapsed == 0) {
            clear(level);
            oak().forEach((pos, state) -> put(level, pos, state));
        }
        if (passes(show.fall(), elapsed, speed)) clear(level);
        if (show.plants() && passes(show.planted(), elapsed, speed)
                && Blocks.OAK_SAPLING.defaultBlockState().canSurvive(level, foot)) {
            put(level, foot, Blocks.OAK_SAPLING.defaultBlockState());
        }
    }

    private static boolean passes(float moment, int elapsed, float speed) {
        return elapsed * speed >= moment && (elapsed - 1) * speed < moment;
    }

    /** Takes away everything it put down that is still there. */
    public void clear(Level level) {
        // from the top down: no log or leaf is left hanging for a tick
        ours.stream().sorted(java.util.Comparator.comparingInt((BlockPos p) -> -p.getY())).forEach(pos -> {
            BlockState there = level.getBlockState(pos);
            if (there.is(Blocks.OAK_LOG) || there.is(Blocks.OAK_LEAVES) || there.is(Blocks.OAK_SAPLING)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
        ours.clear();
    }

    private void put(Level level, BlockPos pos, BlockState state) {
        if (!level.getBlockState(pos).isAir()) return;
        level.setBlock(pos, state, Block.UPDATE_ALL);
        ours.add(pos);
    }

    private Map<BlockPos, BlockState> oak() {
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        for (int y = 0; y < TRUNK; y++) cells.put(foot.above(y), Blocks.OAK_LOG.defaultBlockState());
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int y = TRUNK - 2; y <= TRUNK + 1; y++) {
            int out = y < TRUNK ? 2 : 1;
            for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) {
                if (Math.abs(x) == out && Math.abs(z) == out && (y == TRUNK - 1 || y == TRUNK + 1)) continue;
                cells.putIfAbsent(foot.offset(x, y, z), leaves);
            }
        }
        return cells;
    }
}
