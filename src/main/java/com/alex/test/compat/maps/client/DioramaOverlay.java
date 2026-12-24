package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.compat.maps.MapPayloads;
import dev.diorama.Projection;
import dev.diorama.render.MapViewport;
import dev.diorama.waypoint.Waypoints;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Diorama: village borders and village / building icons drawn straight onto its map and minimap, with hover boxes on
 * the full map. Called from a mixin on Diorama's radar drawing, so they sit under the villager icons.
 * Not a public Diorama API: checked against Diorama 0.10.1.
 */
public final class DioramaOverlay {

    private record Icon(float x, float y, float r, List<Component> lines) {}

    private record Area(float x1, float y1, float x2, float y2, List<Component> lines) {}

    private static final List<Icon> icons = new ArrayList<>();
    private static final List<Area> areas = new ArrayList<>();

    private DioramaOverlay() {}

    /** Draws borders and icons for the villages in the shown dimension, and remembers where they are for hover. */
    public static void draw(GuiGraphicsExtractor g, MapViewport.View view) {
        icons.clear();
        areas.clear();
        if (!ClientMaps.diorama() || (ClientMaps.current().isEmpty() && ClientMaps.markers().isEmpty())) return;
        String dim = Waypoints.dimension();
        if (dim == null) return;
        boolean round = view.round();
        g.enableScissor(view.x(), view.y(), view.x() + view.width(), view.y() + view.height());
        try {
            for (MapPayloads.Village v : ClientMaps.current()) {
                if (!v.dimension().equals(dim)) continue;
                if (ClientConfig.mapVillageBorders()) border(g, view, v, round);
                if (ClientConfig.mapBuildingIcons()) {
                    for (MapPayloads.Building b : v.buildings()) {
                        List<Component> lines = new ArrayList<>();
                        lines.add(Component.literal(b.name()).withStyle(ChatFormatting.GOLD));
                        lines.add(Component.literal(v.name()).withStyle(ChatFormatting.GRAY));
                        for (String p : b.people()) lines.add(Component.literal(p).withStyle(ChatFormatting.WHITE));
                        if (b.people().isEmpty()) {
                            lines.add(Component.literal(Tr.s("map.dynamicvillages.building.empty", "Nobody lives or works here yet"))
                                    .withStyle(ChatFormatting.DARK_GRAY));
                        }
                        icon(g, view, MapIcons.stack(MapIcons.item(b.kind())), b.pos().getX() + 0.5, b.pos().getY(), b.pos().getZ() + 0.5, 0.6f, lines);
                    }
                }
                if (ClientConfig.mapVillageIcons()) {
                    icon(g, view, MapIcons.stack(MapIcons.VILLAGE), v.bell().getX() + 0.5, v.bell().getY(), v.bell().getZ() + 0.5, 0.85f, villageLines(v));
                }
            }
            for (MapPayloads.Marker m : ClientMaps.markers()) {
                if (!m.dimension().equals(dim)) continue;
                List<Component> lines = markerLines(m);
                if (m.area()) area(g, view, m, round, lines);
                if (m.showIcon() && !m.icon().isEmpty()) {
                    icon(g, view, MapIcons.stackOf(m.icon()), m.pos().getX() + 0.5, m.pos().getY(), m.pos().getZ() + 0.5, m.area() ? 0.6f : 0.75f, lines);
                }
            }
        } finally {
            g.disableScissor();
        }
    }

    static List<Component> villageLines(MapPayloads.Village v) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(v.name()).withStyle(s -> s.withColor(ClientMaps.color(v.rank())).withBold(true)));
        String attack = Tr.s("map.dynamicvillages.info.under_attack", "Under attack!");
        for (String s : v.info()) lines.add(Component.literal(s).withStyle(s.equals(attack) ? ChatFormatting.RED : ChatFormatting.GRAY));
        return lines;
    }

    static List<Component> markerLines(MapPayloads.Marker m) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(m.title()).withStyle(s -> s.withColor(m.color()).withBold(true)));
        for (String s : m.lines()) lines.add(Component.literal(s).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    /** Screen box of a world rectangle at one height: it stays an upright rectangle on Diorama's map for every rotation. */
    private static float[] box(MapViewport.View view, double x1, double z1, double x2, double z2, double y) {
        float l = Float.MAX_VALUE, r = -Float.MAX_VALUE, t = Float.MAX_VALUE, b = -Float.MAX_VALUE;
        double[][] corners = {{x1, z1}, {x2, z1}, {x2, z2}, {x1, z2}};
        for (double[] c : corners) {
            float sx = view.screenX(Projection.u(c[0], c[1]));
            float sy = view.screenY(Projection.v(c[0], y, c[1]));
            l = Math.min(l, sx);
            r = Math.max(r, sx);
            t = Math.min(t, sy);
            b = Math.max(b, sy);
        }
        return new float[] {l, t, r, b};
    }

    private static void outline(GuiGraphicsExtractor g, float[] box, int rgb, boolean round, int fillAlpha, int lineAlpha) {
        int l = Math.round(box[0]), t = Math.round(box[1]), r = Math.round(box[2]), b = Math.round(box[3]);
        if (!round) g.fill(l, t, r, b, fillAlpha << 24 | rgb);
        int line = lineAlpha << 24 | rgb;
        g.fill(l, t, r, t + 1, line);
        g.fill(l, b - 1, r, b, line);
        g.fill(l, t, l + 1, b, line);
        g.fill(r - 1, t, r, b, line);
    }

    /** A server marker's area: a thin outline in its colour, hover anywhere inside. */
    private static void area(GuiGraphicsExtractor g, MapViewport.View view, MapPayloads.Marker m, boolean round, List<Component> lines) {
        float[] box = box(view, m.x1(), m.z1(), m.x2() + 1, m.z2() + 1, m.pos().getY());
        outline(g, box, m.color() & 0xFFFFFF, round, 0x18, 0xB0);
        areas.add(0, new Area(box[0], box[1], box[2], box[3], lines)); // small areas first, so a plot wins over the village around it
    }

    private static void border(GuiGraphicsExtractor g, MapViewport.View view, MapPayloads.Village v, boolean round) {
        float[] box = box(view, v.minCX() * 16, v.minCZ() * 16, (v.maxCX() + 1) * 16, (v.maxCZ() + 1) * 16, v.bell().getY());
        outline(g, box, ClientMaps.color(v.rank()), round, 0x22, 0xC0);
        areas.add(new Area(box[0], box[1], box[2], box[3], villageLines(v)));
    }

    private static void icon(GuiGraphicsExtractor g, MapViewport.View view, ItemStack stack, double x, double y, double z, float scale, List<Component> lines) {
        float sx = view.screenX(Projection.u(x, z)), sy = view.screenY(Projection.v(x, y, z));
        if (view.round()) {
            float cx = view.x() + view.width() / 2f, cy = view.y() + view.height() / 2f, rad = view.width() / 2f - 6;
            if ((sx - cx) * (sx - cx) + (sy - cy) * (sy - cy) > rad * rad) return;
            scale *= 0.8f;
        } else if (sx < view.x() - 8 || sy < view.y() - 8 || sx > view.x() + view.width() + 8 || sy > view.y() + view.height() + 8) {
            return;
        }
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(sx, sy);
        pose.scale(scale, scale);
        g.item(stack, -8, -8);
        pose.popMatrix();
        icons.add(new Icon(sx, sy, 8 * scale + 1, lines));
    }

    /** Hover box on Diorama's full map: an icon first, else the area under the mouse. */
    public static void tooltip(GuiGraphicsExtractor g, boolean villagerUnderMouse) {
        if (villagerUnderMouse) return;
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() == null || !mc.gui.screen().getClass().getName().equals("dev.diorama.MapScreen")) return;
        double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
        double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
        Icon best = null;
        double bestD = Double.MAX_VALUE;
        for (Icon i : icons) {
            double d = (mx - i.x()) * (mx - i.x()) + (my - i.y()) * (my - i.y());
            if (d <= i.r() * i.r() && d < bestD) {
                best = i;
                bestD = d;
            }
        }
        List<Component> lines = best != null ? best.lines() : null;
        if (lines == null) {
            for (Area a : areas) {
                if (mx >= a.x1() && mx <= a.x2() && my >= a.y1() && my <= a.y2()) {
                    lines = a.lines();
                    break;
                }
            }
        }
        if (lines == null) return;
        // 26.3 draws a tooltip after everything else by itself: no lift needed.
        g.setComponentTooltipForNextFrame(mc.font, lines, (int) mx, (int) my);
    }
}
