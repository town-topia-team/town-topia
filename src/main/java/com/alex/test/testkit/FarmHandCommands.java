package com.alex.test.testkit;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A player's hand in a field, for farmer scenarios. The farmers only take a real player's word for what belongs on a
 * plot, so this one is no {@code FakePlayer}; {@code machine} true uses one, as other mods' machines do.
 *
 * <pre>
 *   /vtest farm_hand break &lt;from&gt; &lt;to&gt; &lt;machine&gt;          breaks every block in the box, top layer first
 *   /vtest farm_hand use &lt;from&gt; &lt;to&gt; &lt;item&gt; &lt;machine&gt;     right-clicks the top of every block in it with the item
 * </pre>
 */
final class FarmHandCommands {
    private FarmHandCommands() {}

    private static final GameProfile NAME = new GameProfile(
            UUID.nameUUIDFromBytes("vtest-farm-hand".getBytes(StandardCharsets.UTF_8)), "vtest_hand");

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("farm_hand")
                .then(Commands.literal("break").then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .then(Commands.argument("machine", BoolArgumentType.bool())
                                        .executes(ctx -> act(ctx, null))))))
                .then(Commands.literal("use").then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .then(Commands.argument("item", ResourceLocationArgument.id())
                                        .then(Commands.argument("machine", BoolArgumentType.bool())
                                                .executes(ctx -> act(ctx, ResourceLocationArgument.getId(ctx, "item"))))))));
    }

    private static int act(CommandContext<CommandSourceStack> ctx, ResourceLocation itemId) {
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from"), to = BlockPosArgument.getBlockPos(ctx, "to");
        Item item = itemId == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(itemId).orElse(Items.AIR);
        if (itemId != null && item == Items.AIR) return say(ctx, false, "unknown item " + itemId);
        ServerPlayer hand = BoolArgumentType.getBool(ctx, "machine") ? FakePlayerFactory.get(level, NAME) : new Hand(level);
        hand.moveTo(from.getX() + 0.5, from.getY() + 3, from.getZ() + 0.5);
        int done = 0, tried = 0;
        for (int y = Math.max(from.getY(), to.getY()); y >= Math.min(from.getY(), to.getY()); y--) {
            for (BlockPos at : BlockPos.betweenClosed(from.getX(), y, from.getZ(), to.getX(), y, to.getZ())) {
                BlockPos pos = at.immutable();
                if (level.getBlockState(pos).isAir()) continue;
                tried++;
                if (item == Items.AIR) {
                    if (hand.gameMode.destroyBlock(pos)) done++;
                    continue;
                }
                hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
                if (hand.gameMode.useItemOn(hand, level, hand.getMainHandItem(), InteractionHand.MAIN_HAND, top).consumesAction()) done++;
                hand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        }
        return say(ctx, true, "done=" + done + " tried=" + tried);
    }

    private static int say(CommandContext<CommandSourceStack> ctx, boolean fine, String text) {
        if (fine) ctx.getSource().sendSuccess(() -> Component.literal("OK " + text), false);
        else ctx.getSource().sendFailure(Component.literal("ERR " + text));
        return fine ? 1 : 0;
    }

    /** A player nobody is connected to and who is never in the world. */
    private static final class Hand extends ServerPlayer {
        Hand(ServerLevel level) {
            super(level.getServer(), level, NAME, ClientInformation.createDefault());
            connection = new Silence(level.getServer(), this);
        }
    }

    private static final class Silence extends ServerGamePacketListenerImpl {
        Silence(MinecraftServer server, ServerPlayer player) {
            super(server, new Connection(PacketFlow.SERVERBOUND), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void tick() {}

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, @org.jetbrains.annotations.Nullable PacketSendListener listener) {}
    }
}
