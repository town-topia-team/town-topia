package com.alex.test.village.visitors;

import com.alex.test.Tr;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** The Night Peddler's forged letter: handed to a merchant, who reads it ({@link MerchantLetter}). */
public final class ForgedLetterItem extends Item {

    public ForgedLetterItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        for (String line : whatItDoes().split("\n")) tooltip.accept(Component.literal(line).withStyle(ChatFormatting.GRAY));
    }

    /** Its tooltip, also shown on the Night Peddler's screen, where a player decides whether to buy it. */
    public static String whatItDoes() {
        return Tr.s("tooltip.dynamicvillages.forged_letter",
                "A fake note from the merchants' guild.\nRight click a merchant to hand it over.\nIf he believes it, he pays more this visit.\nIf he spots the fake, he pays less.");
    }
}
