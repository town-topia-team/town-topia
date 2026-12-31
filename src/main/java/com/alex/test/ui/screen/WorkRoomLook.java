package com.alex.test.ui.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * What the windows of the work rooms ({@link WorkRoomScreen}) are made of (12-26): the mod's own window with the room's
 * wall behind it, in the mod's greys. The paper slips are only the Tradesman's settings window's now ({@link TradesmanSettingsScreen}). The Kitchen's wall is tiled, the Forge's is of iron
 * plates, the School's of boards, the Library's of shelves full of books, the Infirmary's of plaster, the Merchant Stall's of bricks, the
 * Archery Range's of upright logs, the Watchtower's of cut stone. All that is read or clicked is the mod's: the villager window's header with its green line,
 * panels and bars, the Mayor's tabs with item icons, and the cards, slots and switches of {@link StorageUi}.
 */
final class WorkRoomLook {

    private static final int PAPER = 0xFFE8D9B5, PAPER_LIGHT = 0xFFF6EBD0, PAPER_SHADE = 0xFFC4AE84, ORDER_PAPER = 0xFFF2CE72;
    /** Along the top of a slip that is being made: darker than the green line it hangs under. */
    static final int SLIP_NOW = 0xFF2E7D32;
    /** Along the top of the slip of something iron is kept for, as far as there is enough. */
    static final int SLIP_SAVING = 0xFF6E7F8C;
    /** Asked for by the player: the ring round such a dish; its slip is of yellow paper. */
    static final int ORDERED = 0xFFD9962B;
    /** The open tab, as the Mayor's. */
    private static final int TAB_OPEN = 0xFF3B4E3E;
    private static final int BAR_TRACK = 0xFF0C0C0C;

    /** One tile of the wall: how big, its colour, its lit top and left edge, and its dark bottom and right one. */
    private static final int TILE = 14, TILE_FILL = 0xFF2C2C2C, TILE_LIGHT = 0xFF3A3A3A, TILE_DARK = 0xFF181818;

    /** One iron plate of the Forge's wall: how big, the colours of two next to each other, its edges and its rivets. */
    private static final int PLATE_W = 44, PLATE_H = 30, PLATE = 0xFF2E2F31, PLATE_OTHER = 0xFF292A2C, PLATE_LIGHT = 0xFF414346,
            PLATE_DARK = 0xFF151617, RIVET = 0xFF54575B, RIVET_DARK = 0xFF1B1C1E;

    /** One upright board of the School's wall: how wide, the colours of two next to each other and its edges. */
    private static final int BOARD_W = 20, BOARD = 0xFF2D2C2A, BOARD_OTHER = 0xFF292826, BOARD_LIGHT = 0xFF3B3A37, BOARD_DARK = 0xFF171615;

    /** One shelf of the Library's wall: how high, how far apart its uprights are, the wood and the dark behind the books; the books' colours. */
    private static final int SHELF_H = 30, UPRIGHT_STEP = 88, SHELF_WOOD = 0xFF3A2D21, SHELF_LIGHT = 0xFF4C3C2C, SHELF_DARK = 0xFF1C150F, SHELF_BACK = 0xFF14110E;
    private static final int[] SPINES = {0xFF3D2620, 0xFF27332A, 0xFF27303D, 0xFF3A3427, 0xFF33292F, 0xFF2F2E2C};

    /** One brick of the Merchant Stall's wall: how big, its colours and what is between two; then the awning: how far it hangs down, how wide a stripe is and their two colours. */
    private static final int BRICK_W = 22, BRICK_H = 9, BRICK = 0xFF2B2A29, BRICK_OTHER = 0xFF302E2C, BRICK_LIGHT = 0xFF373533, MORTAR = 0xFF191817,
            AWNING_H = 20, STRIPE_W = 14, AWNING = 0xFF2F5237, AWNING_OTHER = 0xFF4A4C4A;

    /** One upright log of the Archery Range's wall: how wide, and its bark from the lit side to the dark one with the cracks in it. */
    private static final int LOG_W = 18, LOG = 0xFF2E2923, LOG_OTHER = 0xFF2A2620, LOG_LIGHT = 0xFF3C362E, LOG_SHADE = 0xFF221E19, LOG_DARK = 0xFF13110E, LOG_CRACK = 0xFF1D1915;

    /** One cut stone of the Watchtower's wall: how big, the colours of the stones, their lit and dark edges and what is between two. */
    private static final int ASHLAR_W = 38, ASHLAR_H = 18, ASHLAR_LIGHT = 0xFF3D3E3F, ASHLAR_DARK = 0xFF1F2021, JOINT = 0xFF131414;
    private static final int[] ASHLAR = {0xFF2D2E2F, 0xFF2A2B2C, 0xFF303132, 0xFF2B2C2C};

    /** The Town Hall's wall: dark red paper with dots over dark panels. */
    private static final int HALL_PAPER = 0xFF3A1F22, PAPER_STRIPE = 0xFF41242A, PAPER_DOT = 0xFF6E4A35, WAINSCOT = 0xFF2B1D12, MOULDING = 0xFF6B4A2A,
            PANEL_LIGHT = 0xFF3A281A, PANEL_IN = 0xFF2F2015, PANEL_EDGE = 0xFF17100A;

    /** The Infirmary's wall: plaster in two shades with its flecks between dark posts. */
    private static final int POST_STEP = 84, POST_W = 6, PLASTER = 0xFF2F302D, PLASTER_LIGHT = 0xFF353632, PLASTER_DARK = 0xFF282926,
            POST_WOOD = 0xFF33291F, POST_LIGHT = 0xFF44372A, POST_DARK = 0xFF19140F;

    /** One board of the storeroom's wall: how big, its colours, its grain, what is between two, and the nails. */
    private static final int PLANK_W = 74, PLANK_H = 16, PLANK_LIGHT = 0xFF42362A, PLANK_GRAIN = 0xFF261E16, PLANK_GAP = 0xFF17110C, NAIL = 0xFF5B5348;
    private static final int[] PLANK = {0xFF2F261D, 0xFF2B231B, 0xFF33291F};

    /** A paper slip: its size, and how far apart two hang. */
    static final int SLIP_W = 22, SLIP_H = 27, SLIP_STEP = 28;
    static final int SLOT = 18, SLOT_STEP = 20;
    /** On a tab that never moves: from the left of its picture to its name. */
    static final int TAB_TEXT = 20;
    /** How far the header sticks out over the wall on both sides, as the hood over a stove. */
    private static final int HOOD_OVER = 4;

    private WorkRoomLook() {}

    // ------------------------------------------------------------- the wall

    /** The Kitchen's tiled wall under the window's header; {@code headH}: how high the header is, its green line included. */
    static void tiledWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> tiles(graphics, x, y + headH, x + width, y + height));
    }

    /** The Forge's wall of iron plates, the same way. */
    static void platedWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> plates(graphics, x, y + headH, x + width, y + height));
    }

    /** The School's wall of upright boards, the same way. */
    @SuppressWarnings("deprecation")
    static void boardedWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> graphics.drawManaged(() -> {
            int top = y + headH, right = x + width, bottom = y + height;
            int column = 0;
            for (int left = x; left < right; left += BOARD_W, column++) {
                int end = Math.min(right, left + BOARD_W);
                graphics.fill(left, top, end, bottom, column % 2 == 0 ? BOARD : BOARD_OTHER);
                graphics.fill(left, top, left + 1, bottom, BOARD_LIGHT);
                if (end == left + BOARD_W) graphics.fill(end - 1, top, end, bottom, BOARD_DARK);
            }
        }));
    }

    /** The Library's wall, the same way: shelves full of books from top to bottom. */
    static void shelvedWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> shelves(graphics, x, y + headH, x + width, y + height));
    }

    /** Which book stands where goes by the shelf and its place on it, so it never changes. Drawn in one go. */
    @SuppressWarnings("deprecation")
    private static void shelves(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            graphics.fill(x, y, right, bottom, SHELF_BACK);
            int row = 0;
            for (int top = y; top < bottom; top += SHELF_H, row++) {
                int board = top + SHELF_H - 4, mix = row * 7919 + 17;
                for (int left = x + 1; left < right; ) {
                    mix = mix * 1103515245 + 12345;
                    int pick = mix >>> 16, wide = 4 + pick % 4, high = 17 + (pick >> 3) % 7;
                    // Now and then a gap where a book was taken out.
                    if ((pick >> 7) % 13 != 0) {
                        int color = SPINES[(pick >> 5) % SPINES.length];
                        graphics.fill(left, board - high, left + wide - 1, board, color);
                        graphics.fill(left, board - high, left + 1, board, color + 0x0E0E0E);
                        if (wide > 5) graphics.fill(left + 1, board - high + 4, left + wide - 1, board - high + 5, SHELF_LIGHT);
                    }
                    left += wide;
                }
                graphics.fill(x, board, right, board + 4, SHELF_WOOD);
                graphics.fill(x, board, right, board + 1, SHELF_LIGHT);
                graphics.fill(x, board + 3, right, board + 4, SHELF_DARK);
            }
            for (int left = x; left < right; left += UPRIGHT_STEP) {
                graphics.fill(left, y, left + 4, bottom, SHELF_WOOD);
                graphics.fill(left, y, left + 1, bottom, SHELF_LIGHT);
                graphics.fill(left + 3, y, left + 4, bottom, SHELF_DARK);
            }
        });
        graphics.disableScissor();
    }

    /** The Merchant Stall's wall, the same way: dark bricks; {@code awning}: under the header a striped one, for the slips of the Tradesman's window. */
    static void stallWall(GuiGraphics graphics, int x, int y, int width, int height, int headH, boolean awning) {
        wall(graphics, x, y, width, height, headH, () -> bricks(graphics, x, y + headH, x + width, y + height, awning));
    }

    /** Drawn in one go. The awning is as wide as the window; its stripes end in scallops with a shadow on the bricks. */
    @SuppressWarnings("deprecation")
    private static void bricks(GuiGraphics graphics, int x, int y, int right, int bottom, boolean awning) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            graphics.fill(x, y, right, bottom, MORTAR);
            int row = 0;
            for (int top = y; top < bottom; top += BRICK_H, row++) {
                int column = 0;
                for (int left = x - (row % 2 == 0 ? 0 : BRICK_W / 2); left < right; left += BRICK_W, column++) {
                    graphics.fill(left, top, left + BRICK_W - 1, top + BRICK_H - 1, (row * 3 + column) % 4 == 0 ? BRICK_OTHER : BRICK);
                    graphics.fill(left, top, left + BRICK_W - 1, top + 1, BRICK_LIGHT);
                }
            }
            int stripe = 0;
            for (int left = x; awning && left < right; left += STRIPE_W, stripe++) {
                int end = left + STRIPE_W, color = stripe % 2 == 0 ? AWNING : AWNING_OTHER, low = y + AWNING_H;
                graphics.fill(left, low, end, low + 6, 0x70000000);
                graphics.fill(left, y, end, low, color);
                graphics.fill(left + 1, low, end - 1, low + 2, color);
                graphics.fill(left + 3, low + 2, end - 3, low + 3, color);
                graphics.fill(left, low - 4, end, low - 3, 0x38000000);
            }
        });
        graphics.disableScissor();
    }

    /** The Archery Range's wall, the same way: a palisade of upright logs. */
    static void logWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> logs(graphics, x, y + headH, x + width, y + height));
    }

    /** Where the bark is cracked goes by the log, so it never changes. Drawn in one go. */
    @SuppressWarnings("deprecation")
    private static void logs(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            int log = 0;
            for (int left = x; left < right; left += LOG_W, log++) {
                int end = left + LOG_W;
                graphics.fill(left, y, end, bottom, log % 2 == 0 ? LOG : LOG_OTHER);
                graphics.fill(left + 2, y, left + 5, bottom, LOG_LIGHT);
                graphics.fill(end - 5, y, end - 1, bottom, LOG_SHADE);
                graphics.fill(end - 1, y, end, bottom, LOG_DARK);
                graphics.fill(left, y, left + 1, bottom, LOG_SHADE);
                int mix = log * 7919 + 17;
                for (int top = y - 10; top < bottom; ) {
                    mix = mix * 1103515245 + 12345;
                    int pick = mix >>> 16, crack = left + 5 + pick % 8, high = 9 + (pick >> 3) % 15;
                    graphics.fill(crack, top, crack + 1, top + high, LOG_CRACK);
                    top += high + 3 + (pick >> 7) % 8;
                }
            }
        });
        graphics.disableScissor();
    }

    /** The Watchtower's wall, the same way: big cut stones. */
    static void stoneWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> stones(graphics, x, y + headH, x + width, y + height));
    }

    @SuppressWarnings("deprecation")
    private static void stones(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            graphics.fill(x, y, right, bottom, JOINT);
            int row = 0;
            for (int top = y; top < bottom; top += ASHLAR_H, row++) {
                int column = 0, low = top + ASHLAR_H - 1;
                for (int left = x - (row % 2 == 0 ? 0 : ASHLAR_W / 2); left < right; left += ASHLAR_W, column++) {
                    int end = left + ASHLAR_W - 1;
                    graphics.fill(left, top, end, low, ASHLAR[(row * 5 + column * 3) % ASHLAR.length]);
                    graphics.fill(left, top, end, top + 1, ASHLAR_LIGHT);
                    graphics.fill(left, top, left + 1, low, ASHLAR_LIGHT);
                    graphics.fill(left, low - 1, end, low, ASHLAR_DARK);
                    graphics.fill(end - 1, top, end, low, ASHLAR_DARK);
                }
            }
        });
        graphics.disableScissor();
    }

    /** The storeroom's wall: long boards nailed up lying, their ends shifted from row to row. */
    static void storeWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> lyingBoards(graphics, x, y + headH, x + width, y + height));
    }

    /** The grain of a board goes by its place, so it never changes. Drawn in one go. */
    @SuppressWarnings("deprecation")
    private static void lyingBoards(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            int row = 0;
            for (int top = y; top < bottom; top += PLANK_H, row++) {
                int board = 0, low = top + PLANK_H - 1;
                for (int left = x - row * 37 % PLANK_W; left < right; left += PLANK_W, board++) {
                    int end = left + PLANK_W - 1, grain = (row * 13 + board * 29) % 40;
                    graphics.fill(left, top, end, low, PLANK[(row * 3 + board) % 3 == 0 ? 2 : (row + board) % 2]);
                    graphics.fill(left, top, end, top + 1, PLANK_LIGHT);
                    graphics.fill(left + 8 + grain, top + 6, Math.min(end, left + 30 + grain), top + 7, PLANK_GRAIN);
                    graphics.fill(left + 20 + grain / 2, top + 10, left + 34 + grain / 2, top + 11, PLANK_GRAIN);
                    graphics.fill(end, top, end + 1, low, PLANK_GAP);
                    for (int nail = left + 2; nail < end; nail += PLANK_W - 7) {
                        for (int at = top + 4; at < low; at += 7) {
                            graphics.fill(nail, at, nail + 2, at + 2, PLANK_GAP);
                            graphics.fill(nail, at, nail + 1, at + 1, NAIL);
                        }
                    }
                }
                graphics.fill(x, low, right, low + 1, PLANK_GAP);
            }
        });
        graphics.disableScissor();
    }

    /** The Infirmary's wall, the same way: plaster between timber posts. */
    static void plasterWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> plaster(graphics, x, y + headH, x + width, y + height));
    }

    /** Drawn in one go. */
    @SuppressWarnings("deprecation")
    private static void plaster(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            graphics.fill(x, y, right, bottom, PLASTER);
            int mix = 4211;
            for (int top = y + 2; top < bottom; top += 5) {
                for (int left = x; left < right; ) {
                    mix = mix * 1103515245 + 12345;
                    int pick = mix >>> 16, wide = 3 + pick % 7;
                    left += 6 + (pick >> 3) % 30;
                    graphics.fill(left, top + (pick >> 8) % 4, left + wide, top + 1 + (pick >> 8) % 4, (pick >> 11) % 2 == 0 ? PLASTER_LIGHT : PLASTER_DARK);
                    left += wide;
                }
            }
            for (int left = x; left < right; left += POST_STEP) {
                graphics.fill(left, y, left + POST_W, bottom, POST_WOOD);
                graphics.fill(left, y, left + 1, bottom, POST_LIGHT);
                graphics.fill(left + POST_W - 1, y, left + POST_W, bottom, POST_DARK);
            }
        });
        graphics.disableScissor();
    }

    /** The Town Hall's wall, the same way: striped paper over wooden panels. */
    static void hallWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        wall(graphics, x, y, width, height, headH, () -> paperAndPanels(graphics, x, y + headH, x + width, y + height));
    }

    @SuppressWarnings("deprecation")
    private static void paperAndPanels(GuiGraphics graphics, int x, int y, int right, int bottom) {
        int rail = y + (bottom - y) * 3 / 5;
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            graphics.fill(x, y, right, rail, HALL_PAPER);
            for (int left = x; left < right; left += 16) {
                graphics.fill(left, y, left + 8, rail, PAPER_STRIPE);
                for (int dot = y + 8 + (left - x) / 16 % 2 * 8; dot < rail; dot += 16) graphics.fill(left + 11, dot, left + 13, dot + 2, PAPER_DOT);
            }
            graphics.fill(x, rail, right, bottom, WAINSCOT);
            graphics.fill(x, rail, right, rail + 3, MOULDING);
            graphics.fill(x, rail + 3, right, rail + 4, PANEL_EDGE);
            for (int left = x + 6; left < right; left += 46) {
                graphics.fill(left, rail + 10, left + 38, bottom - 8, PANEL_EDGE);
                graphics.fill(left + 1, rail + 11, left + 38, bottom - 8, PANEL_LIGHT);
                graphics.fill(left + 2, rail + 12, left + 37, bottom - 9, PANEL_IN);
            }
        });
        graphics.disableScissor();
    }

    /** The wall, its shadow and the header; {@code cladding} draws what the wall is made of. */
    static void wall(GuiGraphics graphics, int x, int y, int width, int height, int headH, Runnable cladding) {
        int right = x + width, bottom = y + height;
        graphics.fill(x + 3, y + headH, right + 3, bottom + 3, 0x55000000);
        graphics.fill(x - 1, y + headH, right + 1, bottom + 1, StorageUi.OUTER);
        cladding.run();
        graphics.fill(x, bottom - 1, right, bottom, 0x50000000);
        graphics.fill(right - 1, y + headH, right, bottom, 0x50000000);

        int left = x - HOOD_OVER, end = right + HOOD_OVER;
        graphics.fill(left - 1, y - 1, end + 1, y + headH + 1, StorageUi.OUTER);
        graphics.fill(left, y, end, y + headH, StorageUi.ROW);
        graphics.fill(left, y, end, y + 1, StorageUi.PANEL_BORDER);
        graphics.fill(left, y + headH - 2, end, y + headH, StorageUi.ACCENT);
        graphics.fillGradient(x, y + headH + 1, right, y + headH + 8, 0x90000000, 0x00000000);
    }

    /** Lines over one plain fill, so it costs a few dozen fills however big the window is. Cut tiles are the same on the left and right. */
    private static void tiles(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.fill(x, y, right, bottom, TILE_FILL);
        int firstX = x - (TILE - (right - x) % TILE) / 2;
        graphics.enableScissor(x, y, right, bottom);
        for (int at = y; at < bottom; at += TILE) {
            graphics.fill(x, at, right, at + 1, TILE_LIGHT);
            graphics.fill(x, at + TILE - 1, right, at + TILE, TILE_DARK);
        }
        for (int at = firstX; at < right; at += TILE) {
            graphics.fill(at, y, at + 1, bottom, TILE_LIGHT);
            graphics.fill(at + TILE - 1, y, at + TILE, bottom, TILE_DARK);
        }
        graphics.disableScissor();
    }

    /** Riveted iron plates, one row shifted half a plate against the next. Drawn in one go, however many rivets there are. */
    @SuppressWarnings("deprecation")
    private static void plates(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.enableScissor(x, y, right, bottom);
        graphics.drawManaged(() -> {
            int row = 0;
            for (int top = y; top < bottom; top += PLATE_H, row++) {
                int column = 0;
                for (int left = x - (row % 2 == 0 ? 0 : PLATE_W / 2); left < right; left += PLATE_W, column++) {
                    int end = left + PLATE_W, low = top + PLATE_H;
                    graphics.fill(left, top, end, low, (row + column) % 2 == 0 ? PLATE : PLATE_OTHER);
                    graphics.fill(left, top, end, top + 1, PLATE_LIGHT);
                    graphics.fill(left, top, left + 1, low, PLATE_LIGHT);
                    graphics.fill(left, low - 1, end, low, PLATE_DARK);
                    graphics.fill(end - 1, top, end, low, PLATE_DARK);
                    for (int i = 0; i < 4; i++) {
                        int rivetX = i % 2 == 0 ? left + 4 : end - 7, rivetY = i < 2 ? top + 4 : low - 7;
                        graphics.fill(rivetX, rivetY, rivetX + 3, rivetY + 3, RIVET_DARK);
                        graphics.fill(rivetX, rivetY, rivetX + 2, rivetY + 2, RIVET);
                    }
                }
            }
        });
        graphics.disableScissor();
    }

    /** The frame of the opening the room is seen through; goes over the view's own line. */
    static void frame(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        for (int i = 1; i <= 2; i++) {
            int color = i == 1 ? StorageUi.PANEL_BORDER : StorageUi.OUTER;
            graphics.fill(x0 - i, y0 - i, x1 + i, y0 - i + 1, color);
            graphics.fill(x0 - i, y1 + i - 1, x1 + i, y1 + i, color);
            graphics.fill(x0 - i, y0 - i, x0 - i + 1, y1 + i, color);
            graphics.fill(x1 + i - 1, y0 - i, x1 + i, y1 + i, color);
        }
    }

    /** A slip of paper under the header, torn off along the bottom: green along the top while it is made, yellow when the player asked for it. */
    static void slip(GuiGraphics graphics, Font font, int x, int y, WorkRoomScreen.Slip slip, boolean hover) {
        int right = x + SLIP_W, bottom = y + SLIP_H, paper = hover ? PAPER_LIGHT : slip.ordered() ? ORDER_PAPER : PAPER;
        graphics.fill(x + 1, y + 1, right + 1, bottom, 0x60000000);
        graphics.fill(x, y, right, bottom - 2, paper);
        for (int i = 0; i < SLIP_W; i += 4) graphics.fill(x + i, bottom - 2, Math.min(right, x + i + 2), bottom, paper);
        graphics.fill(right - 1, y, right, bottom - 2, PAPER_SHADE);
        if (slip.top() != 0) {
            // Not full: the rest of the line shows as a groove.
            if (slip.share() < 1) graphics.fill(x, y, right, y + 3, PAPER_SHADE);
            graphics.fill(x, y, x + (int) Math.round(SLIP_W * Math.max(0, Math.min(1, slip.share()))), y + 3, slip.top());
        }
        graphics.renderFakeItem(slip.stack(), x + 3, y + 5);
        if (slip.count() != null) graphics.renderItemDecorations(font, slip.stack(), x + 3, y + 5, slip.count());
        if (slip.past()) over(graphics, x, y, SLIP_W, SLIP_H, hover ? 0x80202020 : 0xA8202020);
    }

    // ------------------------------------------------------------- the panel

    /** A tab as the Mayor's, a button of its own with the dark line of a panel round it: the open one with its name, a shut one only its icon; {@code mark}: a number on a shut one. */
    static void tab(GuiGraphics graphics, Font font, int x, int y, int width, int height, ItemStack icon, String label,
                    @Nullable String mark, boolean open, boolean hover) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, StorageUi.OUTER);
        graphics.fill(x, y, x + width, y + height, StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, open ? TAB_OPEN : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        int iconX = open ? x + 5 : x + (width - 16) / 2;
        graphics.renderFakeItem(icon, iconX, y + 3);
        if (open) {
            graphics.fill(x + 1, y + height - 2, x + width - 1, y + height, StorageUi.ACCENT);
            graphics.drawString(font, label, x + 25, y + 7, StorageUi.TEXT, false);
        } else if (mark != null) {
            graphics.renderItemDecorations(font, icon, iconX, y + 3, mark);
        }
    }

    /** A tab that is as wide open as shut, so none of them ever moves: always its picture with its name beside it; only the colour says which is open. */
    static void steadyTab(GuiGraphics graphics, Font font, int x, int y, int width, int height, ItemStack icon, String label,
                          @Nullable String mark, boolean open, boolean hover) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, StorageUi.OUTER);
        graphics.fill(x, y, x + width, y + height, StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, open ? TAB_OPEN : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        int left = x + (width - TAB_TEXT - font.width(label)) / 2;
        graphics.renderFakeItem(icon, left, y + 3);
        if (mark != null) graphics.renderItemDecorations(font, icon, left, y + 3, mark);
        graphics.drawString(font, label, left + TAB_TEXT, y + 7, open ? StorageUi.TEXT : StorageUi.MUTED, false);
        if (open) graphics.fill(x + 1, y + height - 2, x + width - 1, y + height, StorageUi.ACCENT);
    }

    /** A wide button, green while it can be clicked. */
    static void bigButton(GuiGraphics graphics, Font font, ItemStack icon, String label, boolean on, boolean hover, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, on ? hover ? StorageUi.TEXT : StorageUi.ACCENT : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, on ? hover ? 0xFF4A6E50 : StorageUi.ROW_SELECTED : StorageUi.ROW_DISABLED);
        String shown = StorageUi.trim(font, label, width - 30);
        int left = x + (width - 20 - font.width(shown)) / 2;
        graphics.renderFakeItem(icon, left, y + 3);
        if (!on) fade(graphics, left - 1, y + 2, SLOT, SLOT, false);
        graphics.drawString(font, shown, left + 20, y + 7, on ? StorageUi.TEXT : StorageUi.MUTED, false);
    }

    /** The same without a colour of its own, for what is no everyday click. */
    static void plainButton(GuiGraphics graphics, Font font, String label, boolean on, boolean hover, int x, int y, int width, int height) {
        StorageUi.row(graphics, x, y, width, height, false, hover);
        String shown = StorageUi.trim(font, label, width - 6);
        graphics.drawString(font, shown, x + (width - font.width(shown)) / 2, y + 7, on ? StorageUi.TEXT : StorageUi.MUTED, false);
    }

    /** The line under a slot: how far along the thing in it is. */
    static void under(GuiGraphics graphics, int x, int y, double share, int color) {
        graphics.fill(x, y, x + SLOT, y + 2, BAR_TRACK);
        graphics.fill(x, y, x + (int) Math.round(SLOT * Math.max(0, Math.min(1, share))), y + 2, color == SLIP_NOW ? StorageUi.ACCENT : color);
    }

    /** A bar as on a villager's window, 6 high inside its line; {@code share} of 1 is full. */
    static void bar(GuiGraphics graphics, int x, int y, int width, double share, int color) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + 7, StorageUi.PANEL_BORDER);
        graphics.fill(x, y, x + width, y + 6, BAR_TRACK);
        int fill = (int) Math.round(width * Math.max(0, Math.min(1, share)));
        if (fill <= 0) return;
        graphics.fill(x, y, x + fill, y + 6, color);
        graphics.fill(x, y, x + fill, y + 1, 0x40FFFFFF);
    }

    /** A notch across a {@link #bar} of this place and width. */
    static void notch(GuiGraphics graphics, int x, int y, int width, double share) {
        int at = x + (int) Math.round(width * share);
        graphics.fill(at - 1, y - 1, at, y + 7, StorageUi.TEXT);
    }

    static void card(GuiGraphics graphics, int x, int y, int width, int height) {
        StorageUi.row(graphics, x, y, width, height, false, false);
    }

    /** One line of a list, as under "Lately" at the Mayor. */
    static void band(GuiGraphics graphics, int x, int y, int width, int height, boolean hover) {
        graphics.fill(x, y, x + width, y + height, hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
    }

    /** {@code ring} 0: the plain line round it. */
    static void slot(GuiGraphics graphics, int x, int y, boolean hover, int ring) {
        if (ring != 0) graphics.fill(x - 1, y - 1, x + SLOT + 1, y + SLOT + 1, ring);
        graphics.fill(x, y, x + SLOT, y + SLOT, ring != 0 ? ring : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, hover ? StorageUi.ROW_HOVER : StorageUi.PANEL_DARK);
    }

    /** Fades what lies in a slot. */
    static void veil(GuiGraphics graphics, int x, int y) {
        over(graphics, x + 1, y + 1, SLOT - 2, SLOT - 2, 0xA8000000 | StorageUi.PANEL_DARK & 0xFFFFFF);
    }

    /** An item crossed out. */
    static void strike(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 251.0F);
        for (int i = 0; i < SLOT - 6; i++) graphics.fill(x + 3 + i, y + SLOT - 5 - i, x + 5 + i, y + SLOT - 3 - i, StorageUi.DENIED);
        graphics.pose().popPose();
    }

    /** Fades an item on a {@link #band}; {@code hover}: on a line under the mouse. */
    static void fade(GuiGraphics graphics, int x, int y, int width, int height, boolean hover) {
        over(graphics, x, y, width, height, 0xB0000000 | (hover ? StorageUi.ROW_HOVER : StorageUi.ROW) & 0xFFFFFF);
    }

    /** Greys a switch this player may not touch; on or off still shows. */
    static void grey(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0x90000000 | StorageUi.ROW & 0xFFFFFF);
    }

    /** Over items, which are drawn at 150, and their numbers at 200. */
    private static void over(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 250.0F);
        graphics.fill(x, y, x + width, y + height, color);
        graphics.pose().popPose();
    }

    /** The colour of a tile in the room. */
    static void swatch(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x, y, x + 9, y + 9, StorageUi.OUTER);
        graphics.fill(x + 1, y + 1, x + 8, y + 8, color);
    }

    /** The frame a worker's picture goes in, as a villager's window has it. */
    static void face(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, StorageUi.OUTER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, StorageUi.PANEL_BORDER);
    }

    /** From what goes in to what comes out, 16 wide and 9 high. */
    static void arrow(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x, y + 3, x + 11, y + 6, color);
        for (int i = 0; i < 5; i++) graphics.fill(x + 11 + i, y + i, x + 12 + i, y + 9 - i, color);
    }
}
