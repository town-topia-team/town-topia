package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.village.brain.LibraryShow;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;

/**
 * To look at the moves with a library book (docs/features/village-life/2026-12-22-library-reading-animations.md):
 * <pre>
 *   /villager preview library        a figure makes every standing move, at the bookshelf you look at if it is one
 *   /villager preview library sit    the seated ones on the wooden chair you look at; a chair beside it gets a neighbour
 *   /villager preview library stop   takes them away
 * </pre>
 * With real villagers: {@code /vtest library} (LibraryTestCommands).
 */
final class LibraryPreviewCommands {
    private LibraryPreviewCommands() {}

    /** Under {@code /villager preview}. */
    static LiteralArgumentBuilder<CommandSourceStack> previewTree() {
        return Commands.literal("library").executes(LibraryPreviewCommands::standing)
                .then(Commands.literal("sit").executes(LibraryPreviewCommands::seated))
                .then(Commands.literal("stop").executes(LibraryPreviewCommands::stop));
    }

    private static int standing(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        BlockHitResult hit = lookedAt(player);
        int ticks = LibraryShow.standing(player, hit == null ? null : hit.getBlockPos(), hit == null ? null : hit.getDirection());
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.library.no_spot",
                "There is no room for the reader here. Look at a flat, free spot or at a bookshelf."));
        return shows(ctx, ticks);
    }

    private static int seated(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        BlockHitResult hit = lookedAt(player);
        if (hit == null || !(player.level().getBlockState(hit.getBlockPos()).getBlock() instanceof WoodenChairBlock))
            return no(ctx, Tr.c("chat.dynamicvillages.library.no_chair", "Look at a wooden chair close by."));
        int ticks = LibraryShow.seated(player, hit.getBlockPos());
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.library.chair_taken", "Somebody is sitting on that chair."));
        return shows(ctx, ticks);
    }

    @Nullable
    private static BlockHitResult lookedAt(ServerPlayer player) {
        HitResult target = player.pick(6.0D, 1.0F, false);
        return target instanceof BlockHitResult hit && target.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    private static int shows(CommandContext<CommandSourceStack> ctx, int ticks) {
        return yes(ctx, Tr.c("chat.dynamicvillages.library.moves",
                "The reader shows every move with a book once, its name overhead, for about %s seconds. "
                        + "To end it: /villager preview library stop", ticks / 20));
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        return LibraryShow.stop(player) ? yes(ctx, Tr.c("chat.dynamicvillages.library.stopped", "The reader is gone."))
                : no(ctx, Tr.c("chat.dynamicvillages.library.nobody", "Nobody is reading for you here."));
    }

    private static int playerOnly(CommandContext<CommandSourceStack> ctx) {
        return no(ctx, Tr.c("chat.dynamicvillages.library.player_only", "Only a player can do this."));
    }

    private static int yes(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendSuccess(() -> text, false);
        return 1;
    }

    private static int no(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendFailure(text);
        return 0;
    }
}
