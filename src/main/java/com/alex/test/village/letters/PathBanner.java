package com.alex.test.village.letters;

import com.alex.test.Tr;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;

/** What a complete path of the Village Board gives the village: one of Minecraft's own banners, with its own patterns. */
public final class PathBanner {

    private PathBanner() {}

    public static ItemStack of(BoardPath path, String village, HolderLookup.Provider registries) {
        HolderGetter<BannerPattern> patterns = registries.lookupOrThrow(Registries.BANNER_PATTERN);
        ItemStack banner = new ItemStack(switch (path) {
            case LAND -> Items.GREEN_BANNER;
            case CRAFT -> Items.ORANGE_BANNER;
            case LIFE -> Items.RED_BANNER;
            case SAFETY -> Items.PURPLE_BANNER;
        });
        BannerPatternLayers.Builder layers = new BannerPatternLayers.Builder();
        switch (path) {
            case LAND -> layers.addIfRegistered(patterns, BannerPatterns.FLOWER, DyeColor.YELLOW);
            case CRAFT -> layers.addIfRegistered(patterns, BannerPatterns.BRICKS, DyeColor.BROWN)
                    .addIfRegistered(patterns, BannerPatterns.RHOMBUS_MIDDLE, DyeColor.YELLOW);
            case LIFE -> layers.addIfRegistered(patterns, BannerPatterns.CIRCLE_MIDDLE, DyeColor.YELLOW);
            case SAFETY -> layers.addIfRegistered(patterns, BannerPatterns.STRAIGHT_CROSS, DyeColor.YELLOW);
        }
        layers.addIfRegistered(patterns, BannerPatterns.BORDER, DyeColor.BLACK);
        banner.set(DataComponents.BANNER_PATTERNS, layers.build());
        banner.set(DataComponents.CUSTOM_NAME, (switch (path) {
            case LAND -> Tr.c("item.dynamicvillages.banner.land", "Land Banner of %s", village);
            case CRAFT -> Tr.c("item.dynamicvillages.banner.craft", "Craft Banner of %s", village);
            case LIFE -> Tr.c("item.dynamicvillages.banner.life", "Life Banner of %s", village);
            case SAFETY -> Tr.c("item.dynamicvillages.banner.safety", "Safety Banner of %s", village);
        }).copy().withStyle(style -> style.withItalic(false)));
        return banner;
    }
}
