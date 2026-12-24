package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.village.cartography.MapRaids;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** The Raids layer of the village map: the guard posts, where a raid is coming from, and what the last one left behind. */
final class MapRaidMarks {

    private static final int RED = 0xFFE0402F, DARK = 0xFF101010, BONE = 0xFFF0EAD2;

    private MapRaidMarks() {}

    static void render(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, MapRaids raids) {
        // The crosses and the arrows first: on 1.21.1 an item's picture stood in front of them whenever it was
        // drawn, and the guard posts' were. Here what is drawn later covers what was drawn before.
        VillageMapCanvas.Shapes crosses = new VillageMapCanvas.Shapes(graphics);
        for (MapRaids.Spot fallen : raids.fallen()) cross(crosses, x(canvas, fallen), y(canvas, fallen));
        crosses.draw();
        double middleX = canvas.minX() + canvas.width() / 2.0, middleZ = canvas.minZ() + canvas.depth() / 2.0;
        for (MapRaids.Spot way : raids.ways()) {
            // Pointing to the middle of the village, the way they went.
            float yaw = (float) (Mth.atan2(middleZ - way.z(), middleX - way.x()) * Mth.RAD_TO_DEG) - 90;
            VillageMapScreen.arrow(graphics, x(canvas, way), y(canvas, way), yaw, 0.9f, RED);
        }
        for (MapRaids.Spot post : raids.posts()) item(graphics, canvas, post, ModItems.GUARD_POST.get(), 10, false);
        for (MapRaids.Spot camp : raids.camp()) item(graphics, canvas, camp, Items.CAMPFIRE, 16, true);
        if (raids.from() < 0) return;
        // Over the camp's picture: drawn after it.
        renderSide(graphics, canvas, raids.from());
    }

    /** A big arrow at the edge the raiders will come over, moving a little toward the village. */
    private static void renderSide(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, int from) {
        double angle = Math.toRadians(from * 45.0);
        double outX = Math.sin(angle), outZ = -Math.cos(angle);
        double sway = 3 * Math.sin(System.currentTimeMillis() / 250.0);
        double midX = (canvas.left() + canvas.right()) / 2.0, midY = (canvas.top() + canvas.bottom()) / 2.0;
        double reachX = (canvas.right() - canvas.left()) / 2.0 - 16, reachY = (canvas.bottom() - canvas.top()) / 2.0 - 16;
        double far = Math.min(Math.abs(outX) < 1e-6 ? 1e9 : reachX / Math.abs(outX), Math.abs(outZ) < 1e-6 ? 1e9 : reachY / Math.abs(outZ));
        VillageMapScreen.arrow(graphics, midX + outX * (far - sway), midY + outZ * (far - sway), from * 45f, 2.2f, RED);
    }

    private static double x(VillageMapCanvas canvas, MapRaids.Spot spot) { return canvas.screenX(spot.x() + 0.5); }
    private static double y(VillageMapCanvas canvas, MapRaids.Spot spot) { return canvas.screenY(spot.z() + 0.5); }

    /** An item's picture on a place; {@code keep} holds it at the edge when the place is out of sight. */
    private static void item(GuiGraphicsExtractor graphics, VillageMapCanvas canvas, MapRaids.Spot spot, Item item, int size, boolean keep) {
        double x = x(canvas, spot), y = y(canvas, spot);
        if (keep) {
            x = Mth.clamp(x, canvas.left() + size / 2.0 + 2, canvas.right() - size / 2.0 - 2);
            y = Mth.clamp(y, canvas.top() + size / 2.0 + 2, canvas.bottom() - size / 2.0 - 2);
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) (x - size / 2.0), (float) (y - size / 2.0));
        graphics.pose().scale(size / 16f, size / 16f);
        graphics.fakeItem(new ItemStack(item), 0, 0);
        graphics.pose().popMatrix();
    }

    private static void cross(VillageMapCanvas.Shapes shapes, double x, double y) {
        shapes.quad(x - 2, y - 5, x + 2, y + 5, DARK);
        shapes.quad(x - 4, y - 3, x + 4, y + 1, DARK);
        shapes.quad(x - 1, y - 4, x + 1, y + 4, BONE);
        shapes.quad(x - 3, y - 2, x + 3, y, BONE);
    }

    /** What a mark under the mouse means; empty for none. */
    static List<Component> at(VillageMapCanvas canvas, MapRaids raids, double mouseX, double mouseY) {
        if (near(canvas, raids.camp(), mouseX, mouseY, 8)) {
            return List.of(Component.literal(Tr.s("screen.dynamicvillages.village_map.raid.camp", "The raiders' camp")).withColor(RED));
        }
        if (near(canvas, raids.fallen(), mouseX, mouseY, 5)) return last(raids, Tr.s("screen.dynamicvillages.village_map.raid.fell", "A villager fell here"));
        if (near(canvas, raids.ways(), mouseX, mouseY, 6)) return last(raids, Tr.s("screen.dynamicvillages.village_map.raid.way", "Raiders came in here"));
        if (near(canvas, raids.posts(), mouseX, mouseY, 5)) return List.of(new ItemStack(ModItems.GUARD_POST.get()).getHoverName());
        return List.of();
    }

    private static List<Component> last(MapRaids raids, String what) {
        return List.of(Component.literal(what), raids.last().copy().withColor(StorageUi.MUTED));
    }

    private static boolean near(VillageMapCanvas canvas, List<MapRaids.Spot> spots, double mouseX, double mouseY, double within) {
        for (MapRaids.Spot spot : spots) {
            if (Math.abs(x(canvas, spot) - mouseX) <= within && Math.abs(y(canvas, spot) - mouseY) <= within) return true;
        }
        return false;
    }
}
