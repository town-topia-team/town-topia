package com.alex.test.ui.screen;

import com.alex.test.village.cartography.BorderOrder;
import com.alex.test.village.cartography.BorderView;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The border on the village map: the edge a bigger one would have, and the posts that mark it. */
final class MapBorderMarks {

    private static final int NEW_EDGE = 0xFFF2C14E, SHADE = 0x30F2C14E;
    private static final int OPEN = 0xFFF2E8CF, SET = 0xFF6BAF72, SKIPPED = 0xFFB56A5E, POST = 0xFFB8864A, DARK = 0xFF101010;

    private MapBorderMarks() {}

    /** The edge of a village {@code chunks} each way round the Town Hall's chunk, dashed, the land it adds lit a little. */
    static void renderEdge(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, int hallChunkX, int hallChunkZ, int chunks) {
        int minX = hallChunkX - chunks << 4, minZ = hallChunkZ - chunks << 4;
        int maxX = hallChunkX + chunks + 1 << 4, maxZ = hallChunkZ + chunks + 1 << 4;
        int inX = canvas.minX(), inZ = canvas.minZ(), outX = inX + canvas.width(), outZ = inZ + canvas.depth();
        canvas.box(graphics, minX, minZ, maxX, inZ, SHADE);
        canvas.box(graphics, minX, outZ, maxX, maxZ, SHADE);
        canvas.box(graphics, minX, inZ, inX, outZ, SHADE);
        canvas.box(graphics, outX, inZ, maxX, outZ, SHADE);
        canvas.line(graphics, minX, minZ, maxX, minZ, 1.5, 5, NEW_EDGE);
        canvas.line(graphics, maxX, minZ, maxX, maxZ, 1.5, 5, NEW_EDGE);
        canvas.line(graphics, maxX, maxZ, minX, maxZ, 1.5, 5, NEW_EDGE);
        canvas.line(graphics, minX, maxZ, minX, minZ, 1.5, 5, NEW_EDGE);
    }

    static void renderPosts(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, BorderView view) {
        for (BorderView.Place place : view.spots()) {
            mark(graphics, canvas, place.x(), place.z(), 3, switch (place.mark()) {
                case OPEN -> OPEN;
                case SET -> SET;
                case SKIPPED -> SKIPPED;
            });
        }
        if (view.stage() != BorderOrder.Stage.NONE) return;
        for (int i = 0; i + 1 < view.posts().length; i += 2) mark(graphics, canvas, view.posts()[i], view.posts()[i + 1], 2, POST);
    }

    private static void mark(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, int x, int z, double half, int colour) {
        double atX = canvas.screenX(x + 0.5), atY = canvas.screenY(z + 0.5);
        VillageMapCanvas.quad(graphics, atX - half - 1, atY - half - 1, atX + half + 1, atY + half + 1, DARK);
        VillageMapCanvas.quad(graphics, atX - half, atY - half, atX + half, atY + half, colour);
    }
}
