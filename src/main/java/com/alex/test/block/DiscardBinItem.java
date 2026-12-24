package com.alex.test.block;

import com.alex.test.Tr;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

/** The Discard Bin's item: its hover says where it goes and what happens to what is in it (round 7). */
public final class DiscardBinItem extends BlockItem {
    public DiscardBinItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Tr.c("block.towntopia.discard_bin.tooltip.1", "Place it in a storage room.").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Tr.c("block.towntopia.discard_bin.tooltip.2", "At dawn the village puts what is over a limit in here.")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Tr.c("block.towntopia.discard_bin.tooltip.3", "The next dawn it is emptied.").withStyle(ChatFormatting.GRAY));
    }
}
