package com.alex.test.ui.screen;

import com.alex.test.DynamicVillages;
import com.alex.test.village.cartography.MapLayers;
import com.alex.test.village.cartography.VillageMap;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;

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

    private final ResourceLocation groundId, coverId;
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
        groundId = new ResourceLocation(DynamicVillages.MODID, "dynamic/village_map_ground_" + number);
        coverId = new ResourceLocation(DynamicVillages.MODID, "dynamic/village_map_cover_" + number);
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
                        int colour = ink == null ? 0 : MapColor.getColorFromPackedId(ink[z << 4 | x]);
                        image.setPixelRGBA(px + x, pz + z, colour != 0 ? colour : abgr(paper(x, z, ink == null)));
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

    /** Minecraft's pictures keep red and blue the other way round. */
    private static int abgr(int argb) {
        return argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF;
    }

    static int darker(int argb) {
        return argb & 0xFF000000 | (argb >> 16 & 255) * 9 / 10 << 16 | (argb >> 8 & 255) * 9 / 10 << 8 | (argb & 255) * 9 / 10;
    }

    private void set(NativeImage image, int x, int z, int argb) {
        int px = x - minX(), pz = z - minZ();
        if (px < 0 || pz < 0 || px >= image.getWidth() || pz >= image.getHeight()) return;
        image.setPixelRGBA(px, pz, abgr(argb));
    }

    private DynamicTexture picture(@Nullable DynamicTexture old, ResourceLocation id) {
        if (old != null && old.getPixels() != null && old.getPixels().getWidth() == width() && old.getPixels().getHeight() == depth()) return old;
        DynamicTexture fresh = new DynamicTexture(width(), depth(), false);
        // Registering over the old one closes it.
        Minecraft.getInstance().getTextureManager().register(id, fresh);
        return fresh;
    }

    void drawGround(GuiGraphics graphics) {
        draw(graphics, ground, groundId);
    }

    void drawCover(GuiGraphics graphics) {
        draw(graphics, cover, coverId);
    }

    private void draw(GuiGraphics graphics, @Nullable DynamicTexture picture, ResourceLocation id) {
        if (picture == null || picture.getPixels() == null) return;
        int w = picture.getPixels().getWidth(), h = picture.getPixels().getHeight();
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(screenX(minX()), screenY(minZ()), 0);
        graphics.pose().scale((float) scale, (float) scale, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(id, 0, 0, 0f, 0f, w, h, w, h);
        graphics.pose().popPose();
    }

    // =========================================================================
    // Shapes in block places. None of them is on screen before graphics.flush(): call it before a picture or an item
    // is drawn over them.
    // =========================================================================

    /** A filled box, its far corner past the last block. */
    void box(GuiGraphics graphics, double x1, double z1, double x2, double z2, int argb) {
        quad(graphics, screenX(x1), screenY(z1), screenX(x2), screenY(z2), argb);
    }

    /** A box's edge, {@code wide} screen pixels thick, drawn inside it. */
    void frame(GuiGraphics graphics, double x1, double z1, double x2, double z2, double wide, int argb) {
        double a = screenX(x1), b = screenY(z1), c = screenX(x2), d = screenY(z2);
        quad(graphics, a, b, c, b + wide, argb);
        quad(graphics, a, d - wide, c, d, argb);
        quad(graphics, a, b + wide, a + wide, d - wide, argb);
        quad(graphics, c - wide, b + wide, c, d - wide, argb);
    }

    /** A straight line between two places, {@code wide} screen pixels thick; {@code dash} pixels on and off, 0 for solid. */
    void line(GuiGraphics graphics, double x1, double z1, double x2, double z2, double wide, double dash, int argb) {
        double a = screenX(x1), b = screenY(z1), c = screenX(x2), d = screenY(z2);
        double length = Math.hypot(c - a, d - b);
        if (length < 0.01) return;
        double ux = (c - a) / length, uy = (d - b) / length, nx = -uy * wide / 2, ny = ux * wide / 2;
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer to = graphics.bufferSource().getBuffer(RenderType.gui());
        double step = dash <= 0 ? length : dash * 2;
        for (double at = 0; at < length; at += step) {
            double end = Math.min(length, dash <= 0 ? length : at + dash);
            double sx = a + ux * at, sy = b + uy * at, ex = a + ux * end, ey = b + uy * end;
            // The corners go round the way fill() does: the other way round is a back side and stays unseen.
            to.vertex(pose, (float) (sx - nx), (float) (sy - ny), 0).color(argb).endVertex();
            to.vertex(pose, (float) (sx + nx), (float) (sy + ny), 0).color(argb).endVertex();
            to.vertex(pose, (float) (ex + nx), (float) (ey + ny), 0).color(argb).endVertex();
            to.vertex(pose, (float) (ex - nx), (float) (ey - ny), 0).color(argb).endVertex();
        }
    }

    static void quad(GuiGraphics graphics, double x1, double y1, double x2, double y2, int argb) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer to = graphics.bufferSource().getBuffer(RenderType.gui());
        to.vertex(pose, (float) x1, (float) y1, 0).color(argb).endVertex();
        to.vertex(pose, (float) x1, (float) y2, 0).color(argb).endVertex();
        to.vertex(pose, (float) x2, (float) y2, 0).color(argb).endVertex();
        to.vertex(pose, (float) x2, (float) y1, 0).color(argb).endVertex();
    }
}
