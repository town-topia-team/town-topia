package com.alex.test.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the 1.21.1 meaning of the mod's GUI code on 26.3, so hundreds of call sites did not need rewriting by hand.
 *
 * <ul>
 *   <li><b>Text colours.</b> 1.21.1's {@code Font} drew a colour with no alpha byte ({@code 0xRRGGBB}) opaque;
 *       26.3's {@link GuiGraphicsExtractor#text} skips it. {@link #opaque} applies the old rule.</li>
 *   <li><b>Mouse buttons.</b> 26.3 runs on SDL, which numbers buttons left 1, middle 2, right 3; the mod's
 *       handlers compare against GLFW's left 0, right 1, middle 2. {@link #button} converts back.</li>
 *   <li><b>Modifier keys.</b> SDL's modifier mask (shift 3, ctrl 192, alt 768) becomes GLFW's (1, 2, 4).</li>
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

    public static int text(GuiGraphicsExtractor g, Font font, @Nullable String text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphicsExtractor g, Font font, @Nullable String text, int x, int y, int color, boolean shadow) {
        if (text == null) {
            return 0;
        }
        g.text(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int text(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color, boolean shadow) {
        g.text(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int text(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color) {
        return text(g, font, text, x, y, color, true);
    }

    public static int text(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        g.text(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static void centeredText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.centeredText(font, text, x, y, opaque(color));
    }

    public static void centeredText(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        g.centeredText(font, text, x, y, opaque(color));
    }

    public static void centeredText(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color) {
        g.centeredText(font, text, x, y, opaque(color));
    }

    /** 1.21.1 {@code drawWordWrap} drew without a shadow. */
    public static void wordWrap(GuiGraphicsExtractor g, Font font, FormattedText text, int x, int y, int width, int color) {
        g.textWithWordWrap(font, text, x, y, width, opaque(color), false);
    }

    // --- input ----------------------------------------------------------------------------------------------

    /** The GLFW button number (left 0, right 1, middle 2, then 3..7) for an SDL button. */
    public static int button(int sdlButton) {
        return switch (sdlButton) {
            case 1 -> 0;
            case 3 -> 1;
            case 2 -> 2;
            default -> sdlButton - 1;
        };
    }

    public static int button(MouseButtonEvent event) {
        return button(event.button());
    }

    /** The SDL button number for a GLFW one; the inverse of {@link #button(int)}. */
    public static int sdlButton(int glfwButton) {
        return switch (glfwButton) {
            case 0 -> 1;
            case 1 -> 3;
            case 2 -> 2;
            default -> glfwButton + 1;
        };
    }

    /** An event for forwarding a click the mod's code handled in GLFW numbers. */
    public static MouseButtonEvent mouse(double x, double y, int glfwButton) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(sdlButton(glfwButton), 0));
    }

    public static MouseButtonEvent mouse(double x, double y, int glfwButton, int glfwModifiers) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(sdlButton(glfwButton), sdlMods(glfwModifiers)));
    }

    /** GLFW modifier bits (shift 1, ctrl 2, alt 4, super 8) from SDL's mask. */
    public static int mods(int sdlMods) {
        int m = 0;
        if ((sdlMods & 3) != 0) m |= 1;
        if ((sdlMods & 192) != 0) m |= 2;
        if ((sdlMods & 768) != 0) m |= 4;
        if ((sdlMods & 3072) != 0) m |= 8;
        return m;
    }

    public static int sdlMods(int glfwMods) {
        int m = 0;
        if ((glfwMods & 1) != 0) m |= 1;
        if ((glfwMods & 2) != 0) m |= 64;
        if ((glfwMods & 4) != 0) m |= 256;
        if ((glfwMods & 8) != 0) m |= 1024;
        return m;
    }

    /** A key event for forwarding a key the mod's code handled as (key, scancode, GLFW modifiers). */
    public static KeyEvent key(int key, int keycode, int glfwModifiers) {
        return new KeyEvent(key, keycode, sdlMods(glfwModifiers));
    }

    /** 1.21.1 {@code Screen.hasShiftDown()}. */
    public static boolean hasShiftDown() {
        return Minecraft.getInstance().hasShiftDown();
    }

    /** 1.21.1 {@code Screen.hasControlDown()}: Ctrl, and on a Mac the Cmd key in its place (as the game does for shortcuts). */
    public static boolean hasControlDown() {
        if (net.minecraft.client.input.InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY)
            return com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_LGUI)
                    || com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_RGUI);
        return Minecraft.getInstance().hasControlDown();
    }

    public static boolean hasAltDown() {
        return Minecraft.getInstance().hasAltDown();
    }

    // --- added for the ui/ port ---------------------------------------------------------------------------

    /** 1.21.1 {@code drawString} at a fractional position (26.3's text takes ints): the pose carries the fraction. */
    public static void text(GuiGraphicsExtractor g, Font font, @Nullable String text, float x, float y, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.text(font, text, 0, 0, opaque(color), shadow);
        g.pose().popMatrix();
    }
}
