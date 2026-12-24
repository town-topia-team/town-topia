package com.alex.test.block;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/**
 * The item of a piano or its bench (every wood). It shows the block's tooltip, which 1.21.1 read from
 * {@code Block#appendHoverText}; 1.21.11 has no tooltip hook on blocks.
 */
public class PianoBlockItem extends BlockItem {
    public PianoBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        if (getBlock() instanceof ZalithPianoBlock) {
            ZalithPianoBlock.appendTooltip(tooltip);
        } else if (getBlock() instanceof ZalithPianoBenchBlock) {
            ZalithPianoBenchBlock.appendTooltip(tooltip);
        }
    }
}
