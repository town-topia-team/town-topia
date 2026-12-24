package com.alex.test.ui.screen;

import com.alex.test.DynamicVillages;
import com.alex.test.village.cartography.MapLayers;
import com.alex.test.village.cartography.VillageMap;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.MapColor;
import org.joml.Vector2f;

import javax.annotation.Nullable;

/**
 * The village map's paper: flat, seen from above, north up. Keeps where the player looks and how close, turns block
 * places into screen places and back, and draws the two pictures everything else lies on: the ground, and what
 * covers whole blocks (fields, trees, worn trails).
 */
final class VillageMapCanvas {

    /** Paper nobody drew on yet: two shades, so it does not look like a hole in the window. */
    private static final int PAPER = 0xFFD8C9A3, PAPER_DARK = 0xFFD0C097, PAPER_LINE = 0xFFC4B388;
    private static final double MOST_CLOSE = 12;
    private static final double ZOOM_STEP = 1.2;

    /** Reads the ground: the drawn chunk's 256 bytes, or null for blank paper. */
    interface Ground {
        @Nullable byte[] ink(int chunkX, int chunkZ);
    }

    private static int numbers;

    private final Identifier groundId, coverId;
    @Nullable private DynamicTexture ground, cover;
    /** The land shown, in chunks {minX, minZ, maxX, maxZ}. */
    private int[] land = {0, 0, 0, 0};
    private int left, top, right, bottom;
    private double centreX, centreZ, scale = 1;
    private boolean placed;
    /** Blocks shown past the land on every side, for what is planned there. */
    private int room;

    VillageMapCanvas() {
        // One window can open right after another: each has pictures of its own.
        int number = numbers++;
        groundId = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "dynamic/village_map_ground_" + number);
        coverId = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "dynamic/village_map_cover_" + number);
    }

    void close() {
        var textures = Minecraft.getInstance().getTextureManager();
        if (ground != null) textures.release(groundId);
        if (cover != null) textures.release(coverId);
        ground = null;
        cover = null;
    }

    // =========================================================================
    // Where the player looks
    // =========================================================================

    void setViewport(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        if (!placed) fit();
        clamp();
    }

    /** Shows this land; the view starts with all of it in sight, and stays where it is when the land only grows. */
    void setLand(int[] next) {
        if (java.util.Arrays.equals(land, next)) return;
        land = next.clone();
        if (!placed) fit();
    }

    /** Shows this many blocks past the land too; the view jumps to all of it when that changes. */
    void setRoom(int blocks) {
        if (room == blocks) return;
        room = blocks;
        if (placed) fit();
    }

    int[] land() { return land; }
    int minX() { return land[0] << 4; }
    int minZ() { return land[1] << 4; }
    int width() { return (land[2] - land[0] + 1) * 16; }
    int depth() { return (land[3] - land[1] + 1) * 16; }

    /** All of the land in the window. */
    void fit() {
        if (right <= left || bottom <= top) return;
        placed = true;
        centreX = minX() + width() / 2.0;
        centreZ = minZ() + depth() / 2.0;
        scale = smallest();
    }

    void centreOn(double x, double z, double atLeast) {
        centreX = x;
        centreZ = z;
        scale = Mth.clamp(Math.max(scale, atLeast), smallest(), MOST_CLOSE);
        clamp();
    }

    private double smallest() {
        return Math.min((right - left) / (double) (width() + room * 2), (bottom - top) / (double) (depth() + room * 2));
    }

    double scale() { return scale; }
    double screenX(double blockX) { return (left + right) / 2.0 + (blockX - centreX) * scale; }
    double screenY(double blockZ) { return (top + bottom) / 2.0 + (blockZ - centreZ) * scale; }
    double blockX(double screenX) { return centreX + (screenX - (left + right) / 2.0) / scale; }
    double blockZ(double screenY) { return centreZ + (screenY - (top + bottom) / 2.0) / scale; }
    int left() { return left; }
    int top() { return top; }
    int right() { return right; }
    int bottom() { return bottom; }

    boolean holds(double mouseX, double mouseY) {
        return mouseX >= left && mouseX < right && mouseY >= top && mouseY < bottom;
    }

    /** Whether a block is on the land this map shows. */
    boolean onLand(int x, int z) {
        return x >= minX() && z >= minZ() && x < minX() + width() && z < minZ() + depth();
    }

    void move(double dx, double dy) {
        centreX -= dx / scale;
        centreZ -= dy / scale;
        clamp();
    }

    /** Closer or further, keeping the block under the mouse where it is. */
    void zoom(double mouseX, double mouseY, double steps) {
        double x = blockX(mouseX), z = blockZ(mouseY);
        scale = Mth.clamp(scale * Math.pow(ZOOM_STEP, steps), smallest(), MOST_CLOSE);
        centreX = x - (mouseX - (left + right) / 2.0) / scale;
        centreZ = z - (mouseY - (top + bottom) / 2.0) / scale;
        clamp();
    }

    /** The land never leaves the window; land smaller than the window stands in its middle. */
    private void clamp() {
        if (right <= left) return;
        scale = Mth.clamp(scale, smallest(), MOST_CLOSE);
        centreX = clamp(centreX, minX() - room, width() + room * 2, (right - left) / scale);
        centreZ = clamp(centreZ, minZ() - room, depth() + room * 2, (bottom - top) / scale);
    }

    private static double clamp(double centre, double from, double length, double shown) {
        if (shown >= length) return from + length / 2;
        return Mth.clamp(centre, from + shown / 2, from + length - shown / 2);
    }

    // =========================================================================
    // The pictures
    // =========================================================================

    /** Draws the ground anew, blank paper where nothing is drawn yet. */
    void paintGround(Ground reader) {
        ground = picture(ground, groundId);
        NativeImage image = ground.getPixels();
        for (int cz = land[1]; cz <= land[3]; cz++) {
            for (int cx = land[0]; cx <= land[2]; cx++) {
                byte[] ink = reader.ink(cx, cz);
                int px = (cx - land[0]) * 16, pz = (cz - land[1]) * 16;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        // The game's map colours come as ARGB now, like the paper's: setPixel takes both as they are.
                        int colour = ink == null ? 0 : MapColor.getColorFromPackedId(ink[z << 4 | x]);
                        image.setPixel(px + x, pz + z, colour != 0 ? colour : paper(x, z, ink == null));
                    }
                }
            }
        }
        ground.upload();
    }

    private static int paper(int x, int z, boolean blank) {
        if (blank && (x == 0 || z == 0)) return PAPER_LINE;
        return (x >> 2 & 1) == (z >> 2 & 1) ? PAPER : PAPER_DARK;
    }

    /** Draws what covers whole blocks anew: trails under fields under trees. */
    void paintCover(@Nullable java.util.function.Function<Long, byte[]> trails, @Nullable MapLayers fields, @Nullable int[] trees) {
        cover = picture(cover, coverId);
        NativeImage image = cover.getPixels();
        image.fillRect(0, 0, image.getWidth(), image.getHeight(), 0);
        if (trails != null) {
            for (int cz = land[1]; cz <= land[3]; cz++) {
                for (int cx = land[0]; cx <= land[2]; cx++) {
                    byte[] counts = trails.apply(VillageMap.key(cx, cz));
                    if (counts == null) continue;
                    for (int i = 0; i < counts.length; i++) {
                        int count = counts[i] & 0xFF;
                        if (count > 1) set(image, (cx << 4) + (i & 15), (cz << 4) + (i >> 4), trail(count));
                    }
                }
            }
        }
        if (fields != null) for (MapLayers.Field field : fields.fields()) paintField(image, field);
        if (trees != null) {
            for (int i = 0; i + 1 < trees.length; i += 2) {
                int x = trees[i], z = trees[i + 1];
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        set(image, x + dx, z + dz, dx == 0 && dz == 0 ? 0xFF6B4A2A : dx + dz < 0 ? 0xFF3A8A34 : 0xFF1F5C1C);
                    }
                }
            }
        }
        cover.upload();
    }

    private void paintField(NativeImage image, MapLayers.Field field) {
        if (field.cells().length == 0) return;
        int ripe = ripeColour(field.crop());
        for (int z = field.minZ(); z <= field.maxZ(); z++) {
            for (int x = field.minX(); x <= field.maxX(); x++) {
                byte cell = field.at(x, z);
                if (cell == MapLayers.NOTHING) continue;
                int colour = switch (cell) {
                    case MapLayers.RIPE -> ripe;
                    case MapLayers.GROWING -> 0xFF7FAE3A;
                    case MapLayers.DRY -> 0xFFC8A878;
                    default -> 0xFF7A5230;
                };
                // Every second row a little darker, so it reads as a field and not as grass.
                set(image, x, z, (z & 1) == 0 ? colour : darker(colour));
            }
        }
    }

    /** What a ripe field of this crop looks like from above. */
    static int ripeColour(String crop) {
        String name = crop.substring(crop.indexOf(':') + 1);
        if (name.contains("carrot")) return 0xFFE8842C;
        if (name.contains("potato")) return 0xFFCDAA6A;
        if (name.contains("beetroot")) return 0xFFB0344A;
        if (name.contains("pumpkin")) return 0xFFE07A1C;
        if (name.contains("melon")) return 0xFF9CC23A;
        if (name.contains("cane")) return 0xFF9FD06A;
        if (name.contains("cocoa")) return 0xFF9A5A2A;
        if (name.contains("berr")) return 0xFFC23A44;
        return 0xFFE0C04A;
    }

    private static int trail(int perDay) {
        // From a few crossings a day (faint yellow) to a main street (strong orange).
        float much = Mth.clamp((float) (Math.log(perDay) / Math.log(120)), 0f, 1f);
        int alpha = (int) Mth.lerp(much, 60, 215);
        int green = (int) Mth.lerp(much, 200, 110);
        return alpha << 24 | 240 << 16 | green << 8 | 50;
    }

    static int darker(int argb) {
        return argb & 0xFF000000 | (argb >> 16 & 255) * 9 / 10 << 16 | (argb >> 8 & 255) * 9 / 10 << 8 | (argb & 255) * 9 / 10;
    }

    private void set(NativeImage image, int x, int z, int argb) {
        int px = x - minX(), pz = z - minZ();
        if (px < 0 || pz < 0 || px >= image.getWidth() || pz >= image.getHeight()) return;
        image.setPixel(px, pz, argb);
    }

    private DynamicTexture picture(@Nullable DynamicTexture old, Identifier id) {
        if (old != null && old.getPixels() != null && old.getPixels().getWidth() == width() && old.getPixels().getHeight() == depth()) return old;
        DynamicTexture fresh = new DynamicTexture(id::toString, width(), depth(), false);
        // Registering over the old one closes it.
        Minecraft.getInstance().getTextureManager().register(id, fresh);
        return fresh;
    }

    void drawGround(GuiGraphicsExtractor graphics) {
        draw(graphics, ground, groundId);
    }

    void drawCover(GuiGraphicsExtractor graphics) {
        draw(graphics, cover, coverId);
    }

    private void draw(GuiGraphicsExtractor graphics, @Nullable DynamicTexture picture, Identifier id) {
        if (picture == null || picture.getPixels() == null) return;
        int w = picture.getPixels().getWidth(), h = picture.getPixels().getHeight();
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) screenX(minX()), (float) screenY(minZ()));
        graphics.pose().scale((float) scale, (float) scale);
        // GUI_TEXTURED lets the picture's see-through parts show what is under it, as the blend switched on here did.
        // PORT-CHECK: a picture made here, drawn by its size through a moved and scaled pose, was never seen on 26.3:
        // the ground and the cover lie where the land is, sharp at every zoom, the cover see-through where it is empty.
        graphics.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, w, h, w, h);
        graphics.pose().popMatrix();
    }

    // =========================================================================
    // Shapes in block places. They lie over what was drawn before them and under what is drawn after them: the
    // screen is a list of pieces on 26.3, and a later piece covers the earlier ones it touches.
    // =========================================================================

    /** A filled box, its far corner past the last block. */
    void box(GuiGraphicsExtractor graphics, double x1, double z1, double x2, double z2, int argb) {
        quad(graphics, screenX(x1), screenY(z1), screenX(x2), screenY(z2), argb);
    }

    void box(Shapes shapes, double x1, double z1, double x2, double z2, int argb) {
        shapes.quad(screenX(x1), screenY(z1), screenX(x2), screenY(z2), argb);
    }

    /** A box's edge, {@code wide} screen pixels thick, drawn inside it. */
    void frame(GuiGraphicsExtractor graphics, double x1, double z1, double x2, double z2, double wide, int argb) {
        Shapes shapes = new Shapes(graphics);
        frame(shapes, x1, z1, x2, z2, wide, argb);
        shapes.draw();
    }

    void frame(Shapes shapes, double x1, double z1, double x2, double z2, double wide, int argb) {
        double a = screenX(x1), b = screenY(z1), c = screenX(x2), d = screenY(z2);
        shapes.quad(a, b, c, b + wide, argb);
        shapes.quad(a, d - wide, c, d, argb);
        shapes.quad(a, b + wide, a + wide, d - wide, argb);
        shapes.quad(c - wide, b + wide, c, d - wide, argb);
    }

    /** A straight line between two places, {@code wide} screen pixels thick; {@code dash} pixels on and off, 0 for solid. */
    void line(GuiGraphicsExtractor graphics, double x1, double z1, double x2, double z2, double wide, double dash, int argb) {
        Shapes shapes = new Shapes(graphics);
        line(shapes, x1, z1, x2, z2, wide, dash, argb);
        shapes.draw();
    }

    void line(Shapes shapes, double x1, double z1, double x2, double z2, double wide, double dash, int argb) {
        double a = screenX(x1), b = screenY(z1), c = screenX(x2), d = screenY(z2);
        double length = Math.hypot(c - a, d - b);
        if (length < 0.01) return;
        double ux = (c - a) / length, uy = (d - b) / length, nx = -uy * wide / 2, ny = ux * wide / 2;
        double step = dash <= 0 ? length : dash * 2;
        for (double at = 0; at < length; at += step) {
            double end = Math.min(length, dash <= 0 ? length : at + dash);
            double sx = a + ux * at, sy = b + uy * at, ex = a + ux * end, ey = b + uy * end;
            // The corners go round the way fill() does: the other way round is a back side and stays unseen.
            shapes.corners(sx - nx, sy - ny, sx + nx, sy + ny, ex + nx, ey + ny, ex - nx, ey - ny, argb);
        }
    }

    /** One box between two screen places, a piece of its own. Many at once: collect them in {@link Shapes}. */
    static void quad(GuiGraphicsExtractor graphics, double x1, double y1, double x2, double y2, int argb) {
        new Shapes(graphics).quad(x1, y1, x2, y2, argb).draw();
    }

    /**
     * Flat coloured shapes that go on screen as one piece, in the order they were added: over all that was drawn
     * before {@link #draw} and under all that is drawn after it. 1.21.1 wrote such shapes straight into the screen's
     * buffer; 26.3 takes them as a piece of its own kind. Many shapes share a piece because the game finds every
     * piece its place among all the others, and a long road alone is some thousand boxes.
     */
    static final class Shapes {
        private static final float[] NO_PLACES = {};
        private static final int[] NO_COLOURS = {};

        private final GuiGraphicsExtractor graphics;
        private final Vector2f at = new Vector2f();
        /** Where the corners are on screen, four a shape: x, y, x, y and so on. */
        private float[] places = NO_PLACES;
        private int[] colours = NO_COLOURS;
        private int count;
        private float minX, minY, maxX, maxY;

        Shapes(GuiGraphicsExtractor graphics) {
            this.graphics = graphics;
        }

        /** A box between two places, moved, turned and sized as the graphics' pose is right now. */
        Shapes quad(double x1, double y1, double x2, double y2, int argb) {
            // The corners go round the way fill() does: the other way round is a back side and stays unseen.
            return corners(x1, y1, x1, y2, x2, y2, x2, y1, argb);
        }

        /** Any four corners, going round the way a box's do. */
        Shapes corners(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy, int argb) {
            if (count == colours.length) {
                int room = Math.max(4, count * 2);
                places = java.util.Arrays.copyOf(places, room * 8);
                colours = java.util.Arrays.copyOf(colours, room);
            }
            colours[count] = argb;
            corner(count * 8, ax, ay);
            corner(count * 8 + 2, bx, by);
            corner(count * 8 + 4, cx, cy);
            corner(count * 8 + 6, dx, dy);
            count++;
            return this;
        }

        private void corner(int slot, double x, double y) {
            graphics.pose().transformPosition((float) x, (float) y, at);
            places[slot] = at.x;
            places[slot + 1] = at.y;
            boolean first = count == 0 && slot == 0;
            minX = first ? at.x : Math.min(minX, at.x);
            minY = first ? at.y : Math.min(minY, at.y);
            maxX = first ? at.x : Math.max(maxX, at.x);
            maxY = first ? at.y : Math.max(maxY, at.y);
        }

        /** Puts the shapes on screen, cut off where the graphics cuts off right now. What is added next is a new piece. */
        void draw() {
            if (count == 0) return;
            ScreenRectangle scissor = graphics.peekScissorStack();
            // The box round all of them: by it the game knows which earlier pieces these lie over.
            ScreenRectangle bounds = new ScreenRectangle(Mth.floor(minX), Mth.floor(minY),
                    Mth.ceil(maxX) - Mth.floor(minX), Mth.ceil(maxY) - Mth.floor(minY));
            if (scissor != null) bounds = scissor.intersection(bounds);
            // PORT-CHECK: a piece of our own (GuiElementRenderState) was never seen on 26.3: every shape of the map
            // shows, slanted lines and the turned arrows too, in the order drawn, and nothing leaves the map's box.
            if (bounds != null) graphics.submitGuiElementRenderState(new Piece(places, colours, count, scissor, bounds));
            // The piece keeps the lists until the frame is built: the next shapes get their own.
            places = NO_PLACES;
            colours = NO_COLOURS;
            count = 0;
        }
    }

    /** The shapes as the game asks for them when it builds the frame: plain coloured corners, blended like fill(). */
    private record Piece(float[] places, int[] colours, int count, @Nullable ScreenRectangle scissorArea,
                         @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

        @Override public void buildVertices(VertexConsumer to) {
            for (int i = 0; i < count * 8; i += 2) to.addVertex(places[i], places[i + 1], 0f).setColor(colours[i >> 3]);
        }

        @Override public RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }
    }
}
