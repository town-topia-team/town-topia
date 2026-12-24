package com.alex.test.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What other mods can add to the Mayor's Overview tab and to its Customise panel. Register once, on the client
 * (for example in {@code FMLClientSetupEvent}). Each part is asked for the village whose Mayor is open; a part that
 * fails is skipped for that frame and logged once, so one broken add-on never takes the window down.
 * <ul>
 *   <li>{@link Card}: a card beside Villagers, Buildings, Land and Raids ("Market: 7 listings").</li>
 *   <li>{@link HeaderLine}: a line in the top card under the name (a motto).</li>
 *   <li>{@link Attention}: lines for "Needs attention" (something to sort out now).</li>
 *   <li>{@link CustomiseSection}: rows under the name in Customise (a name style, a motto box).</li>
 * </ul>
 */
public final class VillageOverviewParts {

    private static final List<Card> CARDS = new CopyOnWriteArrayList<>();
    private static final List<HeaderLine> HEADER_LINES = new CopyOnWriteArrayList<>();
    private static final List<Attention> ATTENTION = new CopyOnWriteArrayList<>();
    private static final List<CustomiseSection> CUSTOMISE = new CopyOnWriteArrayList<>();

    private VillageOverviewParts() {}

    /** A card on the Overview: icon, label and value; clicking it calls {@link #click}. */
    public interface Card {
        /** False hides the card for this village (the feature is off there). */
        default boolean shown(UUID villageId) {
            return true;
        }

        ItemStack icon();

        Component label();

        /** "7 listings". */
        Component value(UUID villageId);

        /** Hover text; empty for none. */
        default List<Component> tooltip(UUID villageId) {
            return List.of();
        }

        /** Clicked: open your own screen or send a packet. {@code mayorScreen} is the open Mayor window. */
        default void click(Screen mayorScreen, UUID villageId) {}
    }

    /** One line in the Overview's top card, under the village's name; null for none. */
    @FunctionalInterface
    public interface HeaderLine {
        @Nullable
        Component line(UUID villageId);
    }

    /** "Needs attention" lines for this village; empty when there is nothing to sort out. */
    @FunctionalInterface
    public interface Attention {
        List<Component> lines(UUID villageId);
    }

    /**
     * A block of rows in the Customise panel, under the name. It draws itself in the space it asks for and gets
     * the panel's clicks and keys first. Only the owner and operators open Customise.
     */
    public interface CustomiseSection {
        /** How tall the section is at this width. */
        int height(UUID villageId, int width);

        void render(GuiGraphicsExtractor graphics, UUID villageId, int x, int y, int width, int mouseX, int mouseY);

        /** True when the click was yours. */
        default boolean mouseClicked(UUID villageId, double mouseX, double mouseY, int x, int y, int width) {
            return false;
        }

        /** True while one of your boxes has the keyboard: keys and typed letters then come to you, not the name box. */
        default boolean wantsKeys() {
            return false;
        }

        /**
         * {@code keyCode} is one of {@code InputConstants.KEY_*} (never a GLFW number), {@code scanCode} the game's
         * {@code KeyEvent.keycode()}; {@code modifiers} are bits: Shift 1, Ctrl 2, Alt 4.
         */
        default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return false;
        }

        /** One char at a time (a rare wide symbol comes as two calls); {@code modifiers} as in {@link #keyPressed}. */
        default boolean charTyped(char typed, int modifiers) {
            return false;
        }

        /** Customise was opened (fill your boxes) or closed (drop what wasn't saved). */
        default void opened(UUID villageId) {}

        default void closed() {}
    }

    public static void addCard(Card card) {
        CARDS.add(card);
    }

    public static void addHeaderLine(HeaderLine line) {
        HEADER_LINES.add(line);
    }

    public static void addAttention(Attention attention) {
        ATTENTION.add(attention);
    }

    public static void addCustomiseSection(CustomiseSection section) {
        CUSTOMISE.add(section);
    }

    public static List<Card> cards() {
        return CARDS;
    }

    public static List<HeaderLine> headerLines() {
        return HEADER_LINES;
    }

    public static List<Attention> attention() {
        return ATTENTION;
    }

    public static List<CustomiseSection> customiseSections() {
        return CUSTOMISE;
    }
}
