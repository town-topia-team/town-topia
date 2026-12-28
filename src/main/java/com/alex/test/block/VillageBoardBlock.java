package com.alex.test.block;

import com.alex.test.village.letters.VillageBoards;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Village Board: two wide, three high, under a little roof with a lantern, with the letters of people who want to
 * come and the jobs the village offers. A piano with two more parts on top ({@link #ROOF}), so everything that skips a
 * piano (the Builder) skips it too. The bottom right part keeps what hangs on it ({@link VillageBoardBlockEntity}).
 */
public final class VillageBoardBlock extends ZalithPianoBlock implements EntityBlock {
    public static final MapCodec<ZalithPianoBlock> CODEC = simpleCodec(VillageBoardBlock::new);

    /** The two parts on top; they count as upper ones for {@link #HALF}. */
    public static final BooleanProperty ROOF = BooleanProperty.create("roof");

    /** Facing north, in the bottom right part's pixels; matches tools/art/VillageBoard.java. */
    private static final VoxelShape WHOLE_NORTH = Shapes.or(
            Block.box(1, 0, 6, 5, 38, 10),      // posts and their stone feet
            Block.box(27, 0, 6, 31, 38, 10),
            Block.box(0, 0, 5, 6, 2, 11),
            Block.box(26, 0, 5, 32, 2, 11),
            Block.box(5, 9, 6, 27, 34, 10),     // the board and its frame
            Block.box(6, 0, 2, 26, 5, 7),       // flower box
            Block.box(0, 37, 0, 6, 42, 16),     // the roof, in steps
            Block.box(6, 40, 0, 12, 45, 16),
            Block.box(12, 42, 0, 20, 48, 16),
            Block.box(20, 40, 0, 26, 45, 16),
            Block.box(26, 37, 0, 32, 42, 16));
    /** Indexed by side, height (0 to 2), then facing's 2D value. */
    private static final VoxelShape[][][] SHAPES = new VoxelShape[2][3][4];

    static {
        for (Side side : Side.values()) {
            for (int dy = 0; dy < 3; dy++) {
                int dx = side == Side.LEFT ? 1 : 0;
                VoxelShape turned = Shapes.join(WHOLE_NORTH, Shapes.box(dx, dy, 0, dx + 1, dy + 1, 1), BooleanOp.AND)
                        .move(-dx, -dy, 0);
                for (Direction facing : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                    SHAPES[side.ordinal()][dy][facing.get2DDataValue()] = turned;
                    turned = WoodenChairBlock.rotateClockwise(turned);
                }
            }
        }
    }

    public VillageBoardBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(ROOF) ? 15 : 0));   // the lantern hangs between both roof parts
        registerDefaultState(defaultBlockState().setValue(ROOF, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ROOF);
    }

    /** How many blocks above the ground this part is. */
    private static int height(BlockState state) {
        return state.getValue(ROOF) ? 2 : state.getValue(HALF) == DoubleBlockHalf.UPPER ? 1 : 0;
    }

    private static BlockState atHeight(BlockState state, int height) {
        return state.setValue(HALF, height == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER).setValue(ROOF, height == 2);
    }

    @Override
    public MapCodec<? extends ZalithPianoBlock> codec() {
        return CODEC;
    }

    /** The part with the block entity: bottom right, seen by somebody reading the board. */
    public static boolean isMain(BlockState state) {
        return state.getBlock() instanceof VillageBoardBlock && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && state.getValue(SIDE) == Side.RIGHT;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isMain(state) ? new VillageBoardBlockEntity(pos, state) : null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        BlockPos top = context.getClickedPos().above(2);
        if (top.getY() >= context.getLevel().getMaxBuildHeight()) return null;
        for (BlockPos part : List.of(top, top.relative(state.getValue(FACING).getClockWise()))) {
            if (!context.getLevel().getBlockState(part).canBeReplaced(context)) return null;
        }
        return state;
    }

    /** The piano places the four lower parts; the roof goes on last. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        BlockState roof = atHeight(state, 2);
        level.setBlock(pos.above(2), roof, Block.UPDATE_ALL);
        level.setBlock(pos.above(2).relative(state.getValue(FACING).getClockWise()), roof.setValue(SIDE, Side.LEFT), Block.UPDATE_ALL);
        if (level instanceof ServerLevel server) VillageBoards.placed(server, pos, placer);
    }

    /** As the piano's, for six parts: one whose neighbour piece went missing turns to air and takes the rest with it. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        int height = height(state);
        boolean right = state.getValue(SIDE) == Side.RIGHT;
        Direction facing = state.getValue(FACING);
        BlockState expected = null;
        if (direction == Direction.UP && height < 2) expected = atHeight(state, height + 1);
        else if (direction == Direction.DOWN && height > 0) expected = atHeight(state, height - 1);
        else if (direction == (right ? facing.getClockWise() : facing.getCounterClockWise())) {
            expected = state.setValue(SIDE, right ? Side.LEFT : Side.RIGHT);
        }
        return expected != null && neighborState != expected ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected BlockPos mainPos(BlockPos pos, BlockState state) {
        return super.mainPos(state.getValue(ROOF) ? pos.below() : pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer reader) VillageBoards.open(reader, mainPos(pos, state));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(SIDE).ordinal()][height(state)]
                [state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.towntopia.village_board.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.towntopia.village_board.tooltip.letters").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.towntopia.village_board.tooltip.open").withStyle(ChatFormatting.GRAY));
    }
}
