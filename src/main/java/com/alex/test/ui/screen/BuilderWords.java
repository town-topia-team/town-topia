package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.ui.BuilderDeskMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small helpers for the texts of the Builder's desk and plan, in the player's language ({@link Tr}). */
final class BuilderWords {
    private BuilderWords() {}

    /** 1234 as 1,234. */
    static String n(long number) {
        return String.format(Locale.ROOT, "%,d", number);
    }

    static String megabytes(long bytes) {
        return Tr.s("screen.dynamicvillages.builder_desk.megabytes", "%s MB", String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0)));
    }

    /** A hover: its title, then the grey lines of {@code text}. */
    static List<Component> tip(String title, String text) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal(title));
        return grey(out, text);
    }

    static List<Component> grey(List<Component> out, String text) {
        return add(out, text, ChatFormatting.GRAY);
    }

    static List<Component> red(List<Component> out, String text) {
        return add(out, text, ChatFormatting.RED);
    }

    static List<Component> add(List<Component> out, String text, ChatFormatting color) {
        for (String line : text.split("\n", -1)) out.add(Component.literal(line).withStyle(color));
        return out;
    }

    static String nothingFound() {
        return Tr.s("screen.dynamicvillages.builder_desk.nothing_found", "Nothing found");
    }

    static String outside() {
        return Tr.s("screen.dynamicvillages.builder_desk.spot_outside",
                "Part of it is outside the village border. The village's owner can make that bigger: /village size");
    }

    static String clash(BuilderDeskMenu.BuildingRow with) {
        return with.townHall() ? Tr.s("screen.dynamicvillages.builder_desk.spot_clash_hall", "%s stands here", with.name())
                : Tr.s("screen.dynamicvillages.builder_desk.spot_clash", "%s stands here. To build over it, take its token out"
                        + " of its item frame first.", with.name());
    }

    static String overlap(String order) {
        return Tr.s("screen.dynamicvillages.builder_desk.spot_overlap", "It overlaps an order: %s", order);
    }

    static String outOfWorld() {
        return Tr.s("screen.dynamicvillages.builder_desk.spot_out_of_world", "It sticks out of the world: too high or too low");
    }

    /** On the Layers column while nothing is cut off. */
    static String topLabel() {
        return Tr.s("screen.dynamicvillages.builder_desk.layers_top", "Top");
    }

    static String drawingLayer() {
        return Tr.s("screen.dynamicvillages.builder_desk.drawing_layer", "Drawing the layer...");
    }

    /** Where a building's front looks. */
    static String faces(Direction side, boolean flipped) {
        String to = switch (side) {
            case NORTH -> Tr.s("screen.dynamicvillages.builder_desk.north", "north");
            case SOUTH -> Tr.s("screen.dynamicvillages.builder_desk.south", "south");
            case WEST -> Tr.s("screen.dynamicvillages.builder_desk.west", "west");
            case EAST -> Tr.s("screen.dynamicvillages.builder_desk.east", "east");
            default -> side.getName();
        };
        return flipped ? Tr.s("screen.dynamicvillages.builder_desk.faces_flipped", "Faces %s, flipped", to)
                : Tr.s("screen.dynamicvillages.builder_desk.faces", "Faces %s", to);
    }
}
