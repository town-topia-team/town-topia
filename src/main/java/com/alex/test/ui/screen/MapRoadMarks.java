package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.cartography.MapLine;
import com.alex.test.village.cartography.MapRoadView;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.RoadGround;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** The Roads layer of the village map: every block of a road as it is, laid, still to be laid, or not to be laid at all. */
final class MapRoadMarks {

    private static final int EDGE = 0xFF33291E, LIT = 0xFFFFFFFF;
    /** How far beside a road the mouse still means it, in screen pixels. */
    private static final double NEAR = 3;

    private MapRoadMarks() {}

    static int colour(MapRoads.Kind kind) {
        return switch (kind) {
            case PATH -> 0xFFC79A5A;
            case GRAVEL -> 0xFFB9AFAA;
            case COBBLESTONE -> 0xFF929292;
            case STONE_BRICKS -> 0xFF6C7682;
        };
    }

    static String kindName(MapRoads.Kind kind) {
        return switch (kind) {
            case PATH -> Tr.s("screen.dynamicvillages.village_map.road.kind.path", "Path");
            case GRAVEL -> Tr.s("screen.dynamicvillages.village_map.road.kind.gravel", "Gravel");
            case COBBLESTONE -> Tr.s("screen.dynamicvillages.village_map.road.kind.cobblestone", "Cobblestone");
            case STONE_BRICKS -> Tr.s("screen.dynamicvillages.village_map.road.kind.stone_bricks", "Stone bricks");
        };
    }

    static String name(MapRoads.Kind kind) {
        return Tr.s("screen.dynamicvillages.village_map.road.name", "Road: %s", kindName(kind));
    }

    static void render(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, MapRoadView view, int picked, @Nullable MapRoadView.Drawn under) {
        VillageMapCanvas.Shapes shapes = new VillageMapCanvas.Shapes(graphics);
        for (MapRoadView.Drawn road : view.roads()) {
            boolean lit = road == under || road.id() == picked;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < road.runs().length; i += 3) {
                    int x = road.runs()[i], z = road.runs()[i + 1], length = MapRoadView.Drawn.length(road.runs()[i + 2]);
                    double x1 = canvas.screenX(x), y1 = canvas.screenY(z), x2 = canvas.screenX(x + length), y2 = canvas.screenY(z + 1);
                    if (x2 < canvas.left() || x1 > canvas.right() || y2 < canvas.top() || y1 > canvas.bottom()) continue;
                    // First a line round the whole road, then its blocks over it.
                    if (pass == 0) shapes.quad(x1 - 1, y1 - 1, x2 + 1, y2 + 1, lit ? LIT : EDGE);
                    else shapes.quad(x1, y1, x2, y2, shade(road, MapRoadView.Drawn.state(road.runs()[i + 2])));
                }
            }
        }
        shapes.draw();
    }

    private static int shade(MapRoadView.Drawn road, MapRoads.State state) {
        int colour = colour(road.kind());
        // On its way out: as dark as the ground it goes back to.
        if (road.leaving()) return VillageMapCanvas.darker(colour);
        return switch (state) {
            case LAID -> colour;
            case OPEN -> 0xFFF2E8CF;
            case LEFT -> 0xFFB56A5E;
        };
    }

    /** The road being drawn. */
    static void renderDrag(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, MapLine line, MapRoads.Kind kind, int wide) {
        int[] blocks = line.strip(wide);
        VillageMapCanvas.Shapes shapes = new VillageMapCanvas.Shapes(graphics);
        for (int i = 0; i < blocks.length; i += 2) {
            canvas.box(shapes, blocks[i], blocks[i + 1], blocks[i] + 1, blocks[i + 1] + 1, colour(kind) & 0xFFFFFF | 0xD0000000);
        }
        MapPatrolMarks.line(shapes, canvas, line, false, 1, 0, LIT);
        shapes.draw();
    }

    /** The road under the mouse, or null. */
    @Nullable
    static MapRoadView.Drawn at(VillageMapCanvas canvas, MapRoadView view, double mouseX, double mouseY) {
        double x = canvas.blockX(mouseX), z = canvas.blockZ(mouseY), best = NEAR / canvas.scale();
        MapRoadView.Drawn found = null;
        for (MapRoadView.Drawn road : view.roads()) {
            for (int i = 0; i < road.runs().length; i += 3) {
                int x1 = road.runs()[i], z1 = road.runs()[i + 1], x2 = x1 + MapRoadView.Drawn.length(road.runs()[i + 2]);
                double away = Math.max(Math.max(x1 - x, x - x2), Math.max(z1 - z, z - z1 - 1));
                if (away > best || found != null && away == best) continue;
                best = Math.max(0, away);
                found = road;
            }
        }
        return found;
    }

    /** What a road is and how far it is, line by line; its name comes first. */
    static List<Component> about(MapRoadView view, MapRoadView.Drawn road) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(name(road.kind())).withColor(colour(road.kind())));
        lines.add(muted(road.found() ? Tr.s("screen.dynamicvillages.village_map.road.found", "%s blocks, was here before", road.blocks())
                : Tr.s("screen.dynamicvillages.village_map.road.size", "%1$s wide, %2$s blocks", road.wide(), road.blocks())));
        if (road.leaving()) {
            lines.add(bad(Tr.s("screen.dynamicvillages.village_map.road.leaving", "Being taken up")));
        } else if (road.open() > 0) {
            lines.add(muted(Tr.s("screen.dynamicvillages.village_map.road.laid", "Laid: %1$s of %2$s", road.laid(), road.laid() + road.open())));
        }
        if (!road.leaving() && road.left() > 0) {
            lines.add(muted(Tr.s("screen.dynamicvillages.village_map.road.left_out", "Left out: %s", road.left())));
        }
        String waits = road.leaving() || road.open() > 0 ? waits(view, road) : "";
        if (!waits.isEmpty()) lines.add(bad(waits));
        return lines;
    }

    /** Why nobody works on this road; empty when somebody does or will. */
    private static String waits(MapRoadView view, MapRoadView.Drawn road) {
        return switch (view.crew()) {
            case NOBODY -> Tr.s("screen.dynamicvillages.village_map.road.nobody", "Needs a Cartographer");
            case SWITCHED_OFF -> Tr.s("screen.dynamicvillages.village_map.road.off", "Roads are switched off");
            case AWAY -> Tr.s("screen.dynamicvillages.village_map.road.away", "Waits: away on a trip");
            case READY -> road.leaving() || view.stock()[road.kind().ordinal()] > 0 ? ""
                    : road.kind().dug() ? Tr.s("screen.dynamicvillages.village_map.road.no_shovel", "Needs a shovel")
                    : Tr.s("screen.dynamicvillages.village_map.road.no_blocks", "None in storage: %s", kindName(road.kind()));
        };
    }

    /** What the drag would lay, and what storage has for it. */
    static String say(MapRoadView view, MapLine line, MapRoads.Kind kind, int wide) {
        int blocks = line.strip(wide).length / 2, length = (int) Math.round(line.length(false)) + 1;
        if (kind.dug()) return Tr.s("screen.dynamicvillages.village_map.road.say_path", "%1$s blocks long, %2$s wide", length, wide);
        return Tr.s("screen.dynamicvillages.village_map.road.say", "%1$s blocks long. Needs %2$s, storage has %3$s.", length, blocks, view.stock()[kind.ordinal()]);
    }

    static net.minecraft.world.item.ItemStack icon(MapRoads.Kind kind) {
        return new net.minecraft.world.item.ItemStack(kind.dug() ? net.minecraft.world.item.Items.IRON_SHOVEL : RoadGround.block(kind).asItem());
    }

    private static Component muted(String text) { return Component.literal(text).withColor(StorageUi.MUTED); }
    private static Component bad(String text) { return Component.literal(text).withColor(StorageUi.DENIED); }
}
