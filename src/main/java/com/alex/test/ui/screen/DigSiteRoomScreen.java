package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.DigSiteRoomPayloads;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.ui.DigSiteRoomMenu;
import com.alex.test.ui.DigSiteRoomMenu.Cell;
import com.alex.test.ui.DigSiteRoomMenu.Count;
import com.alex.test.ui.DigSiteRoomMenu.Snapshot;
import com.alex.test.ui.DigSiteRoomMenu.Worker;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.villagers.relichunter.DigSiteBook;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.alex.test.client.gui.LegacyGui;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * One Dig Site (redone 12-21 to match {@link RanchRoomScreen}): a view of the real pit that turns, with
 * its rim, fence, ladder, workshop and the villagers at work; beside it the site's state and three tabs:
 * Site (how deep to dig, the one setting; the workshop; who is here), Finds (today, yesterday, rare) and
 * Collection (what the whole village ever found, with the missing pieces greyed).
 *
 * <p>The site is drawn as a block of earth cut out of the world, as deep as its deepest hole: the real
 * blocks of the ground under the fence make its sides. What is inside the earth is never drawn
 * ({@link RoomSchematicView#addBuried}). Buttons and hover texts are {@code Hit}s rebuilt every frame, so
 * drawing and clicking cannot disagree.
 */
public final class DigSiteRoomScreen extends SizedContainerScreen<DigSiteRoomMenu> {
    private static final int PAD = 8, HEADER_H = 28, FOOTER_H = 16, SIDE_W = 204, CARD_H = 40, TAB_H = 16;
    private static final int LINE = 10, INFO_H = 27, DEPTH_H = 38, STEP = 16, SLOT = 20, BAR_W = 4, SCROLL_STEP = 14;

    private static final int HUNTER = 0xFFE0B45C;
    private static final int DRUID = 0xFF5DAE8B;
    private static final int WATER = 0xFF3F76E4;
    private static final int IDLE = 0xFF6B7275;
    /** Laid over a piece of the collection nobody has found. */
    private static final int MISSING = 0xC0222222;

    /** Never above 1: the view multiplies colours with it, and past 255 they wrap round. */
    private static final float[] HOVER_TINT = {1f, 0.88f, 0.55f};
    /** Steeper than the other rooms' view: this one looks down into a hole. */
    private static final double START_PITCH = Math.toRadians(55);

    private final RoomSchematicView view = new RoomSchematicView(new RoomSchematicView.Styler() {
        @Override public float[] tint(BlockPos target, boolean hovered) {
            return hovered ? HOVER_TINT : RoomSchematicView.NO_TINT;
        }
        @Override public int boxColor(BlockPos target, int base, boolean hovered) {
            return hovered ? RoomSchematicView.lighten(base) : base;
        }
    }, START_PITCH);

    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip) {}

    /** Rebuilt each frame while drawing; the last drawn lies on top. */
    private final List<Hit> hits = new ArrayList<>();
    private int hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;

    private int seenVersion;
    /** The blocks the last build queued, so a build where only villagers moved keeps the recorded blocks. */
    @Nullable private List<Object> builtBlocks;
    private boolean pitShown;
    /** Hover texts of the view's targets, made with it. */
    private final Map<BlockPos, List<Component>> viewTips = new LinkedHashMap<>();

    /** 0 the site, 1 its finds, 2 the village's collection. */
    private int tab;
    private int scroll, contentHeight;
    private boolean draggingBar;

    public DigSiteRoomScreen(DigSiteRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 600;
        imageHeight = 350;
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        seenVersion = menu.version();
        buildSite();
    }

    @Override protected void init() {
        imageWidth = Math.min(600, width - 16);
        imageHeight = Math.min(350, height - 16);
        super.init();
    }

    // =========================================================================
    // The pit
    // =========================================================================

    /**
     * Queues the site's real blocks: the rim's ground, the fence or walls round it with what stands
     * there, the entrance, of every hole its floor, what hangs in it and the blocks its sides show, and
     * the ground under the fence down to the deepest floor.
     */
    private void buildSite() {
        Snapshot site = menu.snapshot();
        ClientLevel world = Minecraft.getInstance().level;
        BlockPos gate = new BlockPos(site.gateX(), site.rimY(), site.gateZ());
        viewTips.clear();
        pitShown = !site.pit().isEmpty() && inView(site);
        if (!pitShown) {
            view.clear();
            view.finish();
            builtBlocks = null;
            return;
        }

        int ground = site.rimY() - 1;
        Set<BlockPos> inside = new LinkedHashSet<>();
        Set<BlockPos> rimFeet = new LinkedHashSet<>();
        for (Cell cell : site.rim()) rimFeet.add(new BlockPos(cell.x(), site.rimY(), cell.z()));
        inside.addAll(rimFeet);
        List<Cell> holes = new ArrayList<>(site.pit());
        holes.addAll(site.otherHoles());
        int lowest = ground;
        for (Cell cell : holes) {
            inside.add(new BlockPos(cell.x(), site.rimY(), cell.z()));
            lowest = Math.min(lowest, ground - cell.depth());
        }
        List<BlockPos> doors = RoomSchematicView.doorCells(world, gate);
        Set<BlockPos> doorway = new HashSet<>();
        for (BlockPos door : doors) {
            doorway.add(door);
            doorway.add(door.above());
        }
        // Tables and chests on the rim stand between it and the fence: they count as inside, and the fence
        // is looked for again behind them.
        List<BlockPos> edge = RanchRoomScreen.fenceCells(world, inside, doorway, menu.framePos());
        Set<BlockPos> furniture = new LinkedHashSet<>();
        for (int row = 0; row < 3; row++) {
            boolean more = false;
            for (BlockPos post : edge) {
                if (post.getY() == site.rimY() && isFurniture(world.getBlockState(post))) more |= furniture.add(post);
            }
            if (!more) break;
            inside.addAll(furniture);
            edge = RanchRoomScreen.fenceCells(world, inside, doorway, menu.framePos());
        }

        // Each block to draw, with what it belongs to when hovered (null: nothing).
        Map<BlockPos, BlockPos> blocks = new LinkedHashMap<>();
        for (BlockPos feet : rimFeet) put(world, blocks, feet.below(), null);
        for (BlockPos door : doors) {
            put(world, blocks, door.below(), null);
            put(world, blocks, door, gate);
            if (world.getBlockState(door.above()).getBlock() instanceof DoorBlock) put(world, blocks, door.above(), gate);
        }
        viewTips.put(gate, Tr.lines("screen.dynamicvillages.dig_site.map.gate", "Entrance"));
        for (BlockPos piece : furniture) {
            boolean station = isStation(world.getBlockState(piece));
            put(world, blocks, piece, station ? piece : null);
            put(world, blocks, piece.below(), null);
            if (station) viewTips.put(piece, stationTip(world.getBlockState(piece)));
        }
        for (BlockPos post : edge) {
            put(world, blocks, post, null);
            put(world, blocks, post.below(), null);
        }
        for (BlockPos soft : RanchRoomScreen.coverings(world, rimFeet)) put(world, blocks, soft, null);
        int pitSize = site.pit().size();
        for (int i = 0; i < holes.size(); i++) {
            Cell cell = holes.get(i);
            BlockPos floor = new BlockPos(cell.x(), ground - cell.depth(), cell.z());
            for (int y = ground; y >= floor.getY(); y--) put(world, blocks, floor.atY(y), floor);
            viewTips.put(floor, columnTip(site, cell, i < pitSize));
        }
        // The sides, after every floor: a step's side is the next column's own floor block.
        for (Cell cell : holes) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int y = ground; y > ground - cell.depth(); y--) {
                    put(world, blocks, new BlockPos(cell.x() + dir.getStepX(), y, cell.z() + dir.getStepZ()), null);
                }
            }
        }

        // The outside of the block of earth.
        Set<BlockPos> border = new LinkedHashSet<>();
        for (BlockPos post : edge) border.add(post.atY(ground));
        for (BlockPos door : doors) border.add(door.atY(ground));
        for (BlockPos top : border) {
            for (int y = ground; y >= lowest; y--) put(world, blocks, top.atY(y), null);
        }

        // Only villagers moved: keep the recorded blocks, as recording them again is slow.
        List<Object> key = new ArrayList<>(blocks.keySet());
        for (Map.Entry<BlockPos, BlockPos> entry : blocks.entrySet()) {
            key.add(entry.getValue());
            key.add(world.getBlockState(entry.getKey()));
        }
        if (key.equals(builtBlocks)) view.clearKeepingBlocks();
        else view.clear();
        builtBlocks = key;

        Set<BlockPos> outline = new HashSet<>(inside);
        outline.addAll(edge);
        outline.add(gate);
        view.centerOn(outline);
        for (Map.Entry<BlockPos, BlockPos> entry : blocks.entrySet()) {
            BlockPos pos = entry.getKey();
            view.addDraw(world, pos, 0, entry.getValue());
            if (pos.getY() > ground) continue;
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                boolean within = inside.contains(next.atY(site.rimY())) || border.contains(next.atY(ground));
                if (dir != Direction.UP && within && !blocks.containsKey(next)) view.addBuried(next);
            }
        }

        // What the mouse meets. The earth has no text, but lies in front of what is behind it.
        Set<BlockPos> earth = new LinkedHashSet<>(border);
        for (BlockPos feet : rimFeet) earth.add(feet.below());
        for (BlockPos piece : furniture) earth.add(piece.below());
        for (BlockPos top : earth) {
            view.addBox(top.getX(), lowest, top.getZ(), top.getX() + 1, ground + 1, top.getZ() + 1, 0, top, null, 0, false);
        }
        for (BlockPos post : edge) view.addBlockBox(post, 0, 1, null, null);
        for (BlockPos piece : furniture) view.addBlockBox(piece, 0, 1, blocks.get(piece), null);
        for (BlockPos door : doors) {
            view.addBlockBox(door, 0, blocks.containsKey(door.above()) ? 2 : 1, gate, null);
        }
        for (Cell cell : holes) {
            BlockPos floor = new BlockPos(cell.x(), ground - cell.depth(), cell.z());
            view.addBox(floor.getX(), lowest, floor.getZ(), floor.getX() + 1, floor.getY() + 1, floor.getZ() + 1,
                    0, floor, null, 0, false);
            if (!world.getFluidState(floor).isEmpty()) {
                view.addBox(floor.getX(), floor.getY(), floor.getZ(), floor.getX() + 1, floor.getY() + 0.88,
                        floor.getZ() + 1, WATER, floor, null, 0, true);
            }
            for (int y = ground; y > floor.getY(); y--) {
                BlockPos rung = floor.atY(y);
                BlockState state = world.getBlockState(rung);
                if (!(state.getBlock() instanceof LadderBlock)) continue;
                VoxelShape shape = state.getShape(world, rung);
                if (shape.isEmpty()) continue;
                AABB box = shape.bounds();
                view.addBox(rung.getX() + box.minX, y, rung.getZ() + box.minZ, rung.getX() + box.maxX, y + 1,
                        rung.getZ() + box.maxZ, 0, floor, null, 0, false);
            }
        }
        for (Worker worker : site.workers()) addWorker(world, worker);
        view.finish();
    }

    /** The server sent the pit and this game has all of it loaded too. */
    private static boolean inView(Snapshot site) {
        ClientLevel world = Minecraft.getInstance().level;
        if (!site.loaded() || world == null || !world.isLoaded(new BlockPos(site.gateX(), site.rimY(), site.gateZ()))) return false;
        for (Cell cell : site.pit()) {
            if (!world.isLoaded(new BlockPos(cell.x(), site.rimY(), cell.z()))) return false;
        }
        return true;
    }

    /** Queues a block unless it is air or already there (a floor keeps its own hover). */
    private static void put(ClientLevel world, Map<BlockPos, BlockPos> blocks, BlockPos pos, @Nullable BlockPos target) {
        if (!blocks.containsKey(pos) && !world.getBlockState(pos).isAir()) blocks.put(pos, target);
    }

    /** The villager itself, live, with its colour under it; a plain figure when it is not loaded here. */
    private void addWorker(ClientLevel world, Worker worker) {
        BlockPos target = feetOf(worker);
        int color = worker.druid() ? DRUID : HUNTER;
        List<Component> tip = viewTips.computeIfAbsent(target, at -> new ArrayList<>());
        tip.add(Component.literal(worker.name()));
        tip.add(Component.literal(roleName(worker)).withStyle(ChatFormatting.GRAY));
        Entity entity = world.getEntity(worker.entityId());
        if (entity instanceof NpcEntity && view.addEntity(worker.entityId(), entity.getType(), target, color)) return;
        double x = worker.x() + 0.5, y = worker.y(), z = worker.z() + 0.5;
        view.addBox(x - 0.25, y, z - 0.25, x + 0.25, y + 1.3, z + 0.25, color, target, null, 0, true);
        view.addBox(x - 0.22, y + 1.3, z - 0.22, x + 0.22, y + 1.8, z + 0.22, 0xFFBD8B72, target, null, 0, true);
        view.addShadowFootprint(x - 0.25, y, z - 0.25, x + 0.25, z + 0.25);
    }

    private static BlockPos feetOf(Worker worker) {
        return new BlockPos(worker.x(), worker.y(), worker.z());
    }

    /** Something placed in the yard rather than the fence or wall round it. */
    private static boolean isFurniture(BlockState state) {
        return isStation(state) || state.hasBlockEntity();
    }

    private static boolean isStation(BlockState state) {
        return state.getBlock() instanceof CraftingTableBlock || state.getBlock() instanceof FurnaceBlock
                || state.getBlock() instanceof GrindstoneBlock;
    }

    // =========================================================================
    // Wording
    // =========================================================================

    private static String blocks(int n) {
        return n == 1 ? Tr.s("screen.dynamicvillages.dig_site.one_block", "1 block")
                : Tr.s("screen.dynamicvillages.dig_site.blocks", "%s blocks", n);
    }

    private static String roleName(Worker worker) {
        return worker.druid() ? Tr.s("screen.dynamicvillages.dig_site.map.druid", "Druid")
                : Tr.s("screen.dynamicvillages.dig_site.map.hunter", "Delver");
    }

    private static List<Component> columnTip(Snapshot site, Cell cell, boolean pit) {
        String deep = blocks(cell.depth());
        if (!pit) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.other_hole",
                    "Another hole, %s deep\nNot part of the pit: nobody digs\nor fills it.", deep);
        }
        if (cell.x() == site.ladderX() && cell.z() == site.ladderZ()) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.ladder",
                    "Ladder, %s deep\nThe way in and out of the pit.", deep);
        }
        if (cell.depth() >= site.depthLimit()) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.at_limit",
                    "%s deep\nAs deep as the delvers may go.", deep);
        }
        return Tr.lines("screen.dynamicvillages.dig_site.map.pit", "%s deep", deep);
    }

    private static List<Component> stationTip(BlockState state) {
        return state.getBlock() instanceof GrindstoneBlock ? grindstoneTip() : workshopTip();
    }

    private static List<Component> workshopTip() {
        return Tr.lines("screen.dynamicvillages.dig_site.workshop.tip",
                "A crafting table and a furnace on the flat\nground inside the ring. The Delver\nmakes ladders, bricks and pots there.");
    }

    private static List<Component> grindstoneTip() {
        return Tr.lines("screen.dynamicvillages.dig_site.grindstone.tip",
                "A grindstone on the flat ground inside\nthe ring. The Delver crushes stone\ninto gravel, sand and flint there.\nThe Dig Site works without one.");
    }

    private static String statusLine(Snapshot site) {
        if (!site.valid()) return Tr.s("screen.dynamicvillages.dig_site.status.invalid", "Not working right now");
        if (site.druidHere()) return Tr.s("screen.dynamicvillages.dig_site.status.druid", "A druid is growing the pit back");
        if (site.loaded() && site.dugOut()) return Tr.s("screen.dynamicvillages.dig_site.status.dug_out", "Dug out: waiting for a druid");
        if (site.hunters() > 0) return Tr.s("screen.dynamicvillages.dig_site.status.working", "Being dug");
        return Tr.s("screen.dynamicvillages.dig_site.status.free", "No Delver here now");
    }

    private static int statusColor(Snapshot site) {
        if (!site.valid()) return StorageUi.DENIED;
        if (site.druidHere()) return DRUID;
        if (site.loaded() && site.dugOut()) return StorageUi.GOLD;
        return site.hunters() > 0 ? StorageUi.ACCENT : IDLE;
    }

    private static String resetLabel() { return Tr.s("screen.dynamicvillages.storage.reset_view", "Reset view"); }
    private static String mayorLabel() { return Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor"); }

    private static ItemStack stack(String id) {
        Identifier key = Identifier.tryParse(id);
        Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(key);
        return new ItemStack(item);
    }

    private static String shortCount(int count) {
        return count < 1000 ? Integer.toString(count) : String.format(Locale.ROOT, "%.1fk", count / 1000f);
    }

    /** Why the last change was refused, or that this player may only look. */
    private String shownMessage() {
        if (!menu.message().isEmpty() || menu.rights().mayChange()) return menu.message();
        return Tr.s("screen.dynamicvillages.dig_site.claim_look_only",
                "Look only: %s has not let you change this Dig Site.", menu.rights().ownerName());
    }

    private void setDepth(int depth) {
        if (!menu.rights().mayChange()) return;
        int next = DigSiteBook.clampDepth(depth);
        if (next == menu.snapshot().depthLimit()) return;
        menu.showDepthLimit(next);
        ClientPacketDistributor.sendToServer(new DigSiteRoomPayloads.SetDepth(menu.frameId(), next));
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private int viewLeft() { return leftPos + PAD + 1; }
    private int viewTop() { return topPos + HEADER_H + 1; }
    private int viewRight() { return sideLeft() - 7; }
    private int viewBottom() { return topPos + imageHeight - PAD - FOOTER_H - 1; }
    private int sideLeft() { return leftPos + imageWidth - PAD - SIDE_W; }
    private int sideTop() { return topPos + HEADER_H; }
    private int sideBottom() { return topPos + imageHeight - PAD; }
    private int contentX() { return sideLeft() + 6; }
    private int fullWidth() { return SIDE_W - 12; }
    private int tabY() { return sideTop() + 6 + CARD_H + 6; }
    private int bandTop() { return tabY() + TAB_H + 6; }
    private int bandBottom() { return sideBottom() - (shownMessage().isEmpty() ? 6 : 28); }
    private int bandHeight() { return bandBottom() - bandTop(); }
    private int scrollMax() { return Math.max(0, contentHeight - bandHeight()); }
    private int bandWidth() { return fullWidth() - (scrollMax() > 0 ? BAR_W + 4 : 0); }
    private int barX() { return contentX() + fullWidth() - BAR_W; }

    // =========================================================================
    // Drawing
    // =========================================================================

    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        // 26.3 asks for the background before extractRenderState, so what the drawing below reads or fills is
        // made ready here: a new snapshot's view, and an empty list for this frame's buttons and hover texts
        // (cleared any later, they would be gone before a hover or a click reads them).
        if (menu.version() != seenVersion) {
            seenVersion = menu.version();
            buildSite();
        }
        hits.clear();
        int x = leftPos, y = topPos;
        graphics.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, StorageUi.OUTER);
        graphics.fill(x, y, x + imageWidth, y + imageHeight, StorageUi.PANEL);
        graphics.fakeItem(new ItemStack(ModItems.DIG_SITE.get()), x + PAD, y + 6);
        LegacyGui.text(graphics, font, title, x + PAD + 20, y + 10, StorageUi.TEXT, false);
        int resetX = leftPos + imageWidth - PAD - headerWidth(resetLabel());
        headerButton(graphics, resetX, Items.COMPASS, resetLabel(), view::resetCamera, mouseX, mouseY);
        if (menu.mayorId() >= 0) {
            headerButton(graphics, resetX - 6 - headerWidth(mayorLabel()), Items.WRITABLE_BOOK, mayorLabel(),
                    this::backToMayor, mouseX, mouseY);
        }

        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.render(graphics, font);
        if (!pitShown) {
            // Opened from the Mayor the server may have the site loaded and this game not.
            String note = inView(menu.snapshot())
                    ? Tr.s("screen.dynamicvillages.dig_site.no_pit", "No pit to show.")
                    : Tr.s("screen.dynamicvillages.dig_site.not_loaded", "Too far away to see the pit.");
            LegacyGui.centeredText(graphics, font, trim(note, viewRight() - viewLeft() - 8), (viewLeft() + viewRight()) / 2,
                    (viewTop() + viewBottom()) / 2 - 4, StorageUi.MUTED);
        }
        renderKey(graphics);

        graphics.fill(sideLeft(), sideTop(), sideLeft() + SIDE_W, sideBottom(), StorageUi.PANEL_DARK);
        renderSidePanel(graphics, mouseX, mouseY);
    }

    private void headerButton(GuiGraphicsExtractor graphics, int x, Item icon, String label, Runnable action, int mouseX, int mouseY) {
        int y = topPos + 4, width = headerWidth(label);
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 20);
        graphics.fill(x, y, x + width, y + 20, hover ? StorageUi.BUTTON_HOVER_BORDER : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 19, hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        int content = x + (width - 20 - font.width(label)) / 2;
        graphics.fakeItem(new ItemStack(icon), content, y + 2);
        LegacyGui.text(graphics, font, label, content + 20, y + 6, StorageUi.TEXT, false);
        hit(x, y, width, 20, action, List.of());
    }

    private int headerWidth(String label) { return 26 + font.width(label); }

    /** Back to the Mayor's page of this Dig Site. */
    private void backToMayor() {
        MayorStatsScreen.returnToBuilding(menu.mayorId(), menu.frameId());
        ClientPacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(menu.mayorId()));
    }

    /** Whose colour is whose under the view, with the camera controls when there is room. */
    private void renderKey(GuiGraphicsExtractor graphics) {
        int x = viewLeft(), y = viewBottom() + 5;
        x = keyEntry(graphics, x, y, HUNTER, Tr.s("screen.dynamicvillages.dig_site.map.hunter", "Delver"));
        x = keyEntry(graphics, x, y, DRUID, Tr.s("screen.dynamicvillages.dig_site.map.druid", "Druid"));
        String hint = Tr.s("screen.dynamicvillages.storage.view_hint", "Drag: rotate \u2022 Right-drag: pan \u2022 Scroll: zoom");
        if (x + 8 + font.width(hint) <= viewRight()) {
            LegacyGui.text(graphics, font, hint, viewRight() - font.width(hint), y, StorageUi.MUTED, false);
        }
    }

    private int keyEntry(GuiGraphicsExtractor graphics, int x, int y, int color, String label) {
        if (x + 11 + font.width(label) > viewRight()) return x;
        graphics.fill(x, y, x + 8, y + 8, color);
        LegacyGui.text(graphics, font, label, x + 11, y, StorageUi.MUTED, false);
        return x + 11 + font.width(label) + 10;
    }

    /** A clickable or hoverable area, cut to the part of the scrolling band on screen. */
    private void hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip));
    }

    private void renderSidePanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Snapshot site = menu.snapshot();
        int x = contentX(), y = sideTop() + 6, width = fullWidth();
        StorageUi.row(graphics, x, y, width, CARD_H, false, false);
        graphics.fill(x + 1, y + 1, x + 3, y + CARD_H - 1, statusColor(site));
        graphics.fakeItem(new ItemStack(Items.BRUSH), x + 8, y + 12);
        LegacyGui.text(graphics, font, trim(statusLine(site), width - 36), x + 30, y + 6,
                site.valid() ? StorageUi.TEXT : StorageUi.DENIED, false);
        LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.dig_site.places", "Delvers: %1$s of %2$s",
                site.hunters(), site.places()), width - 36), x + 30, y + 17, StorageUi.MUTED, false);
        if (site.loaded()) {
            LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.dig_site.size", "%1$s tiles, %2$s deep",
                    site.pit().size(), blocks(site.deepest())), width - 36), x + 30, y + 28, StorageUi.MUTED, false);
        }
        hit(x, y, width, CARD_H, null, Tr.lines("screen.dynamicvillages.dig_site.card.tip",
                "One Delver for every 16 tiles of pit.\nThey brush the earth and cut the stone.\nWhen nothing is left to dig, a druid\ngrows the pit back up to the dig line."));

        // The last tab has the longest name.
        int small = 58;
        tabButton(graphics, 0, x, small, Tr.s("screen.dynamicvillages.dig_site.tab.site", "Site"), mouseX, mouseY);
        tabButton(graphics, 1, x + small + 2, small, Tr.s("screen.dynamicvillages.dig_site.tab.finds", "Finds"), mouseX, mouseY);
        tabButton(graphics, 2, x + 2 * (small + 2), width - 2 * (small + 2),
                Tr.s("screen.dynamicvillages.dig_site.tab.collection", "Collection"), mouseX, mouseY);

        scroll = Mth.clamp(scroll, 0, scrollMax());
        int bandTop = bandTop(), bandBottom = bandBottom();
        int hoverY = mouseY >= bandTop && mouseY < bandBottom ? mouseY : Integer.MIN_VALUE / 2;
        int top = bandTop - scroll;
        hitTop = bandTop;
        hitBottom = bandBottom;
        graphics.enableScissor(sideLeft(), bandTop, sideLeft() + SIDE_W, bandBottom);
        int end;
        try {
            end = tab == 0 ? renderSite(graphics, site, x, top, bandWidth(), mouseX, hoverY)
                    : tab == 1 ? renderFinds(graphics, site, x, top, bandWidth(), mouseX, hoverY)
                    : renderCollection(graphics, site, x, top, bandWidth(), mouseX, hoverY);
        } finally {
            graphics.disableScissor();
            hitTop = Integer.MIN_VALUE;
            hitBottom = Integer.MAX_VALUE;
        }
        contentHeight = end - top;
        if (scrollMax() > 0) {
            StorageUi.scrollbar(graphics, barX(), bandTop, bandHeight(), Math.min(scroll, scrollMax()), scrollMax(), bandHeight());
        }
        if (!shownMessage().isEmpty()) {
            drawNote(graphics, shownMessage(), x, bandBottom + 4, width, StorageUi.DENIED, sideBottom() - 2);
        }
    }

    private void tabButton(GuiGraphicsExtractor graphics, int index, int x, int width, String label, int mouseX, int mouseY) {
        boolean hover = tab != index && StorageUi.inside(mouseX, mouseY, x, tabY(), width, TAB_H);
        StorageUi.segment(graphics, font, x, tabY(), width, TAB_H, trim(label, width - 4), tab == index, hover);
        hit(x, tabY(), width, TAB_H, () -> {
            if (tab != index) scroll = 0;
            tab = index;
        }, List.of());
    }

    /** The depth to dig to, the workshop, and who is at the site. */
    private int renderSite(GuiGraphicsExtractor graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY) {
        if (!site.valid()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.note.invalid",
                    "Something about the pit or the fence round it has changed. Check that the ring is closed and nothing blocks the entrance."),
                    x, y, width, StorageUi.MUTED, Integer.MAX_VALUE) + 6;
        }

        int depth = site.depthLimit();
        List<Component> depthTip = Tr.lines("screen.dynamicvillages.dig_site.depth.tip",
                "The deepest the Delvers dig, from %1$s\nto %2$s blocks below the rim. Use it to stop\nshort of caves or stone you want to keep.\nA pit already deeper is not filled in.",
                RelicHunterBalance.MIN_DEPTH, site.fullLimit());
        StorageUi.row(graphics, x, y, width, DEPTH_H, false, false);
        hit(x, y, width, DEPTH_H, null, depthTip);
        int plusX = x + width - 6 - STEP, valueW = 54, minusX = plusX - valueW - STEP;
        LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.dig_site.depth", "Dig down to"), minusX - x - 10),
                x + 6, y + 8, StorageUi.TEXT, false);
        stepButton(graphics, minusX, y + 4, "-", depth > RelicHunterBalance.MIN_DEPTH, () -> setDepth(depth - 1),
                depthTip, mouseX, mouseY);
        String value = trim(blocks(depth), valueW - 4);
        LegacyGui.text(graphics, font, value, minusX + STEP + (valueW - font.width(value) + 1) / 2, y + 8, StorageUi.TEXT, false);
        stepButton(graphics, plusX, y + 4, "+", depth < site.fullLimit(), () -> setDepth(depth + 1),
                depthTip, mouseX, mouseY);
        LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.dig_site.grown_back", "Druids refill it to %s deep",
                blocks(site.digLine())), width - 12), x + 6, y + 25, StorageUi.MUTED, false);
        y += DEPTH_H + 3;

        y = infoCard(graphics, x, y, width, Items.CRAFTING_TABLE,
                Tr.s("screen.dynamicvillages.dig_site.workshop", "Workshop"),
                site.workshop() ? Tr.s("screen.dynamicvillages.dig_site.workshop.yes", "Table and furnace ready")
                        : Tr.s("screen.dynamicvillages.dig_site.workshop.no", "Needs a table and a furnace"),
                site.workshop() ? StorageUi.MUTED : StorageUi.GOLD, workshopTip(), mouseX, mouseY);
        y = infoCard(graphics, x, y, width, Items.GRINDSTONE,
                Tr.s("screen.dynamicvillages.dig_site.grindstone", "Grindstone"),
                site.grindstone() ? Tr.s("screen.dynamicvillages.dig_site.grindstone.yes", "Grinds spare stone")
                        : Tr.s("screen.dynamicvillages.dig_site.grindstone.no", "None, not needed"),
                StorageUi.MUTED, grindstoneTip(), mouseX, mouseY);

        if (!site.loaded()) return y;
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.here", "Here now"), x, y + 8, List.of());
        if (site.workers().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.here.none", "Nobody."), x, y, width,
                    StorageUi.MUTED, Integer.MAX_VALUE);
        }
        for (Worker worker : site.workers()) {
            String role = roleName(worker);
            graphics.fill(x, y, x + 8, y + 8, worker.druid() ? DRUID : HUNTER);
            LegacyGui.text(graphics, font, trim(worker.name(), width - 22 - font.width(role)), x + 13, y, StorageUi.TEXT, false);
            LegacyGui.text(graphics, font, role, x + width - font.width(role), y, StorageUi.MUTED, false);
            y += LINE + 2;
        }
        return y;
    }

    private void stepButton(GuiGraphicsExtractor graphics, int x, int y, String label, boolean enabled, Runnable action,
                            List<Component> tooltip, int mouseX, int mouseY) {
        boolean on = enabled && menu.rights().mayChange();
        StorageUi.button(graphics, font, x, y, STEP, STEP, label, StorageUi.inside(mouseX, mouseY, x, y, STEP, STEP), on);
        hit(x, y, STEP, STEP, on ? action : null, tooltip);
    }

    /** A row with an item, a name and one line under it. */
    private int infoCard(GuiGraphicsExtractor graphics, int x, int y, int width, Item icon, String name, String detail,
                         int detailColor, List<Component> tooltip, int mouseX, int mouseY) {
        StorageUi.row(graphics, x, y, width, INFO_H, false, StorageUi.inside(mouseX, mouseY, x, y, width, INFO_H));
        graphics.fakeItem(new ItemStack(icon), x + 5, y + 5);
        LegacyGui.text(graphics, font, trim(name, width - 32), x + 27, y + 4, StorageUi.TEXT, false);
        LegacyGui.text(graphics, font, trim(detail, width - 32), x + 27, y + 15, detailColor, false);
        hit(x, y, width, INFO_H, null, tooltip);
        return y + INFO_H + 3;
    }

    /** Today's and yesterday's finds as slots, then the rare ones with who found them. */
    private int renderFinds(GuiGraphicsExtractor graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY) {
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.today", "Today"), x, y,
                Tr.lines("screen.dynamicvillages.dig_site.today.tip",
                        "Everything the Delvers found here\ntoday. Finds go to the village's storage."));
        y = slots(graphics, site.today(), Tr.s("screen.dynamicvillages.dig_site.today.none", "Nothing yet."), x, y, width, mouseX, mouseY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.yesterday", "Yesterday"), x, y,
                Tr.lines("screen.dynamicvillages.dig_site.yesterday.tip", "Everything found here the day before."));
        y = slots(graphics, site.yesterday(), Tr.s("screen.dynamicvillages.dig_site.yesterday.none", "Nothing found."), x, y, width, mouseX, mouseY);

        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.rare", "Rare finds"), x, y,
                Tr.lines("screen.dynamicvillages.dig_site.rare.tip",
                        "The last %s rare finds at this site:\nmusic discs, emeralds and diamonds.", DigSiteBook.RARE_KEPT));
        if (site.rare().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.rare.none", "None yet. Keep digging!"),
                    x, y, width, StorageUi.MUTED, Integer.MAX_VALUE);
        }
        for (DigSiteBook.Rare rare : site.rare()) {
            ItemStack stack = stack(rare.item());
            StorageUi.row(graphics, x, y, width, INFO_H, false, StorageUi.inside(mouseX, mouseY, x, y, width, INFO_H));
            graphics.fakeItem(stack, x + 5, y + 5);
            LegacyGui.text(graphics, font, trim(stack.getHoverName().getString(), width - 32), x + 27, y + 4, StorageUi.TEXT, false);
            LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.dig_site.rare.by", "%1$s, %2$s", rare.who(),
                    when(site.day() - rare.day())), width - 32), x + 27, y + 15, StorageUi.MUTED, false);
            hit(x, y, width, INFO_H, null, nameLines(stack));
            y += INFO_H + 2;
        }
        return y - 2;
    }

    /** How much of the collection the village has, then its three groups. */
    private int renderCollection(GuiGraphicsExtractor graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY) {
        Map<String, DigSiteBook.First> found = new HashMap<>();
        for (DigSiteBook.First first : site.collection()) found.put(first.item(), first);
        List<Item> sherds = RelicFinds.sherds(), discs = RelicFinds.discs(), treasures = RelicFinds.treasures();
        int all = sherds.size() + discs.size() + treasures.size();
        int have = Math.min(all, found.size());

        StorageUi.row(graphics, x, y, width, INFO_H, false, false);
        String share = Tr.s("screen.dynamicvillages.dig_site.collection.share", "%1$s of %2$s", have, all);
        LegacyGui.text(graphics, font, trim(have >= all ? Tr.s("screen.dynamicvillages.dig_site.collection.done", "Complete!")
                : Tr.s("screen.dynamicvillages.dig_site.collection.found", "Found so far"), width - 20 - font.width(share)),
                x + 6, y + 5, have >= all ? StorageUi.GOLD : StorageUi.TEXT, false);
        LegacyGui.text(graphics, font, share, x + width - 6 - font.width(share), y + 5, StorageUi.MUTED, false);
        int barWidth = width - 12;
        graphics.fill(x + 6, y + 18, x + 6 + barWidth, y + 22, StorageUi.PANEL_DARK);
        graphics.fill(x + 6, y + 18, x + 6 + barWidth * have / Math.max(1, all), y + 22,
                have >= all ? StorageUi.GOLD : StorageUi.ACCENT);
        hit(x, y, width, INFO_H, null, Tr.lines("screen.dynamicvillages.dig_site.collection.tip",
                "Everything special the village's Delvers\nhave ever found, at any Dig Site. A piece\nstays here when the item is used or lost."));
        y += INFO_H + 7;

        y = collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.sherds", "Pottery sherds"),
                sherds, x, y, width, mouseX, mouseY);
        y = collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.discs", "Music discs"),
                discs, x, y, width, mouseX, mouseY);
        return collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.treasures", "Treasures"),
                treasures, x, y, width, mouseX, mouseY) - 6;
    }

    /** One group: its name, how many of it are found, and a slot for each piece, dimmed until found. */
    private int collectionGroup(GuiGraphicsExtractor graphics, Snapshot site, Map<String, DigSiteBook.First> found, String label,
                                List<Item> items, int x, int y, int width, int mouseX, int mouseY) {
        int have = 0;
        for (Item item : items) if (found.containsKey(id(item))) have++;
        String share = have + "/" + items.size();
        LegacyGui.text(graphics, font, share, x + width - font.width(share), y, StorageUi.MUTED, false);
        y = heading(graphics, trim(label, width - 8 - font.width(share)), x, y, List.of());
        int columns = Math.max(1, (width + 1) / (SLOT + 1));
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = new ItemStack(items.get(i));
            DigSiteBook.First first = found.get(id(items.get(i)));
            int sx = x + i % columns * (SLOT + 1), sy = y + i / columns * (SLOT + 1);
            StorageUi.row(graphics, sx, sy, SLOT, SLOT, false, StorageUi.inside(mouseX, mouseY, sx, sy, SLOT, SLOT));
            graphics.fakeItem(stack, sx + 2, sy + 2);
            List<Component> tip = nameLines(stack);
            if (first == null) {
                // Drawn after the item, so it lies over it.
                graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, MISSING);
                tip.add(Tr.c("screen.dynamicvillages.dig_site.collection.missing", "Not found yet").withStyle(ChatFormatting.DARK_GRAY));
                if (items.get(i) == Items.AMETHYST_SHARD) {
                    tip.add(Tr.c("screen.dynamicvillages.dig_site.collection.in_stone", "Only turns up in stone").withStyle(ChatFormatting.DARK_GRAY));
                }
            } else {
                if (first.count() > 1) graphics.itemDecorations(font, stack, sx + 2, sy + 2, shortCount(first.count()));
                String when = when(site.day() - first.day());
                tip.add((first.who().isEmpty()
                        ? Tr.c("screen.dynamicvillages.dig_site.collection.first_day", "First found: %s", when)
                        : Tr.c("screen.dynamicvillages.dig_site.collection.first", "First found: %1$s, %2$s", first.who(), when))
                        .withStyle(ChatFormatting.GRAY));
                tip.add(Tr.c("screen.dynamicvillages.dig_site.found", "Found: %s", first.count()).withStyle(ChatFormatting.GRAY));
            }
            hit(sx, sy, SLOT, SLOT, null, tip);
        }
        int rows = (items.size() + columns - 1) / columns;
        return y + rows * (SLOT + 1) + 6;
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** An item's name, and a disc's song under it: every disc is called "Music Disc". */
    private static List<Component> nameLines(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        ClientLevel world = Minecraft.getInstance().level;
        Component song = world == null ? null : RelicFinds.song(stack, world.registryAccess());
        if (song != null) lines.add(song.copy().withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private static String when(long ago) {
        return ago <= 0 ? Tr.s("screen.dynamicvillages.dig_site.when.today", "today")
                : ago == 1 ? Tr.s("screen.dynamicvillages.dig_site.when.yesterday", "yesterday")
                : Tr.s("screen.dynamicvillages.dig_site.when.days", "%s days ago", ago);
    }

    /** Finds as inventory slots, most first; the name and full count on hover. */
    private int slots(GuiGraphicsExtractor graphics, List<Count> counts, String none, int x, int y, int width, int mouseX, int mouseY) {
        if (counts.isEmpty()) return drawNote(graphics, none, x, y, width, StorageUi.MUTED, Integer.MAX_VALUE) + 7;
        int columns = Math.max(1, (width + 1) / (SLOT + 1));
        for (int i = 0; i < counts.size(); i++) {
            Count count = counts.get(i);
            ItemStack stack = stack(count.item());
            int sx = x + i % columns * (SLOT + 1), sy = y + i / columns * (SLOT + 1);
            StorageUi.row(graphics, sx, sy, SLOT, SLOT, false, StorageUi.inside(mouseX, mouseY, sx, sy, SLOT, SLOT));
            graphics.fakeItem(stack, sx + 2, sy + 2);
            if (count.count() > 1) graphics.itemDecorations(font, stack, sx + 2, sy + 2, shortCount(count.count()));
            List<Component> tip = nameLines(stack);
            tip.add(Tr.c("screen.dynamicvillages.dig_site.found", "Found: %s", count.count()).withStyle(ChatFormatting.GRAY));
            hit(sx, sy, SLOT, SLOT, null, tip);
        }
        int rows = (counts.size() + columns - 1) / columns;
        return y + rows * (SLOT + 1) + 6;
    }

    private int heading(GuiGraphicsExtractor graphics, String label, int x, int y, List<Component> tooltip) {
        LegacyGui.text(graphics, font, label, x, y, StorageUi.GOLD, false);
        if (!tooltip.isEmpty()) hit(x, y - 1, font.width(label), 10, null, tooltip);
        return y + 12;
    }

    private int drawNote(GuiGraphicsExtractor graphics, String note, int x, int y, int width, int color, int bottom) {
        for (FormattedCharSequence line : font.split(Component.literal(note), width)) {
            if (y + font.lineHeight > bottom) break;
            LegacyGui.text(graphics, font, line, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    private String trim(String value, int width) {
        return StorageUi.trim(font, value, width);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The background, drawn just before this, built the view and this frame's hits. The hover is read after
        // this pass, when the view is painted.
        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.setHovered(view.isDragging() || draggingBar ? null : view.pick(mouseX, mouseY));
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (view.isDragging() || draggingBar) return;
        Hit hit = hitAt(mouseX, mouseY);
        List<Component> lines = hit != null ? hit.tooltip()
                : view.hovered() == null ? List.of() : viewTips.getOrDefault(view.hovered(), List.of());
        if (!lines.isEmpty()) graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    /** The topmost area under the mouse: a button lies over the row it stands on. */
    @Nullable private Hit hitAt(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (StorageUi.inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) return hit;
        }
        return null;
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Everything is drawn in screen coordinates by extractBackground.
    }

    // =========================================================================
    // Input
    // =========================================================================

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = LegacyGui.button(event);
        if (button == 0) {
            Hit hit = hitAt(mouseX, mouseY);
            if (hit != null && hit.action() != null) {
                hit.action().run();
                return true;
            }
            if (scrollMax() > 0 && StorageUi.inside(mouseX, mouseY, barX() - 2, bandTop(), BAR_W + 4, bandHeight())) {
                draggingBar = true;
                scrollToMouse(mouseY);
                return true;
            }
        }
        if (view.beginDrag(mouseX, mouseY, button)) return true;
        return super.mouseClicked(event, doubleClick);
    }

    /** Puts the middle of the scrollbar's thumb at the mouse. */
    private void scrollToMouse(double mouseY) {
        int thumb = Math.min(bandHeight(), Math.max(18, bandHeight() * bandHeight() / Math.max(1, contentHeight)));
        double share = (mouseY - bandTop() - thumb / 2.0) / Math.max(1, bandHeight() - thumb);
        scroll = Mth.clamp((int) Math.round(share * scrollMax()), 0, scrollMax());
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = LegacyGui.button(event);
        if (draggingBar) {
            scrollToMouse(mouseY);
            return true;
        }
        if (view.drag(button, dragX, dragY)) return true;
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = LegacyGui.button(event);
        if (button == 0) draggingBar = false;
        view.endDrag(button);
        return super.mouseReleased(event);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (view.zoomAt(mouseX, mouseY, scrollY)) return true;
        if (scrollMax() > 0 && StorageUi.inside(mouseX, mouseY, sideLeft(), bandTop(), SIDE_W, bandHeight())) {
            scroll = Mth.clamp(scroll + (scrollY < 0 ? SCROLL_STEP : -SCROLL_STEP), 0, scrollMax());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
