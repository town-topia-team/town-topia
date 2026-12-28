package com.alex.test.village.golem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The lines the Sculptor carves into a statue, pixel by pixel: two legs, a belt, a sign on the chest that reaches into
 * the arms, bands and fingers. They are drawn on the blocks; the golem that wakes has none of them. The head is a carved
 * pumpkin and brings its own face. No Minecraft types, so it can be tested.
 */
public final class GolemLines {

    /** A side of a block, seen from the statue: its front, its back, its right and its left. */
    public enum Side { FRONT, BACK, RIGHT, LEFT }

    /**
     * One pixel of a line, a sixteenth of a block wide.
     *
     * @param column from the left edge of that side as somebody looking at it sees it
     * @param row    from the bottom of the block
     * @param after  the share of this block's carving after which it is there, 0 to 1
     */
    public record Pixel(GolemPart part, Side side, int column, int row, float after) {}

    // Seen from outside, the top row first.
    private static final String[] LEGS_FRONT = {
            "................",
            "################",
            "................",
            "...##......##...",
            "..#..#....#..#..",
            "..#..#.##.#..#..",
            "...##..##..##...",
            ".......##.......",
            ".......##.......",
            "..####.##.####..",
            ".......##.......",
            ".......##.......",
            ".......##.......",
            ".#.#.#.##.#.#.#.",
            ".#.#.#.##.#.#.#.",
            "................"};
    private static final String[] LEGS_SIDE = {
            "................",
            "################",
            "................",
            "................",
            "......####......",
            ".....#....#.....",
            ".....#....#.....",
            "......####......",
            "................",
            "...##########...",
            "................",
            "................",
            "................",
            "....#..#..#.....",
            "....#..#..#.....",
            "................"};
    private static final String[] BODY_FRONT = {
            "................",
            "......####......",
            ".....#....#.....",
            "....#..##..#....",
            "...#..#..#..#...",
            "###..#.##.#..###",
            "...#.#.##.#.#...",
            "...#..#..#..#...",
            "....#..##..#....",
            ".....#....#.....",
            "......#..#......",
            ".......##.......",
            ".......##.......",
            ".......##.......",
            "################",
            "................"};
    private static final String[] BODY_BACK = {
            "................",
            ".......##.......",
            ".......##.......",
            ".....#.##.#.....",
            "......####......",
            "#######..#######",
            ".......##.......",
            ".....#.##.#.....",
            "......####......",
            ".......##.......",
            ".....#.##.#.....",
            "......####......",
            ".......##.......",
            ".......##.......",
            "################",
            "................"};
    private static final String[] ARM = {
            "................",
            "................",
            "................",
            "................",
            ".....######.....",
            "#####......#####",
            ".....######.....",
            "................",
            "................",
            "..############..",
            "................",
            "...#...##...#...",
            "...#...##...#...",
            "...#...##...#...",
            "...#...##...#...",
            "................"};

    /** A snow golem's: a snowflake below, buttons and a scarf above, the same on all four sides. */
    private static final String[] SNOW_LEGS = {
            "................",
            "################",
            "................",
            ".......##.......",
            "...#...##...#...",
            "....#.#..#.#....",
            ".....#.##.#.....",
            "....#..##..#....",
            ".######..######.",
            "....#..##..#....",
            ".....#.##.#.....",
            "....#.#..#.#....",
            "...#...##...#...",
            ".......##.......",
            "................",
            "................"};
    private static final String[] SNOW_BODY = {
            "................",
            "################",
            "..#..#..#..#..#.",
            "################",
            "................",
            ".......##.......",
            ".......##.......",
            "................",
            "...#........#...",
            "..#.#..##..#.#..",
            "...#...##...#...",
            "................",
            "................",
            ".......##.......",
            ".......##.......",
            "................"};

    private GolemLines() {}


    /** All of them, those of one block together and in the order they are carved: from the top down. */
    public static List<Pixel> all(GolemKind kind) {
        List<Pixel> out = new ArrayList<>();
        if (kind == GolemKind.SNOW) {
            for (Side side : Side.values()) {
                add(out, GolemPart.LEGS, side, SNOW_LEGS);
                add(out, GolemPart.BODY, side, SNOW_BODY);
            }
            return sorted(out);
        }
        if (kind == GolemKind.COPPER) {
            for (Side side : Side.values()) add(out, GolemPart.LEGS, side, side == Side.FRONT ? COPPER_LEGS : COPPER_SIDE);
            return sorted(out);
        }
        add(out, GolemPart.LEGS, Side.FRONT, LEGS_FRONT);
        add(out, GolemPart.LEGS, Side.BACK, LEGS_FRONT);
        add(out, GolemPart.LEGS, Side.RIGHT, LEGS_SIDE);
        add(out, GolemPart.LEGS, Side.LEFT, LEGS_SIDE);
        // The arms stand against the body's sides, and the body against one side of each arm: nothing to see there.
        add(out, GolemPart.BODY, Side.FRONT, BODY_FRONT);
        add(out, GolemPart.BODY, Side.BACK, BODY_BACK);
        for (GolemPart arm : new GolemPart[]{GolemPart.RIGHT_ARM, GolemPart.LEFT_ARM}) {
            add(out, arm, Side.FRONT, ARM);
            add(out, arm, Side.BACK, ARM);
            add(out, arm, arm == GolemPart.RIGHT_ARM ? Side.RIGHT : Side.LEFT, ARM);
        }
        return sorted(out);
    }

    /** A small face plate, rivets and joints: what the little one will look like. */
    private static final String[] COPPER_LEGS = {
            "................", ".##############.", ".#............#.", ".#.###....###.#.", ".#.#.#....#.#.#.", ".#.###....###.#.", ".#.....##.....#.", ".#.....##.....#.",
            ".#............#.", ".##############.", "................", "...#........#...", "...#..####..#...", "...#..#..#..#...", "...####..####...", "................"};
    private static final String[] COPPER_SIDE = {
            "................", ".##############.", ".#............#.", ".#..#......#..#.", ".#............#.", ".#............#.", ".#..#......#..#.", ".#............#.",
            ".#............#.", ".##############.", "................", "......####......", "......#..#......", "......#..#......", "......####......", "................"};

    private static List<Pixel> sorted(List<Pixel> out) {
        out.sort(Comparator.comparing((Pixel p) -> p.part()).thenComparing(Pixel::after));
        return out;
    }

    private static void add(List<Pixel> out, GolemPart part, Side side, String[] picture) {
        for (int line = 0; line < 16; line++) for (int column = 0; column < 16; column++) {
            if (picture[line].charAt(column) == '#') out.add(new Pixel(part, side, column, 15 - line, (line * 16 + column) / 256F));
        }
    }

    /** Whether this pixel is carved yet. */
    public static boolean isCarved(GolemKind kind, Pixel pixel, int shaped) {
        int from = GolemCarving.most(kind, kind.index(pixel.part())), to = GolemCarving.most(kind, kind.index(pixel.part()) + 1);
        return shaped >= from + pixel.after() * (to - from);
    }
}
