package com.alex.test.ui.screen;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A container screen whose window size may change after it is made, as on 1.21.1. 26.3 made
 * {@link AbstractContainerScreen}'s {@code imageWidth}/{@code imageHeight} final constructor arguments; the mod's
 * screens size their window to the screen in {@code init} (and some per tab), so these fields hide the final ones and
 * the window is centred by them. The inherited ones keep the constructor's size, which vanilla reads only for the
 * click-outside test and the size getters, both overridden here.
 */
public abstract class SizedContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected int imageWidth, imageHeight;

    protected SizedContainerScreen(T menu, Inventory inventory, Component title) {
        this(menu, inventory, title, DEFAULT_IMAGE_WIDTH, DEFAULT_IMAGE_HEIGHT);
    }

    protected SizedContainerScreen(T menu, Inventory inventory, Component title, int imageWidth, int imageHeight) {
        super(menu, inventory, title, imageWidth, imageHeight);
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    @Override
    protected void init() {
        super.init();
        leftPos = (width - imageWidth) / 2;
        topPos = (height - imageHeight) / 2;
    }

    @Override
    protected boolean hasClickedOutside(double mx, double my, int xo, int yo) {
        return mx < xo || my < yo || mx >= xo + imageWidth || my >= yo + imageHeight;
    }

    @Override
    public int getImageWidth() {
        return imageWidth;
    }

    @Override
    public int getImageHeight() {
        return imageHeight;
    }
}
