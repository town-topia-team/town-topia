package com.alex.test.testkit;

import com.alex.test.ModItems;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.workshop.GolemWorkshops;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Builds a Golem Workshop in the village around that spot, token and all.
 *
 * <pre>
 *   /vtest golem_workshop yard <x> <y> <z>   a stone post with the token; the 7 by 7 yard lies south of it
 *   /vtest golem_workshop hall <x> <y> <z>   a closed hall, 7 by 7 inside and 5 high, its door to the north
 *   /vtest golem_workshop list               the finished workshops of every village
 * </pre>
 * x y z: the north west corner of the 7 by 7 floor, where a villager would stand.
 */
final class GolemWorkshopScenario {
    private static final int SIZE = GolemWorkshopBuilding.YARD_SIZE, HALL_HEIGHT = 5;

    private GolemWorkshopScenario() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("golem_workshop")
                .then(Commands.literal("yard").then(spot(false)))
                .then(Commands.literal("hall").then(spot(true)))
                .then(Commands.literal("list").executes(GolemWorkshopScenario::list));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> spot(boolean hall) {
        return Commands.argument("x", IntegerArgumentType.integer())
                .then(Commands.argument("y", IntegerArgumentType.integer())
                        .then(Commands.argument("z", IntegerArgumentType.integer()).executes(ctx -> build(ctx, hall))));
    }

    private static int build(CommandContext<CommandSourceStack> ctx, boolean hall) {
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos corner = new BlockPos(IntegerArgumentType.getInteger(ctx, "x"),
                IntegerArgumentType.getInteger(ctx, "y"), IntegerArgumentType.getInteger(ctx, "z"));
        VillageManager village = VillageManagerRegistry.get(ctx.getSource().getServer()).findVillageAt(level, corner);
        if (village == null) return fail(ctx, "no village contains " + corner.toShortString());

        BlockPos framePos = hall ? hall(level, corner) : yard(level, corner);
        // Beside the back wall, clear of the 3 by 3 floor in the middle.
        put(level, corner.offset(0, 0, SIZE - 1), Blocks.STONECUTTER);
        put(level, corner.offset(SIZE - 1, 0, SIZE - 1), Blocks.ANVIL);

        // The yard's token looks south over its yard, the hall's hangs outside over the door.
        ItemFrame frame = ScenarioBuilder.placeEmptyFrame(level, framePos, hall ? Direction.NORTH : Direction.SOUTH);
        ItemStack token = new ItemStack(ModItems.GOLEM_WORKSHOP.get());
        VillageTokenBinding.bind(token, village);
        frame.setItem(token, false);
        village.rebuildNow(level);

        for (Building building : village.getBuildings())
            if (building instanceof GolemWorkshopBuilding shop && shop.getItemFrameId().equals(frame.getUUID()))
                return ok(ctx, (hall ? "hall" : "yard") + " frame=" + framePos.toShortString() + " valid=" + shop.isValid()
                        + " plinth=" + shop.plinth() + " stonecutter=" + shop.stonecutter() + " anvil=" + shop.anvil());
        return fail(ctx, (hall ? "hall" : "yard") + " was not registered, frame=" + framePos.toShortString());
    }

    /** Level ground and a post two high at the middle of its north edge; the frame hangs on the post. */
    private static BlockPos yard(ServerLevel level, BlockPos corner) {
        for (int x = 0; x < SIZE; x++)
            for (int z = 0; z < SIZE; z++) {
                put(level, corner.offset(x, -1, z), Blocks.GRASS_BLOCK);
                for (int y = 0; y < HALL_HEIGHT; y++) put(level, corner.offset(x, y, z), Blocks.AIR);
            }
        BlockPos post = corner.offset(SIZE / 2, 0, -1);
        put(level, post, Blocks.STONE_BRICKS);
        put(level, post.above(), Blocks.STONE_BRICKS);
        return post.above().south();
    }

    private static BlockPos hall(ServerLevel level, BlockPos corner) {
        for (int x = -1; x <= SIZE; x++)
            for (int z = -1; z <= SIZE; z++) {
                boolean wall = x < 0 || z < 0 || x == SIZE || z == SIZE;
                put(level, corner.offset(x, -1, z), Blocks.STONE);
                for (int y = 0; y < HALL_HEIGHT; y++)
                    put(level, corner.offset(x, y, z), wall ? Blocks.STONE_BRICKS : Blocks.AIR);
                put(level, corner.offset(x, HALL_HEIGHT, z), Blocks.OAK_PLANKS);
            }
        BlockPos door = corner.offset(SIZE / 2, 0, -1);
        ScenarioBuilder.placeDoor(level, door, Direction.NORTH);
        BlockPos frame = door.above(2).north();
        put(level, frame, Blocks.AIR);
        return frame;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        int found = 0;
        for (VillageManager village : VillageManagerRegistry.get(ctx.getSource().getServer()).all())
            for (var shop : GolemWorkshops.of(village)) {
                ctx.getSource().sendSuccess(() -> Component.literal(shop.toString()), false);
                found++;
            }
        return ok(ctx, found + " finished golem workshop(s)");
    }

    private static void put(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), 3);
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendSuccess(() -> Component.literal("OK " + message), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFailure(Component.literal("ERR " + message));
        return 0;
    }
}
