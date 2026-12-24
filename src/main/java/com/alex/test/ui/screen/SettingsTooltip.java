package com.alex.test.ui.screen;

import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Draws a vanilla-looking tooltip with every line evenly spaced. Vanilla treats
 * the first line as an item name and leaves a gap under it, which splits our
 * wrapped sentences in the middle.
 */
public final class SettingsTooltip {
    private static final int LINE_HEIGHT = 10;

    /** Widest a line may run before it wraps; hand-broken lines stay well under it. */
    private static final int MAX_WIDTH = 220;

    private SettingsTooltip() {
    }

    /** Text with "\n" line breaks, each line wrapped again if it runs too wide. */
    public static void render(GuiGraphicsExtractor graphics, Font font, String text, int mouseX, int mouseY) {
        if (text == null || text.isEmpty()) return;
        List<Component> lines = new java.util.ArrayList<>();
        for (String paragraph : text.split("\n")) {
            for (net.minecraft.network.chat.FormattedText part : font.getSplitter()
                    .splitLines(paragraph, MAX_WIDTH, net.minecraft.network.chat.Style.EMPTY)) {
                lines.add(Component.literal(part.getString()));
            }
        }
        render(graphics, font, lines, mouseX, mouseY);
    }

    /**
     * On 26.3 vanilla's deferred tooltip (drawn over everything at the end of the frame, as 1.21.1's z 400 box was)
     * spaces every line evenly when it is not told to leave the item-name gap, so it is used as it is.
     */
    public static void render(GuiGraphicsExtractor graphics, Font font, List<Component> lines, int mouseX, int mouseY) {
        if (lines.isEmpty()) return;
        List<FormattedCharSequence> text = new java.util.ArrayList<>(lines.size());
        for (Component line : lines) text.add(line.getVisualOrderText());
        graphics.setTooltipForNextFrame(font, text, DefaultTooltipPositioner.INSTANCE, mouseX, mouseY, true);
    }
}
