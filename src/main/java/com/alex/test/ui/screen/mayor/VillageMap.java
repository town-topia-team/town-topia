package com.alex.test.ui.screen.mayor;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.claims.LandView;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The village seen from above, for the Land tab: the ground as this game has it loaded, the edges of
 * the village and its neighbours, and marks. It fills the place it is given; the ground is one picture, read again
 * every {@link #READ_TICKS} while a tab shows it. The screen owns it and calls {@link #close}.
 */
final class VillageMap implements AutoCloseable {

    static final int HALL = GOLD;
    static final int YOU = TEXT;
    static final int PROBLEM = 0xFFFF4B3E;
    static final int NEIGHBOUR_EDGE = 0xFFB8B8B8;
    /** The edge of a village's whole border, where it reaches past the land its claim locks. */
    static final int WORKED_EDGE = 0xFF8A6D2C;
    private static final int PAUSED_EDGE = 0xFF6E6E6E;
    private static final int UNLOADED = 0xFF1C1C1C;
    private static final int READ_TICKS = 40;
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "dynamic/mayor_map");

    @Nullable private DynamicTexture texture;
    /** What the picture shows: the chunks, and how many spots a chunk has across. */
    @Nullable private LandView.Square drawn;
    private int spots;
    private boolean stale = true;
    private int ticks;

    /** Read the ground again before the next picture. */
    void refresh() {
        stale = true;
    }

    /** Every client tick while a tab shows the map: chunks load and blocks change. */
    void tick() {
        if (++ticks % READ_TICKS == 0) stale = true;
    }

    /** The biggest map that fits {@code room}, in the land's own proportions, at its top left. */
    static Box fit(LandView land, Box room) {
        return MayorLayout.fit(room, land.view().widthChunks(), land.view().depthChunks(), 1);
    }

    /** Draws it with its frame. {@code problems}: spots marked red. */
    void draw(GuiGraphics graphics, LandView land, Box map, Iterable<BlockPos> problems) {
        drawListFrame(graphics, map.x(), map.y(), map.w(), map.h());
        LandView.Square view = land.view();
        int wanted = spotsFor(view, map);
        if (stale || texture == null || wanted != spots || !view.equals(drawn)) read(land, wanted);
        Box inner = inner(map);
        int cols = view.widthChunks() * spots;
        int rows = view.depthChunks() * spots;
        graphics.blit(TEXTURE, inner.x(), inner.y(), inner.w(), inner.h(), 0, 0, cols, rows, cols, rows);

        for (LandView.Neighbour neighbour : land.neighbours()) {
            int edge = neighbour.paused() ? PAUSED_EDGE : NEIGHBOUR_EDGE;
            if (!neighbour.border().equals(neighbour.square())) edge(graphics, neighbour.border(), view, inner, shade(edge, 0.6f));
            edge(graphics, neighbour.square(), view, inner, edge);
        }
        if (land.hasWorkedRing()) edge(graphics, land.border(), view, inner, WORKED_EDGE);
        edge(graphics, land.square(), view, inner, GOLD);

        for (BlockPos problem : problems) mark(graphics, land, map, problem, PROBLEM);
        mark(graphics, land, map, land.townHall(), HALL);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) mark(graphics, land, map, player.blockPosition(), YOU);
    }

    /** A mark on that spot, kept whole inside the map; none for a place off the map. */
    private static void mark(GuiGraphics graphics, LandView land, Box map, BlockPos pos, int colour) {
        if (!land.view().contains(pos.getX() >> 4, pos.getZ() >> 4)) return;
        Box inner = inner(map);
        int x = Math.max(inner.x() + 2, Math.min(inner.right() - 3, mapX(land, map, pos)));
        int y = Math.max(inner.y() + 2, Math.min(inner.bottom() - 3, mapY(land, map, pos)));
        drawMarker(graphics, x, y, colour);
    }

    /** Whether the mouse is on that spot's mark. */
    static boolean on(LandView land, Box map, BlockPos pos, double mouseX, double mouseY) {
        return land.view().contains(pos.getX() >> 4, pos.getZ() >> 4)
                && Math.abs(mouseX - mapX(land, map, pos)) <= 3 && Math.abs(mouseY - mapY(land, map, pos)) <= 3;
    }

    /** The chunk under the mouse: {x, z}, or null off the map. */
    @Nullable
    static int[] chunkAt(LandView land, Box map, double mouseX, double mouseY) {
        Box inner = inner(map);
        if (!inside(mouseX, mouseY, inner)) return null;
        LandView.Square view = land.view();
        return new int[] {view.minX() + (int) ((mouseX - inner.x()) * view.widthChunks() / inner.w()),
                view.minZ() + (int) ((mouseY - inner.y()) * view.depthChunks() / inner.h())};
    }

    /** Whether this game has that chunk, so its ground is drawn. */
    static boolean loaded(int chunkX, int chunkZ) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.getChunkSource().getChunk(chunkX, chunkZ, false) != null;
    }

    /** A 5 x 5 dot with a dark rim, centred on the spot, like a map marker. */
    static void drawMarker(GuiGraphics graphics, int x, int y, int colour) {
        graphics.fill(x - 2, y - 2, x + 3, y + 3, OUTER);
        graphics.fill(x - 1, y - 1, x + 2, y + 2, colour);
    }

    @Override
    public void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
        texture = null;
        stale = true;
    }

    // ---------------------------------------------------------------------

    private static Box inner(Box map) {
        return new Box(map.x() + 1, map.y() + 1, map.w() - 2, map.h() - 2);
    }

    private static int mapX(LandView land, Box map, BlockPos pos) {
        Box inner = inner(map);
        LandView.Square view = land.view();
        return inner.x() + (int) ((pos.getX() + 0.5 - view.minX() * 16.0) * inner.w() / (view.widthChunks() * 16.0));
    }

    private static int mapY(LandView land, Box map, BlockPos pos) {
        Box inner = inner(map);
        LandView.Square view = land.view();
        return inner.y() + (int) ((pos.getZ() + 0.5 - view.minZ() * 16.0) * inner.h() / (view.depthChunks() * 16.0));
    }

    /** A square's edge, one pixel inside its outer chunks; a side cut off by the map's edge is left out. */
    private static void edge(GuiGraphics graphics, LandView.Square square, LandView.Square view, Box inner, int colour) {
        if (!square.overlaps(view)) return;
        int x0 = inner.x() + (Math.max(square.minX(), view.minX()) - view.minX()) * inner.w() / view.widthChunks();
        int x1 = inner.x() + (Math.min(square.maxX(), view.maxX()) - view.minX() + 1) * inner.w() / view.widthChunks();
        int y0 = inner.y() + (Math.max(square.minZ(), view.minZ()) - view.minZ()) * inner.h() / view.depthChunks();
        int y1 = inner.y() + (Math.min(square.maxZ(), view.maxZ()) - view.minZ() + 1) * inner.h() / view.depthChunks();
        if (square.minX() >= view.minX()) graphics.fill(x0, y0, x0 + 1, y1, colour);
        if (square.maxX() <= view.maxX()) graphics.fill(x1 - 1, y0, x1, y1, colour);
        if (square.minZ() >= view.minZ()) graphics.fill(x0, y0, x1, y0 + 1, colour);
        if (square.maxZ() <= view.maxZ()) graphics.fill(x0, y1 - 1, x1, y1, colour);
    }

    /** Spots read per chunk side: about one per pixel of the map, never finer than a block. */
    private static int spotsFor(LandView.Square view, Box map) {
        int across = Math.max(1, (map.w() - 2) / view.widthChunks());
        int out = 1;
        while (out < 16 && out * 3 <= across * 2) out *= 2;
        return out;
    }

    /**
     * Reads the ground's colour as a vanilla map does: the top block's map colour, lighter where the ground rises
     * from the spot north of it and darker where it falls. Chunks this game has not loaded stay dark. Land outside
     * the village is darker, so its square stands out; its worked ring (a border bigger than its lock) a little less.
     */
    private void read(LandView land, int sub) {
        LandView.Square view = land.view();
        ClientLevel level = Minecraft.getInstance().level;
        int cols = view.widthChunks() * sub;
        int rows = view.depthChunks() * sub;
        if (texture == null || !view.equals(drawn) || sub != spots) {
            texture = new DynamicTexture(cols, rows, false);
            // Registering over the old one frees it.
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
        }
        NativeImage image = texture.getPixels();
        if (image == null) return;
        int step = 16 / sub;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = 0; cx < view.widthChunks(); cx++) {
            int[] north = new int[sub];
            java.util.Arrays.fill(north, Integer.MIN_VALUE);
            for (int cz = 0; cz < view.depthChunks(); cz++) {
                int chunkX = view.minX() + cx;
                int chunkZ = view.minZ() + cz;
                float light = land.square().contains(chunkX, chunkZ) ? 1f : land.border().contains(chunkX, chunkZ) ? 0.75f : 0.5f;
                LevelChunk chunk = level == null ? null : level.getChunkSource().getChunk(chunkX, chunkZ, false);
                for (int sz = 0; sz < sub; sz++) {
                    for (int sx = 0; sx < sub; sx++) {
                        int colour = UNLOADED;
                        if (chunk == null) {
                            north[sx] = Integer.MIN_VALUE;
                        } else {
                            int lx = sx * step + step / 2;
                            int lz = sz * step + step / 2;
                            int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
                            pos.set((chunkX << 4) + lx, top, (chunkZ << 4) + lz);
                            BlockState state = chunk.getBlockState(pos);
                            MapColor mapColour = state.getMapColor(level, pos);
                            float slope = north[sx] == Integer.MIN_VALUE || north[sx] == top ? 220f / 255f
                                    : top > north[sx] ? 1f : 180f / 255f;
                            colour = mapColour == MapColor.NONE ? 0xFF2A2A2A : shade(0xFF000000 | mapColour.col, slope);
                            north[sx] = top;
                        }
                        image.setPixelRGBA(cx * sub + sx, cz * sub + sz, abgr(shade(colour, light)));
                    }
                }
            }
        }
        texture.upload();
        drawn = view;
        spots = sub;
        stale = false;
    }

    private static int abgr(int argb) {
        return argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF;
    }

    private static int shade(int argb, float factor) {
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int g = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (argb & 0xFF000000) | r << 16 | g << 8 | b;
    }
}
