package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.network.VillageMapPayloads;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.VillageBorder;
import com.alex.test.village.cartography.BorderOrder;
import com.alex.test.village.cartography.BorderView;
import com.alex.test.village.cartography.MapDrawing;
import com.alex.test.village.cartography.MapLayers;
import com.alex.test.village.cartography.MapPage;
import com.alex.test.village.cartography.MapPatrols;
import com.alex.test.village.cartography.MapRoadView;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.MapStatus;
import com.alex.test.village.cartography.MapTrip;
import com.alex.test.village.cartography.TripWords;
import com.alex.test.village.cartography.VillageMap;
import com.alex.test.village.cartography.VillageTrips;
import com.alex.test.village.cartography.WorldView;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The village's map: flat, seen from above, as its Cartographer last drew it, with what is there right now on top. It has the
 * header, wall, tabs and card of a {@link WorkRoomScreen} (12-29), but a map where that shows a room.
 * Scroll zooms toward the mouse, the right button moves the map. The left button belongs to the tool in hand
 * ({@link MapTools}); with the Look tool it moves the map too.
 */
public final class VillageMapScreen extends AbstractContainerScreen<VillageMapMenu> {

    private static final int PAD = WorkRoomScreen.PAD, TAB_H = WorkRoomScreen.TAB_H, FOOTER_H = 14;
    private static final int ROW_H = 20, FOOT_H = 28, BUTTON_H = WorkRoomScreen.BIG_BUTTON_H, BAR_W = 4, SCROLL_STEP = 14;
    /** In a window narrower than this the side gives way, or nothing is left for the map and its old days. */
    private static final int TINY = 400, TINY_SIDE = 146;
    private static final int LAND_EDGE = 0xFFE6D49A;
    private static final int BUILDING_FILL = 0x409A7A4C, BUILDING_EDGE = 0xFF5B4327, BUILDING_LIT = 0xFFF3E3B0;

    /** What can be shown or left out, in the order of the list. What the player picked stays for the next map. */
    enum Layer {
        BUILDINGS(true, 0xFF9A7A4C), FIELDS(true, 0xFFE0C04A), TREES(true, 0xFF2F7A2A), VILLAGERS(true, 0xFFF3F3F3),
        AREAS(true, MapTools.CUT_COLOUR), ROADS(true, 0xFFC79A5A), PATROLS(true, 0xFFE8C04A), TRAILS(false, 0xFFF08C32), RAIDS(false, 0xFFE0402F);

        boolean on;
        final int colour;

        Layer(boolean on, int colour) {
            this.on = on;
            this.colour = colour;
        }

        String label() {
            return switch (this) {
                case BUILDINGS -> Tr.s("screen.dynamicvillages.village_map.layer.buildings", "Buildings");
                case FIELDS -> Tr.s("screen.dynamicvillages.village_map.layer.fields", "Fields");
                case TREES -> Tr.s("screen.dynamicvillages.village_map.layer.trees", "Trees");
                case VILLAGERS -> Tr.s("screen.dynamicvillages.village_map.layer.villagers", "Villagers");
                case AREAS -> Tr.s("screen.dynamicvillages.village_map.layer.areas", "Areas");
                case ROADS -> Tr.s("screen.dynamicvillages.village_map.layer.roads", "Roads");
                case PATROLS -> Tr.s("screen.dynamicvillages.village_map.layer.patrols", "Patrols");
                case TRAILS -> Tr.s("screen.dynamicvillages.village_map.layer.trails", "Worn trails");
                case RAIDS -> Tr.s("screen.dynamicvillages.village_map.layer.raids", "Raids");
            };
        }

        /** What visitors don't get to see. */
        boolean friendsOnly() { return this == VILLAGERS || this == PATROLS || this == TRAILS || this == RAIDS; }

        List<Component> tip() {
            return switch (this) {
                case BUILDINGS -> Tr.lines("screen.dynamicvillages.village_map.layer.buildings.tip",
                        "The village's rooms, as they stand now.");
                case FIELDS -> Tr.lines("screen.dynamicvillages.village_map.layer.fields.tip",
                        "What the farmers look after, as it is now.\nBright rows are ripe, green ones are growing,\nbrown is empty soil and pale is dry.");
                case TREES -> Tr.lines("screen.dynamicvillages.village_map.layer.trees.tip",
                        "Every tree the lumberjacks know of.");
                case VILLAGERS -> Tr.lines("screen.dynamicvillages.village_map.layer.villagers.tip",
                        "Where everyone is right now.\nPoint at a dot to see who it is.");
                case AREAS -> Tr.lines("screen.dynamicvillages.village_map.layer.areas.tip",
                        "What is drawn on the map for the villagers.\nGreen: lumberjacks cut here.\nRed: they never cut here.\nBlue: no new fields, trees or camps here.");
                case ROADS -> Tr.lines("screen.dynamicvillages.village_map.layer.roads.tip",
                        "The roads drawn on this map.\nPale blocks are still to be laid.\nRed ones are left out: water, a room or a tree is there.");
                case PATROLS -> Tr.lines("screen.dynamicvillages.village_map.layer.patrols.tip",
                        "The ways drawn for your guards, with their stops.\nA red stop has no way to it: guards leave it out.");
                case TRAILS -> Tr.lines("screen.dynamicvillages.village_map.layer.trails.tip",
                        "Where villagers walk the most.\nThe stronger the orange, the busier the way.\nA good place for a road.");
                case RAIDS -> Tr.lines("screen.dynamicvillages.village_map.layer.raids.tip",
                        "Your guard posts, and before a raid the side it comes from.\nAfterwards: where raiders came in and where villagers fell.\nDuring a raid your lookouts are the ones to ask.");
            };
        }
    }

    /** The tabs. PATROLS and TRIPS are for those who may use the village, DRAW for those who may change its map. */
    private enum Page {
        LOOK(Items.COMPASS), DRAW(Items.PAPER), PATROLS(Items.IRON_SWORD), TRIPS(Items.SPYGLASS);

        final Item icon;

        Page(Item icon) { this.icon = icon; }

        String label() {
            return switch (this) {
                case LOOK -> Tr.s("screen.dynamicvillages.village_map.tool.look", "Look");
                case DRAW -> Tr.s("screen.dynamicvillages.village_map.tab.draw", "Draw");
                case PATROLS -> Tr.s("screen.dynamicvillages.village_map.layer.patrols", "Patrols");
                case TRIPS -> Tr.s("screen.dynamicvillages.village_map.tab.trips", "Trips");
            };
        }

        List<Component> tip() {
            return switch (this) {
                case LOOK -> MapTools.Tool.LOOK.tip();
                case DRAW -> Tr.lines("screen.dynamicvillages.village_map.tab.draw.tip", "Areas, roads and the border");
                case PATROLS -> Tr.lines("screen.dynamicvillages.village_map.tab.patrols.tip", "The ways your guards walk");
                case TRIPS -> Tr.lines("screen.dynamicvillages.village_map.trip.to_world.tip",
                        "What lies outside the village.\nSend the Cartographer on a trip from there.");
            };
        }
    }

    /** A clickable or hoverable area of the last frame. */
    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip) {}

    private final VillageMapCanvas canvas = new VillageMapCanvas();
    private final MapTools tools;
    private final MapSlider slider;
    private final MapWorldPage worldPage;
    private Page page = Page.LOOK;
    /** The World page is open instead of the village's map: with the tab Trips. */
    private boolean world;
    /** The old map the ground picture shows now, or null for today's. */
    @Nullable private MapPage painted;
    private boolean toldOfRaid;
    private final List<Hit> hits = new ArrayList<>();
    private int seenGround = -1, seenVersion = -1;
    private boolean coverStale = true;
    /** The clicked spot whose field the side shows, or null for the list of what to show. */
    @Nullable private int[] fieldSpot;
    /** The clicked patrol or road the side shows, or 0. */
    private int pickedPatrol, pickedRoad;
    /** The side's page: how far it is scrolled, how high it is, and the part of it that is in sight. */
    private int scroll, contentHeight, hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;
    private boolean draggingBar;
    /** How far the mouse went since the button went down: a click hardly moves. */
    private double wentX, wentY;
    /** The mouse button that moves the map now, or -1. */
    private int movingWith = -1;

    public VillageMapScreen(VillageMapMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        tools = new MapTools(menu, canvas);
        slider = new MapSlider(menu);
        worldPage = new MapWorldPage(menu);
    }

    @Override protected void init() {
        imageWidth = Math.min(600, width - 16);
        imageHeight = Math.min(350, height - 16);
        super.init();
    }

    @Override public void removed() {
        super.removed();
        canvas.close();
        // A recipe screen can cover this one and hand it back: the pictures are drawn anew then.
        seenGround = -1;
    }

    // =========================================================================
    // Where things are
    // =========================================================================

    /** The opening in the wall: the map, under it the slider with the old maps and a line of words. */
    private int frameLeft() { return leftPos + PAD + 2; }
    private int frameTop() { return tabY() + 1; }
    private int frameBottom() { return topPos + imageHeight - PAD - 2; }
    private int mapLeft() { return frameLeft(); }
    private int mapTop() { return frameTop(); }
    private int mapRight() { return sideLeft() - 10; }
    private int mapBottom() { return frameBottom() - FOOTER_H - (showsSlider() ? MapSlider.HEIGHT : 0); }
    private boolean showsSlider() { return !world && slider.isThere(); }
    private int side() { return imageWidth < TINY ? TINY_SIDE : WorkRoomScreen.SIDE_W; }
    private int sideLeft() { return leftPos + imageWidth - PAD - side(); }
    private int tabY() { return topPos + WorkRoomScreen.HEAD_H + 5; }
    private int sideTop() { return topPos + WorkRoomScreen.HEAD_H + WorkRoomScreen.RAIL_H - 1; }
    private int sideBottom() { return topPos + imageHeight - PAD; }
    private int contentX() { return sideLeft() + 5; }
    private int bandTop() { return sideTop() + WorkRoomScreen.STATUS_H; }
    private int bandBottom() { return sideBottom() - 3 - (page == Page.LOOK ? FOOT_H : 0); }
    private int scrollMax() { return Math.max(0, contentHeight - (bandBottom() - bandTop())); }
    private int barX() { return contentX() + side() - 10 - BAR_W; }
    private boolean fromMayor() { return menu.mayorId() >= 0; }
    private MapStatus status() { return menu.status(); }
    private boolean mayDraw() { return status().draws(); }

    // =========================================================================
    // Drawing
    // =========================================================================

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        // What lies out there is for those who may use the village.
        if (!pages().contains(page)) open(Page.LOOK);
        if (!mayDraw() && tools.tool() != MapTools.Tool.LOOK) tools.take(MapTools.Tool.LOOK);
        slider.update();
        MapPage past = slider.shown();
        if (past != painted) {
            painted = past;
            seenGround = -1;
        }
        // A raid was announced: the map opens with it.
        if (!toldOfRaid && menu.raids().coming()) {
            toldOfRaid = true;
            Layer.RAIDS.on = true;
        }
        int[] before = canvas.land();
        canvas.setLand(past == null ? status().land() : past.land());
        // The village grew while the map is open: its pictures have another size now.
        if (!java.util.Arrays.equals(before, canvas.land())) seenGround = -1;
        canvas.setRoom(past == null && tools.tool() == MapTools.Tool.BORDER ? roomForBorder() : 0);
        canvas.setViewport(mapLeft(), mapTop(), mapRight(), mapBottom());
        if (seenGround != menu.groundVersion()) {
            seenGround = menu.groundVersion();
            canvas.paintGround(past != null ? past::chunk : (x, z) -> {
                VillageMapMenu.Ground ground = menu.ground(x, z);
                return ground == null ? null : ground.ink();
            });
            coverStale = true;
        }
        if (seenVersion != menu.version()) {
            seenVersion = menu.version();
            coverStale = true;
        }
        if (coverStale) {
            coverStale = false;
            canvas.paintCover(Layer.TRAILS.on ? menu.trails()::get : null, Layer.FIELDS.on ? menu.layers() : null,
                    Layer.TREES.on ? menu.layers().trees() : null);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (draggingBar || movingWith >= 0 || tools.isDragging() || slider.isSliding()) return;
        Hit hit = hitAt(mouseX, mouseY);
        List<Component> lines = hit != null ? hit.tooltip() : world ? findTip(mouseX, mouseY)
                : canvas.holds(mouseX, mouseY) ? whatIsAt(mouseX, mouseY) : List.of();
        if (!lines.isEmpty()) graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Everything is drawn in screen coordinates by renderBg.
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        RoomWalls.chart(graphics, leftPos, topPos, imageWidth, imageHeight, WorkRoomScreen.HEAD_H);
        renderHeader(graphics, mouseX, mouseY);
        graphics.fill(mapLeft(), mapTop(), mapRight(), frameBottom(), StorageUi.VIEW);
        graphics.enableScissor(mapLeft(), mapTop(), mapRight(), mapBottom());
        try {
            if (world) worldPage.render(graphics, font, mapLeft(), mapTop(), mapRight(), mapBottom(), mouseX, mouseY);
            else renderMap(graphics, mouseX, mouseY);
        } finally {
            graphics.flush();
            graphics.disableScissor();
        }
        graphics.fill(mapLeft(), mapBottom(), mapRight(), mapBottom() + 1, StorageUi.PANEL_BORDER);
        renderFooter(graphics, mouseX, mouseY);
        WorkRoomLook.frame(graphics, mapLeft(), mapTop(), mapRight(), frameBottom());
        renderPanel(graphics, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphics graphics, int mouseX, int mouseY) {
        int right = leftPos + imageWidth - PAD;
        if (!world) {
            right = headerButton(graphics, right, Items.COMPASS, Tr.s("screen.dynamicvillages.storage.reset_view", "Reset view"),
                    Tr.lines("screen.dynamicvillages.village_map.reset.tip", "Shows the whole map"), mouseX, mouseY, canvas::fit);
        }
        if (fromMayor()) {
            right = headerButton(graphics, right, Items.WRITABLE_BOOK, Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor"),
                    List.of(), mouseX, mouseY, this::backToMayor);
        }
        graphics.renderFakeItem(new ItemStack(ModItems.MAP_ROOM.get()), leftPos + PAD, topPos + 4);
        int titleX = leftPos + PAD + 21;
        graphics.drawString(font, StorageUi.trim(font, title.getString(), right - titleX), titleX, topPos + 8, StorageUi.TEXT, false);
    }

    /** One tool as a button of the side; the one in the hand is green, and a click on it puts it away. */
    private void toolButton(GuiGraphics graphics, MapTools.Tool tool, Item icon, int x, int y, int width, int mouseX, int mouseY) {
        boolean held = tool == tools.tool(), hover = StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H - 2);
        // An order that runs can be looked at and called off, whoever draws the map by then.
        boolean open = status().level() >= tool.level()
                || tool == MapTools.Tool.BORDER && menu.border().stage() != BorderOrder.Stage.NONE;
        StorageUi.row(graphics, x, y, width, ROW_H - 2, held, hover && open);
        graphics.renderFakeItem(new ItemStack(icon), x + 2, y + 1);
        if (!open) WorkRoomLook.fade(graphics, x + 1, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, false);
        String label = StorageUi.trim(font, tool.label(), width - 24);
        graphics.drawString(font, label, x + 21, y + 5, open ? StorageUi.TEXT : StorageUi.MUTED, false);
        if (held) graphics.fill(x + 1, y + ROW_H - 4, x + width - 1, y + ROW_H - 2, tool.colour());
        List<Component> tip = new ArrayList<>(tool.tip());
        // No room for the whole word: the mouse still gets to read it.
        if (!label.equals(tool.label())) tip.add(0, Component.literal(tool.label()));
        if (!open) tip.add(MapDrawing.needsLevel(tool.level()).copy().withColor(StorageUi.DENIED));
        hit(x, y, width, ROW_H - 2, () -> {
            if (!open) {
                menu.applyAnswer(false, MapDrawing.needsLevel(tool.level()));
                return;
            }
            tools.take(held ? MapTools.Tool.LOOK : tool);
            pickedPatrol = pickedRoad = 0;
            fieldSpot = null;
            if (held) return;
            if (tool.area() != null || tool == MapTools.Tool.ERASE) Layer.AREAS.on = true;
            if (tool == MapTools.Tool.PATROL || tool == MapTools.Tool.ERASE) Layer.PATROLS.on = true;
            if (tool == MapTools.Tool.ROAD || tool == MapTools.Tool.ERASE) Layer.ROADS.on = true;
        }, tip);
    }

    /** Whether the village's name and the words of the buttons at the top fit beside each other. */
    private boolean hasWords() {
        int need = PAD * 2 + 21 + font.width(title) + 12 + font.width(Tr.s("screen.dynamicvillages.storage.reset_view", "Reset view")) + 26;
        if (fromMayor()) need += font.width(Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor")) + 30;
        return need <= imageWidth;
    }

    /** A button ending at {@code right}; answers where the next one to its left has to end. */
    private int headerButton(GuiGraphics graphics, int right, Item icon, String label, List<Component> tip,
                             int mouseX, int mouseY, Runnable action) {
        // In a small window the pictures do without their words, which the mouse still gets to read.
        boolean small = !hasWords();
        if (small) {
            tip = new ArrayList<>(tip);
            tip.add(0, Component.literal(label));
        }
        int width = small ? 24 : font.width(label) + 26;
        int x = right - width, y = topPos + 3;
        StorageUi.row(graphics, x, y, width, 18, false, StorageUi.inside(mouseX, mouseY, x, y, width, 18));
        graphics.renderFakeItem(new ItemStack(icon), x + (small ? 4 : 3), y + 1);
        if (!small) graphics.drawString(font, label, x + 21, y + 5, StorageUi.TEXT, false);
        hit(x, y, width, 18, action, tip);
        return x - 4;
    }

    private List<MapPage.Mark> buildings() { return painted == null ? menu.layers().buildings() : painted.marks(); }

    private void renderMap(GuiGraphics graphics, int mouseX, int mouseY) {
        canvas.drawGround(graphics);
        // An old map shows the ground and the buildings of its day; everything else is about now.
        boolean now = painted == null;
        if (now) canvas.drawCover(graphics);
        MapPage.Mark under = canvas.holds(mouseX, mouseY) && Layer.BUILDINGS.on
                ? buildingAt((int) Math.floor(canvas.blockX(mouseX)), (int) Math.floor(canvas.blockZ(mouseY))) : null;
        if (now && Layer.AREAS.on) tools.renderAreas(graphics, mouseX, mouseY);
        if (now && Layer.ROADS.on) {
            boolean points = canvas.holds(mouseX, mouseY) && !tools.isDragging() && tools.tool() != MapTools.Tool.ROAD && patrolAt(mouseX, mouseY) == null;
            MapRoadMarks.render(graphics, canvas, menu.roads(), pickedRoad, points ? roadAt(mouseX, mouseY) : null);
        }
        if (Layer.BUILDINGS.on) renderBuildings(graphics, buildings(), under);
        // Item pictures stand 150 in front of the paper: what follows goes over them.
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        canvas.frame(graphics, canvas.minX(), canvas.minZ(), canvas.minX() + canvas.width(), canvas.minZ() + canvas.depth(), 1, LAND_EDGE);
        if (now && (tools.tool() == MapTools.Tool.BORDER || menu.border().stage() != BorderOrder.Stage.NONE)) {
            int next = nextBorder();
            if (tools.tool() == MapTools.Tool.BORDER && next > 0) {
                MapBorderMarks.renderEdge(graphics, canvas, status().townHall().getX() >> 4, status().townHall().getZ() >> 4, next);
            }
            MapBorderMarks.renderPosts(graphics, canvas, menu.border());
        }
        if (now) {
            if (Layer.PATROLS.on && status().friend()) {
                boolean points = canvas.holds(mouseX, mouseY) && !tools.isDragging();
                MapPatrolMarks.render(graphics, font, canvas, menu.patrols(), pickedPatrol, points ? patrolAt(mouseX, mouseY) : null);
                graphics.pose().translate(0, 0, 1);
            }
            tools.renderDrag(graphics);
            if (Layer.RAIDS.on && status().friend()) MapRaidMarks.render(graphics, canvas, menu.raids());
        }
        // Item pictures again: the dots and the arrow go over them, but stay under a tooltip (400).
        graphics.pose().translate(0, 0, 180);
        if (now && Layer.VILLAGERS.on) for (VillageMapMenu.Dot dot : menu.dots()) renderDot(graphics, dot);
        graphics.flush();
        renderYou(graphics);
        if (now && status().drawn() == 0) {
            String nothing = status().noted() > 0
                    ? Tr.s("screen.dynamicvillages.village_map.blank_noted", "The Cartographer is out looking at the land. The first drawing follows.")
                    : status().level() > 0
                    ? Tr.s("screen.dynamicvillages.village_map.blank", "Nothing is drawn yet. The Cartographer starts in the morning.")
                    : Tr.s("screen.dynamicvillages.village_map.blank_nobody", "Blank paper. The village needs a Cartographer to draw it.");
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(nothing), Math.min(230, mapRight() - mapLeft() - 24));
            int w = 0;
            for (net.minecraft.util.FormattedCharSequence line : lines) w = Math.max(w, font.width(line));
            int cx = (mapLeft() + mapRight()) / 2, y = (mapTop() + mapBottom()) / 2 - lines.size() * 5;
            graphics.fill(cx - w / 2 - 6, y - 5, cx + w / 2 + 6, y + lines.size() * 10 + 4, 0xE0202020);
            for (int i = 0; i < lines.size(); i++) graphics.drawCenteredString(font, lines.get(i), cx, y + i * 10, StorageUi.TEXT);
        }
        graphics.pose().popPose();
    }

    private void renderBuildings(GuiGraphics graphics, List<MapPage.Mark> marks, @Nullable MapPage.Mark under) {
        for (MapPage.Mark mark : marks) {
            canvas.box(graphics, mark.minX(), mark.minZ(), mark.maxX() + 1, mark.maxZ() + 1, BUILDING_FILL);
            canvas.frame(graphics, mark.minX(), mark.minZ(), mark.maxX() + 1, mark.maxZ() + 1, 1, mark == under ? BUILDING_LIT : BUILDING_EDGE);
        }
        graphics.flush();
        for (MapPage.Mark mark : marks) {
            Item icon = itemOf(mark.icon());
            double across = (Math.min(mark.maxX() - mark.minX(), mark.maxZ() - mark.minZ()) + 1) * canvas.scale();
            // The building's own token, once there is room for it on the paper.
            float size = (float) Math.min(16, across * 0.8);
            if (icon == null || size < 7) continue;
            double x = canvas.screenX((mark.minX() + mark.maxX() + 1) / 2.0), y = canvas.screenY((mark.minZ() + mark.maxZ() + 1) / 2.0);
            graphics.pose().pushPose();
            graphics.pose().translate(x - size / 2, y - size / 2, 0);
            graphics.pose().scale(size / 16f, size / 16f, 1f);
            graphics.renderFakeItem(new ItemStack(icon), 0, 0);
            graphics.pose().popPose();
        }
    }

    private void renderDot(GuiGraphics graphics, VillageMapMenu.Dot dot) {
        double[] spot = menu.dotSpot(dot);
        double x = canvas.screenX(spot[0]), y = canvas.screenY(spot[1]);
        double half = dot.job() == Profession.CHILD ? 1.5 : 2.5;
        VillageMapCanvas.quad(graphics, x - half, y - half, x + half, y + half, 0xFF101010);
        VillageMapCanvas.quad(graphics, x - half + 1, y - half + 1, x + half - 1, y + half - 1, dotColour(dot.job()));
    }

    /** Defenders red, farmers and lumberjacks green, the Cartographer gold, everyone else white. */
    private static int dotColour(Profession job) {
        return switch (job) {
            case GUARD, ARCHER, CAPTAIN, MAGE -> 0xFFE05A4A;
            case FARMER, LUMBERJACK -> 0xFF7FD06A;
            case CARTOGRAPHER -> 0xFFFFD24A;
            default -> 0xFFFFFFFF;
        };
    }

    /** The player's own arrow; past the edge of what is shown it sits at the edge, smaller. */
    private void renderYou(GuiGraphics graphics) {
        LocalPlayer you = Minecraft.getInstance().player;
        if (you == null) return;
        double x = canvas.screenX(you.getX()), y = canvas.screenY(you.getZ());
        double atX = Mth.clamp(x, canvas.left() + 5, canvas.right() - 5), atY = Mth.clamp(y, canvas.top() + 5, canvas.bottom() - 5);
        boolean off = atX != x || atY != y;
        arrow(graphics, atX, atY, you.getYRot(), off ? 0.65f : 1f, off ? 0xFFBBBBBB : 0xFFFFFFFF);
    }

    static void arrow(GuiGraphics graphics, double x, double y, float yaw, float size, int colour) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(yaw + 180));
        graphics.pose().scale(size, size, 1f);
        // Pointing up: a dark shape one pixel larger all round, then the light one.
        for (int row = 0; row < 9; row++) VillageMapCanvas.quad(graphics, -(row / 2.0) - 1.2, row - 6, row / 2.0 + 1.2, row - 5 + 0.2, 0xFF101010);
        for (int row = 1; row < 8; row++) VillageMapCanvas.quad(graphics, -(row / 2.0) + 0.2, row - 5.4, row / 2.0 - 0.2, row - 4.4, colour);
        graphics.pose().popPose();
        graphics.flush();
    }

    private void renderFooter(GuiGraphics graphics, int mouseX, int mouseY) {
        if (showsSlider()) slider.render(graphics, font, mapLeft() + 4, mapBottom() + 3, mapRight() - mapLeft() - 8, mouseX, mouseY);
        int y = mapBottom() + 4 + (showsSlider() ? MapSlider.HEIGHT : 0);
        Component answer = tools.isDragging() ? null : menu.answer();
        int colour = tools.isDragging() ? StorageUi.TEXT : answer == null ? StorageUi.MUTED : menu.answerGood() ? StorageUi.ACCENT : StorageUi.DENIED;
        int left = mapLeft() + 4, width = mapRight() - left - 4;
        // A long answer goes over the map's bottom in as many lines as it takes: its end says what to do.
        if (answer != null && font.width(answer) > width) {
            renderLongAnswer(graphics, answer, colour);
            answer = null;
            colour = StorageUi.MUTED;
        }
        String place = "";
        if (answer == null && !world && canvas.holds(mouseX, mouseY)) {
            place = Tr.s("screen.dynamicvillages.village_map.place", "X %1$s, Z %2$s",
                    (int) Math.floor(canvas.blockX(mouseX)), (int) Math.floor(canvas.blockZ(mouseY)));
        }
        int placeW = place.isEmpty() ? 0 : font.width(place) + 8;
        if (placeW > 0) graphics.drawString(font, place, left + width - placeW + 8, y, StorageUi.MUTED, false);
        String say = answer != null ? answer.getString() : world ? worldHint() : slider.isPast() ? slider.say() : tools.say();
        graphics.drawString(font, StorageUi.trim(font, say, width - placeW), left, y, colour, false);
        if (font.width(say) > width - placeW) hit(left, y - 1, width, 10, null, List.of(Component.literal(say)));
    }

    /** Over the pictures on the map and the dots, under a tooltip. */
    private void renderLongAnswer(GuiGraphics graphics, Component answer, int colour) {
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(answer, mapRight() - mapLeft() - 12);
        int top = mapBottom() - lines.size() * 10 - 5;
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 390);
        graphics.fill(mapLeft(), top, mapRight(), mapBottom(), 0xF0202020);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), mapLeft() + 6, top + 4 + i * 10, colour, false);
        graphics.pose().popPose();
    }

    // =========================================================================
    // The side
    // =========================================================================

    /** The tabs this player has. */
    private List<Page> pages() {
        return mayDraw() ? List.of(Page.values()) : status().friend() ? List.of(Page.LOOK, Page.PATROLS, Page.TRIPS) : List.of(Page.LOOK);
    }

    /** Opens a tab, with nothing in the hand and nothing picked. */
    private void open(Page next) {
        page = next;
        world = next == Page.TRIPS;
        tools.take(MapTools.Tool.LOOK);
        if (world) slider.toToday();
        pickedPatrol = pickedRoad = 0;
        fieldSpot = null;
        scroll = 0;
    }

    private void renderPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        VillagerScreen.drawPanel(graphics, sideLeft(), sideTop(), side(), sideBottom() - sideTop(), StorageUi.PANEL);
        renderTabs(graphics, mouseX, mouseY);
        int x = contentX(), full = side() - 10, top = bandTop(), bottom = bandBottom();
        renderCard(graphics, x, sideTop() + 5, full);
        if (page == Page.LOOK) renderFoot(graphics, x, bottom + 4, full, mouseX, mouseY);
        scroll = Mth.clamp(scroll, 0, scrollMax());
        int width = full - (scrollMax() > 0 ? BAR_W + 4 : 0), hoverY = mouseY >= top && mouseY < bottom ? mouseY : Integer.MIN_VALUE / 2;
        hitTop = top;
        hitBottom = bottom;
        graphics.enableScissor(sideLeft(), top, sideLeft() + side(), bottom);
        int end;
        try {
            int y = top + 2 - scroll;
            end = switch (page) {
                case LOOK -> renderLook(graphics, x, y, width, mouseX, hoverY);
                case DRAW -> renderDraw(graphics, x, y, width, mouseX, hoverY);
                case PATROLS -> renderPatrols(graphics, x, y, width, mouseX, hoverY);
                case TRIPS -> renderWorldSide(graphics, x, y, width, mouseX, hoverY);
            };
        } finally {
            graphics.disableScissor();
            hitTop = Integer.MIN_VALUE;
            hitBottom = Integer.MAX_VALUE;
        }
        contentHeight = end + scroll - top;
        if (scrollMax() > 0) StorageUi.scrollbar(graphics, barX(), top, bottom - top, Math.min(scroll, scrollMax()), scrollMax(), bottom - top);
    }

    private void renderTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Page> pages = pages();
        List<WorkRoomScreen.Tab> tabs = pages.stream().map(one -> new WorkRoomScreen.Tab(one.icon, one.label(), null)).toList();
        int[] widths = WorkRoomScreen.tabWidths(font, tabs, pages.indexOf(page), side());
        boolean steady = tabs.size() <= WorkRoomScreen.STEADY_TABS;
        for (int i = 0, x = sideLeft(); i < widths.length; i++) {
            Page one = pages.get(i);
            boolean open = one == page, hover = !open && StorageUi.inside(mouseX, mouseY, x, tabY(), widths[i], TAB_H);
            String label = StorageUi.trim(font, one.label(), widths[i] - (steady ? WorkRoomLook.TAB_TEXT + 4 : 29));
            if (steady) WorkRoomLook.steadyTab(graphics, font, x, tabY(), widths[i], TAB_H, new ItemStack(one.icon), label, null, open, hover);
            else WorkRoomLook.tab(graphics, font, x, tabY(), widths[i], TAB_H, new ItemStack(one.icon), label, null, open, hover);
            List<Component> tip = new ArrayList<>(List.of(Component.literal(one.label())));
            for (Component line : one.tip()) tip.add(line.copy().withColor(StorageUi.MUTED));
            hit(x, tabY(), widths[i], TAB_H, () -> {
                if (page != one) open(one);
            }, tip);
            x += widths[i] + WorkRoomScreen.TAB_GAP;
        }
    }

    /** Under the first tab: to the player's own place on the map, and a copy of the map to carry. */
    private void renderFoot(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        boolean copies = status().friend() && status().drawn() > 0;
        int half = copies ? (width - 4) / 2 : width;
        WorkRoomLook.bigButton(graphics, font, new ItemStack(Items.COMPASS), Tr.s("screen.dynamicvillages.village_map.find_me", "Find me"), true,
                StorageUi.inside(mouseX, mouseY, x, y, half, BUTTON_H), x, y, half, BUTTON_H);
        hit(x, y, half, BUTTON_H, this::findMe, Tr.lines("screen.dynamicvillages.village_map.find_me.tip", "Shows the map around you."));
        if (!copies) return;
        int right = x + width - half;
        WorkRoomLook.plainButton(graphics, font, Tr.s("screen.dynamicvillages.village_map.copy_map", "Copy the map"), true, StorageUi.inside(mouseX, mouseY, right, y, half, BUTTON_H), right, y, half, BUTTON_H);
        hit(right, y, half, BUTTON_H, () -> PacketDistributor.sendToServer(new VillageMapPayloads.Copy(menu.villageId())),
                Tr.lines("screen.dynamicvillages.village_map.copy.tip", "A map of the village to hold or hang up.\nTakes one empty map: yours, or one from storage."));
    }

    /** What was clicked, else what the map shows. */
    private int renderLook(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        for (MapRoadView.Drawn road : menu.roads().roads()) {
            if (road.id() == pickedRoad) return renderAbout(graphics, MapRoadMarks.about(menu.roads(), road), x, y + 4, width, mouseX, mouseY, () -> pickedRoad = 0);
        }
        pickedRoad = 0;
        MapLayers.Field field = fieldSpot == null ? null : fieldAt(fieldSpot[0], fieldSpot[1]);
        if (field != null) return renderField(graphics, field, x, y + 4, width, mouseX, mouseY);
        fieldSpot = null;
        return renderLayers(graphics, x, y, width, mouseX, mouseY);
    }

    /** What can be shown or left out; also under the tools, so nobody has to put one away for it. */
    private int renderLayers(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.show_on_map", "Show on the map"), x + 2, y, StorageUi.GOLD, false);
        y += 12;
        int columns = width < 150 ? 1 : 2, half = columns == 1 ? width : (width - 4) / 2, nth = 0;
        for (Layer layer : Layer.values()) {
            if (!status().friend() && layer.friendsOnly()) continue;
            int at = x + nth % columns * (width - half), rowY = y + nth / columns * ROW_H;
            StorageUi.row(graphics, at, rowY, half, ROW_H - 2, layer.on, StorageUi.inside(mouseX, mouseY, at, rowY, half, ROW_H - 2));
            graphics.fill(at + 5, rowY + 4, at + 15, rowY + 14, StorageUi.OUTER);
            graphics.fill(at + 6, rowY + 5, at + 14, rowY + 13, layer.on ? layer.colour : 0xFF101010);
            graphics.drawString(font, StorageUi.trim(font, layer.label(), half - 22), at + 19, rowY + 5, layer.on ? StorageUi.TEXT : StorageUi.MUTED, false);
            hit(at, rowY, half, ROW_H - 2, () -> {
                layer.on = !layer.on;
                coverStale = true;
            }, layer.tip());
            nth++;
        }
        return y + (nth + columns - 1) / columns * ROW_H;
    }

    /** The tools, and under them what the one in the hand needs to know. */
    private int renderDraw(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        int half = (width - 4) / 2, right = x + width - half;
        toolButton(graphics, MapTools.Tool.CUT, Items.IRON_AXE, x, y, half, mouseX, mouseY);
        toolButton(graphics, MapTools.Tool.NEVER, Items.OAK_SAPLING, right, y, half, mouseX, mouseY);
        toolButton(graphics, MapTools.Tool.CLEAR, Items.GRASS_BLOCK, x, y + ROW_H, half, mouseX, mouseY);
        toolButton(graphics, MapTools.Tool.ROAD, Items.GRAVEL, right, y + ROW_H, half, mouseX, mouseY);
        toolButton(graphics, MapTools.Tool.BORDER, Items.OAK_FENCE, x, y + 2 * ROW_H, half, mouseX, mouseY);
        toolButton(graphics, MapTools.Tool.ERASE, Items.SPONGE, right, y + 2 * ROW_H, half, mouseX, mouseY);
        y += 3 * ROW_H + 5;
        return switch (tools.tool()) {
            case ROAD -> renderRoadChoice(graphics, x, y, width, mouseX, mouseY);
            case BORDER -> renderBorder(graphics, x, y, width, mouseX, mouseY);
            case LOOK -> renderLayers(graphics, x, 7 + lines(graphics, Tr.s("screen.dynamicvillages.village_map.draw.pick", "Pick what to draw. Then drag over the map with the left button. The right button always moves the map."), x + 2, y, width - 4, StorageUi.MUTED), width, mouseX, mouseY);
            default -> renderLayers(graphics, x, toolNote(graphics, x, y, width) + 7, width, mouseX, mouseY);
        };
    }

    private int toolNote(GuiGraphics graphics, int x, int y, int width) {
        for (Component line : tools.tool().tip()) y = lines(graphics, line.getString(), x + 2, y, width - 4, StorageUi.MUTED);
        return y;
    }

    /** The patrols of the village, or the one that was clicked with its guards. */
    private int renderPatrols(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        for (MapPatrols.Drawn drawn : menu.patrols().patrols()) {
            if (drawn.route().id() == pickedPatrol) return renderPatrol(graphics, drawn, x, y + 4, width, mouseX, mouseY);
        }
        pickedPatrol = 0;
        if (mayDraw()) {
            int half = (width - 4) / 2;
            toolButton(graphics, MapTools.Tool.PATROL, Items.FEATHER, x, y, half, mouseX, mouseY);
            toolButton(graphics, MapTools.Tool.ERASE, Items.SPONGE, x + width - half, y, half, mouseX, mouseY);
            y += ROW_H + 5;
            if (tools.tool() != MapTools.Tool.LOOK) y = toolNote(graphics, x, y, width) + 6;
        }
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.layer.patrols", "Patrols"), x + 2, y, StorageUi.GOLD, false);
        y += 12;
        if (menu.patrols().patrols().isEmpty()) return lines(graphics, Tr.s("screen.dynamicvillages.village_map.patrol.none", "No patrol is drawn yet."), x + 2, y, width - 4, StorageUi.MUTED);
        for (MapPatrols.Drawn drawn : menu.patrols().patrols()) {
            int id = drawn.route().id(), walkers = (int) menu.patrols().guards().stream().filter(guard -> guard.patrol() == id).count();
            List<Component> about = MapPatrolMarks.about(drawn);
            StorageUi.row(graphics, x, y, width, ROW_H - 2, false, StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H - 2));
            String many = walkers == 1 ? Tr.s("screen.dynamicvillages.village_map.patrol.walker", "1 guard") : Tr.s("screen.dynamicvillages.village_map.patrol.walkers", "%s guards", walkers);
            graphics.drawString(font, StorageUi.trim(font, MapPatrolMarks.name(id), width - 14 - font.width(many)), x + 5, y + 5,
                    about.get(0).getStyle().getColor() == null ? StorageUi.TEXT : 0xFF000000 | about.get(0).getStyle().getColor().getValue(), false);
            graphics.drawString(font, many, x + width - 5 - font.width(many), y + 5, drawn.unreached() > 0 ? StorageUi.DENIED : StorageUi.MUTED, false);
            about.add(Tr.c("screen.dynamicvillages.village_map.patrol.open", "Click: its guards").withColor(StorageUi.MUTED));
            hit(x, y, width, ROW_H - 2, () -> {
                tools.take(MapTools.Tool.LOOK);
                Layer.PATROLS.on = true;
                pickedPatrol = id;
                scroll = 0;
            }, about);
            y += ROW_H;
        }
        return y;
    }

    // =========================================================================
    // The World page
    // =========================================================================

    private String worldHint() {
        return menu.world().finds().isEmpty() ? Tr.s("screen.dynamicvillages.village_map.trip.hint_empty", "Places trips find stay marked here.")
                : Tr.s("screen.dynamicvillages.village_map.trip.hint", "Click a place to read about it.");
    }

    private List<Component> findTip(double mouseX, double mouseY) {
        MapTrip.Find find = worldPage.at(mouseX, mouseY);
        return find == null ? List.of() : worldPage.about(find, daysAgo(find.day()));
    }

    private int renderWorldSide(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        y += 4;
        WorldView view = menu.world();
        MapTrip.Find find = view.find(worldPage.picked);
        if (find != null) {
            y = renderAbout(graphics, worldPage.about(find, daysAgo(find.day())), x, y, width, mouseX, mouseY, () -> worldPage.picked = 0) + 6;
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 20);
            StorageUi.button(graphics, font, x, y, width, 20, "", hover, true);
            graphics.renderFakeItem(new ItemStack(Items.FILLED_MAP), x + 4, y + 2);
            graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.village_map.trip.take_map", "Take a map"), width - 28), x + 24, y + 6, StorageUi.TEXT, false);
            hit(x, y, width, 20, () -> PacketDistributor.sendToServer(new VillageMapPayloads.TakeFindMap(menu.villageId(), find.id())),
                    find.mapTaken() ? Tr.lines("screen.dynamicvillages.village_map.trip.take_map.again.tip",
                            "A map with this place marked on it.\nTakes one empty map: yours, or one from storage.")
                    : Tr.lines("screen.dynamicvillages.village_map.trip.take_map.tip",
                            "A map with this place marked on it.\nThe first one is free: it was drawn on the way."));
            return y + 22;
        }
        worldPage.picked = 0;
        return switch (view.stage()) {
            case AWAY -> renderAway(graphics, view, x, y, width);
            case ORDERED -> renderPacking(graphics, view, x, y, width, mouseX, mouseY);
            case HOME -> renderTripChoice(graphics, view, x, y, width, mouseX, mouseY);
        };
    }

    private int renderAway(GuiGraphics graphics, WorldView view, int x, int y, int width) {
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.village_map.trip.away", "%s is away",
                view.who().isBlank() ? Profession.CARTOGRAPHER.shownName() : view.who()), width), x, y, StorageUi.GOLD, false);
        y = lookingFor(graphics, view, x, y + 13, width);
        String back = view.days() <= 0 ? Tr.s("screen.dynamicvillages.village_map.trip.back_today", "Back today")
                : view.days() == 1 ? Tr.s("screen.dynamicvillages.village_map.trip.back_tomorrow", "Back tomorrow")
                : Tr.s("screen.dynamicvillages.village_map.trip.back_days", "Back in %s days", view.days());
        y = lines(graphics, back, x, y, width, StorageUi.ACCENT) + 5;
        return lines(graphics, Tr.s("screen.dynamicvillages.village_map.trip.away_note",
                "Nothing can happen to the Cartographer out there. Days while the village rests don't count."), x, y, width, StorageUi.MUTED);
    }

    private int lookingFor(GuiGraphics graphics, WorldView view, int x, int y, int width) {
        if (view.goal() == null) return y;
        graphics.renderFakeItem(MapWorldPage.icon(view.goal()), x, y);
        graphics.drawString(font, StorageUi.trim(font, TripWords.name(view.goal()).getString(), width - 21), x + 21, y + 4, StorageUi.TEXT, false);
        return y + 21;
    }

    private int renderPacking(GuiGraphics graphics, WorldView view, int x, int y, int width, int mouseX, int mouseY) {
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.village_map.trip.packing", "Leaves soon"), width), x, y, StorageUi.GOLD, false);
        y = lookingFor(graphics, view, x, y + 13, width);
        String waits = switch (view.waits()) {
            case NOTHING -> Tr.s("screen.dynamicvillages.village_map.trip.wait.nothing", "Finishes the work at hand, then packs and goes.");
            case NOBODY -> Tr.s("screen.dynamicvillages.village_map.trip.wait.nobody", "Waits for a Cartographer.");
            case LEVEL -> Tr.s("screen.dynamicvillages.village_map.trip.wait.level", "Waits for a Cartographer of level %s.",
                    view.goal() == null ? 0 : VillageTrips.levelFor(view.goal()));
            case SWITCHED_OFF -> Tr.s("screen.dynamicvillages.village_map.trip.wait.off", "The Cartographer's work is switched off.");
            case RAID -> Tr.s("screen.dynamicvillages.village_map.trip.wait.raid", "Waits until the raid is over.");
            case SUPPLIES -> Tr.s("screen.dynamicvillages.village_map.trip.wait.supplies", "Waits for supplies in storage:");
            case MORNING -> Tr.s("screen.dynamicvillages.village_map.trip.wait.morning", "Leaves in the morning.");
        };
        y = lines(graphics, waits, x, y, width, view.waits() == WorldView.Waits.NOTHING || view.waits() == WorldView.Waits.MORNING
                ? StorageUi.MUTED : StorageUi.DENIED) + 4;
        if (view.waits() == WorldView.Waits.SUPPLIES && mayDraw()) y = renderSupplies(graphics, view, x, y, width) + 4;
        if (!mayDraw() || view.goal() == null) return y;
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 16);
        StorageUi.button(graphics, font, x, y, width, 16, Tr.s("screen.dynamicvillages.village_map.border.cancel", "Call it off"), hover, true);
        hit(x, y, width, 16, () -> PacketDistributor.sendToServer(new VillageMapPayloads.OrderTrip(menu.villageId(), view.goal(), false)),
                Tr.lines("screen.dynamicvillages.village_map.trip.cancel.tip", "The Cartographer stays home."));
        return y + 18;
    }

    /** What a trip can look for: a click sends the Cartographer off. */
    private int renderTripChoice(GuiGraphics graphics, WorldView view, int x, int y, int width, int mouseX, int mouseY) {
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.trip.send", "Send on a trip"), x, y, StorageUi.GOLD, false);
        hit(x, y - 1, width, 10, null, Tr.lines("screen.dynamicvillages.village_map.trip.send.tip",
                "The Cartographer is gone for 2 to 3 days\nand comes back with one place of the kind you pick.\nNothing can happen to anyone on a trip."));
        y += 12;
        int rowH = 18;
        for (MapTrip.Goal goal : MapTrip.Goal.values()) {
            int needs = VillageTrips.levelFor(goal);
            boolean open = status().level() >= needs, ready = open && mayDraw() && view.has(goal);
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, rowH - 1);
            StorageUi.row(graphics, x, y, width, rowH - 1, false, hover && ready);
            float size = Math.min(16, rowH - 2);
            graphics.pose().pushPose();
            graphics.pose().translate(x + 3, y + (rowH - 1 - size) / 2, 0);
            graphics.pose().scale(size / 16f, size / 16f, 1f);
            graphics.renderFakeItem(MapWorldPage.icon(goal), 0, 0);
            graphics.pose().popPose();
            String right = open ? "" : Tr.s("screen.dynamicvillages.village_map.border.level", "Level %s", needs);
            graphics.drawString(font, StorageUi.trim(font, TripWords.name(goal).getString(), width - 28 - font.width(right)), x + 22, y + (rowH - 8) / 2,
                    ready ? StorageUi.TEXT : StorageUi.MUTED, false);
            graphics.drawString(font, right, x + width - 4 - font.width(right), y + (rowH - 8) / 2, StorageUi.MUTED, false);
            List<Component> tip = new ArrayList<>();
            tip.add(TripWords.name(goal));
            for (Component line : goalTip(goal)) tip.add(line.copy().withColor(StorageUi.MUTED));
            Component why = !view.has(goal) ? VillageTrips.notHere(goal) : !open ? MapDrawing.needsLevel(needs) : null;
            if (why != null) tip.add(why.copy().withColor(StorageUi.DENIED));
            hit(x, y, width, rowH - 1, !mayDraw() ? null : () -> {
                if (why != null) menu.applyAnswer(false, why);
                else PacketDistributor.sendToServer(new VillageMapPayloads.OrderTrip(menu.villageId(), goal, true));
            }, tip);
            y += rowH;
        }
        y += 3;
        if (mayDraw()) y = renderSupplies(graphics, view, x, y, width) + 4;
        if (view.last() == null) return y;
        String kind = TripWords.name(view.last().goal()).getString();
        return lines(graphics, view.last().find() == 0 ? Tr.s("screen.dynamicvillages.village_map.trip.last_nothing", "Last trip: %s, nothing found", kind)
                : Tr.s("screen.dynamicvillages.village_map.trip.last_found", "Last trip: %s, found", kind), x, y, width, StorageUi.MUTED);
    }

    private static List<Component> goalTip(MapTrip.Goal goal) {
        return goal == MapTrip.Goal.TOWN_SPOT ? Tr.lines("screen.dynamicvillages.village_map.trip.town_spot.tip",
                "Looks for flat, dry land with nobody on it,\nfar enough away for a Charter.")
                : Tr.lines("screen.dynamicvillages.village_map.trip.goal.tip",
                "Looks for the nearest one that is not marked yet,\nat best one where nobody has been.");
    }

    /** What a trip takes from storage; red where there is too little. */
    private int renderSupplies(GuiGraphics graphics, WorldView view, int x, int y, int width) {
        int each = width / VillageTrips.SUPPLIES.size();
        for (int i = 0; i < VillageTrips.SUPPLIES.size(); i++) {
            VillageTrips.Supply supply = VillageTrips.SUPPLIES.get(i);
            boolean enough = view.stock()[i] >= supply.count();
            int at = x + i * each;
            graphics.renderFakeItem(new ItemStack(supply.item()), at, y);
            graphics.drawString(font, "x" + supply.count(), at + 18, y + 5, enough ? StorageUi.MUTED : StorageUi.DENIED, false);
        }
        hit(x, y, width, 16, null, Tr.lines("screen.dynamicvillages.village_map.trip.supplies.tip",
                "Taken from storage for a trip.\nThe compass comes back, and all of it does\nwhen nothing was found."));
        return y + 16;
    }

    /** The clicked field: how it does, and which farmer works it first. */
    private int renderField(GuiGraphics graphics, MapLayers.Field field, int x, int y, int width, int mouseX, int mouseY) {
        y = renderAbout(graphics, fieldTip(field), x, y, width, mouseX, mouseY, () -> fieldSpot = null);
        if (!status().friend()) return y;
        y += 5;
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.main_farmer", "Works it first"), x, y, StorageUi.GOLD, false);
        hit(x, y - 1, width, 10, null, Tr.lines("screen.dynamicvillages.village_map.main_farmer.tip",
                "A farmer picked here looks after this field\nbefore any other. The others still help out,\nand it helps them once its own field is done."));
        y += 12;
        List<MapLayers.Worker> farmers = menu.layers().farmers();
        if (farmers.isEmpty()) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.no_farmers", "No farmers here"), x, y, StorageUi.MUTED, false);
            return y + 10;
        }
        List<Person> rows = new ArrayList<>();
        int[] spot = fieldSpot;
        for (MapLayers.Worker farmer : farmers) {
            boolean first = field.mains().contains(farmer.id());
            rows.add(new Person(farmer.name().isBlank() ? Profession.FARMER.shownName() : farmer.name(), "", first,
                    () -> PacketDistributor.sendToServer(new VillageMapPayloads.MainFarmer(
                            menu.villageId(), field.id(), farmer.id(), !first, spot[0], spot[1]))));
        }
        return renderPeople(graphics, rows, x, y, width, mouseX, mouseY);
    }

    /** The clicked patrol: how long it is, and which guards walk it. */
    private int renderPatrol(GuiGraphics graphics, MapPatrols.Drawn drawn, int x, int y, int width, int mouseX, int mouseY) {
        int patrol = drawn.route().id();
        List<Component> about = new ArrayList<>(MapPatrolMarks.about(drawn));
        // The side is narrow: the length gets a line for each part of it.
        about.remove(1);
        about.add(1, Component.literal(Tr.s("screen.dynamicvillages.village_map.patrol.blocks", "%1$s blocks, %2$s stops",
                drawn.route().length(), drawn.route().stops())).withColor(StorageUi.MUTED));
        about.add(2, Component.literal(drawn.route().loop() ? Tr.s("screen.dynamicvillages.village_map.patrol.is_round", "Walked round and round")
                : Tr.s("screen.dynamicvillages.village_map.patrol.is_line", "Walked there and back")).withColor(StorageUi.MUTED));
        y = renderAbout(graphics, about, x, y, width, mouseX, mouseY, () -> pickedPatrol = 0) + 5;
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.patrol.guards", "Walk it"), x, y, StorageUi.GOLD, false);
        hit(x, y - 1, width, 10, null, Tr.lines("screen.dynamicvillages.village_map.patrol.guards.tip",
                "Click a guard to put them on this patrol, or take them off it.\nGuards go in pairs, and pairs keep apart.\nThey walk it during their shift. Fights always come first."));
        y += 12;
        List<Person> rows = new ArrayList<>();
        for (MapPatrols.Watch guard : menu.patrols().guards()) {
            boolean walks = guard.patrol() == patrol;
            String now = walks ? "" : guard.patrol() > 0 ? MapPatrolMarks.name(guard.patrol())
                    : guard.posts() ? Tr.s("screen.dynamicvillages.village_map.patrol.posts", "Posts")
                    : Tr.s("screen.dynamicvillages.village_map.patrol.free", "Free");
            rows.add(new Person(guard.name().isBlank() ? Profession.GUARD.shownName() : guard.name(), now, walks,
                    () -> PacketDistributor.sendToServer(new VillageMapPayloads.Walker(menu.villageId(), guard.id(), patrol, !walks))));
        }
        if (rows.isEmpty()) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.no_guards", "No guards here"), x, y, StorageUi.MUTED, false);
            return y + 10;
        }
        return renderPeople(graphics, rows, x, y, width, mouseX, mouseY);
    }

    /** With the Road tool in hand: what the next road is made of, and how wide it is. */
    private int renderRoadChoice(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.road.made_of", "Made of"), x, y, StorageUi.GOLD, false);
        y += 12;
        for (MapRoads.Kind kind : MapRoads.Kind.values()) {
            boolean picked = tools.roadKind == kind, hover = StorageUi.inside(mouseX, mouseY, x, y, width, 17);
            StorageUi.row(graphics, x, y, width, 17, picked, hover);
            graphics.renderFakeItem(MapRoadMarks.icon(kind), x + 2, y);
            int stock = menu.roads().stock()[kind.ordinal()];
            String has = kind.dug() ? "" : String.valueOf(stock);
            graphics.drawString(font, StorageUi.trim(font, MapRoadMarks.kindName(kind), width - 28 - font.width(has)), x + 21, y + 5,
                    picked ? StorageUi.TEXT : StorageUi.MUTED, false);
            graphics.drawString(font, has, x + width - 4 - font.width(has), y + 5, stock > 0 ? StorageUi.MUTED : StorageUi.DENIED, false);
            hit(x, y, width, 17, () -> tools.roadKind = kind, kind.dug()
                    ? Tr.lines("screen.dynamicvillages.village_map.road.kind.path.tip",
                            "Dug with a shovel, needs no blocks.\nOnly on grass and dirt.")
                    : Tr.lines("screen.dynamicvillages.village_map.road.kind.block.tip",
                            "Takes one block from storage for each block of road.\nThe number is what storage has now."));
            y += 18;
        }
        y += 4;
        graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.road.width", "How wide"), x, y, StorageUi.GOLD, false);
        y += 12;
        int half = (width - 4) / 2;
        for (int wide = MapRoads.NARROW; wide <= MapRoads.WIDE; wide++) {
            int at = x + (wide - MapRoads.NARROW) * (half + 4), blocks = wide;
            StorageUi.segment(graphics, font, at, y, half, 14, Tr.s("screen.dynamicvillages.village_map.road.wide", "%s blocks", wide),
                    tools.roadWide == wide, StorageUi.inside(mouseX, mouseY, at, y, half, 14));
            hit(at, y, half, 14, () -> tools.roadWide = blocks, List.of());
        }
        y += 20;
        return lines(graphics, Tr.s("screen.dynamicvillages.village_map.road.note",
                "Water, rooms, fields and placed stone are left out."), x, y, width, StorageUi.MUTED);
    }

    /** The border the dashed line shows: the one ordered, else the next step up; 0 when there is none. */
    private int nextBorder() {
        BorderView border = menu.border();
        if (border.stage() != BorderOrder.Stage.NONE) return border.to();
        return border.offers().isEmpty() ? 0 : border.offers().get(0).size();
    }

    /** Blocks to show past the land, so the new edge is in sight. */
    private int roomForBorder() {
        int[] land = status().land();
        return Math.max(0, nextBorder() - (land[2] - land[0]) / 2) * 16;
    }

    /** With the Border tool in hand: how big the village is, what the next step costs, and how far an order is. */
    private int renderBorder(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        BorderView border = menu.border();
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.village_map.border.now", "Border: %s chunks", border.chunks()), width), x, y, StorageUi.GOLD, false);
        y += 11;
        int across = VillageBorder.blocks(border.chunks());
        y = lines(graphics, Tr.s("screen.dynamicvillages.village_map.area.size", "%1$s by %2$s blocks", across, across), x, y, width, StorageUi.MUTED) + 5;
        if (border.stage() != BorderOrder.Stage.NONE) {
            boolean marking = border.stage() == BorderOrder.Stage.MARKING;
            y = lines(graphics, marking ? Tr.s("screen.dynamicvillages.village_map.border.growing", "Growing to %s chunks", border.to())
                    : Tr.s("screen.dynamicvillages.village_map.border.grown", "Grown to %s chunks", border.to()), x, y, width, StorageUi.TEXT) + 1;
            int done = border.spots().size() - border.count(BorderOrder.Mark.OPEN);
            y = lines(graphics, marking ? Tr.s("screen.dynamicvillages.village_map.border.marked", "Posts at the old edge: %1$s of %2$s", done, border.spots().size())
                    : Tr.s("screen.dynamicvillages.village_map.border.moved", "Posts at the new edge: %1$s of %2$s", done, border.spots().size()), x, y, width, StorageUi.ACCENT) + 1;
            if (!marking) return y;
            y = lines(graphics, Tr.s("screen.dynamicvillages.village_map.border.latest", "It grows in %s hours at the latest, village time.", border.hours()), x, y, width, StorageUi.MUTED) + 5;
            if (!status().owner()) return y;
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 16);
            StorageUi.button(graphics, font, x, y, width, 16, Tr.s("screen.dynamicvillages.village_map.border.cancel", "Call it off"), hover, true);
            hit(x, y, width, 16, () -> PacketDistributor.sendToServer(new VillageMapPayloads.OrderBorder(menu.villageId(), 0)),
                    Tr.lines("screen.dynamicvillages.village_map.border.cancel.tip", "The village stays as it is\nand the emeralds come back."));
            return y + 18;
        }
        if (border.offers().isEmpty()) {
            return lines(graphics, Tr.s("screen.dynamicvillages.village_map.border.biggest", "This is as big as a village gets."), x, y, width, StorageUi.MUTED);
        }
        for (BorderView.Offer offer : border.offers()) {
            boolean next = offer.size() == border.chunks() + 1, open = status().level() >= offer.level();
            boolean ready = next && open && status().owner() && border.emeralds() >= offer.price();
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 18);
            StorageUi.row(graphics, x, y, width, 18, false, hover && ready);
            graphics.drawString(font, Tr.s("screen.dynamicvillages.village_map.border.size", "%s chunks", offer.size()), x + 5, y + 5, ready ? StorageUi.TEXT : StorageUi.MUTED, false);
            String right = !open ? Tr.s("screen.dynamicvillages.village_map.border.level", "Level %s", offer.level())
                    : offer.price() == 0 ? Tr.s("screen.dynamicvillages.village_map.border.free", "Free") : String.valueOf(offer.price());
            int rightX = x + width - 5 - font.width(right);
            if (open && offer.price() > 0) {
                rightX -= 14;
                graphics.renderFakeItem(new ItemStack(Items.EMERALD), x + width - 18, y + 1);
            }
            graphics.drawString(font, right, rightX, y + 5, next && open && border.emeralds() < offer.price() ? StorageUi.DENIED : ready ? StorageUi.TEXT : StorageUi.MUTED, false);
            List<Component> tip = new ArrayList<>(Tr.lines("screen.dynamicvillages.village_map.border.offer.tip",
                    "Makes the village one chunk bigger on every side.\nThe Cartographer marks the edge first, then it grows."));
            Component why = !next ? Tr.c("screen.dynamicvillages.village_map.border.no.step", "The border grows one step at a time.")
                    : !open ? MapDrawing.needsLevel(offer.level())
                    : !status().owner() ? Tr.c("screen.dynamicvillages.village_map.border.no.owner", "Only the owner of this village can order a bigger border.")
                    : ready ? null : Tr.c("screen.dynamicvillages.village_map.border.no.emeralds",
                            "That costs %1$s of this village's emeralds, you carry %2$s.", offer.price(), border.emeralds());
            if (why != null) tip.add(why.copy().withColor(StorageUi.DENIED));
            hit(x, y, width, 18, () -> {
                if (why != null) menu.applyAnswer(false, why);
                else PacketDistributor.sendToServer(new VillageMapPayloads.OrderBorder(menu.villageId(), offer.size()));
            }, tip);
            y += 19;
        }
        y += 4;
        y = lines(graphics, Tr.s("screen.dynamicvillages.village_map.border.carry", "You carry %s of its emeralds.", border.emeralds()), x, y, width, StorageUi.MUTED) + 4;
        return border.locked() <= 0 ? y : lines(graphics, Tr.s("screen.dynamicvillages.village_map.border.note",
                "The claim protects %s chunks. Past that villagers work the land, but only the village's own buildings are safe.",
                border.locked()), x, y, width, StorageUi.MUTED);
    }

    /** Words over as many lines as they need; answers where they end. */
    private int lines(GuiGraphics graphics, String text, int x, int y, int width, int colour) {
        for (net.minecraft.util.FormattedCharSequence line : font.split(Component.literal(text), width)) {
            graphics.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** What was clicked, its name first, with a button back to the list of what to show; answers where it ends. */
    private int renderAbout(GuiGraphics graphics, List<Component> about, int x, int y, int width, int mouseX, int mouseY, Runnable leave) {
        String back = Tr.s("screen.dynamicvillages.village_map.field.back", "Back");
        int backW = font.width(back) + 8;
        StorageUi.button(graphics, font, x + width - backW, y - 3, backW, 13, back,
                StorageUi.inside(mouseX, mouseY, x + width - backW, y - 3, backW, 13), true);
        hit(x + width - backW, y - 3, backW, 13, leave, List.of());
        graphics.drawString(font, StorageUi.trim(font, about.get(0).getString(), width - backW - 4), x, y, StorageUi.GOLD, false);
        y += 13;
        for (int i = 1; i < about.size(); i++, y += 10) {
            graphics.drawString(font, StorageUi.trim(font, about.get(i).getString(), width), x, y,
                    about.get(i).getStyle().getColor() == null ? StorageUi.MUTED : 0xFF000000 | about.get(i).getStyle().getColor().getValue(), false);
        }
        return y;
    }

    /** One villager in the side's list: the name, what it does now, and what a click does. */
    private record Person(String name, String now, boolean picked, Runnable click) {}

    private int renderPeople(GuiGraphics graphics, List<Person> people, int x, int y, int width, int mouseX, int mouseY) {
        for (Person person : people) {
            StorageUi.row(graphics, x, y, width, 15, person.picked(), StorageUi.inside(mouseX, mouseY, x, y, width, 15) && mayDraw());
            int nowW = person.now().isEmpty() ? 0 : font.width(person.now()) + 4;
            graphics.drawString(font, StorageUi.trim(font, person.name(), width - 8 - nowW), x + 4, y + 4, person.picked() ? StorageUi.TEXT : StorageUi.MUTED, false);
            if (nowW > 0) graphics.drawString(font, person.now(), x + width - nowW, y + 4, 0xFF808080, false);
            hit(x, y, width, 15, mayDraw() ? person.click() : null, List.of());
            y += 16;
        }
        return y;
    }

    /** Who draws the map, how far it is, and how big the village is. */
    private void renderCard(GuiGraphics graphics, int x, int y, int width) {
        MapStatus status = status();
        boolean somebody = status.level() > 0;
        int high = WorkRoomScreen.STATUS_H - 10;
        WorkRoomLook.card(graphics, x, y, width, high);
        WorkRoomLook.face(graphics, x + 3, y + 4, 36, 36);
        graphics.pose().pushPose();
        graphics.pose().translate(x + 5, y + 6, 0);
        graphics.pose().scale(2, 2, 1);
        graphics.renderFakeItem(new ItemStack(ModItems.CARTOGRAPHER_TOKEN.get()), 0, 0);
        graphics.pose().popPose();
        int textX = x + 45, textW = width - 50;
        String level = somebody ? Tr.s("screen.dynamicvillages.village_map.level", "Level %s", status.level()) : "";
        String who = somebody ? status.mapmaker().isBlank() ? Profession.CARTOGRAPHER.shownName() : status.mapmaker()
                : Tr.s("screen.dynamicvillages.village_map.nobody", "No Cartographer");
        graphics.drawString(font, StorageUi.trim(font, who, textW - font.width(level) - 4), textX, y + 5, somebody ? StorageUi.TEXT : StorageUi.DENIED, false);
        graphics.drawString(font, level, textX + textW - font.width(level), y + 5, StorageUi.MUTED, false);
        int percent = status.drawn() >= status.chunks() ? 100 : Math.min(99, status.drawn() * 100 / Math.max(1, status.chunks()));
        String far = percent < 100 ? Tr.s("screen.dynamicvillages.village_map.percent", "Drawn: %s%%", percent)
                : Tr.s("screen.dynamicvillages.village_map.newest", "Latest: %s", daysAgo(status.newest()));
        graphics.drawString(font, StorageUi.trim(font, far, textW), textX, y + 17, StorageUi.ACCENT, false);
        if (menu.border().chunks() > 0) {
            graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.village_map.border.now", "Border: %s chunks", menu.border().chunks()), textW), textX, y + 29, StorageUi.MUTED, false);
        }
        hit(x, y, width, high, null, somebody
                ? Tr.lines("screen.dynamicvillages.village_map.card.tip",
                        "Every day the Cartographer walks to the oldest parts of the map,\nlooks round and draws them again at the map table.\nBuildings, fields, trees and villagers are always shown as they are now.")
                : Tr.lines("screen.dynamicvillages.village_map.card.nobody.tip",
                        "The map stays as it was last drawn.\nBuy a Cartographer token and a Map Room token from the Mayor."));
    }

    private String daysAgo(long day) {
        long days = status().today() - day;
        if (day < 0) return Tr.s("screen.dynamicvillages.village_map.never", "never");
        if (days <= 0) return Tr.s("screen.dynamicvillages.village_map.today", "today");
        return days == 1 ? Tr.s("screen.dynamicvillages.village_map.yesterday", "yesterday")
                : Tr.s("screen.dynamicvillages.village_map.days_ago", "%s days ago", days);
    }

    // =========================================================================
    // What is under the mouse
    // =========================================================================

    private List<Component> whatIsAt(double mouseX, double mouseY) {
        int x = (int) Math.floor(canvas.blockX(mouseX)), z = (int) Math.floor(canvas.blockZ(mouseY));
        if (!canvas.onLand(x, z)) return List.of();
        if (painted != null) {
            MapPage.Mark mark = Layer.BUILDINGS.on ? buildingAt(x, z) : null;
            return mark == null || mark.name().isBlank() && mark.icon().isBlank() ? List.of() : List.of(Component.literal(nameOf(mark)));
        }
        if (Layer.RAIDS.on && status().friend()) {
            List<Component> raid = MapRaidMarks.at(canvas, menu.raids(), mouseX, mouseY);
            if (!raid.isEmpty()) return raid;
        }
        MapPatrols.Drawn patrol = patrolAt(mouseX, mouseY);
        if (patrol != null && (!Layer.VILLAGERS.on || dotAt(mouseX, mouseY) == null)) {
            List<Component> about = MapPatrolMarks.about(patrol);
            List<String> walkers = MapPatrolMarks.walkers(menu, patrol.route().id());
            about.add(walkers.isEmpty() ? Component.literal(Tr.s("screen.dynamicvillages.village_map.patrol.nobody", "Nobody walks it yet. Click it to pick guards.")).withColor(StorageUi.DENIED)
                    : Component.literal(Tr.s("screen.dynamicvillages.village_map.patrol.walked_by", "Walked by: %s", String.join(", ", walkers))).withColor(StorageUi.ACCENT));
            return about;
        }
        MapRoadView.Drawn road = roadAt(mouseX, mouseY);
        if (road != null && (!Layer.VILLAGERS.on || dotAt(mouseX, mouseY) == null)) return MapRoadMarks.about(menu.roads(), road);
        List<Component> lines = new ArrayList<>(thingAt(x, z, mouseX, mouseY));
        if (Layer.AREAS.on) lines.addAll(tools.areasOver(x, z));
        return lines;
    }

    private List<Component> thingAt(int x, int z, double mouseX, double mouseY) {
        VillageMapMenu.Dot dot = Layer.VILLAGERS.on ? dotAt(mouseX, mouseY) : null;
        if (dot != null) {
            return List.of(Component.literal(dot.name().isBlank() ? Tr.s("map.dynamicvillages.villager", "Villager") : dot.name()),
                    Component.literal(dot.job().shownName()).withColor(StorageUi.MUTED));
        }
        MapPage.Mark mark = Layer.BUILDINGS.on ? buildingAt(x, z) : null;
        if (mark != null && !(mark.name().isBlank() && mark.icon().isBlank())) {
            return List.of(Component.literal(nameOf(mark)));
        }
        MapLayers.Field field = Layer.FIELDS.on ? fieldAt(x, z) : null;
        if (field != null) return fieldTip(field);
        if (Layer.TREES.on && treeAt(x, z)) return List.of(Component.literal(Tr.s("screen.dynamicvillages.village_map.tree", "Tree")));
        List<Component> lines = new ArrayList<>();
        if (Layer.TRAILS.on) {
            int crossings = crossings(x, z);
            if (crossings > 1) {
                lines.add(Component.literal(crossings >= 255
                        ? Tr.s("screen.dynamicvillages.village_map.crossings_many", "Villagers cross here more than %s times a day", 254)
                        : Tr.s("screen.dynamicvillages.village_map.crossings", "Villagers cross here about %s times a day", crossings)));
            }
        }
        VillageMapMenu.Ground ground = menu.ground(x >> 4, z >> 4);
        if (ground == null) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.not_drawn", "Not drawn yet")).withColor(StorageUi.MUTED));
        } else if (canvas.scale() >= 2 || !lines.isEmpty()) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.looked", "Last looked at: %s", daysAgo(ground.day())))
                    .withColor(StorageUi.MUTED));
        }
        return lines;
    }

    private List<Component> fieldTip(MapLayers.Field field) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(fieldName(field)));
        int size = field.size(), ripe = field.count(MapLayers.RIPE), dry = field.count(MapLayers.DRY), bare = field.count(MapLayers.EMPTY_SOIL);
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.field.ripe", "%1$s of %2$s ripe", ripe, size)).withColor(StorageUi.MUTED));
        if (bare > 0) lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.field.empty", "%s without a crop", bare)).withColor(StorageUi.MUTED));
        if (dry > 0) lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.field.dry", "%s dry, no water near", dry)).withColor(StorageUi.DENIED));
        if (!field.workers().isEmpty()) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.field.workers", "Working here: %s",
                    String.join(", ", field.workers()))).withColor(StorageUi.ACCENT));
        }
        List<String> mains = new ArrayList<>();
        for (MapLayers.Worker farmer : menu.layers().farmers()) if (field.mains().contains(farmer.id())) mains.add(farmer.name());
        if (!mains.isEmpty()) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.village_map.field.mains", "Main farmer: %s", String.join(", ", mains)))
                    .withColor(StorageUi.GOLD));
        }
        return lines;
    }

    static String fieldName(MapLayers.Field field) {
        ResourceLocation id = field.crop().isBlank() ? null : ResourceLocation.tryParse(field.crop());
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return Tr.s("screen.dynamicvillages.village_map.field", "Field");
        return Tr.s("screen.dynamicvillages.village_map.field.of", "Field: %s", BuiltInRegistries.BLOCK.get(id).getName().getString());
    }

    static String nameOf(MapPage.Mark mark) {
        Item icon = itemOf(mark.icon());
        return icon == null ? mark.name() : icon.getDescription().getString();
    }

    @Nullable static Item itemOf(String id) {
        ResourceLocation key = id.isBlank() ? null : ResourceLocation.tryParse(id);
        return key == null || !BuiltInRegistries.ITEM.containsKey(key) ? null : BuiltInRegistries.ITEM.get(key);
    }

    @Nullable private VillageMapMenu.Dot dotAt(double mouseX, double mouseY) {
        VillageMapMenu.Dot best = null;
        double bestDist = 5 * 5;
        for (VillageMapMenu.Dot dot : menu.dots()) {
            double[] spot = menu.dotSpot(dot);
            double dx = canvas.screenX(spot[0]) - mouseX, dy = canvas.screenY(spot[1]) - mouseY;
            if (dx * dx + dy * dy < bestDist) {
                bestDist = dx * dx + dy * dy;
                best = dot;
            }
        }
        return best;
    }

    /** The smallest building there: a cellar room lies under a hall. */
    @Nullable private MapPage.Mark buildingAt(int x, int z) {
        MapPage.Mark best = null;
        int bestSize = Integer.MAX_VALUE;
        for (MapPage.Mark mark : buildings()) {
            if (x < mark.minX() || x > mark.maxX() || z < mark.minZ() || z > mark.maxZ()) continue;
            int size = (mark.maxX() - mark.minX() + 1) * (mark.maxZ() - mark.minZ() + 1);
            if (size < bestSize) {
                bestSize = size;
                best = mark;
            }
        }
        return best;
    }

    @Nullable private MapLayers.Field fieldAt(int x, int z) {
        for (MapLayers.Field field : menu.layers().fields()) if (field.at(x, z) != MapLayers.NOTHING) return field;
        return null;
    }

    private boolean treeAt(int x, int z) {
        int[] trees = menu.layers().trees();
        for (int i = 0; i + 1 < trees.length; i += 2) {
            if (Math.abs(trees[i] - x) <= 1 && Math.abs(trees[i + 1] - z) <= 1) return true;
        }
        return false;
    }

    private int crossings(int x, int z) {
        byte[] counts = menu.trails().get(VillageMap.key(x >> 4, z >> 4));
        return counts == null ? 0 : counts[VillageMap.cell(x, z)] & 0xFF;
    }

    // =========================================================================
    // Buttons and the mouse
    // =========================================================================

    private void hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip));
    }

    @Nullable private Hit hitAt(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (StorageUi.inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) return hit;
        }
        return null;
    }

    @Nullable private MapPatrols.Drawn patrolAt(double mouseX, double mouseY) {
        return painted == null && Layer.PATROLS.on && status().friend() ? MapPatrolMarks.at(canvas, menu.patrols(), mouseX, mouseY) : null;
    }

    @Nullable private MapRoadView.Drawn roadAt(double mouseX, double mouseY) {
        if (painted != null || !Layer.ROADS.on) return null;
        // Beside a field the field is meant, however near the road is.
        if (Layer.FIELDS.on && fieldAt((int) Math.floor(canvas.blockX(mouseX)), (int) Math.floor(canvas.blockZ(mouseY))) != null) return null;
        return MapRoadMarks.at(canvas, menu.roads(), mouseX, mouseY);
    }

    /** A click with the Look tool: a field, a patrol or a road opens in the side. */
    private void click(double mouseX, double mouseY) {
        MapPatrols.Drawn patrol = patrolAt(mouseX, mouseY);
        MapRoadView.Drawn road = patrol == null ? roadAt(mouseX, mouseY) : null;
        if (patrol != null || road != null) {
            open(patrol != null ? Page.PATROLS : Page.LOOK);
            pickedPatrol = patrol == null ? 0 : patrol.route().id();
            pickedRoad = road == null ? 0 : road.id();
            return;
        }
        pickedPatrol = pickedRoad = 0;
        scroll = 0;
        int x = (int) Math.floor(canvas.blockX(mouseX)), z = (int) Math.floor(canvas.blockZ(mouseY));
        if (painted == null && Layer.FIELDS.on && buildingUnder(x, z) == null && fieldAt(x, z) != null) {
            open(Page.LOOK);
            fieldSpot = new int[] {x, z};
        } else {
            fieldSpot = null;
        }
    }

    @Nullable private MapPage.Mark buildingUnder(int x, int z) {
        return Layer.BUILDINGS.on ? buildingAt(x, z) : null;
    }

    private void findMe() {
        LocalPlayer you = Minecraft.getInstance().player;
        if (you != null) canvas.centreOn(you.getX(), you.getZ(), 3);
    }

    private void backToMayor() {
        if (menu.roomId() != null) MayorStatsScreen.returnToBuilding(menu.mayorId(), menu.roomId());
        else MayorStatsScreen.returnToLand(menu.mayorId());
        PacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(menu.mayorId()));
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            Hit hit = hitAt(mouseX, mouseY);
            if (hit != null && hit.action() != null) {
                hit.action().run();
                return true;
            }
            if (scrollMax() > 0 && StorageUi.inside(mouseX, mouseY, barX() - 2, bandTop(), BAR_W + 4, bandBottom() - bandTop())) {
                draggingBar = true;
                scrollToMouse(mouseY);
                return true;
            }
            if (world) {
                MapTrip.Find find = worldPage.at(mouseX, mouseY);
                if (find != null) worldPage.picked = find.id();
                else if (canvas.holds(mouseX, mouseY)) worldPage.picked = 0;
                return true;
            }
            if (slider.press(mouseX, mouseY)) return true;
            if (mayDraw() && canvas.holds(mouseX, mouseY) && !tools.tool().onlyLooks()) {
                if (slider.isPast()) menu.applyAnswer(false, Tr.c("screen.dynamicvillages.village_map.history.no_drawing", "This is the past. Slide back to today to draw."));
                else tools.press(mouseX, mouseY);
                return true;
            }
        }
        // The other button lets go of a box half drawn.
        if (button == 1 && tools.cancel()) return true;
        if (!world && (button == 0 || button == 1) && canvas.holds(mouseX, mouseY)) {
            movingWith = button;
            wentX = wentY = 0;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Puts the middle of the scrollbar's thumb at the mouse. */
    private void scrollToMouse(double mouseY) {
        int band = bandBottom() - bandTop(), thumb = Math.min(band, Math.max(18, band * band / Math.max(1, contentHeight)));
        scroll = Mth.clamp((int) Math.round((mouseY - bandTop() - thumb / 2.0) / Math.max(1, band - thumb) * scrollMax()), 0, scrollMax());
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingBar) {
            scrollToMouse(mouseY);
            return true;
        }
        if (button == 0 && slider.isSliding()) {
            slider.slide(mouseX);
            return true;
        }
        if (button == 0 && tools.isDragging()) {
            tools.drag(mouseX, mouseY);
            return true;
        }
        if (movingWith == button) {
            canvas.move(dragX, dragY);
            wentX += Math.abs(dragX);
            wentY += Math.abs(dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingBar) {
            draggingBar = false;
            return true;
        }
        if (button == 0 && slider.isSliding()) {
            slider.release();
            return true;
        }
        if (button == 0 && tools.isDragging()) {
            tools.drag(mouseX, mouseY);
            tools.release();
            return true;
        }
        if (movingWith == button) {
            movingWith = -1;
            if (button == 0 && wentX + wentY < 3 && tools.tool() == MapTools.Tool.LOOK) click(mouseX, mouseY);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        // Escape first lets go of what is being drawn, then closes the map.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && tools.cancel()) return true;
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollMax() > 0 && mouseX >= sideLeft() && mouseY >= bandTop() && mouseY < bandBottom()) {
            scroll = Mth.clamp(scroll - (int) Math.signum(scrollY) * SCROLL_STEP, 0, scrollMax());
            return true;
        }
        if (world) return true;
        if (canvas.holds(mouseX, mouseY)) {
            canvas.zoom(mouseX, mouseY, scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
