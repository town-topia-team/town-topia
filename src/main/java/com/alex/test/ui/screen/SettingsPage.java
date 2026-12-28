package com.alex.test.ui.screen;

import com.alex.test.ui.GenericSettingsMenu;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import javax.annotation.Nullable;

/**
 * A settings tab drawn by hand instead of as the plain row list: the Bard's Music, the Cook's
 * Menu. Every value is still one of the schema's rows, so the server and the saved settings do
 * not know the difference.
 */
abstract class SettingsPage {

    /** The hand-drawn tab of this villager's settings, or null: then every tab is a plain list. */
    @Nullable
    static SettingsPage of(GenericSettingsMenu menu) {
        SettingsPage page = BardMusicPage.of(menu);
        return page != null ? page : CookMenuPage.of(menu);
    }

    /** The tab it stands on. */
    abstract int section();

    /** The window's height while it is open. */
    abstract int height();

    abstract void render(GuiGraphics graphics, Font font, int left, int top, int mouseX, int mouseY);

    abstract boolean mouseClicked(int left, int top, double mouseX, double mouseY);

    abstract boolean mouseDragged(int top, double mouseY);

    abstract boolean mouseReleased();

    abstract boolean mouseScrolled(int left, int top, double mouseX, double mouseY, double scrollY);

    /** One client tick while it is shown. */
    void tick() {}
}
