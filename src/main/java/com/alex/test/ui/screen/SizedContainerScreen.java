package com.alex.test.ui.screen;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A container screen whose window size may change after it is made. On 1.21.11 this hid {@link AbstractContainerScreen}'s
 * final {@code imageWidth}/{@code imageHeight}; on 1.21.11 they are plain protected fields again (as on 1.21.1), so it
 * only keeps the two-size constructor the screens share across ports.
 */
public abstract class SizedContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected static final int DEFAULT_IMAGE_WIDTH = 176;
    protected static final int DEFAULT_IMAGE_HEIGHT = 166;

    protected SizedContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    protected SizedContainerScreen(T menu, Inventory inventory, Component title, int imageWidth, int imageHeight) {
        super(menu, inventory, title);
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }
}
