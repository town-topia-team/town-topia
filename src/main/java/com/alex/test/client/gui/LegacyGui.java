package com.alex.test.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the 1.21.1 meaning of the mod's GUI code on 1.21.11 (and 26.3), so hundreds of call sites did not need rewriting by hand.
 *
 * <ul>
 *   <li><b>Text colours.</b> 1.21.1's {@code Font} drew a colour with no alpha byte ({@code 0xRRGGBB}) opaque;
 *       1.21.6+'s {@link GuiGraphics#drawString} skips it. {@link #opaque} applies the old rule.</li>
 *   <li><b>Input.</b> On 26.3 this converted SDL's button and modifier numbers back to GLFW's; 1.21.11 uses GLFW's,
 *       so {@link #button} and {@link #mods} pass them through.</li>
 * </ul>
 */
public final class LegacyGui {
    private LegacyGui() {
    }

    // --- text -----------------------------------------------------------------------------------------------

    /** 1.21.1 {@code Font.adjustColor}: an alpha under 4 meant "opaque". */
    public static int opaque(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    public static int text(GuiGraphics g, Font font, @Nullable String text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphics g, Font font, @Nullable String text, int x, int y, int color, boolean shadow) {
        if (text == null) {
            return 0;
        }
        g.drawString(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int text(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphics g, Font font, Component text, int x, int y, int color, boolean shadow) {
        g.drawString(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int text(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        g.drawString(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static void drawCenteredString(GuiGraphics g, Font font, String text, int x, int y, int color) {
        g.drawCenteredString(font, text, x, y, opaque(color));
    }

    public static void drawCenteredString(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        g.drawCenteredString(font, text, x, y, opaque(color));
    }

    public static void drawCenteredString(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int color) {
        g.drawCenteredString(font, text, x, y, opaque(color));
    }

    /** 1.21.1 {@code drawWordWrap} drew without a shadow. */
    public static void wordWrap(GuiGraphics g, Font font, FormattedText text, int x, int y, int width, int color) {
        g.drawWordWrap(font, text, x, y, width, opaque(color), false);
    }

    // --- input ----------------------------------------------------------------------------------------------
    // 1.21.11 still numbers buttons and modifiers the GLFW way (left 0, right 1, middle 2; shift 1, ctrl 2, alt 4), as
    // 1.21.1 did, so these are identities here. They stay so the ui/ code is the same as on the 1.21.11 port (SDL).

    /** The GLFW button number (left 0, right 1, middle 2). */
    public static int button(int button) {
        return button;
    }

    public static int button(MouseButtonEvent event) {
        return event.button();
    }

    /** An event for forwarding a click the mod's code handled in GLFW numbers. */
    public static MouseButtonEvent mouse(double x, double y, int glfwButton) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(glfwButton, 0));
    }

    public static MouseButtonEvent mouse(double x, double y, int glfwButton, int glfwModifiers) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(glfwButton, glfwModifiers));
    }

    /** GLFW modifier bits (shift 1, ctrl 2, alt 4, super 8). */
    public static int mods(int modifiers) {
        return modifiers;
    }

    /** A key event for forwarding a key the mod's code handled as (key, scancode, GLFW modifiers). */
    public static KeyEvent key(int key, int scancode, int glfwModifiers) {
        return new KeyEvent(key, scancode, glfwModifiers);
    }

    /** 1.21.1 {@code Screen.hasShiftDown()}. */
    public static boolean hasShiftDown() {
        return Minecraft.getInstance().hasShiftDown();
    }

    /** 1.21.1 {@code Screen.hasControlDown()}. */
    public static boolean hasControlDown() {
        return Minecraft.getInstance().hasControlDown();
    }

    public static boolean hasAltDown() {
        return Minecraft.getInstance().hasAltDown();
    }

    // --- added for the ui/ port ---------------------------------------------------------------------------

    /** 1.21.1 {@code drawString} at a fractional position (1.21.11's drawString takes ints): the pose carries the fraction. */
    public static void text(GuiGraphics g, Font font, @Nullable String text, float x, float y, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.drawString(font, text, 0, 0, opaque(color), shadow);
        g.pose().popMatrix();
    }
}
