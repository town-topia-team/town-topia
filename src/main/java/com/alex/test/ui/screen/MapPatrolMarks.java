package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.cartography.MapLine;
import com.alex.test.village.cartography.MapPatrols;
import com.alex.test.village.cartography.PatrolRoutes;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import com.alex.test.client.gui.LegacyGui;

/** The Patrols layer of the village map: every patrol a dashed line in its own colour, with its number and its stops. */
final class MapPatrolMarks {

    private static final int DARK = 0xFF101010, RED = 0xFFE0402F;
    private static final int[] COLOURS = {
            0xFFE8C04A, 0xFF5AC8D8, 0xFFE07AC0, 0xFF9AD84E, 0xFFF09048, 0xFF9A8CF0, 0xFFF0F0F0, 0xFF58D89A};
    /** How far beside a line the mouse still means it, in screen pixels. */
    private static final double NEAR = 5;

    private MapPatrolMarks() {}

    static int colour(int patrol) { return COLOURS[Math.floorMod(patrol - 1, COLOURS.length)]; }

    static String name(int patrol) { return Tr.s("screen.dynamicvillages.village_map.patrol", "Patrol %s", patrol); }

    static void render(GuiGraphicsExtractor graphics, Font font, VillageMapCanvas canvas, MapPatrols patrols, int picked, @Nullable MapPatrols.Drawn under) {
        VillageMapCanvas.Shapes shapes = new VillageMapCanvas.Shapes(graphics);
        for (MapPatrols.Drawn drawn : patrols.patrols()) {
            PatrolRoutes.Route route = drawn.route();
            line(shapes, canvas, route.line(), route.loop(), drawn == under || route.id() == picked ? 3 : 2, 4, colour(route.id()));
            for (int i = 0; i < route.stops(); i++) {
                stop(shapes, canvas.screenX(route.stopX(i) + 0.5), canvas.screenY(route.stopZ(i) + 0.5), drawn.reached()[i] ? colour(route.id()) : RED);
            }
        }
        shapes.draw();
        for (MapPatrols.Drawn drawn : patrols.patrols()) {
            PatrolRoutes.Route route = drawn.route();
            int x = (int) Math.round(canvas.screenX(route.stopX(0) + 0.5)), y = (int) Math.round(canvas.screenY(route.stopZ(0) + 0.5));
            String number = String.valueOf(route.id());
            graphics.fill(x - 5, y - 6, x + 6, y + 6, DARK);
            graphics.fill(x - 4, y - 5, x + 5, y + 5, colour(route.id()));
            LegacyGui.text(graphics, font, number, x + 1 - font.width(number) / 2, y - 3, DARK, false);
        }
    }

    /** A drawn line with a dark edge, so it shows on any ground. */
    static void line(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, MapLine line, boolean loop, double wide, double dash, int colour) {
        VillageMapCanvas.Shapes shapes = new VillageMapCanvas.Shapes(graphics);
        line(shapes, canvas, line, loop, wide, dash, colour);
        shapes.draw();
    }

    static void line(VillageMapCanvas.Shapes shapes, VillageMapCanvas canvas, MapLine line, boolean loop, double wide, double dash, int colour) {
        int parts = loop ? line.size() : line.size() - 1;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < parts; i++) {
                int next = (i + 1) % line.size();
                canvas.line(shapes, line.x(i) + 0.5, line.z(i) + 0.5, line.x(next) + 0.5, line.z(next) + 0.5,
                        pass == 0 ? wide + 2 : wide, pass == 0 ? 0 : dash, pass == 0 ? 0x90101010 : colour);
            }
        }
    }

    static void stop(GuiGraphicsExtractor graphics, double x, double y, int colour) {
        VillageMapCanvas.Shapes shapes = new VillageMapCanvas.Shapes(graphics);
        stop(shapes, x, y, colour);
        shapes.draw();
    }

    static void stop(VillageMapCanvas.Shapes shapes, double x, double y, int colour) {
        shapes.quad(x - 2.5, y - 2.5, x + 2.5, y + 2.5, DARK);
        shapes.quad(x - 1.5, y - 1.5, x + 1.5, y + 1.5, colour);
    }

    /** The patrol whose line is nearest the mouse, or null when none is close to it. */
    @Nullable
    static MapPatrols.Drawn at(VillageMapCanvas canvas, MapPatrols patrols, double mouseX, double mouseY) {
        MapPatrols.Drawn best = null;
        double near = NEAR / canvas.scale();
        for (MapPatrols.Drawn drawn : patrols.patrols()) {
            double away = drawn.route().line().distance(canvas.blockX(mouseX) - 0.5, canvas.blockZ(mouseY) - 0.5, drawn.route().loop());
            if (away <= near) {
                near = away;
                best = drawn;
            }
        }
        return best;
    }

    /** What a patrol is, line by line; its name comes first. */
    static List<Component> about(MapPatrols.Drawn drawn) {
        List<Component> lines = new ArrayList<>();
        PatrolRoutes.Route route = drawn.route();
        lines.add(Component.literal(name(route.id())).withColor(colour(route.id())));
        lines.add(Component.literal(size(route)).withColor(StorageUi.MUTED));
        int lost = drawn.unreached();
        if (lost == 1) lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.patrol.lost_one", "1 stop has no way to it")).withColor(StorageUi.DENIED));
        else if (lost > 1) lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.patrol.lost", "%s stops have no way to them", lost)).withColor(StorageUi.DENIED));
        return lines;
    }

    static String size(PatrolRoutes.Route route) {
        return route.loop() ? Tr.s("screen.dynamicvillages.village_map.patrol.round", "A round, %1$s blocks, %2$s stops", route.length(), route.stops())
                : Tr.s("screen.dynamicvillages.village_map.patrol.line", "There and back, %1$s blocks, %2$s stops", route.length(), route.stops());
    }

    /** Who walks it, by name. */
    static List<String> walkers(VillageMapMenu menu, int patrol) {
        List<String> names = new ArrayList<>();
        for (MapPatrols.Watch guard : menu.patrols().guards()) if (guard.patrol() == patrol) names.add(guard.name());
        return names;
    }
}
