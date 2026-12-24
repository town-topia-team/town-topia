package com.alex.test;

import com.alex.test.town.MayorBook;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * The Mayor's Book (12-21): the Mayor's window in your pocket. Taken for free from the Mayor's Overview; right click
 * inside a village you belong to opens it, elsewhere only the guide's pages and why ({@link MayorBook#open}). The item holds
 * nothing itself: one book works in every village you belong to.
 */
public final class MayorsBookItem extends Item {
    public MayorsBookItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) MayorBook.open(serverPlayer);
        return InteractionResult.SUCCESS; // 1.21.1 sidedSuccess: the hand swings on the client
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Tr.c("item.dynamicvillages.mayors_book.tooltip", "Right click inside your village")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Tr.c("item.dynamicvillages.mayors_book.tooltip.does", "to see and manage it.")
                .withStyle(ChatFormatting.GRAY));
    }
}
