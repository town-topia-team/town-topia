package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.VillageMapPayloads;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.cartography.MapAreas;
import com.alex.test.village.cartography.MapDrawing;
import com.alex.test.village.cartography.MapLayers;
import com.alex.test.village.cartography.MapLine;
import com.alex.test.village.cartography.MapPatrols;
import com.alex.test.village.cartography.MapRoadView;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.PatrolRoutes;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The tool in the player's hand on the village map: what a drag with it draws, what it is about to do in words, and
 * what the eraser would take. The village checks everything again when the drawing arrives ({@link MapDrawing}).
 */
final class MapTools {

    static final int CUT_COLOUR = 0xFF4FAE5A, NEVER_COLOUR = 0xFFD9604F, CLEAR_COLOUR = 0xFF4A90C8;

    enum Tool {
        LOOK, CUT, NEVER, CLEAR, ROAD, PATROL, BORDER, ERASE;

        /** Drawn as a line, not as a box. */
        boolean line() { return this == PATROL || this == ROAD; }

        /** The level the village's Cartographer needs before this can be drawn. */
        int level() {
            return this == BORDER ? CartographerBalance.borderLevel(CartographerBalance.BORDER_START + 1)
                    : line() ? CartographerBalance.LINES_LEVEL : 0;
        }

        /** Nothing is drawn with it: the left button moves the map, as the right one always does. */
        boolean onlyLooks() { return this == LOOK || this == BORDER; }

        /** The colour under the tool in hand. */
        int colour() {
            return area() != null ? MapTools.colour(area()) : StorageUi.GOLD;
        }

        @Nullable MapAreas.Kind area() {
            return switch (this) {
                case CUT -> MapAreas.Kind.CUT;
                case NEVER -> MapAreas.Kind.NEVER_CUT;
                case CLEAR -> MapAreas.Kind.KEEP_CLEAR;
                default -> null;
            };
        }

        String label() {
            return switch (this) {
                case LOOK -> Tr.s("screen.dynamicvillages.village_map.tool.look", "Look");
                case CUT -> kindName(MapAreas.Kind.CUT);
                case NEVER -> kindName(MapAreas.Kind.NEVER_CUT);
                case CLEAR -> kindName(MapAreas.Kind.KEEP_CLEAR);
                case PATROL -> Tr.s("screen.dynamicvillages.village_map.tool.patrol", "Patrol");
                case ROAD -> Tr.s("screen.dynamicvillages.village_map.tool.road", "Road");
                case BORDER -> Tr.s("screen.dynamicvillages.village_map.tool.border", "Border");
                case ERASE -> Tr.s("screen.dynamicvillages.village_map.tool.erase", "Erase");
            };
        }

        List<Component> tip() {
            return switch (this) {
                case LOOK -> Tr.lines("screen.dynamicvillages.village_map.tool.look.tip",
                        "Point at something to see what it is.\nClick a field to pick its main farmer,\nor a patrol to pick its guards.\nDrag to move the map.");
                case CUT -> Tr.lines("screen.dynamicvillages.village_map.tool.cut.tip",
                        "Drag a box over the trees you want gone.\nOnce there is one, lumberjacks cut only in these boxes.");
                case NEVER -> Tr.lines("screen.dynamicvillages.village_map.tool.never.tip",
                        "Drag a box over trees you want to keep.\nLumberjacks leave them alone.");
                case CLEAR -> Tr.lines("screen.dynamicvillages.village_map.tool.clear.tip",
                        "Drag a box over ground that should stay as it is.\nNobody makes new fields or plants trees there,\nand travellers don't camp on it.\nFields that are already there are still farmed.");
                case ROAD -> Tr.lines("screen.dynamicvillages.village_map.tool.road.tip",
                        "Draw a line and the Cartographer lays a road there.\nPick what it is made of and how wide at the side.\nClick a path that is already there to make it a road.\nVillagers walk faster on roads.");
                case PATROL -> Tr.lines("screen.dynamicvillages.village_map.tool.patrol.tip",
                        "Draw the way you want guards to walk.\nEnd it where it began and they walk it round and round.\nThen click it with Look and pick the guards.");
                case BORDER -> Tr.lines("screen.dynamicvillages.village_map.tool.border.tip",
                        "Pay the Cartographer to make the village bigger.\nPosts go up at the old edge, then the village grows\nand the posts move out to the new one.");
                case ERASE -> Tr.lines("screen.dynamicvillages.village_map.tool.erase.tip",
                        "Click something you drew to take it off the map.\nThe Cartographer takes up the road you click\nand puts the old ground back.");
            };
        }

        String hint() {
            return switch (this) {
                case LOOK -> Tr.s("screen.dynamicvillages.village_map.hint.look", "Scroll: closer or further. Drag: move the map.");
                case CUT, NEVER, CLEAR -> Tr.s("screen.dynamicvillages.village_map.hint.area", "Drag a box. The right button moves the map.");
                case PATROL -> Tr.s("screen.dynamicvillages.village_map.hint.patrol", "Draw a line. The right button moves the map.");
                case ROAD -> Tr.s("screen.dynamicvillages.village_map.hint.road", "Draw a line, or click an existing path.");
                case BORDER -> Tr.s("screen.dynamicvillages.village_map.hint.border", "Dashed: the edge the village would get.");
                case ERASE -> Tr.s("screen.dynamicvillages.village_map.hint.erase", "Click what should go. The right button moves the map.");
            };
        }
    }

    private final VillageMapMenu menu;
    private final VillageMapCanvas canvas;
    private Tool tool = Tool.LOOK;
    private boolean dragging;
    private int fromX, fromZ, toX, toZ;
    /** What the next road is made of, and how wide; stays while the map is open. */
    MapRoads.Kind roadKind = MapRoads.Kind.PATH;
    int roadWide = MapRoads.WIDE;
    /** The way the mouse went with a line tool, in blocks (x, z, x, z, ...). */
    private final it.unimi.dsi.fastutil.ints.IntArrayList path = new it.unimi.dsi.fastutil.ints.IntArrayList();

    MapTools(VillageMapMenu menu, VillageMapCanvas canvas) {
        this.menu = menu;
        this.canvas = canvas;
    }

    Tool tool() { return tool; }
    boolean isDragging() { return dragging; }

    void take(Tool next) {
        tool = next;
        dragging = false;
    }

    /** Lets go of what is being drawn; false when nothing was. */
    boolean cancel() {
        boolean was = dragging;
        dragging = false;
        return was;
    }

    // =========================================================================
    // The mouse
    // =========================================================================

    /** The left button went down on the map; false when this tool leaves it to the map itself. */
    boolean press(double mouseX, double mouseY) {
        if (tool.onlyLooks()) return false;
        if (tool == Tool.ERASE) {
            // Only what is shown: nobody means to rub out what they switched off.
            MapPatrols.Drawn patrol = patrolAt(mouseX, mouseY);
            MapRoadView.Drawn road = roadAt(mouseX, mouseY);
            MapAreas.Area area = VillageMapScreen.Layer.AREAS.on ? areaAt(mouseX, mouseY) : null;
            if (patrol != null) ClientPacketDistributor.sendToServer(new VillageMapPayloads.Erase(menu.villageId(), MapDrawing.Thing.PATROL, patrol.route().id()));
            else if (road != null) ClientPacketDistributor.sendToServer(new VillageMapPayloads.Erase(menu.villageId(), MapDrawing.Thing.ROAD, road.id()));
            else if (area != null) ClientPacketDistributor.sendToServer(new VillageMapPayloads.Erase(menu.villageId(), MapDrawing.Thing.AREA, area.id()));
            return true;
        }
        dragging = true;
        fromX = toX = blockX(mouseX);
        fromZ = toZ = blockZ(mouseY);
        path.clear();
        step();
        return true;
    }

    void drag(double mouseX, double mouseY) {
        if (!dragging) return;
        toX = blockX(mouseX);
        toZ = blockZ(mouseY);
        if (tool.line()) step();
    }

    /** One more place of the line, once the mouse is at another block. */
    private void step() {
        int size = path.size();
        if (size >= 2 && path.getInt(size - 2) == toX && path.getInt(size - 1) == toZ || size > 20_000) return;
        path.add(toX);
        path.add(toZ);
    }

    /** The line being drawn, or null while it goes nowhere yet. */
    @Nullable private MapLine drawnLine() {
        return dragging && tool.line() ? MapLine.drawn(path.toIntArray()) : null;
    }

    void release() {
        if (!dragging) return;
        if (tool.line()) {
            MapLine line = drawnLine();
            dragging = false;
            if (tool == Tool.ROAD) {
                // A click, not a line: the path under it is meant.
                if (line == null || line.length(false) < 2) ClientPacketDistributor.sendToServer(new VillageMapPayloads.TakePath(menu.villageId(), fromX, fromZ));
                else if (line.length(false) < MapRoads.SHORTEST) menu.applyAnswer(false, MapDrawing.lineTooShort());
                else ClientPacketDistributor.sendToServer(new VillageMapPayloads.DrawRoad(menu.villageId(), roadKind, roadWide, line.places()));
                return;
            }
            if (line == null || line.length(false) < PatrolRoutes.SHORTEST) menu.applyAnswer(false, MapDrawing.lineTooShort());
            else ClientPacketDistributor.sendToServer(new VillageMapPayloads.DrawPatrol(menu.villageId(), line.places()));
            return;
        }
        dragging = false;
        MapAreas.Kind kind = tool.area();
        if (kind == null) return;
        MapAreas.Area box = box(kind);
        if (box.width() < MapAreas.SMALLEST || box.depth() < MapAreas.SMALLEST) menu.applyAnswer(false, MapDrawing.tooSmall());
        else ClientPacketDistributor.sendToServer(new VillageMapPayloads.DrawArea(menu.villageId(), kind, box.minX(), box.minZ(), box.maxX(), box.maxZ()));
    }

    private int blockX(double mouseX) {
        return Mth.clamp((int) Math.floor(canvas.blockX(mouseX)), canvas.minX(), canvas.minX() + canvas.width() - 1);
    }

    private int blockZ(double mouseY) {
        return Mth.clamp((int) Math.floor(canvas.blockZ(mouseY)), canvas.minZ(), canvas.minZ() + canvas.depth() - 1);
    }

    private MapAreas.Area box(MapAreas.Kind kind) {
        return new MapAreas.Area(0, kind, Math.min(fromX, toX), Math.min(fromZ, toZ), Math.max(fromX, toX), Math.max(fromZ, toZ));
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    void renderAreas(GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        // The eraser takes a line before the area under it.
        MapAreas.Area under = tool == Tool.ERASE && canvas.holds(mouseX, mouseY)
                && patrolAt(mouseX, mouseY) == null && roadAt(mouseX, mouseY) == null ? areaAt(mouseX, mouseY) : null;
        for (MapAreas.Area area : menu.areas()) renderArea(graphics, area, area == under);
    }

    void renderDrag(GuiGraphicsExtractor graphics) {
        MapAreas.Kind kind = dragging ? tool.area() : null;
        if (kind != null) renderArea(graphics, box(kind), true);
        MapLine line = drawnLine();
        if (line == null) return;
        if (tool == Tool.ROAD) {
            MapRoadMarks.renderDrag(graphics, canvas, line, roadKind, roadWide);
            return;
        }
        PatrolRoutes.Route route = new PatrolRoutes.Route(0, line);
        MapPatrolMarks.line(graphics, canvas, line, route.loop(), 2, 0, 0xFFFFFFFF);
        for (int i = 0; i < route.stops(); i++) {
            MapPatrolMarks.stop(graphics, canvas.screenX(route.stopX(i) + 0.5), canvas.screenY(route.stopZ(i) + 0.5), StorageUi.GOLD);
        }
    }

    private void renderArea(GuiGraphicsExtractor graphics, MapAreas.Area area, boolean lit) {
        int colour = colour(area.kind());
        canvas.box(graphics, area.minX(), area.minZ(), area.maxX() + 1, area.maxZ() + 1, colour & 0xFFFFFF | (lit ? 0x66000000 : 0x38000000));
        canvas.frame(graphics, area.minX(), area.minZ(), area.maxX() + 1, area.maxZ() + 1, lit ? 2 : 1, lit ? 0xFFFFFFFF : colour);
    }

    static int colour(MapAreas.Kind kind) {
        return switch (kind) {
            case CUT -> CUT_COLOUR;
            case NEVER_CUT -> NEVER_COLOUR;
            case KEEP_CLEAR -> CLEAR_COLOUR;
        };
    }

    static String kindName(MapAreas.Kind kind) {
        return switch (kind) {
            case CUT -> Tr.s("screen.dynamicvillages.village_map.area.cut", "Cut here");
            case NEVER_CUT -> Tr.s("screen.dynamicvillages.village_map.area.never", "Never cut");
            case KEEP_CLEAR -> Tr.s("screen.dynamicvillages.village_map.area.clear", "Keep clear");
        };
    }

    // =========================================================================
    // In words
    // =========================================================================

    /** The line under the map: what the drag would do, or how the tool in hand works. */
    String say() {
        MapAreas.Kind kind = dragging ? tool.area() : null;
        if (kind != null) return say(box(kind));
        MapLine line = drawnLine();
        if (line == null) return tool.hint();
        return tool == Tool.ROAD ? MapRoadMarks.say(menu.roads(), line, roadKind, roadWide) : MapPatrolMarks.size(new PatrolRoutes.Route(0, line));
    }

    /** How big an area is, and what it means for the trees and fields inside. */
    String say(MapAreas.Area area) {
        String size = Tr.s("screen.dynamicvillages.village_map.area.size", "%1$s by %2$s blocks", area.width(), area.depth());
        if (area.kind() == MapAreas.Kind.KEEP_CLEAR) {
            for (MapLayers.Field field : menu.layers().fields()) {
                if (field.minX() <= area.maxX() && field.maxX() >= area.minX() && field.minZ() <= area.maxZ() && field.maxZ() >= area.minZ()) {
                    return Tr.s("screen.dynamicvillages.village_map.area.clear_field", "%s. The field inside is still farmed.", size);
                }
            }
            return size;
        }
        int trees = treesIn(area);
        if (area.kind() == MapAreas.Kind.CUT) {
            return trees == 1 ? Tr.s("screen.dynamicvillages.village_map.area.cut_one", "%s, 1 tree to cut", size)
                    : Tr.s("screen.dynamicvillages.village_map.area.cut_trees", "%1$s, %2$s trees to cut", size, trees);
        }
        return trees == 1 ? Tr.s("screen.dynamicvillages.village_map.area.never_one", "%s, 1 tree kept", size)
                : Tr.s("screen.dynamicvillages.village_map.area.never_trees", "%1$s, %2$s trees kept", size, trees);
    }

    /** The areas over a block, for the tooltip of the Look tool. */
    List<Component> areasOver(int x, int z) {
        List<Component> lines = new ArrayList<>();
        for (MapAreas.Area area : menu.areas()) {
            if (!area.holds(x, z)) continue;
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.area.line", "%1$s: %2$s", kindName(area.kind()), say(area)))
                    .withColor(colour(area.kind())));
        }
        return lines;
    }

    /** Trees a lumber area is about; a tree also kept by a "Never cut" area is not one to cut. */
    private int treesIn(MapAreas.Area area) {
        int[] trees = menu.layers().trees();
        int count = 0;
        for (int i = 0; i + 1 < trees.length; i += 2) {
            if (!area.holds(trees[i], trees[i + 1])) continue;
            if (area.kind() == MapAreas.Kind.CUT && isKept(trees[i], trees[i + 1])) continue;
            count++;
        }
        return count;
    }

    private boolean isKept(int x, int z) {
        for (MapAreas.Area area : menu.areas()) if (area.kind() == MapAreas.Kind.NEVER_CUT && area.holds(x, z)) return true;
        return false;
    }

    @Nullable private MapPatrols.Drawn patrolAt(double mouseX, double mouseY) {
        return VillageMapScreen.Layer.PATROLS.on ? MapPatrolMarks.at(canvas, menu.patrols(), mouseX, mouseY) : null;
    }

    @Nullable private MapRoadView.Drawn roadAt(double mouseX, double mouseY) {
        return VillageMapScreen.Layer.ROADS.on ? MapRoadMarks.at(canvas, menu.roads(), mouseX, mouseY) : null;
    }

    /** The smallest area under the mouse: one drawn inside another can still be reached. */
    @Nullable MapAreas.Area areaAt(double mouseX, double mouseY) {
        int x = (int) Math.floor(canvas.blockX(mouseX)), z = (int) Math.floor(canvas.blockZ(mouseY));
        MapAreas.Area best = null;
        for (MapAreas.Area area : menu.areas()) {
            if (area.holds(x, z) && (best == null || (long) area.width() * area.depth() < (long) best.width() * best.depth())) best = area;
        }
        return best;
    }
}
