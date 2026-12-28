package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ThoughtBubbleRenderer;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.ui.WorkRoomMenu;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.brain.WorkReason;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The window of a room villagers work in, from its token or through the Mayor: a cutaway of the room as it stands with
 * its workers in it, orange tiles where one stands to work and green ones where somebody works now, and red blocks that
 * are of no use; beside it a panel with tabs. What they make now and next hangs on the wall as order slips. The Kitchen
 * ({@link KitchenRoomScreen}), the Forge ({@link ForgeRoomScreen}), the School ({@link SchoolRoomScreen}), the
 * Library ({@link LibraryRoomScreen}) and the Merchant Stall ({@link StallRoomScreen}) fill in what is theirs; how it is drawn is {@link WorkRoomLook}'s.
 *
 * <p>The room is drawn as in the Tavern's window ({@link TavernRoomScreen}).
 */
abstract class WorkRoomScreen<M extends AbstractContainerMenu & WorkRoomMenu> extends AbstractContainerScreen<M> {
    /** {@code RAIL_H}: the strip of wall under the header that the order slips hang on. */
    private static final int PAD = 8, HEAD_H = 26, RAIL_H = 33, BUTTON_H = 18, SIDE_W = 192, TAB_H = 22, SHUT_TAB_W = 32, TAB_GAP = 4, STATUS_H = 55;
    private static final int ROW_H = 14, PIECE_H = 19, BAR_W = 4, SCROLL_STEP = 14, REBUILD_TICKS = 20;
    static final int LINE = 10;
    /** A worker's picture: its size, how big the worker is in it and how far down, so that head and shoulders show. */
    private static final int FACE_W = 32, FACE_H = 42, FACE_SCALE = 34;
    private static final float FACE_DOWN = 0.55F;

    /** Where somebody stands to work: free, and taken now. */
    static final int SPOT = 0xFFE08A3C, USED = StorageUi.ACCENT;
    static final int BAD = 0xFFC7342B;

    private static final float[] HOVER_TINT = {1f, 0.95f, 0.8f};
    private static final float[] LIT_TINT = {1f, 0.86f, 0.4f};
    private static final float[] DIM_TINT = {0.4f, 0.4f, 0.4f};
    private static final float[] STUCK_TINT = {1f, 0.5f, 0.45f};
    private static final float[] STUCK_HOVER_TINT = {1f, 0.68f, 0.6f};

    /** A tab: its picture, its name and a number on it, or null. */
    record Tab(Item icon, String label, @Nullable String mark) {}

    /** A block somebody works at, and the tile that is done from; null when there is none. */
    record Place(BlockPos pos, @Nullable BlockPos stand) {}

    /** The room as it is drawn; {@code useless}: blocks that are red, nobody can or should work at them. */
    record Model(List<BlockPos> floor, List<Place> places, Set<BlockPos> useless) {}

    /**
     * Something a worker makes, or is to make. {@code aside}: only on the way to something else, so it gets no slip of its own before it is made.
     * {@code share}: how much of it is done; {@code mark}: what stands in the corner of its picture, else how many.
     */
    record Work(Item item, int count, boolean now, boolean ordered, boolean aside, List<Component> words, double share, @Nullable String mark) {
        Work(Item item, int count, boolean now, boolean ordered, boolean aside, List<Component> words) {
            this(item, count, now, ordered, aside, words, 1, null);
        }
        @Nullable String corner() { return mark != null ? mark : count > 1 ? DishView.count(count) : null; }
    }

    /** One worker: what it does now in words, with their colour, and what it makes. */
    record Worker(int entityId, String name, int level, boolean inside, String doing, int ink, List<Component> words, List<Work> list) {}

    /** An order slip on the wall. {@code top}: the colour of the line along its top, drawn for {@code share} of it; 0 for none. {@code past}: over and done with, so it is faded. */
    record Slip(ItemStack stack, @Nullable String count, int top, double share, boolean ordered, boolean past, List<Component> words, Collection<BlockPos> lights) {
        Slip(ItemStack stack, @Nullable String count, int top, double share, boolean ordered, List<Component> words, Collection<BlockPos> lights) {
            this(stack, count, top, share, ordered, false, words, lights);
        }
    }

    /** What a colour in the room means. */
    record Key(int color, String label) {}

    /** {@code broken}: something that stops the work, not something that would help. */
    record Tip(boolean broken, Item icon, String title, String how, Collection<BlockPos> lights) {}

    /** A clickable or hoverable area of the last frame; {@code lights}: what it lights up in the room. */
    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                       Collection<BlockPos> lights) {}

    private final RoomSchematicView view = new RoomSchematicView(new RoomSchematicView.Styler() {
        @Override public float[] tint(BlockPos target, boolean hovered) {
            if (!lit.isEmpty()) return lit.contains(target) ? LIT_TINT : DIM_TINT;
            if (useless.contains(target)) return hovered ? STUCK_HOVER_TINT : STUCK_TINT;
            return hovered ? HOVER_TINT : RoomSchematicView.NO_TINT;
        }
        @Override public int boxColor(BlockPos target, int base, boolean hovered) {
            if (!lit.isEmpty() && !lit.contains(target)) return dim(base);
            return hovered || !lit.isEmpty() ? RoomSchematicView.lighten(base) : base;
        }
    });

    private final List<Hit> hits = new ArrayList<>();
    /** What hovering a target in the room says. */
    private final Map<BlockPos, List<Component>> viewTips = new HashMap<>();
    private Set<BlockPos> lit = Set.of();
    /** Blocks nobody can or should work at. */
    private Set<BlockPos> useless = Set.of();
    /** Floor levels of a room with an upstairs, as {min y, max y}. */
    private final List<int[]> storeys = new ArrayList<>();
    /** Index into {@link #storeys}, or -1 for every floor at once. */
    private int storey = -1;
    /** Everything the last build read from the world: equal keys draw the same blocks. */
    @Nullable private List<Object> builtBlocks;
    private int seenVersion, ticks;
    private int tab, scroll, contentHeight;
    private int hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;
    private boolean draggingBar, roomShown;

    WorkRoomScreen(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 600;
        imageHeight = 350;
        seenVersion = menu.version();
    }

    // =========================================================================
    // What each room fills in
    // =========================================================================

    /** The room's token, in the header. */
    abstract Item token();
    /** The token of the job, for a worker who can't be drawn now. */
    abstract Item jobToken();
    abstract void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH);
    /** What the orange tiles are, in the key under the room. */
    abstract String placeName();
    abstract Model model();
    /** The blocks somebody works at now. */
    abstract Set<BlockPos> used();
    abstract List<Worker> workers();
    /** Slips that hang behind the workers' own. */
    abstract List<Slip> moreSlips(boolean anyWork);
    abstract String noSlips();
    /** Gives every block, tile and worker of the room its hover text, with {@link #tip}. */
    abstract void describe(@Nullable ClientLevel world);
    abstract List<Tip> tips();
    /** The colours explained under the room. */
    List<Key> keys() {
        return List.of(new Key(SPOT, placeName()), new Key(USED, Tr.s("screen.dynamicvillages.kitchen.key.used", "In use")));
    }
    /** Tiles marked besides those to work from, with their colour. */
    Map<BlockPos, Integer> morePads() { return Map.of(); }
    /** Who else belongs in the room, by entity number, with the hover text. */
    Map<Integer, List<Component>> others() { return Map.of(); }
    /** Walls and a door round it; a stall in the open has neither. */
    boolean walled() { return true; }
    /** Draws what stands beside a place that is not {@link #walled}; {@code drawn}: the cells that are drawn already. */
    void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {}
    /** What hovering the block the menu calls its door says. */
    List<Component> doorWords() { return Tr.lines("screen.dynamicvillages.room.door", "Door"); }
    /** The four tabs, in order. */
    abstract List<Tab> tabs(List<Tip> tips);
    /** The words and bars of the card on top, the same on every tab. */
    abstract void renderStatus(GuiGraphics graphics, int x, int y, int width);
    /** The page of a tab; returns where it ends. {@code hoverY}: the mouse, far away while it is not over the page. */
    abstract int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY);

    // =========================================================================
    // Room model
    // =========================================================================

    @Override protected void init() {
        imageWidth = Math.min(600, width - 16);
        imageHeight = Math.min(350, height - 16);
        super.init();
        buildRoom();
    }

    /** A stove just put down shows within a second, before the server's next look. */
    @Override protected void containerTick() {
        super.containerTick();
        if (++ticks % REBUILD_TICKS == 0) buildRoom();
    }

    private void buildRoom() {
        Model room = model();
        ClientLevel world = Minecraft.getInstance().level;
        ClientLevel source = world != null && world.isLoaded(menu.doorPos()) ? world : null;
        findStoreys(room);
        List<Object> key = blockKey(source, room);
        if (key.equals(builtBlocks)) view.clearKeepingBlocks();
        else view.clear();
        builtBlocks = key;
        viewTips.clear();
        useless = room.useless();

        List<BlockPos> tiles = withoutTops(shown(room.floor()));
        roomShown = !tiles.isEmpty();
        if (!roomShown) {
            view.finish();
            return;
        }

        // Every piece of furniture, and what hovering it stands for (null: nothing special).
        Map<BlockPos, BlockPos> pieces = new LinkedHashMap<>();
        for (Place place : room.places()) if (shown(place.pos())) pieces.put(place.pos(), place.pos());
        for (BlockPos pos : shown(useless)) pieces.put(pos, pos);
        if (source != null) for (BlockPos pos : otherFurniture(source, tiles, pieces.keySet())) pieces.putIfAbsent(pos, null);

        Set<BlockPos> objects = pieces.keySet();
        List<BlockPos> doors = walled() && shown(menu.doorPos()) ? RoomSchematicView.doorCells(source, menu.doorPos()) : List.of();
        Set<BlockPos> floor = RoomSchematicView.fillFloor(tiles, objects);
        Set<BlockPos> inside = new HashSet<>(floor);
        inside.addAll(objects);
        inside.addAll(doors);
        view.centerOn(inside);
        view.addShell(source, floor, inside, doors, menu.doorPos(), "D", walled());
        if (source != null) {
            addOutside(view, source, inside);
            // Carpets and other flat coverings lie in the cells villagers stand in.
            for (BlockPos tile : RanchRoomScreen.coverings(source, floor)) {
                if (!objects.contains(tile)) view.addDraw(source, tile, 0, null);
            }
        }
        pieces.forEach((pos, target) -> addPiece(source, pos, target, objects));

        // Taken spots first: a tile two blocks share is drawn once.
        Set<BlockPos> padded = new HashSet<>();
        Set<BlockPos> used = used();
        for (Place place : room.places()) if (used.contains(place.pos())) addStand(source, place, USED, padded);
        for (Place place : room.places()) if (!useless.contains(place.pos())) addStand(source, place, SPOT, padded);
        morePads().forEach((tile, color) -> {
            if (shown(tile)) addPad(source, tile, color, 0.14, padded);
        });
        if (world != null) for (Worker worker : workers()) if (worker.inside()) addWorker(world, worker.entityId());
        if (world != null) for (int entityId : others().keySet()) addWorker(world, entityId);
        view.finish();
        describe(source);
    }

    private void addStand(@Nullable ClientLevel world, Place place, int color, Set<BlockPos> padded) {
        if (place.stand() != null && shown(place.stand())) addPad(world, place.stand(), color, 0.14, padded);
    }

    /** The block itself with what stands on it, or a plain box when the world does not have it. */
    private void addPiece(@Nullable ClientLevel world, BlockPos pos, @Nullable BlockPos target, Set<BlockPos> pieces) {
        if (world != null && view.addDraw(world, pos, 0, target)) {
            view.addBlockBox(pos, 0, 1, target, null);
            BlockPos up = pos.above();
            // A torch on the wall behind would hang in the air: that wall is cut away.
            if (!pieces.contains(up) && isLow(world, up) && !(world.getBlockState(up).getBlock() instanceof WallTorchBlock)) view.addDraw(world, up, 0, target);
            return;
        }
        view.addBox(pos.getX() + 0.1, pos.getY(), pos.getZ() + 0.1, pos.getX() + 0.9, pos.getY() + 0.7, pos.getZ() + 0.9,
                RoomSchematicView.WALL, target, null, 0, true);
    }

    private void addPad(@Nullable ClientLevel world, BlockPos tile, int color, double inset, Set<BlockPos> padded) {
        if (!padded.add(tile)) return;
        double top = standTop(world, tile);
        view.addBox(tile.getX() + inset, top + 0.01, tile.getZ() + inset, tile.getX() + 1 - inset, top + 0.05,
                tile.getZ() + 1 - inset, color, tile, null, 0, true);
    }

    /** A worker in the room, live: drawn where they are each frame. */
    private void addWorker(ClientLevel world, int entityId) {
        Entity entity = world.getEntity(entityId);
        if (entity == null) return;
        if (storey >= 0 && storey < storeys.size()) {
            int[] range = storeys.get(storey);
            int y = entity.blockPosition().getY();
            if (y < range[0] - 1 || y > range[1] + 1) return;
        }
        view.addEntity(entityId, entity.getType(), targetOf(entityId), 0);
    }

    /** Workers have no tile of their own in the view: a made-up cell far below the world names each. */
    static BlockPos targetOf(int entityId) {
        return new BlockPos(entityId, -100000, 0);
    }

    /** What to light up for a worker: itself, while it is in the room. */
    private static List<BlockPos> lightOf(Worker worker) {
        return worker.inside() ? List.of(targetOf(worker.entityId())) : List.of();
    }

    /** Where workers stand to work, each tile once. */
    List<BlockPos> stands() {
        return model().places().stream().filter(place -> place.stand() != null && !useless.contains(place.pos()))
                .map(Place::stand).distinct().toList();
    }

    /**
     * Tables, bars and anything else standing in the room: a solid block next to the floor (or next to other furniture)
     * with nothing tall on it. A wall has more wall on it, so it is left to the cutaway rim.
     */
    private static Set<BlockPos> otherFurniture(ClientLevel world, Collection<BlockPos> tiles, Set<BlockPos> known) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos t : tiles) {
            minX = Math.min(minX, t.getX() - 2); maxX = Math.max(maxX, t.getX() + 2);
            minZ = Math.min(minZ, t.getZ() - 2); maxZ = Math.max(maxZ, t.getZ() + 2);
        }
        Set<BlockPos> floor = new HashSet<>(tiles);
        Set<BlockPos> found = new LinkedHashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(tiles);
        open.addAll(known);
        while (!open.isEmpty()) {
            BlockPos from = open.poll();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos at = from.relative(dir);
                if (at.getX() < minX || at.getX() > maxX || at.getZ() < minZ || at.getZ() > maxZ) continue;
                // A step or a platform: its top is floor, so it is drawn as floor.
                if (floor.contains(at) || floor.contains(at.above()) || known.contains(at) || found.contains(at)) continue;
                BlockState state = world.getBlockState(at);
                if (state.isAir() || state.getBlock() instanceof DoorBlock
                        || state.getCollisionShape(world, at).isEmpty() || !isLow(world, at.above())) continue;
                found.add(at);
                open.add(at);
            }
        }
        return found;
    }

    /**
     * The floor without the tops of counters and tables: three tiles at most that lie above the floor beside them and
     * lead no higher. As floor they would raise the wall next to them by a block.
     */
    private static List<BlockPos> withoutTops(List<BlockPos> tiles) {
        Set<BlockPos> all = new HashSet<>(tiles), tops = new HashSet<>(), seen = new HashSet<>();
        for (BlockPos start : tiles) {
            if (!seen.add(start)) continue;
            List<BlockPos> patch = new ArrayList<>(List.of(start));
            boolean above = false, higher = false;
            for (int i = 0; i < patch.size(); i++) {
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos next = patch.get(i).relative(dir);
                    above |= all.contains(next.below());
                    higher |= all.contains(next.above());
                    if (all.contains(next) && seen.add(next)) patch.add(next);
                }
            }
            if (above && !higher && patch.size() <= 3) tops.addAll(patch);
        }
        return tops.isEmpty() ? tiles : tiles.stream().filter(tile -> !tops.contains(tile)).toList();
    }

    /** Nothing here, or only something small: a lantern, a pot, a carpet, a chest. */
    private static boolean isLow(ClientLevel world, BlockPos pos) {
        if (world.getBlockState(pos).is(Blocks.DECORATED_POT)) return true;
        VoxelShape shape = world.getBlockState(pos).getCollisionShape(world, pos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95;
    }

    /** Where feet stand on a tile: on a carpet lying in it, else on the top of the block under it. */
    private static double standTop(@Nullable ClientLevel world, BlockPos tile) {
        if (world == null) return tile.getY() - 0.03;
        VoxelShape here = world.getBlockState(tile).getCollisionShape(world, tile);
        if (!here.isEmpty() && here.max(Direction.Axis.Y) <= 0.25) return tile.getY() + here.max(Direction.Axis.Y);
        BlockPos below = tile.below();
        VoxelShape floor = world.getBlockState(below).getCollisionShape(world, below);
        return floor.isEmpty() ? tile.getY() : below.getY() + Math.min(1.0, floor.max(Direction.Axis.Y));
    }

    /** The room's lists, the floor picked and the state of every block in and round the room. */
    private List<Object> blockKey(@Nullable ClientLevel source, Model room) {
        List<Object> key = new ArrayList<>();
        key.add(source != null);
        key.add(storey);
        key.add(room);
        if (source == null || room.floor().isEmpty()) return key;
        BlockPos min = menu.doorPos(), max = min;
        for (BlockPos t : room.floor()) {
            min = BlockPos.min(min, t);
            max = BlockPos.max(max, t);
        }
        for (BlockPos pos : BlockPos.betweenClosed(min.offset(-3, -1, -3), max.offset(3, 2, 3))) key.add(source.getBlockState(pos));
        return key;
    }

    /** Groups floor heights into storeys: a jump of three or more blocks starts a new one. */
    private void findStoreys(Model room) {
        storeys.clear();
        TreeSet<Integer> heights = new TreeSet<>();
        for (BlockPos tile : room.floor()) heights.add(tile.getY());
        if (!heights.isEmpty()) {
            int start = heights.first(), previous = start;
            for (int y : heights) {
                if (y - previous >= 3) {
                    storeys.add(new int[] {start, previous});
                    start = y;
                }
                previous = y;
            }
            storeys.add(new int[] {start, previous});
        }
        if (storey >= storeys.size()) storey = -1;
    }

    private boolean shown(BlockPos pos) {
        if (storey < 0 || storey >= storeys.size()) return true;
        int[] range = storeys.get(storey);
        return pos.getY() >= range[0] && pos.getY() <= range[1] + 1;
    }

    private List<BlockPos> shown(Collection<BlockPos> cells) {
        return cells.stream().filter(this::shown).toList();
    }

    @SafeVarargs
    final void tip(BlockPos target, List<Component>... parts) {
        List<Component> lines = viewTips.computeIfAbsent(target, t -> new ArrayList<>());
        for (List<Component> part : parts) lines.addAll(part);
    }

    /**
     * The hover texts every such room has: its door, who is at which block and tile, and the workers.
     * {@code users}: by the block they are at; {@code standWords}: what a tile to work from says.
     */
    final void describeShared(Map<BlockPos, String> users, List<Component> standWords) {
        tip(menu.doorPos(), doorWords());
        for (Place place : model().places()) {
            if (place.stand() == null || useless.contains(place.pos())) continue;
            if (!viewTips.containsKey(place.stand())) tip(place.stand(), standWords);
            String user = users.get(place.pos());
            if (user != null) tip(place.stand(), List.of(Component.literal(user)));
        }
        for (Worker worker : workers()) tip(targetOf(worker.entityId()), worker.words());
        others().forEach((entityId, words) -> tip(targetOf(entityId), words));
    }

    /** The block's own name, or {@code other}'s where this game does not have it. */
    static List<Component> named(@Nullable ClientLevel world, BlockPos pos, @Nullable Item other) {
        BlockState state = world == null ? null : world.getBlockState(pos);
        if (state != null && !state.isAir()) return List.of(state.getBlock().getName());
        return other == null ? List.of() : List.of(other.getDescription());
    }

    static List<Component> useTip(@Nullable String user) {
        return user == null ? Tr.lines("screen.dynamicvillages.kitchen.view.free", "Free now")
                : Tr.lines("screen.dynamicvillages.kitchen.view.used", "In use: %s", user);
    }

    /** The colour of what a worker is at on its card: at work, asleep, or why it is not at work. */
    static int inkOf(boolean works, boolean asleep, WorkReason reason) {
        return works ? StorageUi.ACCENT : asleep ? StorageUi.MUTED : switch (reason.tone()) {
            case DOING -> StorageUi.MUTED;
            case WAITING -> StorageUi.GOLD;
            case STUCK -> StorageUi.DENIED;
        };
    }

    // =========================================================================
    // Layout: the header, the wall the order slips hang on, the opening with the room; the panel to the right of them
    // =========================================================================

    private static String resetLabel() { return Tr.s("screen.dynamicvillages.storage.reset_view", "Reset view"); }
    private int viewLeft() { return leftPos + PAD + 2; }
    private int viewTop() { return topPos + HEAD_H + RAIL_H; }
    final int viewRight() { return sideLeft() - 10; }
    private int viewBottom() { return topPos + imageHeight - PAD - 2; }
    private int sideLeft() { return leftPos + imageWidth - PAD - SIDE_W; }
    private int tabY() { return topPos + HEAD_H + 5; }
    /** Level with the frame of the room; the wall shows between the tabs and the panel, so neither covers the other's border. */
    private int pageTop() { return viewTop() - 1; }
    private int pageBottom() { return topPos + imageHeight - PAD; }
    private int contentX() { return sideLeft() + 5; }
    private int fullWidth() { return SIDE_W - 10; }
    private int resetWidth() { return 26 + font.width(resetLabel()); }
    private int resetX() { return leftPos + imageWidth - PAD - resetWidth(); }
    private static String mayorLabel() { return Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor"); }
    private boolean fromMayor() { return menu.mayorId() >= 0; }
    private int mayorWidth() { return 26 + font.width(mayorLabel()); }
    private int mayorX() { return resetX() - TAB_GAP - mayorWidth(); }
    /** Where the floor buttons must stop: before the Mayor button when there is one, else before Reset. */
    private int floorsRight() { return (fromMayor() ? mayorX() : resetX()) - TAB_GAP; }
    private int bandTop() { return pageTop() + STATUS_H; }
    private int bandBottom() { return pageBottom() - 3; }
    private int bandHeight() { return bandBottom() - bandTop(); }
    private int scrollMax() { return Math.max(0, contentHeight - bandHeight()); }
    private int bandWidth() { return fullWidth() - (scrollMax() > 0 ? BAR_W + 4 : 0); }
    private int barX() { return contentX() + fullWidth() - BAR_W; }

    // =========================================================================
    // Drawing
    // =========================================================================

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        drawWall(graphics, x, y, imageWidth, imageHeight, HEAD_H);
        graphics.renderFakeItem(new ItemStack(token()), x + PAD, y + 4);
        graphics.drawString(font, title, x + PAD + 21, y + 8, StorageUi.TEXT, false);
        floorButtons(graphics, mouseX, mouseY);
        headButton(graphics, resetX(), resetWidth(), Items.COMPASS, resetLabel(), false, mouseX, mouseY, view::resetCamera);
        if (fromMayor()) {
            headButton(graphics, mayorX(), mayorWidth(), Items.WRITABLE_BOOK, mayorLabel(), false, mouseX, mouseY, this::backToMayor);
        }

        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.render(graphics, font);
        WorkRoomLook.frame(graphics, viewLeft(), viewTop(), viewRight(), viewBottom());
        if (!roomShown) {
            graphics.drawCenteredString(font, trim(Tr.s("screen.dynamicvillages.room.unavailable", "Room unavailable now"),
                    viewRight() - viewLeft() - 8), (viewLeft() + viewRight()) / 2, (viewTop() + viewBottom()) / 2 - 4, StorageUi.MUTED);
        }
        renderKey(graphics);
        renderSlips(graphics, mouseX, mouseY);
        renderPanel(graphics, mouseX, mouseY);
    }

    /** One button per floor for a room with an upstairs. */
    private void floorButtons(GuiGraphics graphics, int mouseX, int mouseY) {
        if (storeys.size() < 2) return;
        int x = leftPos + PAD + 21 + font.width(title) + TAB_GAP * 2;
        for (int i = -1; i < storeys.size(); i++) {
            String label = i < 0 ? Tr.s("screen.dynamicvillages.room.all_floors", "All floors")
                    : Tr.s("screen.dynamicvillages.room.floor", "Floor %s", i + 1);
            int width = font.width(label) + 16;
            if (x + width > floorsRight()) return;
            int pick = i;
            headButton(graphics, x, width, null, label, storey == i, mouseX, mouseY, () -> {
                storey = pick;
                buildRoom();
            });
            x += width + TAB_GAP;
        }
    }

    private void backToMayor() {
        MayorStatsScreen.returnToBuilding(menu.mayorId(), menu.frameId());
        PacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(menu.mayorId()));
    }

    private void headButton(GuiGraphics graphics, int x, int width, @Nullable Item icon, String label, boolean selected,
                            int mouseX, int mouseY, Runnable action) {
        int y = topPos + (HEAD_H - 2 - BUTTON_H) / 2;
        StorageUi.row(graphics, x, y, width, BUTTON_H, selected, StorageUi.inside(mouseX, mouseY, x, y, width, BUTTON_H));
        int content = x + (width - (icon != null ? 20 : 0) - font.width(label)) / 2;
        if (icon != null) {
            graphics.renderFakeItem(new ItemStack(icon), content, y + 1);
            content += 20;
        }
        graphics.drawString(font, label, content, y + 5, StorageUi.TEXT, false);
        hit(x, y, width, BUTTON_H, action, List.of(), List.of());
    }

    /** In a corner of the view: what the coloured tiles are, and how to turn the room when there is space for it. */
    private void renderKey(GuiGraphics graphics) {
        graphics.pose().pushPose();
        // Over the room, which reaches up to 340; hover texts are at 400.
        graphics.pose().translate(0, 0, 361);
        int x = viewLeft() + 6, y = viewBottom() - 13;
        for (Key key : keys()) x = keyEntry(graphics, x, y, key.color(), key.label());
        String hint = Tr.s("screen.dynamicvillages.kitchen.view.hint", "Drag to turn, scroll to zoom");
        if (x + 8 + font.width(hint) <= viewRight() - 6) {
            graphics.drawString(font, hint, viewRight() - 6 - font.width(hint), y, StorageUi.MUTED, true);
        }
        graphics.pose().popPose();
    }

    private int keyEntry(GuiGraphics graphics, int x, int y, int color, String label) {
        if (x + 11 + font.width(label) > viewRight() - 6) return x;
        graphics.fill(x, y, x + 8, y + 8, color);
        graphics.drawString(font, label, x + 12, y, StorageUi.MUTED, true);
        return x + 12 + font.width(label) + 10;
    }

    /**
     * What all workers make now and next, as order slips on the wall: everybody's first thing, then everybody's second.
     * What is only on the way to something else hangs there only while it is made.
     */
    List<Slip> workSlips() {
        List<Slip> slips = new ArrayList<>();
        List<Worker> workers = workers();
        int most = workers.stream().mapToInt(worker -> worker.list().size()).max().orElse(0);
        for (int turn = 0; turn < most; turn++) {
            for (Worker worker : workers) {
                if (turn >= worker.list().size()) continue;
                Work work = worker.list().get(turn);
                if (work.aside() && !work.now()) continue;
                List<Component> words = new ArrayList<>(work.words());
                words.add(1, Component.literal(worker.name()));
                slips.add(slipOf(work, words, lightOf(worker)));
            }
        }
        return slips;
    }

    private void renderSlips(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Slip> slips = new ArrayList<>(workSlips());
        slips.addAll(moreSlips(!slips.isEmpty()));
        int x = viewLeft() + 1, y = topPos + HEAD_H + 1;
        for (Slip slip : slips) {
            if (x + WorkRoomLook.SLIP_W > viewRight()) return;
            WorkRoomLook.slip(graphics, font, x, y, slip, StorageUi.inside(mouseX, mouseY, x, y, WorkRoomLook.SLIP_W, WorkRoomLook.SLIP_H));
            hit(x, y, WorkRoomLook.SLIP_W, WorkRoomLook.SLIP_H, null, slip.words(), slip.lights());
            x += WorkRoomLook.SLIP_STEP;
        }
        if (slips.isEmpty()) graphics.drawString(font, trim(noSlips(), viewRight() - x), x + 2, y + 11, StorageUi.TEXT, true);
    }

    static Slip slipOf(Work work, List<Component> words, Collection<BlockPos> lights) {
        return new Slip(new ItemStack(work.item()), work.corner(), work.now() ? WorkRoomLook.SLIP_NOW : 0, work.share(), work.ordered(), words, lights);
    }

    /** Whether any of these rows of pixels lie in the part of the scrolling band on screen. */
    final boolean inSight(int y, int height) {
        return y < hitBottom && y + height > hitTop;
    }

    /** A clickable or hoverable area, cut to the part of the scrolling band on screen. */
    final void hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                     Collection<BlockPos> lights) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip, lights));
    }

    private void renderPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Tip> tips = tips();
        List<Tab> tabs = tabs(tips);
        VillagerScreen.drawPanel(graphics, sideLeft(), pageTop(), SIDE_W, pageBottom() - pageTop(), StorageUi.PANEL);
        for (int i = 0, tabX = sideLeft(); i < tabs.size(); i++) {
            int tabWidth = i == tab ? SIDE_W - (tabs.size() - 1) * (SHUT_TAB_W + TAB_GAP) : SHUT_TAB_W;
            tabButton(graphics, i, tabX, tabWidth, tabs.get(i), mouseX, mouseY);
            tabX += tabWidth + TAB_GAP;
        }
        WorkRoomLook.card(graphics, contentX(), pageTop() + 5, fullWidth(), STATUS_H - 10);
        renderStatus(graphics, contentX() + 5, pageTop() + 10, fullWidth() - 10);

        int x = contentX();
        scroll = Mth.clamp(scroll, 0, scrollMax());
        int bandTop = bandTop(), bandBottom = bandBottom();
        int hoverY = mouseY >= bandTop && mouseY < bandBottom ? mouseY : Integer.MIN_VALUE / 2;
        int top = bandTop - scroll;
        hitTop = bandTop;
        hitBottom = bandBottom;
        graphics.enableScissor(sideLeft(), bandTop, sideLeft() + SIDE_W, bandBottom);
        int end;
        try {
            end = renderPage(graphics, tab, tips, x, tab == 0 ? top : top + 2, bandWidth(), mouseX, mouseY, hoverY);
        } finally {
            graphics.disableScissor();
            hitTop = Integer.MIN_VALUE;
            hitBottom = Integer.MAX_VALUE;
        }
        contentHeight = end - top;
        if (scrollMax() > 0) {
            StorageUi.scrollbar(graphics, barX(), bandTop, bandHeight(), Math.min(scroll, scrollMax()), scrollMax(), bandHeight());
        }
    }

    private void tabButton(GuiGraphics graphics, int index, int x, int width, Tab shown, int mouseX, int mouseY) {
        boolean hover = tab != index && StorageUi.inside(mouseX, mouseY, x, tabY(), width, TAB_H);
        WorkRoomLook.tab(graphics, font, x, tabY(), width, TAB_H, new ItemStack(shown.icon()), trim(shown.label(), width - 29), shown.mark(), tab == index, hover);
        hit(x, tabY(), width, TAB_H, () -> {
            if (tab != index) openTab(index);
        }, tab == index ? List.of() : List.of(Component.literal(shown.label())), List.of());
    }

    final void openTab(int index) {
        tab = index;
        scroll = 0;
    }

    /** A line for one kind of block: its picture, its name and how many; faded when there is none. */
    final int piece(GuiGraphics graphics, Item icon, String label, boolean bad, List<Component> tooltip, List<BlockPos> spots,
                    int x, int y, int width, int mouseX, int mouseY) {
        return thing(graphics, icon, label, spots.size() + "", spots.isEmpty(), bad, tooltip, spots, x, y, width, mouseX, mouseY);
    }

    /** The same for anything else that is counted, with words for how many. */
    final int thing(GuiGraphics graphics, Item icon, String label, String value, boolean none, boolean bad, List<Component> tooltip, Collection<BlockPos> spots,
                    int x, int y, int width, int mouseX, int mouseY) {
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, PIECE_H);
        WorkRoomLook.band(graphics, x, y, width, PIECE_H - 1, hover);
        graphics.renderFakeItem(new ItemStack(icon), x + 2, y + 1);
        if (none) WorkRoomLook.fade(graphics, x + 1, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, hover);
        int color = none ? StorageUi.MUTED : bad ? StorageUi.DENIED : StorageUi.TEXT;
        int valueX = x + width - 4 - font.width(value);
        graphics.drawString(font, trim(label, valueX - x - 28), x + 24, y + 5, color, false);
        graphics.drawString(font, value, valueX, y + 5, color, false);
        hit(x, y, width, PIECE_H, null, tooltip, spots);
        return y + PIECE_H;
    }

    /** One counted line; {@code color}: the tiles in the room it counts, 0 for none. */
    final int count(GuiGraphics graphics, String label, int value, int color, Collection<BlockPos> lights, int x, int y,
                    int width, int mouseX, int mouseY, List<Component> tooltip) {
        return count(graphics, label, value + "", color, lights, x, y, width, mouseX, mouseY, tooltip);
    }

    /** The same with words for the number, as "2 of 4". */
    final int count(GuiGraphics graphics, String label, String many, int color, Collection<BlockPos> lights, int x, int y,
                    int width, int mouseX, int mouseY, List<Component> tooltip) {
        WorkRoomLook.band(graphics, x, y, width, ROW_H - 1, StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H));
        if (color != 0) WorkRoomLook.swatch(graphics, x + 6, y + 2, color);
        int valueX = x + width - 4 - font.width(many);
        graphics.drawString(font, trim(label, valueX - x - 28), x + 24, y + 3, color == BAD ? StorageUi.DENIED : StorageUi.TEXT, false);
        graphics.drawString(font, many, valueX, y + 3, color == BAD ? StorageUi.DENIED : StorageUi.TEXT, false);
        hit(x, y, width, ROW_H, null, tooltip, lights);
        return y + ROW_H;
    }

    /** What is wrong and what would help, each with how: the wrong things first, then the best idea first. */
    final int renderTips(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        for (Tip tip : tips) {
            int top = y, lines = font.split(Component.literal(tip.title()), width - 30).size() + font.split(Component.literal(tip.how()), width - 30).size();
            int high = Math.max(24, lines * LINE + 9);
            WorkRoomLook.card(graphics, x, y, width, high);
            graphics.renderFakeItem(new ItemStack(tip.icon()), x + 5, y + 4);
            y = drawNote(graphics, tip.title(), x + 26, y + 5, width - 30, tip.broken() ? StorageUi.DENIED : StorageUi.GOLD);
            drawNote(graphics, tip.how(), x + 26, y, width - 30, StorageUi.MUTED);
            hit(x, top, width, high, null, List.of(), tip.lights());
            y = top + high + 3;
        }
        return y;
    }

    /** The workers of the village: what each is at, and what it makes now and next. {@code unseen}: villagers out of sight, whatever their job. */
    final int renderWorkers(GuiGraphics graphics, List<Worker> workers, int unseen, String nobody, String nobodySeen, List<Component> unseenWords,
                            int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        for (Worker worker : workers) {
            WorkRoomLook.card(graphics, x, y, width, FACE_H + 8);
            y = renderWorker(graphics, worker, x + 4, y + 4, width - 9, mouseX, mouseY) + 7;
        }
        if (workers.isEmpty()) y = drawNote(graphics, unseen > 0 ? nobodySeen : nobody, x, y, width, StorageUi.MUTED) + 5;
        if (unseen > 0) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see"), unseen, 0, List.of(), x, y + 4, width, mouseX, hoverY,
                    unseenWords);
        }
        return y;
    }

    /** The worker itself, looking at the mouse, with its name, what it is at and its list beside it. */
    private int renderWorker(GuiGraphics graphics, Worker worker, int x, int y, int width, int mouseX, int mouseY) {
        int text = x + FACE_W + 6, right = x + width;
        if (y < bandBottom() && y + FACE_H > bandTop()) renderFace(graphics, worker.entityId(), x, y, mouseX, mouseY);
        hit(x, y, width, FACE_H, null, worker.words(), lightOf(worker));
        // Too far away to know it.
        String level = worker.level() <= 0 ? "" : Tr.s("screen.dynamicvillages.kitchen.cook.level", "Level %s", worker.level());
        int levelX = right - font.width(level);
        graphics.drawString(font, trim(worker.name(), levelX - text - 4), text, y, StorageUi.TEXT, false);
        graphics.drawString(font, level, levelX, y, StorageUi.MUTED, false);
        graphics.drawString(font, trim(worker.doing(), right - text), text, y + 11, worker.ink(), false);
        int most = Math.min(worker.list().size(), (right - text + WorkRoomLook.SLOT_STEP - WorkRoomLook.SLOT) / WorkRoomLook.SLOT_STEP);
        for (int i = 0; i < most; i++) {
            Work work = worker.list().get(i);
            int slotX = text + i * WorkRoomLook.SLOT_STEP, slotY = y + FACE_H - WorkRoomLook.SLOT;
            WorkRoomLook.slot(graphics, slotX, slotY, false, work.now() ? StorageUi.ACCENT : work.ordered() ? WorkRoomLook.ORDERED : 0);
            DishView.item(graphics, font, work.item(), work.corner(), slotX, slotY, false);
            hit(slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, work.words(), List.of());
        }
        return y + FACE_H;
    }

    /** The worker as it is in the world now; the job's token while it lies in bed or is out of sight. */
    private void renderFace(GuiGraphics graphics, int entityId, int x, int y, int mouseX, int mouseY) {
        WorkRoomLook.face(graphics, x, y, FACE_W, FACE_H);
        ClientLevel world = Minecraft.getInstance().level;
        if (world != null && world.getEntity(entityId) instanceof LivingEntity who && !who.isSleeping()) {
            ThoughtBubbleRenderer.off = true;
            try {
                InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, x + 1, y + 1, x + FACE_W - 1, y + FACE_H - 1,
                        FACE_SCALE, FACE_DOWN, mouseX, mouseY, who);
            } finally {
                ThoughtBubbleRenderer.off = false;
            }
            return;
        }
        graphics.renderFakeItem(new ItemStack(jobToken()), x + (FACE_W - 16) / 2, y + (FACE_H - 16) / 2);
    }

    final int drawNote(GuiGraphics graphics, String note, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(Component.literal(note), width)) {
            graphics.drawString(font, line, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    final String trim(String value, int width) {
        return StorageUi.trim(font, value, width);
    }

    private static int dim(int color) {
        return 0xFF000000 | ((color >> 16 & 255) * 2 / 5) << 16 | ((color >> 8 & 255) * 2 / 5) << 8 | (color & 255) * 2 / 5;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (menu.version() != seenVersion) {
            seenVersion = menu.version();
            buildRoom();
        }
        boolean dragging = view.isDragging() || draggingBar;
        // The line under the mouse as it was drawn last frame lights up what it counts.
        Hit under = dragging ? null : hitAt(mouseX, mouseY);
        lit = under == null ? Set.of() : new HashSet<>(under.lights());
        hits.clear();
        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.setHovered(dragging ? null : view.pick(mouseX, mouseY));
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (dragging) return;
        Hit hit = hitAt(mouseX, mouseY);
        List<Component> lines = hit != null ? hit.tooltip()
                : view.hovered() == null ? List.of() : viewTips.getOrDefault(view.hovered(), List.of());
        if (!lines.isEmpty()) graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
    }

    /** The topmost area under the mouse. */
    @Nullable private Hit hitAt(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (StorageUi.inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) return hit;
        }
        return null;
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Everything is drawn in screen coordinates by renderBg.
    }

    // =========================================================================
    // Input
    // =========================================================================

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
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
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Puts the middle of the scrollbar's thumb at the mouse. */
    private void scrollToMouse(double mouseY) {
        int thumb = Math.min(bandHeight(), Math.max(18, bandHeight() * bandHeight() / Math.max(1, contentHeight)));
        double share = (mouseY - bandTop() - thumb / 2.0) / Math.max(1, bandHeight() - thumb);
        scroll = Mth.clamp((int) Math.round(share * scrollMax()), 0, scrollMax());
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingBar) {
            scrollToMouse(mouseY);
            return true;
        }
        if (view.drag(button, dragX, dragY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) draggingBar = false;
        view.endDrag(button);
        return super.mouseReleased(mouseX, mouseY, button);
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
