package com.alex.test.ui.screen;

import net.minecraft.client.gui.GuiGraphics;

/**
 * The walls behind the windows of the Houses, Barracks, Mage Tower, Tavern, Butchery, Ranch, Dig Site, Mine, Golem Workshop
 * and Map Room (12-29), drawn as those in {@link WorkRoomLook}: no texture, dark enough for the panels before them, and
 * nothing that could be taken for something to click. What goes by chance goes by its place, so it never changes.
 */
final class RoomWalls {
    private RoomWalls() {}

    @FunctionalInterface
    private interface Cladding { void draw(GuiGraphics graphics, int x, int y, int right, int bottom); }

    /** Drawn in one go. */
    @SuppressWarnings("deprecation")
    private static void clad(GuiGraphics graphics, int x, int y, int width, int height, int headH, Cladding cladding) {
        WorkRoomLook.wall(graphics, x, y, width, height, headH, () -> {
            graphics.enableScissor(x, y + headH, x + width, y + height);
            graphics.drawManaged(() -> cladding.draw(graphics, x, y + headH, x + width, y + height));
            graphics.disableScissor();
        });
    }

    /** From 0 to 255. */
    private static int chance(int a, int b) {
        int mix = a * 374761393 + b * 668265263;
        mix = (mix ^ mix >>> 13) * 1274126177;
        return (mix ^ mix >>> 16) & 255;
    }

    private static void specks(GuiGraphics graphics, int x, int y, int right, int bottom, int light, int dark) {
        for (int top = y; top < bottom; top += 4) {
            for (int left = x; left < right; left += 4) {
                int pick = chance(left - x, top - y);
                if (pick < 34) graphics.fill(left + pick % 3, top + pick % 2, left + pick % 3 + 2, top + pick % 2 + 2, light);
                else if (pick > 226) graphics.fill(left + pick % 3, top + pick % 2, left + pick % 3 + 2, top + pick % 2 + 2, dark);
            }
        }
    }

    /** A beam lying across the wall, or standing with {@code upright}. */
    private static void beam(GuiGraphics graphics, int from, int to, int at, int thick, boolean upright, int color, int light, int dark) {
        if (upright) {
            graphics.fill(at, from, at + thick, to, color);
            graphics.fill(at, from, at + 1, to, light);
            graphics.fill(at + thick, from, at + thick + 1, to, dark);
        } else {
            graphics.fill(from, at, to, at + thick, color);
            graphics.fill(from, at, to, at + 1, light);
            graphics.fill(from, at + thick, to, at + thick + 1, dark);
        }
    }

    /** Houses: clay between timber, with slanting braces. */
    static void house(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            int wood = 0xFF2C2016, light = 0xFF3F2E20, dark = 0xFF17100A;
            g.fill(left, top, right, bottom, 0xFF4A3B2A);
            specks(g, left, top, right, bottom, 0xFF544431, 0xFF413425);
            for (int at = left; at < right; at += 92) {
                for (int i = 0; i < 92; i++) {
                    g.fill(at + i, top + 30 + i, at + i + 1, top + 37 + i, wood);
                    g.fill(at + i, top + 30 + i, at + i + 1, top + 31 + i, light);
                }
            }
            for (int at = left; at < right; at += 92) beam(g, top, bottom, at, 7, true, wood, light, dark);
            beam(g, left, right, top + 122, 7, false, wood, light, dark);
            beam(g, left, right, top + 244, 7, false, wood, light, dark);
        });
    }

    /** The Barracks: small cold stones in rows. */
    static void barracks(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        int[] stones = {0xFF2B2E33, 0xFF282B30, 0xFF2F3238};
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF17181A);
            for (int at = top, row = 0; at < bottom; at += 13, row++) {
                for (int side = left - row % 2 * 13, column = 0; side < right; side += 26, column++) {
                    g.fill(side, at, side + 25, at + 12, stones[chance(column, row) % stones.length]);
                    g.fill(side, at, side + 25, at + 1, 0xFF383C43);
                }
            }
        });
    }

    /** The Mage Tower: violet tiles, a star on some. */
    static void mageTower(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF1C1527);
            for (int at = top, row = 0; at < bottom; at += 20, row++) {
                for (int side = left, column = 0; side < right; side += 20, column++) {
                    g.fill(side, at, side + 19, at + 19, (row + column) % 2 == 0 ? 0xFF2A2039 : 0xFF241B31);
                    g.fill(side, at, side + 19, at + 1, 0xFF342847);
                    if (chance(column, row) >= 60) continue;
                    int midX = side + 9, midY = at + 9;
                    g.fill(midX - 2, midY, midX + 3, midY + 1, 0xFF4E3E70);
                    g.fill(midX, midY - 2, midX + 1, midY + 3, 0xFF4E3E70);
                    g.fill(midX, midY, midX + 1, midY + 1, 0xFF7C67A6);
                }
            }
        });
    }

    /** The Tavern: warm upright boards with their grain. */
    static void tavern(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        int[] boards = {0xFF33211A, 0xFF2E1D17, 0xFF38251D};
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            for (int side = left, column = 0; side < right; side += 22, column++) {
                g.fill(side, top, side + 21, bottom, boards[column % boards.length]);
                g.fill(side, top, side + 1, bottom, 0xFF452F24);
                g.fill(side + 21, top, side + 22, bottom, 0xFF140C09);
                for (int i = 0; i < 6; i++) {
                    int at = top + 8 + chance(column, i) * (bottom - top - 24) / 255;
                    g.fill(side + 4 + i * 3, at, side + 5 + i * 3, at + 14, 0xFF28190F);
                }
            }
        });
    }

    /** The Butchery: small tiles, a dark red row now and then. */
    static void butchery(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF221C1B);
            for (int at = top, row = 0; at < bottom; at += 12, row++) {
                for (int side = left, column = 0; side < right; side += 12, column++) {
                    boolean red = row % 6 == 3, even = (row + column) % 2 == 0;
                    g.fill(side, at, side + 11, at + 11, red ? 0xFF4C2625 : even ? 0xFF35302E : 0xFF302B2A);
                    g.fill(side, at, side + 11, at + 1, red ? 0xFF5E302E : 0xFF413B39);
                }
            }
        });
    }

    /** The Ranch: a fence before the grass. */
    static void ranch(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF2F3A2A);
            specks(g, left, top, right, bottom, 0xFF364431, 0xFF293324);
            for (int at = top + 14; at < bottom; at += 58) {
                beam(g, left, right, at, 7, false, 0xFF4A3721, 0xFF614A2E, 0xFF1A2016);
                beam(g, left, right, at + 14, 7, false, 0xFF4A3721, 0xFF614A2E, 0xFF1A2016);
            }
            for (int at = left; at < right; at += 58) beam(g, top, bottom, at, 8, true, 0xFF543F26, 0xFF6D5434, 0xFF1A2016);
        });
    }

    /** The Dig Site: a cut through the ground, layer by layer. */
    static void earth(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        int[] colors = {0xFF33432A, 0xFF42301F, 0xFF37291C, 0xFF33312E, 0xFF2A2A2B, 0xFF1F1F22};
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            int[] starts = {0, 8, 64, 116, 176, 236};
            for (int i = 0; i < colors.length; i++) {
                g.fill(left, top + starts[i], right, i + 1 < colors.length ? top + starts[i + 1] : bottom, colors[i]);
            }
            for (int i = 1; i < colors.length; i++) {
                for (int side = left; side < right; side += 4) g.fill(side, top + starts[i], side + 4, top + starts[i] + chance(side - left, i) % 6, colors[i - 1]);
            }
            specks(g, left, top + 12, right, bottom, 0x14FFFFFF, 0x30000000);
        });
    }

    /** The Mine: rough stone between props. */
    static void mine(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF232326);
            for (int at = top, row = 0; at < bottom; at += 16, row++) {
                for (int side = left, column = 0; side < right; side += 16, column++) {
                    for (int i = 0; i < 5; i++) {
                        int pick = chance(column * 11 + i, row * 7), spotX = side + pick % 14, spotY = at + pick / 14 % 15;
                        g.fill(spotX, spotY, spotX + 3 + pick % 3, spotY + 1, i % 2 == 0 ? 0xFF2E2E32 : 0xFF19191B);
                    }
                }
            }
            for (int at = left; at < right; at += 192) beam(g, top, bottom, at, 9, true, 0xFF3C2C1C, 0xFF523D27, 0xFF100C08);
        });
    }

    /** The Golem Workshop: big slabs held by bolts, moss in some cracks. */
    static void golems(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF1B1A19);
            for (int at = top, row = 0; at < bottom; at += 38, row++) {
                for (int side = left, column = 0; side < right; side += 58, column++) {
                    g.fill(side, at, side + 57, at + 37, (row + column) % 2 == 0 ? 0xFF33312F : 0xFF2F2D2B);
                    g.fill(side, at, side + 57, at + 1, 0xFF433F3C);
                    for (int bolt = 0; bolt < 4; bolt++) {
                        int boltX = side + (bolt % 2 == 0 ? 4 : 51), boltY = at + (bolt < 2 ? 4 : 31);
                        g.fill(boltX, boltY, boltX + 3, boltY + 3, 0xFF1B1A19);
                        g.fill(boltX, boltY, boltX + 2, boltY + 2, 0xFF5C5853);
                    }
                    if (chance(column, row) >= 80) continue;
                    for (int i = 0; i < 12; i++) {
                        int low = at + 8 + i + chance(i, column) % 3;
                        g.fill(side + 18 + i, low, side + 20 + i, low + 1, 0xFF38502F);
                    }
                }
            }
        });
    }

    /** The Map Room: a dark sea chart with its grid. */
    static void chart(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        clad(graphics, x, y, width, height, headH, (g, left, top, right, bottom) -> {
            g.fill(left, top, right, bottom, 0xFF222D33);
            for (int side = left; side < right; side += 24) g.fill(side, top, side + 1, bottom, 0xFF2A373E);
            for (int at = top + 6; at < bottom; at += 24) g.fill(left, at, right, at + 1, 0xFF2A373E);
            for (int i = 0; left + i * 5 < right; i++) {
                int at = top + 110 + (int) (Math.sin(i / 9.0) * 40);
                g.fill(left + i * 5, at, left + i * 5 + 3, at + 1, 0xFF3B515B);
                g.fill(left + i * 5, at + 78, left + i * 5 + 3, at + 79, 0xFF33464E);
            }
        });
    }
}
