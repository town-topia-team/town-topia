package com.alex.test.testkit;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintWriter;
import com.alex.test.village.villagers.builder.project.BlueprintStore;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import com.alex.test.village.villagers.builder.project.BuildProjects;
import com.alex.test.village.villagers.builder.project.GivenBlocks;
import com.alex.test.village.villagers.builder.project.ProjectBlueprints;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builder orders without a desk or a player, for builder scenarios.
 *
 * <pre>
 *   /vtest builder_order &lt;pos&gt; &lt;block&gt; &lt;count&gt;     a row of count blocks east from pos, ordered
 *                                                  for the village there (the desk's spot checks skipped)
 *   /vtest builder_give &lt;villager&gt; &lt;item&gt; &lt;count&gt;   a stand-in player right-clicks the Builder with them
 * </pre>
 */
final class BuilderTestCommands {
    private BuilderTestCommands() {}

    /** The stand-in giver: one entity and one pile of given blocks for every give. */
    private static final com.mojang.authlib.GameProfile GIVER = new com.mojang.authlib.GameProfile(
            UUID.nameUUIDFromBytes("vtest-builder-giver".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            "vtest_giver");

    static List<LiteralArgumentBuilder<CommandSourceStack>> nodes() {
        return List.of(
                Commands.literal("builder_order").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("block", ResourceLocationArgument.id())
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> order(ctx, BlockPosArgument.getBlockPos(ctx, "pos"),
                                                ResourceLocationArgument.getId(ctx, "block"),
                                                IntegerArgumentType.getInteger(ctx, "count")))))),
                Commands.literal("builder_give").then(Commands.argument("villager", StringArgumentType.word())
                        .then(Commands.argument("item", ResourceLocationArgument.id())
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> give(ctx, StringArgumentType.getString(ctx, "villager"),
                                                ResourceLocationArgument.getId(ctx, "item"),
                                                IntegerArgumentType.getInteger(ctx, "count")))))));
    }

    private static int order(CommandContext<CommandSourceStack> ctx, BlockPos pos, ResourceLocation blockId, int count) {
        ServerLevel level = ctx.getSource().getLevel();
        MinecraftServer server = ctx.getSource().getServer();
        VillageManager village = VillageManagerRegistry.get(server).findVillageAt(level, pos);
        if (village == null) return err(ctx, "no village contains " + pos.toShortString());
        Block block = BuiltInRegistries.BLOCK.getOptional(blockId).orElse(Blocks.AIR);
        if (block == Blocks.AIR) return err(ctx, "unknown block " + blockId);
        String name = "test_" + blockId.getPath();
        byte[] bytes;
        try {
            bytes = BlueprintWriter.toBytes(new Blueprint(name, count, 1, 1, List.of(block.defaultBlockState()),
                    new int[count], Map.of(), Map.of(), Blueprint.SourceFormat.STRUCTURE, 0, -1));
        } catch (IOException e) {
            return err(ctx, "blueprint not written: " + e);
        }
        UUID villageId = village.getVillageId();
        String dimension = level.dimension().location().toString();
        BlueprintStore.save(server, bytes).whenCompleteAsync((hash, error) -> {
            if (error != null) {
                DynamicVillages.LOGGER.warn("[TestKit] builder order not saved: {}", error.toString());
                return;
            }
            BuildProjects.Project project = new BuildProjects.Project(UUID.randomUUID(), villageId, dimension, name, hash,
                    pos, count, 1, 1, count, null, level.getGameTime());
            BuildProjects.get(server).add(project);
            ProjectBlueprints.get(server, hash);
            BuildOrders.changed(server, villageId);
            DynamicVillages.LOGGER.info("[TestKit] builder order {} x{} at {}", blockId, count, pos.toShortString());
        }, server);
        return ok(ctx, "ordering " + count + " " + blockId + " at " + pos.toShortString());
    }

    private static int give(CommandContext<CommandSourceStack> ctx, String villagerId, ResourceLocation itemId, int count) {
        MinecraftServer server = ctx.getSource().getServer();
        NpcEntity builder = null;
        VillageManager village = null;
        for (VillageManager mgr : VillageManagerRegistry.get(server).all()) {
            for (VillagerModel model : mgr.getVillagers()) {
                if (StateDump.shortId(model.npcId).equalsIgnoreCase(villagerId)) {
                    builder = model.puppet();
                    village = mgr;
                }
            }
        }
        if (builder == null || !(builder.level() instanceof ServerLevel level)) return err(ctx, "no villager " + villagerId);
        Item item = BuiltInRegistries.ITEM.getOptional(itemId).orElse(Items.AIR);
        if (item == Items.AIR) return err(ctx, "unknown item " + itemId);
        net.minecraftforge.common.util.FakePlayer giver =
                net.minecraftforge.common.util.FakePlayerFactory.get(level, GIVER);
        giver.moveTo(builder.getX(), builder.getY(), builder.getZ());
        giver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, count));
        boolean took = BuildOrders.giveFromHand(builder, giver, InteractionHand.MAIN_HAND);
        int left = giver.getMainHandItem().is(item) ? giver.getMainHandItem().getCount() : 0;
        giver.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        int given = GivenBlocks.get(server).count(village.getVillageId(), giver.getUUID(), item);
        return ok(ctx, String.format("took=%b gave=%d left=%d given=%d", took, count - left, left, given));
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendSuccess(() -> Component.literal("OK " + message), false);
        return 1;
    }

    private static int err(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFailure(Component.literal("ERR " + message));
        return 0;
    }
}
