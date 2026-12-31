package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static com.alex.test.ui.screen.mayor.MayorLook.TEXT;

/** Drawing pieces of the Village Board's window, shared by its pages. */
final class BoardPaint {

    static final int GREEN = 0xFF8FD096;
    /** Over faces and items, still under the hover text. */
    static final float ABOVE = 250F;
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("textures/block/deepslate_tiles.png");
    /** Text that is too long is drawn smaller, down to this; only past it a word is cut. */
    static final float LEAST_TEXT = 0.6F;

    private BoardPaint() {}

    private static Font font() { return Minecraft.getInstance().font; }

    static void fill(GuiGraphics graphics, Box box, int color) { graphics.fill(box.x(), box.y(), box.right(), box.bottom(), color); }

    static void box(GuiGraphics graphics, Box box, int inside, int line) {
        fill(graphics, box, line);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, inside);
    }

    static void outline(GuiGraphics graphics, Box box, int color) {
        graphics.fill(box.x(), box.y(), box.right(), box.y() + 1, color);
        graphics.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), color);
        graphics.fill(box.x(), box.y() + 1, box.x() + 1, box.bottom() - 1, color);
        graphics.fill(box.right() - 1, box.y() + 1, box.right(), box.bottom() - 1, color);
    }

    static void dashed(GuiGraphics graphics, Box box, int color) {
        fill(graphics, box, 0x30000000);
        for (int i = 0; i < box.w(); i += 6) {
            int end = Math.min(box.x() + i + 3, box.right());
            graphics.fill(box.x() + i, box.y(), end, box.y() + 1, color);
            graphics.fill(box.x() + i, box.bottom() - 1, end, box.bottom(), color);
        }
        for (int i = 0; i < box.h(); i += 6) {
            int end = Math.min(box.y() + i + 3, box.bottom());
            graphics.fill(box.x(), box.y() + i, box.x() + 1, end, color);
            graphics.fill(box.right() - 1, box.y() + i, box.right(), end, color);
        }
    }

    /** Dark stone under a path or a poster, with a breath of its colour. */
    static void stone(GuiGraphics graphics, Box box, int color) {
        graphics.blit(STONE, box.x(), box.y(), 0, 0, box.w(), box.h(), 16, 16);
        fill(graphics, box, 0xB0101214);
        fill(graphics, box, color);
    }

    /** A coloured ribbon with a point on its right side, {@code point} wide. */
    static void ribbon(GuiGraphics graphics, Box box, int color, int point) {
        fill(graphics, box, color);
        graphics.fill(box.x(), box.y(), box.right(), box.y() + 1, 0x50FFFFFF);
        graphics.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), 0x60000000);
        for (int i = 0; i < box.h() / 2; i++) {
            int out = point - i * 2 * point / box.h();
            if (out <= 0) break;
            graphics.fill(box.right(), box.y() + i, box.right() + out, box.y() + i + 1, color);
            graphics.fill(box.right(), box.bottom() - 1 - i, box.right() + out, box.bottom() - i, color);
        }
    }

    /** From the left, and never wider than {@code room}: drawn smaller when it has to be. Returns the width it took. */
    static int text(GuiGraphics graphics, String text, int x, int y, int room, int color) {
        Font font = font();
        int width = font.width(text);
        if (width <= room) {
            graphics.drawString(font, text, x, y, color, false);
            return width;
        }
        float scale = Math.max(LEAST_TEXT, room / (float) width);
        String shown = width * scale > room + 0.5F ? MayorLook.trim(text, (int) (room / scale)) : text;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y + 4F - 4F * scale, 0F);
        graphics.pose().scale(scale, scale, 1F);
        graphics.drawString(font, shown, 0, 0, color, false);
        graphics.pose().popPose();
        return Math.min(room, Math.round(font.width(shown) * scale));
    }

    static void right(GuiGraphics graphics, String text, int right, int y, int room, int color) {
        text(graphics, text, right - Math.min(room, font().width(text)), y, room, color);
    }

    static void middle(GuiGraphics graphics, String text, Box in, int y, int color) {
        int room = in.w() - 2, width = Math.min(room, font().width(text));
        text(graphics, text, in.x() + (in.w() - width) / 2, y, room, color);
    }

    /** Wrapped text of at most {@code most} lines; returns the y under it. */
    static int paragraph(GuiGraphics graphics, String text, int x, int y, int w, int most, int color, boolean middle) {
        List<FormattedCharSequence> lines = font().split(Component.literal(text), w);
        int step = color == TEXT ? 11 : 10;
        int count = Math.min(most, lines.size());
        for (int i = 0; i < count; i++) {
            FormattedCharSequence line = lines.get(i);
            graphics.drawString(font(), line, middle ? x + (w - font().width(line)) / 2 : x, y + i * step, color, false);
        }
        return y + count * step;
    }

    /** At the smallest size text is drawn in, over several lines. */
    static void smallLines(GuiGraphics graphics, String text, int x, int y, int w, int most, int color) {
        List<FormattedCharSequence> lines = font().split(Component.literal(text), (int) (w / LEAST_TEXT));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(LEAST_TEXT, LEAST_TEXT, 1F);
        for (int i = 0; i < Math.min(most, lines.size()); i++) graphics.drawString(font(), lines.get(i), 0, i * 9, color, false);
        graphics.pose().popPose();
    }

    static int lines(String text, int w) { return font().split(Component.literal(text), w).size(); }

    static void bar(GuiGraphics graphics, int x, int y, int w, int h, float share, int color) {
        graphics.fill(x, y, x + w, y + h, 0xFF0C0C0C);
        int inner = Math.round((w - 2) * Math.clamp(share, 0F, 1F));
        if (inner > 0) graphics.fill(x + 1, y + 1, x + 1 + inner, y + h - 1, color);
    }

    /** 8 by 8. */
    static void tick(GuiGraphics graphics, int x, int y, int color) {
        int[] heights = {4, 5, 6, 5, 4, 3, 2, 1};
        for (int i = 0; i < 8; i++) graphics.fill(x + i, y + heights[i], x + i + 1, y + heights[i] + 2, color);
    }

    /** {@code size} pixels wide and high. */
    static void item(GuiGraphics graphics, ItemStack stack, float x, float y, float size) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(size / 16F, size / 16F, 1F);
        graphics.renderFakeItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    /** Runs {@code what} over everything drawn so far. */
    static void above(GuiGraphics graphics, Runnable what) {
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, ABOVE);
        what.run();
        graphics.pose().popPose();
    }
}
