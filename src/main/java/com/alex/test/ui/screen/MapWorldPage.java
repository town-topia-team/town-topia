package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.cartography.MapTrip;
import com.alex.test.village.cartography.TripWords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import com.alex.test.client.gui.LegacyGui;

/**
 * The World page of the village map: parchment with the village in the middle and every place a trip found where it
 * lies from there, north up. Rings show how far that is. It is always as wide as the furthest find.
 */
final class MapWorldPage {

    private static final int PAPER = 0xFFD8C9A3, PAPER_DARK = 0xFFCDBC90, EDGE = 0xFFA88D5C;
    private static final int RING = 0x806B4F2A, WAY = 0xA0864B2C, INK = 0xFF4A3520, PICKED = 0xFFB5432F;
    /** Blocks from the middle to the edge, at least. */
    private static final int LEAST_REACH = 1_000;
    private static final int ICON = 16;

    private final VillageMapMenu menu;
    /** The find the side tells about, or 0. */
    int picked;
    private int left, top, right, bottom;
    private double scale = 1;

    MapWorldPage(VillageMapMenu menu) {
        this.menu = menu;
    }

    static ItemStack icon(MapTrip.Goal goal) {
        return new ItemStack(switch (goal) {
            case VILLAGE -> Items.BELL;
            case OUTPOST -> Items.CROSSBOW;
            case PORTAL -> Items.CRYING_OBSIDIAN;
            case SHIPWRECK -> Items.OAK_BOAT;
            case DESERT_TEMPLE -> Items.CHISELED_SANDSTONE;
            case JUNGLE_TEMPLE -> Items.MOSSY_COBBLESTONE;
            case TOWN_SPOT -> Items.CAMPFIRE;
        });
    }

    private BlockPos hall() { return menu.status().townHall(); }
    private double screenX(double x) { return (left + right) / 2.0 + (x - hall().getX()) * scale; }
    private double screenY(double z) { return (top + bottom) / 2.0 + (z - hall().getZ()) * scale; }

    void render(GuiGraphicsExtractor graphics, Font font, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        // Every find has to be on the page with its whole picture.
        double halfW = (right - left) / 2.0 - ICON / 2 - 5, halfH = (bottom - top) / 2.0 - ICON / 2 - 5;
        scale = halfH / LEAST_REACH;
        for (MapTrip.Find find : menu.world().finds()) {
            scale = Math.min(scale, Math.min(halfW / Math.max(1, Math.abs(find.x() - hall().getX())), halfH / Math.max(1, Math.abs(find.z() - hall().getZ()))));
        }
        double reach = halfH / scale;
        paper(graphics);
        rings(graphics, font, reach);
        VillageMapCanvas.Shapes ways = new VillageMapCanvas.Shapes(graphics);
        for (MapTrip.Find find : menu.world().finds()) way(ways, find);
        ways.draw();
        MapTrip.Find under = at(mouseX, mouseY);
        // Every frame before the first picture: on 1.21.1 an item's picture stood in front of a frame drawn after it,
        // so where finds lie close together no frame ever covered a neighbour's picture.
        for (MapTrip.Find find : menu.world().finds()) frame(graphics, find, find == under);
        for (MapTrip.Find find : menu.world().finds()) picture(graphics, find);
        graphics.fakeItem(new ItemStack(ModItems.MAP_ROOM.get()), (left + right) / 2 - ICON / 2, (top + bottom) / 2 - ICON / 2);
        // Drawn last, so over the pictures.
        you(graphics);
        String north = Tr.s("screen.dynamicvillages.village_map.trip.north", "N");
        LegacyGui.text(graphics, font, north, (left + right - font.width(north)) / 2, top + 4, INK, false);
        if (menu.world().finds().isEmpty()) {
            String nothing = Tr.s("screen.dynamicvillages.village_map.trip.nothing_yet", "Nobody has been out there yet.");
            nothing = StorageUi.trim(font, nothing, right - left - 12);
            LegacyGui.text(graphics, font, nothing, (left + right - font.width(nothing)) / 2, bottom - 16, INK, false);
        }
    }

    private void paper(GuiGraphicsExtractor graphics) {
        graphics.fill(left, top, right, bottom, PAPER);
        // Folded twice each way, like a map that has been in a pocket.
        for (int i = 1; i < 4; i++) {
            int x = left + (right - left) * i / 4, y = top + (bottom - top) * i / 4;
            graphics.fill(x, top, x + 1, bottom, PAPER_DARK);
            graphics.fill(left, y, right, y + 1, PAPER_DARK);
        }
        graphics.fill(left, top, right, top + 2, EDGE);
        graphics.fill(left, bottom - 2, right, bottom, EDGE);
        graphics.fill(left, top, left + 2, bottom, EDGE);
        graphics.fill(right - 2, top, right, bottom, EDGE);
    }

    private void rings(GuiGraphicsExtractor graphics, Font font, double reach) {
        int step = reach <= 1_500 ? 500 : reach <= 3_500 ? 1_000 : 2_000;
        double middleX = (left + right) / 2.0, middleY = (top + bottom) / 2.0;
        for (int far = step; far * scale < Math.hypot(right - left, bottom - top) / 2; far += step) {
            double radius = far * scale;
            int dots = (int) Math.max(24, radius * Math.PI * 2 / 6);
            VillageMapCanvas.Shapes ring = new VillageMapCanvas.Shapes(graphics);
            for (int i = 0; i < dots; i++) {
                double x = middleX + Math.cos(i * Math.PI * 2 / dots) * radius, y = middleY + Math.sin(i * Math.PI * 2 / dots) * radius;
                ring.quad(x - 0.8, y - 0.8, x + 0.8, y + 0.8, RING);
            }
            ring.draw();
            String label = String.valueOf(far);
            int x = (int) (middleX + radius * 0.707) + 3, y = (int) (middleY + radius * 0.707) - 4;
            if (x + font.width(label) < right - 3 && y + 8 < bottom - 3) LegacyGui.text(graphics, font, label, x, y, INK, false);
        }
    }

    /** A dashed line from the village to a find. */
    private void way(VillageMapCanvas.Shapes shapes, MapTrip.Find find) {
        double x1 = (left + right) / 2.0, y1 = (top + bottom) / 2.0, x2 = screenX(find.x()), y2 = screenY(find.z());
        double length = Math.hypot(x2 - x1, y2 - y1);
        int colour = find.id() == picked ? PICKED : WAY;
        for (double at = 12; at < length - 10; at += 6) {
            double x = x1 + (x2 - x1) * at / length, y = y1 + (y2 - y1) * at / length;
            shapes.quad(x - 1, y - 1, x + 1, y + 1, colour);
        }
    }

    private void frame(GuiGraphicsExtractor graphics, MapTrip.Find find, boolean lit) {
        int x = (int) Math.round(screenX(find.x())), y = (int) Math.round(screenY(find.z()));
        int half = ICON / 2 + 2, colour = find.id() == picked ? PICKED : lit ? 0xFFF3E9CF : EDGE;
        graphics.fill(x - half, y - half, x + half, y + half, colour);
        graphics.fill(x - half + 1, y - half + 1, x + half - 1, y + half - 1, PAPER);
    }

    private void picture(GuiGraphicsExtractor graphics, MapTrip.Find find) {
        int x = (int) Math.round(screenX(find.x())), y = (int) Math.round(screenY(find.z()));
        graphics.fakeItem(icon(find.goal()), x - ICON / 2, y - ICON / 2);
    }

    /** The player's own arrow, once it stands clear of the village's picture. */
    private void you(GuiGraphicsExtractor graphics) {
        LocalPlayer you = Minecraft.getInstance().player;
        if (you == null) return;
        double x = screenX(you.getX()), y = screenY(you.getZ());
        if (Math.hypot(x - (left + right) / 2.0, y - (top + bottom) / 2.0) < ICON) return;
        if (x < left || x > right || y < top || y > bottom) return;
        VillageMapScreen.arrow(graphics, x, y, you.getYRot(), 0.8f, 0xFFFFFFFF);
    }

    /** The find under the mouse; where some lie close together the nearest one. */
    @Nullable MapTrip.Find at(double mouseX, double mouseY) {
        MapTrip.Find best = null;
        double bestDist = 10 * 10;
        if (mouseX < left || mouseX >= right || mouseY < top || mouseY >= bottom) return null;
        for (MapTrip.Find find : menu.world().finds()) {
            double dx = screenX(find.x()) - mouseX, dy = screenY(find.z()) - mouseY;
            if (dx * dx + dy * dy < bestDist) {
                bestDist = dx * dx + dy * dy;
                best = find;
            }
        }
        return best;
    }

    /** What it is, how to get there, and who found it when. */
    List<Component> about(MapTrip.Find find, String when) {
        List<Component> lines = new ArrayList<>();
        lines.add(TripWords.name(find.goal()));
        lines.add(muted(TripWords.way(hall(), find.x(), find.z()).getString()));
        lines.add(muted(Tr.s("screen.dynamicvillages.village_map.place", "X %1$s, Z %2$s", find.x(), find.z())));
        lines.add(muted(Tr.s("screen.dynamicvillages.village_map.trip.found_when", "Found: %s", when)));
        if (!find.finder().isBlank()) lines.add(muted(Tr.s("screen.dynamicvillages.village_map.trip.found_by", "By %s", find.finder())));
        return lines;
    }

    private static Component muted(String text) {
        return Component.literal(text).withColor(StorageUi.MUTED);
    }
}
