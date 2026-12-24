package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.network.TavernRoomPayloads;
import com.alex.test.ui.TavernRoomMenu;
import com.alex.test.ui.TavernRoomMenu.Snapshot;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.brain.TavernLifeBalance;
import com.alex.test.village.brain.TavernRoomReport;
import com.alex.test.village.brain.TavernRoomReport.BedGuest;
import com.alex.test.village.brain.TavernRoomReport.Guest;
import com.alex.test.village.brain.TavernRoomReport.ListState;
import com.alex.test.village.brain.TavernRoomReport.Person;
import com.alex.test.village.brain.TavernRoomReport.Room;
import com.alex.test.village.brain.TavernRoomReport.Tonight;
import com.alex.test.village.brain.TavernTables;
import com.alex.test.village.villagers.bard.behavior.BardActivity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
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
import com.alex.test.client.gui.LegacyGui;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * One Tavern, looked at from its token or through the Mayor (12-21): a cutaway of the room as it stands with everyone in it, purple tiles where
 * the band plays and orange ones where a guest can lean on a bar. The side panel counts what is there (hovering a line
 * lights its spots up in the room), says what is worth adding and how, and lists who comes tonight and who is there now.
 * With more than one note block or jukebox a click on one makes it the stage; nothing else can be changed.
 *
 * <p>Buttons and hover texts are {@code Hit}s rebuilt every frame, as in the Dig Site window.
 */
public final class TavernRoomScreen extends SizedContainerScreen<TavernRoomMenu> {
    private static final int PAD = 8, HEADER_H = 28, FOOTER_H = 16, SIDE_W = 176, CARD_H = 40, TAB_H = 16, TAB_GAP = 4;
    private static final int LINE = 10, ROW_H = 13, BAR_W = 4, SCROLL_STEP = 14, REBUILD_TICKS = 20;

    private static final int BAND = 0xFF9D6BD1;
    private static final int BAR = 0xFFE08A3C;
    /** Tips: good already, worth adding, does not work now. */
    private static final int OK = StorageUi.ACCENT, TIP = 0xFFE6B84A, BAD = 0xFFC7342B;

    private static final float[] HOVER_TINT = {1f, 0.95f, 0.8f};
    private static final float[] LIT_TINT = {1f, 0.86f, 0.4f};
    private static final float[] DIM_TINT = {0.4f, 0.4f, 0.4f};
    /** The note block or jukebox in use as the stage, when there is more than one to pick from. */
    private static final float[] STAGE_TINT = {0.84f, 0.68f, 1f};
    private static final float[] STAGE_HOVER_TINT = {0.93f, 0.83f, 1f};
    private static final float[] STUCK_TINT = {1f, 0.5f, 0.45f};
    private static final float[] STUCK_HOVER_TINT = {1f, 0.68f, 0.6f};

    private static final int TAB_ROOM = 0, TAB_TIPS = 1, TAB_PEOPLE = 2;

    /** A clickable or hoverable area of the last frame; {@code lights}: what it lights up in the room. */
    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                       Collection<BlockPos> lights) {}
    private record Tip(int color, String title, String how) {}

    private final RoomSchematicView view = new RoomSchematicView(new RoomSchematicView.Styler() {
        @Override public float[] tint(BlockPos target, boolean hovered) {
            if (!lit.isEmpty()) return lit.contains(target) ? LIT_TINT : DIM_TINT;
            if (stuck.contains(target)) return hovered ? STUCK_HOVER_TINT : STUCK_TINT;
            if (canPick() && target.equals(room().stage())) return hovered ? STAGE_HOVER_TINT : STAGE_TINT;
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
    private Set<BlockPos> stuck = Set.of();
    /** Floor levels of a tavern with an upstairs, as {min y, max y}. */
    private final List<int[]> storeys = new ArrayList<>();
    /** Index into {@link #storeys}, or -1 for every floor at once. */
    private int storey = -1;
    /** Everything the last build read from the world: equal keys draw the same blocks. */
    @Nullable private List<Object> builtBlocks;
    private int seenVersion, ticks;
    private int tab, scroll, contentHeight;
    private int hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;
    private boolean draggingBar, roomShown;

    public TavernRoomScreen(TavernRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 600;
        imageHeight = 350;
        seenVersion = menu.version();
    }

    @Override protected void init() {
        imageWidth = Math.min(600, width - 16);
        imageHeight = Math.min(350, height - 16);
        super.init();
        buildRoom();
    }

    /** A chair moved or a guest gone up the stairs shows within a second, before the server's next look. */
    @Override protected void containerTick() {
        super.containerTick();
        if (++ticks % REBUILD_TICKS == 0) buildRoom();
    }

    private Room room() { return menu.snapshot().room(); }

    /** There is more than one note block or jukebox, so the stage is a choice. */
    private boolean canPick() { return room().stages().size() > 1; }

    private void pickStage(@Nullable BlockPos instrument) {
        ClientPacketDistributor.sendToServer(new TavernRoomPayloads.ChooseStage(menu.frameId(), instrument));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // =========================================================================
    // Room model
    // =========================================================================

    private void buildRoom() {
        Room room = room();
        ClientLevel world = Minecraft.getInstance().level;
        ClientLevel source = world != null && world.isLoaded(menu.doorPos()) ? world : null;
        findStoreys(room);
        List<Object> key = blockKey(source, room);
        if (key.equals(builtBlocks)) view.clearKeepingBlocks();
        else view.clear();
        builtBlocks = key;
        viewTips.clear();
        stuck = new HashSet<>(room.stuckChairs());

        List<BlockPos> tiles = shown(room.floor());
        roomShown = !tiles.isEmpty();
        if (!roomShown) {
            view.finish();
            return;
        }

        // Every piece of furniture, and what hovering it stands for (null: nothing special).
        Map<BlockPos, BlockPos> pieces = new LinkedHashMap<>();
        for (BlockPos pos : shown(room.stages())) pieces.put(pos, pos);
        for (BlockPos pos : shown(room.chairs())) pieces.put(pos, pos);
        for (BlockPos pos : shown(room.stuckChairs())) pieces.put(pos, pos);
        for (BlockPos pos : shown(room.wrestleTables())) pieces.put(pos, pos);
        for (BlockPos pos : shown(room.diceBlocks())) pieces.put(pos, pos);
        for (BlockPos head : shown(room.beds())) {
            pieces.put(head, head);
            BlockPos foot = footOf(source, head);
            if (foot != null) pieces.put(foot, head);
        }
        if (room.chest() != null && shown(room.chest())) pieces.put(room.chest(), room.chest());
        if (source != null) for (BlockPos pos : otherFurniture(source, tiles, pieces.keySet())) pieces.putIfAbsent(pos, null);

        Set<BlockPos> objects = pieces.keySet();
        List<BlockPos> doors = shown(menu.doorPos()) ? RoomSchematicView.doorCells(source, menu.doorPos()) : List.of();
        Set<BlockPos> floor = RoomSchematicView.fillFloor(tiles, objects);
        Set<BlockPos> inside = new HashSet<>(floor);
        inside.addAll(objects);
        inside.addAll(doors);
        view.centerOn(inside);
        view.addShell(source, floor, inside, doors, menu.doorPos(), "D");
        if (source != null) {
            // Carpets and other flat coverings lie in the cells villagers stand in.
            for (BlockPos tile : RanchRoomScreen.coverings(source, floor)) {
                if (!objects.contains(tile)) view.addDraw(source, tile, 0, null);
            }
        }
        pieces.forEach((pos, target) -> addPiece(source, pos, target, objects));

        Set<BlockPos> padded = new HashSet<>();
        for (BlockPos tile : shown(room.band())) addPad(source, tile, BAND, 0.14, padded);
        for (BlockPos tile : shown(room.barTiles())) addPad(source, tile, BAR, 0.3, padded);
        if (world != null) for (Person person : menu.snapshot().people()) addPerson(world, person);
        view.finish();
        describe(source, room);
    }

    /** The block itself with what stands on it, or a plain box when the world does not have it. */
    private void addPiece(@Nullable ClientLevel world, BlockPos pos, @Nullable BlockPos target, Set<BlockPos> pieces) {
        if (world != null && view.addDraw(world, pos, 0, target)) {
            view.addBlockBox(pos, 0, 1, target, null);
            BlockPos up = pos.above();
            if (!pieces.contains(up) && isLow(world, up)) view.addDraw(world, up, 0, target);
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

    /** Someone in the room, live: drawn where they are each frame. */
    private void addPerson(ClientLevel world, Person person) {
        Entity entity = world.getEntity(person.entityId());
        if (entity == null) return;
        if (storey >= 0 && storey < storeys.size()) {
            int[] range = storeys.get(storey);
            int y = entity.blockPosition().getY();
            if (y < range[0] - 1 || y > range[1] + 1) return;
        }
        view.addEntity(person.entityId(), entity.getType(), targetOf(person), 0);
    }

    /** People have no tile of their own in the view: a made-up cell far below the world names each. */
    private static BlockPos targetOf(Person person) {
        return new BlockPos(person.entityId(), -100000, 0);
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

    /** Nothing here, or only something small: a lantern, a pot, a carpet, a chest. */
    private static boolean isLow(ClientLevel world, BlockPos pos) {
        VoxelShape shape = world.getBlockState(pos).getCollisionShape(world, pos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95;
    }

    @Nullable private static BlockPos footOf(@Nullable ClientLevel world, BlockPos head) {
        if (world == null) return null;
        BlockState state = world.getBlockState(head);
        if (!(state.getBlock() instanceof BedBlock)) return null;
        BlockPos foot = head.relative(state.getValue(BedBlock.FACING).getOpposite());
        return world.getBlockState(foot).getBlock() instanceof BedBlock ? foot : null;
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
    private List<Object> blockKey(@Nullable ClientLevel source, Room room) {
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
    private void findStoreys(Room room) {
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

    // =========================================================================
    // Hover texts of the room
    // =========================================================================

    private void describe(@Nullable ClientLevel world, Room room) {
        tip(menu.doorPos(), Tr.lines("screen.dynamicvillages.room.door", "Door"));
        for (BlockPos pos : room.stages()) {
            tip(pos, named(world, pos));
            if (pos.equals(room.stage())) {
                tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage", "The bard's stage.\nThe band plays beside it in the evening."));
            }
            if (!canPick() || pos.equals(room.picked())) continue;
            if (!menu.rights().mayChange()) tip(pos, lockedTip());
            else if (!pos.equals(room.stage())) {
                tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage.pick", "Click to make this the stage."));
            } else tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage.keep", "Click to keep the stage here."));
        }
        for (BlockPos tile : room.band()) tip(tile, bandTip());
        for (BlockPos tile : room.barTiles()) tip(tile, barTip());
        for (BlockPos pos : room.chairs()) {
            tip(pos, named(world, pos), Tr.lines("screen.dynamicvillages.tavern.view.chair", "A guest can sit here."));
        }
        for (BlockPos pos : room.toastChairs()) {
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.toast", "Well placed for a toast\nwith the chair beside it or across."));
        }
        for (BlockPos pos : room.stuckChairs()) {
            tip(pos, named(world, pos), Tr.lines("screen.dynamicvillages.tavern.view.stuck", "Nobody can sit here.\nKeep a free tile next to this chair."));
        }
        for (BlockPos pos : room.wrestleTables()) {
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.wrestle", "Arm wrestling table"));
        }
        for (BlockPos pos : room.diceBlocks()) tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.dice", "Dice table"));
        Map<BlockPos, BedGuest> taken = new HashMap<>();
        for (BedGuest guest : menu.snapshot().beds()) taken.put(guest.bed(), guest);
        for (BlockPos pos : room.beds()) {
            BedGuest guest = taken.get(pos);
            tip(pos, guest == null
                    ? Tr.lines("screen.dynamicvillages.tavern.view.bed.free", "Guest bed\nFree now. A visiting merchant\nor nomad can sleep here.")
                    : Tr.lines("screen.dynamicvillages.tavern.view.bed.taken", "Guest bed\nTaken for tonight: %s", nameOf(guest)));
        }
        if (room.chest() != null) {
            tip(room.chest(), Tr.lines("screen.dynamicvillages.tavern.view.chest", "Thank you chest\nGuests who slept here leave food or emeralds in it."));
        }
        for (Person person : menu.snapshot().people()) tip(targetOf(person), List.of(Component.literal(nameOf(person)), Component.literal(roleOf(person))));
    }

    @SafeVarargs
    private void tip(BlockPos target, List<Component>... parts) {
        List<Component> lines = viewTips.computeIfAbsent(target, t -> new ArrayList<>());
        for (List<Component> part : parts) lines.addAll(part);
    }

    private static List<Component> named(@Nullable ClientLevel world, BlockPos pos) {
        BlockState state = world == null ? null : world.getBlockState(pos);
        return state == null || state.isAir() ? List.of() : List.of(state.getBlock().getName());
    }

    private static List<Component> bandTip() {
        return Tr.lines("screen.dynamicvillages.tavern.view.band", "Band place\nA bard stands here when the band plays.\nUp to %s bards play together.", BardActivity.BAND_MOST);
    }

    private static List<Component> barTip() {
        return Tr.lines("screen.dynamicvillages.tavern.view.bar", "Bar spot\nA standing guest can lean\non the block beside it.");
    }

    /** Village claims: a player who may only look is told whose say it is. */
    private List<Component> lockedTip() {
        return Tr.lines("screen.dynamicvillages.tavern.claim_locked", "%s has not let you move the stage.", menu.rights().ownerName());
    }

    private static String nameOf(BedGuest guest) {
        if (!guest.name().isEmpty()) return guest.name();
        return guest.merchant() ? Tr.s("screen.dynamicvillages.tavern.bed.merchant", "Merchant") : Tr.s("screen.dynamicvillages.tavern.bed.nomad", "Nomad");
    }

    private static String nameOf(Person person) {
        if (!person.name().isEmpty()) return person.name();
        ClientLevel world = Minecraft.getInstance().level;
        Entity entity = world == null ? null : world.getEntity(person.entityId());
        return entity == null ? Tr.s("screen.dynamicvillages.tavern.people.visitor", "Visitor") : entity.getDisplayName().getString();
    }

    private static String roleOf(Person person) {
        if (!person.villager()) {
            // A nomad, a visitor or the Mayor: what the game calls it.
            ClientLevel world = Minecraft.getInstance().level;
            Entity entity = world == null ? null : world.getEntity(person.entityId());
            return entity == null ? Tr.s("screen.dynamicvillages.tavern.people.visitor", "Visitor") : entity.getType().getDescription().getString();
        }
        return person.job() == Profession.NONE ? Tr.s("screen.dynamicvillages.tavern.people.no_job", "No job") : person.job().shownName();
    }

    // =========================================================================
    // Tips: what is worth adding
    // =========================================================================

    private List<Tip> tips(Snapshot tavern) {
        List<Tip> tips = new ArrayList<>();
        Room room = tavern.room();
        if (tavern.trouble() == TavernRoomMenu.Trouble.ROOM) {
            tips.add(new Tip(BAD, Tr.s("screen.dynamicvillages.tavern.tip.room", "The room is not closed"),
                    Tr.s("screen.dynamicvillages.tavern.tip.room.how", "Check the walls, the roof and the door next to the token.")));
        } else if (tavern.trouble() == TavernRoomMenu.Trouble.WAY) {
            tips.add(new Tip(BAD, Tr.s("screen.dynamicvillages.tavern.tip.way", "Villagers can't get here"),
                    Tr.s("screen.dynamicvillages.tavern.tip.way.how", "Clear or repair the path to this door.")));
        }
        int away = tavern.tonight().away().size();
        if (away > 0) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.away", "No room tonight for %s", away),
                    Tr.s("screen.dynamicvillages.tavern.tip.away.how", "The tavern was full, so they do something else. Add chairs or leave more floor free.")));
        }
        if (!room.loaded()) return tips;
        if (!room.stuckChairs().isEmpty()) {
            tips.add(new Tip(BAD, Tr.s("screen.dynamicvillages.tavern.tip.stuck", "Chairs nobody can use: %s", room.stuckChairs().size()),
                    Tr.s("screen.dynamicvillages.tavern.tip.stuck.how", "They are red in the room. Keep a free tile next to each.")));
        }
        if (room.stages().isEmpty()) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.stage", "No stage"),
                    Tr.s("screen.dynamicvillages.tavern.tip.stage.how", "Put a note block or jukebox inside with free floor beside it. Until then a bard plays by the door.")));
        }
        if (room.band().size() < BardActivity.BAND_MOST) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.band", "Room for %1$s of %2$s bards", room.band().size(), BardActivity.BAND_MOST),
                    Tr.s("screen.dynamicvillages.tavern.tip.band.how", "Keep more floor free round the note block, away from the door, tables and bar.")));
        }
        if (tavern.bards() == 0) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.bard", "No bard nearby"),
                    Tr.s("screen.dynamicvillages.tavern.tip.bard.how", "Give a villager the Bard job for music in the evening.")));
        }
        if (room.chairs().isEmpty()) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.chairs", "No chairs"),
                    Tr.s("screen.dynamicvillages.tavern.tip.chairs.how", "Put chairs at tables so guests can sit down.")));
        }
        if (room.toastPairs() == 0) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.toast", "No chairs for a toast"),
                    Tr.s("screen.dynamicvillages.tavern.tip.toast.how", "Put two chairs side by side facing the same way, or facing each other across a table.")));
        }
        if (room.wrestleSpots() == 0) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.wrestle", "No arm wrestling"),
                    Tr.s("screen.dynamicvillages.tavern.tip.wrestle.how", "Put two chairs facing each other with one bare table block between them.")));
        }
        if (room.diceTables() == 0) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.dice", "No dice table"),
                    Tr.s("screen.dynamicvillages.tavern.tip.dice.how", "Put two or more chairs facing the same bare table block, or two table blocks side by side.")));
        }
        if (room.barTiles().isEmpty()) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.bar", "No bar"),
                    Tr.s("screen.dynamicvillages.tavern.tip.bar.how", "Put down a row of full blocks with free floor beside it and nothing on top.")));
        }
        if (room.standing() <= LITTLE_STANDING) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.standing", "Little room to stand"),
                    Tr.s("screen.dynamicvillages.tavern.tip.standing.how", "Leave more open floor. Every %s free tiles hold one more standing guest.", TavernLifeBalance.STAND_TILES_PER_GUEST)));
        }
        if (room.beds().isEmpty()) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.beds", "No guest beds"),
                    room.villagerBeds() > 0
                            ? Tr.s("screen.dynamicvillages.tavern.tip.beds.taken", "The beds here belong to villagers. Add more so visitors can stay the night.")
                            : Tr.s("screen.dynamicvillages.tavern.tip.beds.how", "Put beds inside so a visiting merchant or nomads can stay the night.")));
        } else if (room.chest() == null) {
            tips.add(new Tip(TIP, Tr.s("screen.dynamicvillages.tavern.tip.chest", "No chest"),
                    Tr.s("screen.dynamicvillages.tavern.tip.chest.how", "Put a chest or barrel inside. Guests who slept here leave their thanks in it.")));
        }
        return tips;
    }

    /** The least standing room a tavern gives, however full its floor is. */
    private static final int LITTLE_STANDING = TavernLifeBalance.STAND_MIN;

    // =========================================================================
    // Layout
    // =========================================================================

    private static String resetLabel() { return Tr.s("screen.dynamicvillages.storage.reset_view", "Reset view"); }
    private int viewLeft() { return leftPos + PAD + 1; }
    private int viewTop() { return topPos + HEADER_H + 1; }
    private int viewRight() { return sideLeft() - 7; }
    private int viewBottom() { return topPos + imageHeight - PAD - FOOTER_H - 1; }
    private int sideLeft() { return leftPos + imageWidth - PAD - SIDE_W; }
    private int sideTop() { return topPos + HEADER_H; }
    private int sideBottom() { return topPos + imageHeight - PAD; }
    private int contentX() { return sideLeft() + 6; }
    private int fullWidth() { return SIDE_W - 12; }
    private int resetWidth() { return 26 + font.width(resetLabel()); }
    private int resetX() { return leftPos + imageWidth - PAD - resetWidth(); }
    private static String mayorLabel() { return Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor"); }
    private boolean fromMayor() { return menu.mayorId() >= 0; }
    private int mayorWidth() { return 26 + font.width(mayorLabel()); }
    private int mayorX() { return resetX() - TAB_GAP - mayorWidth(); }
    /** Where the floor buttons must stop: before the Mayor button when there is one, else before Reset. */
    private int floorsRight() { return (fromMayor() ? mayorX() : resetX()) - TAB_GAP; }
    private int headerY() { return topPos + 4; }
    private int tabY() { return sideTop() + 6 + CARD_H + 6; }
    private int bandTop() { return tabY() + TAB_H + 6; }
    private int bandBottom() { return sideBottom() - 6; }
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
        // made ready here: a new snapshot's view, what the hovered line lights up, and an empty list for this
        // frame's buttons and hover texts (cleared any later, they would be gone before a hover or a click
        // reads them).
        if (menu.version() != seenVersion) {
            seenVersion = menu.version();
            buildRoom();
        }
        // The line under the mouse as it was drawn last frame lights up what it counts.
        Hit under = view.isDragging() || draggingBar ? null : hitAt(mouseX, mouseY);
        lit = under == null ? Set.of() : new HashSet<>(under.lights());
        hits.clear();
        int x = leftPos, y = topPos;
        graphics.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, StorageUi.OUTER);
        graphics.fill(x, y, x + imageWidth, y + imageHeight, StorageUi.PANEL);
        graphics.fakeItem(new ItemStack(ModItems.TAVERN.get()), x + PAD, y + 6);
        LegacyGui.text(graphics, font, title, x + PAD + 20, y + 10, StorageUi.TEXT, false);
        floorButtons(graphics, mouseX, mouseY);
        headerButton(graphics, resetX(), resetWidth(), Items.COMPASS, resetLabel(), false, mouseX, mouseY, view::resetCamera);
        if (fromMayor()) {
            headerButton(graphics, mayorX(), mayorWidth(), Items.WRITABLE_BOOK, mayorLabel(), false, mouseX, mouseY, this::backToMayor);
        }

        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.render(graphics, font);
        if (!roomShown) {
            LegacyGui.centeredText(graphics, font, trim(Tr.s("screen.dynamicvillages.room.unavailable", "Room unavailable now"),
                    viewRight() - viewLeft() - 8), (viewLeft() + viewRight()) / 2, (viewTop() + viewBottom()) / 2 - 4, StorageUi.MUTED);
        }
        renderKey(graphics);

        graphics.fill(sideLeft(), sideTop(), sideLeft() + SIDE_W, sideBottom(), StorageUi.PANEL_DARK);
        renderSidePanel(graphics, mouseX, mouseY);
    }

    /** One button per floor for a tavern with an upstairs. */
    private void floorButtons(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (storeys.size() < 2) return;
        int x = leftPos + PAD + 20 + font.width(title) + TAB_GAP * 2;
        for (int i = -1; i < storeys.size(); i++) {
            String label = i < 0 ? Tr.s("screen.dynamicvillages.room.all_floors", "All floors")
                    : Tr.s("screen.dynamicvillages.room.floor", "Floor %s", i + 1);
            int width = font.width(label) + 16;
            if (x + width > floorsRight()) return;
            int pick = i;
            headerButton(graphics, x, width, null, label, storey == i, mouseX, mouseY, () -> {
                storey = pick;
                buildRoom();
            });
            x += width + TAB_GAP;
        }
    }

    private void backToMayor() {
        MayorStatsScreen.returnToBuilding(menu.mayorId(), menu.frameId());
        ClientPacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(menu.mayorId()));
    }

    private void headerButton(GuiGraphicsExtractor graphics, int x, int width, @Nullable Item icon, String label, boolean selected,
                              int mouseX, int mouseY, Runnable action) {
        int y = headerY();
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 20);
        graphics.fill(x, y, x + width, y + 20, selected ? StorageUi.ACCENT : hover ? StorageUi.BUTTON_HOVER_BORDER : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 19, selected ? StorageUi.ROW_SELECTED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        int content = x + (width - (icon != null ? 20 : 0) - font.width(label)) / 2;
        if (icon != null) {
            graphics.fakeItem(new ItemStack(icon), content, y + 2);
            content += 20;
        }
        LegacyGui.text(graphics, font, label, content, y + 6, StorageUi.TEXT, false);
        hit(x, y, width, 20, action, List.of(), List.of());
    }

    /** What the coloured tiles are, with the camera controls when there is room. */
    private void renderKey(GuiGraphicsExtractor graphics) {
        int x = viewLeft(), y = viewBottom() + 5;
        x = keyEntry(graphics, x, y, BAND, Tr.s("screen.dynamicvillages.tavern.key.band", "Band"));
        x = keyEntry(graphics, x, y, BAR, Tr.s("screen.dynamicvillages.tavern.key.bar", "Bar spot"));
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
    private void hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                     Collection<BlockPos> lights) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip, lights));
    }

    private void renderSidePanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Snapshot tavern = menu.snapshot();
        Room room = tavern.room();
        List<Tip> tips = tips(tavern);
        int x = contentX(), y = sideTop() + 6, width = fullWidth();
        boolean ready = tavern.trouble() == TavernRoomMenu.Trouble.NONE;
        StorageUi.row(graphics, x, y, width, CARD_H, false, false);
        graphics.fill(x + 1, y + 1, x + 3, y + CARD_H - 1, ready ? OK : BAD);
        graphics.fakeItem(new ItemStack(ModItems.TAVERN.get()), x + 8, y + 12);
        String status = switch (tavern.trouble()) {
            case NONE -> Tr.s("screen.dynamicvillages.tavern.status.ready", "Ready for the evening");
            case ROOM -> Tr.s("screen.dynamicvillages.tavern.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.tavern.tip.way", "Villagers can't get here");
        };
        LegacyGui.text(graphics, font, trim(status, width - 36), x + 30, y + 6, ready ? StorageUi.TEXT : StorageUi.DENIED, false);
        if (room.loaded()) {
            LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.tavern.card.guests", "Room for %s guests",
                    room.chairs().size() + room.outsideChairs() + room.standing()), width - 36), x + 30, y + 17, StorageUi.MUTED, false);
            LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.tavern.card.here", "Here now: %s", tavern.people().size()), width - 36),
                    x + 30, y + 28, StorageUi.MUTED, false);
        }
        hit(x, y, width, CARD_H, null, Tr.lines("screen.dynamicvillages.tavern.card.tip",
                "Guests come in the evening, after work.\nChairs inside, chairs near the door\nand open floor decide how many fit."), List.of());

        int third = (width - 4) / 3;
        tabButton(graphics, TAB_ROOM, x, third, Tr.s("screen.dynamicvillages.tavern.tab.room", "Room"), mouseX, mouseY);
        tabButton(graphics, TAB_TIPS, x + third + 2, third, tips.isEmpty() ? Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips")
                : Tr.s("screen.dynamicvillages.tavern.tab.tips_count", "Tips (%s)", tips.size()), mouseX, mouseY);
        tabButton(graphics, TAB_PEOPLE, x + (third + 2) * 2, width - (third + 2) * 2, Tr.s("screen.dynamicvillages.tavern.tab.people", "Guests"), mouseX, mouseY);

        scroll = Mth.clamp(scroll, 0, scrollMax());
        int bandTop = bandTop(), bandBottom = bandBottom();
        int hoverY = mouseY >= bandTop && mouseY < bandBottom ? mouseY : Integer.MIN_VALUE / 2;
        int top = bandTop - scroll;
        hitTop = bandTop;
        hitBottom = bandBottom;
        graphics.enableScissor(sideLeft(), bandTop, sideLeft() + SIDE_W, bandBottom);
        int end;
        try {
            end = switch (tab) {
                case TAB_TIPS -> renderTips(graphics, tips, room, x, top, bandWidth());
                case TAB_PEOPLE -> renderPeople(graphics, tavern, x, top, bandWidth(), mouseX, hoverY);
                default -> renderRoom(graphics, tavern, x, top, bandWidth(), mouseX, hoverY);
            };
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

    private void tabButton(GuiGraphicsExtractor graphics, int index, int x, int width, String label, int mouseX, int mouseY) {
        boolean hover = tab != index && StorageUi.inside(mouseX, mouseY, x, tabY(), width, TAB_H);
        StorageUi.segment(graphics, font, x, tabY(), width, TAB_H, trim(label, width - 4), tab == index, hover);
        hit(x, tabY(), width, TAB_H, () -> {
            if (tab != index) scroll = 0;
            tab = index;
        }, List.of(), List.of());
    }

    /** What the tavern has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphicsExtractor graphics, Snapshot tavern, int x, int y, int width, int mouseX, int mouseY) {
        Room room = tavern.room();
        if (tavern.trouble() == TavernRoomMenu.Trouble.ROOM) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.no_room", "There is no closed room to look at. The Tips say what to check."), x, y, width, StorageUi.MUTED);
        }
        if (!room.loaded()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.not_loaded", "This part of the village is not loaded, so the room can't be counted now."), x, y, width, StorageUi.MUTED);
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.music", "Music"), x, y);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.stage", "Note blocks, jukeboxes"), room.stages().size() + "", 0, room.stages(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.stage.tip", "The bard's stage.\nOne is enough."));
        y = renderStage(graphics, room, x, y, width, mouseX, mouseY);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.band", "Band places"), Tr.s("screen.dynamicvillages.tavern.of", "%1$s of %2$s", room.band().size(), BardActivity.BAND_MOST), BAND, room.band(), x, y, width, mouseX, mouseY, bandTip());
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.bards", "Bards in the village"), tavern.bards() < 0 ? "?" : tavern.bards() + "", 0, List.of(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.bards.tip", "Only bards that are close enough\nto be loaded are counted."));

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.places", "Places for guests"), x, y + 5);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.chairs", "Chairs inside"), room.chairs().size() + "", 0, room.chairs(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.chairs.tip", "Guests take these first."));
        if (!room.stuckChairs().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.stuck", "Chairs nobody can use"), room.stuckChairs().size() + "", BAD, room.stuckChairs(), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.tavern.view.stuck", "Nobody can sit here.\nKeep a free tile next to this chair."));
        }
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.outside", "Chairs near the door"), room.outsideChairs() + "", 0, List.of(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.outside.tip", "Chairs outside, up to %s blocks\nfrom the door. Guests sit there\nwhen the inside is full.", TavernRoomReport.OUTSIDE_REACH));
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.standing", "Standing guests"), room.standing() + "", 0, List.of(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.standing.tip", "Every %s free floor tiles hold one.\nTiles by the door and in front\nof chairs do not count.", TavernLifeBalance.STAND_TILES_PER_GUEST));
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.bar", "Bar spots"), room.barTiles().size() + "", BAR, room.barTiles(), x, y, width, mouseX, mouseY, barTip());

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.fun", "Fun at the tables"), x, y + 5);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.toast", "Chair pairs for a toast"), room.toastPairs() + "", 0, room.toastChairs(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.toast.tip", "Two chairs side by side facing the same way,\nor facing each other up to %s blocks apart.", TavernTables.ACROSS_MAX_BLOCKS));
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.wrestle", "Arm wrestling tables"), room.wrestleSpots() + "", 0, room.wrestleTables(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.wrestle.tip", "Two chairs facing each other with\none bare table block between them."));
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.dice", "Dice tables"), room.diceTables() + "", 0, room.diceBlocks(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.dice.tip", "Two or more chairs facing one bare table block,\nor two table blocks side by side."));

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.night", "Staying the night"), x, y + 5);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.beds", "Guest beds"), room.beds().size() + "", 0, room.beds(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.beds.tip", "For a visiting merchant or nomads.\nNomads only use them when there is\na free bed for each of them."));
        for (BedGuest guest : tavern.beds()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.bed_taken", "Taken for tonight"), nameOf(guest), 0, List.of(guest.bed()), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.tavern.row.bed_taken.tip", "Guests pick their beds in the evening.\nEach bed is free again in the morning."));
        }
        if (room.villagerBeds() > 0) {
            y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.villager_beds", "Beds of villagers"), room.villagerBeds() + "", 0, List.of(), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.tavern.row.villager_beds.tip", "Villagers live in these,\nso visitors leave them alone."));
        }
        return count(graphics, Tr.s("screen.dynamicvillages.tavern.row.chest", "Thank you chest"), room.chest() == null ? Tr.s("screen.dynamicvillages.tavern.no", "No") : Tr.s("screen.dynamicvillages.tavern.yes", "Yes"),
                0, room.chest() == null ? List.of() : List.of(room.chest()), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.chest.tip", "A chest or barrel in the room.\nGuests who slept here leave\nfood or emeralds in it."));
    }

    /** Which note block or jukebox is the stage: only a line when there is a choice, a button back when the player made one. */
    private int renderStage(GuiGraphicsExtractor graphics, Room room, int x, int y, int width, int mouseX, int mouseY) {
        if (!canPick() && room.picked() == null) return y;
        boolean picked = room.picked() != null, gone = picked && !room.picked().equals(room.stage());
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.stage_used", "The stage"),
                picked && !gone ? Tr.s("screen.dynamicvillages.tavern.stage.picked", "Your pick") : Tr.s("screen.dynamicvillages.tavern.stage.automatic", "Automatic"),
                0, room.stage() == null ? List.of() : List.of(room.stage()), x, y, width, mouseX, mouseY, !menu.rights().mayChange() ? lockedTip()
                : canPick() ? Tr.lines("screen.dynamicvillages.tavern.row.stage_used.tip", "The band plays round this one.\nClick another note block or jukebox\nin the room to move the stage.\nA band that is playing now stays put.")
                : Tr.lines("screen.dynamicvillages.tavern.row.stage_used.one", "The band plays round this one."));
        if (!picked) return y;
        if (gone) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.stage.gone", "The block you picked is gone, so the band uses another one until it is back."), x + 3, y + 2, width - 3, StorageUi.GOLD);
        }
        if (!menu.rights().mayChange()) return y;
        y += 2;
        StorageUi.button(graphics, font, x, y, width, TAB_H, Tr.s("screen.dynamicvillages.tavern.stage.automatic", "Automatic"),
                StorageUi.inside(mouseX, mouseY, x, y, width, TAB_H), true);
        hit(x, y, width, TAB_H, () -> pickStage(null), Tr.lines("screen.dynamicvillages.tavern.stage.automatic.tip", "Let the game choose the stage again."), List.of());
        return y + TAB_H + 2;
    }

    /** One counted line; {@code color} 0 leaves out the swatch. */
    private int count(GuiGraphicsExtractor graphics, String label, String value, int color, Collection<BlockPos> lights, int x, int y,
                      int width, int mouseX, int mouseY, List<Component> tooltip) {
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H);
        if (hover) graphics.fill(x, y, x + width, y + ROW_H, StorageUi.ROW_HOVER);
        int text = x + 3;
        if (color != 0) {
            graphics.fill(text, y + 3, text + 6, y + 9, color);
            text += 10;
        }
        int valueX = x + width - 3 - font.width(value);
        LegacyGui.text(graphics, font, trim(label, valueX - text - 4), text, y + 3, StorageUi.MUTED, false);
        LegacyGui.text(graphics, font, value, valueX, y + 3, StorageUi.TEXT, false);
        hit(x, y, width, ROW_H, null, tooltip, lights);
        return y + ROW_H;
    }

    /** What is worth adding and how, the broken things first. */
    private int renderTips(GuiGraphicsExtractor graphics, List<Tip> tips, Room room, int x, int y, int width) {
        if (tips.isEmpty()) {
            return drawNote(graphics, room.loaded()
                    ? Tr.s("screen.dynamicvillages.tavern.tips.none", "Nothing is missing. This tavern has everything guests like.")
                    : Tr.s("screen.dynamicvillages.tavern.not_loaded", "This part of the village is not loaded, so the room can't be counted now."),
                    x, y, width, room.loaded() ? OK : StorageUi.MUTED);
        }
        for (Tip tip : tips) {
            graphics.fill(x, y + 1, x + 6, y + 7, tip.color());
            y = drawNote(graphics, tip.title(), x + 10, y, width - 10, tip.color() == BAD ? StorageUi.DENIED : StorageUi.GOLD);
            y = drawNote(graphics, tip.how(), x + 10, y + 1, width - 10, StorageUi.MUTED) + 5;
        }
        return y;
    }

    /** Who comes tonight, who is in the room now, then the names on the list who are not and those turned away. */
    private int renderPeople(GuiGraphicsExtractor graphics, Snapshot tavern, int x, int y, int width, int mouseX, int mouseY) {
        Tonight tonight = tavern.tonight();
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.tonight", "Tonight"), x, y);
        if (tonight.state() == ListState.NOT_YET) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.tonight.not_yet", "The village plans its evening when work ends. Look again then."), x, y, width, StorageUi.MUTED);
        } else if (tonight.state() == ListState.WITHOUT) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.tonight.without", "Tonight was planned without this tavern. Look again tomorrow evening."), x, y, width, StorageUi.MUTED);
        } else {
            y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.coming", "Villagers coming"), tonight.coming().size() + "", 0, List.of(), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.tavern.row.coming.tip", "They come at different times, so more\ncan come than fit at once. Visitors and\nthe bards who play are not counted."));
            if (tonight.state() == ListState.WHOLE) {
                int away = tonight.away().size();
                y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.away", "Turned away, full"), away + "", away > 0 ? TIP : 0, List.of(), x, y, width, mouseX, mouseY,
                        Tr.lines("screen.dynamicvillages.tavern.row.away.tip", "They wanted to come, but there was no room.\nChairs and free floor let more in."));
            }
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.here", "Here now"), x, y + 5);
        y = renderHere(graphics, tavern, x, y, width, mouseX, mouseY);
        List<Guest> elsewhere = tonight.coming().stream().filter(guest -> !guest.here()).toList();
        if (!elsewhere.isEmpty()) {
            y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.coming", "On the list, not inside now"), x, y + 5);
            for (Guest guest : elsewhere) {
                y = count(graphics, guest.name(), roleOf(guest), 0, List.of(), x, y, width, mouseX, mouseY, List.of(Component.literal(guest.name())));
            }
        }
        if (!tonight.away().isEmpty()) {
            y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.away", "Turned away tonight"), x, y + 5);
            for (Guest guest : tonight.away()) {
                String instead = switch (guest.instead()) {
                    case LIBRARY -> Tr.s("screen.dynamicvillages.tavern.instead.library", "Library");
                    case VISIT -> Tr.s("screen.dynamicvillages.tavern.instead.visit", "Visits someone");
                    case NOTHING -> "";
                };
                y = count(graphics, guest.name(), instead, 0, List.of(), x, y, width, mouseX, mouseY, List.of(Component.literal(guest.name())));
            }
        }
        return y;
    }

    private static String roleOf(Guest guest) {
        if (guest.job() == null) return "";
        return guest.job() == Profession.NONE ? Tr.s("screen.dynamicvillages.tavern.people.no_job", "No job") : guest.job().shownName();
    }

    private int renderHere(GuiGraphicsExtractor graphics, Snapshot tavern, int x, int y, int width, int mouseX, int mouseY) {
        if (tavern.people().isEmpty() && !tavern.room().loaded()) {
            // Looked at through the Mayor from far away: nobody there can be seen.
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.people.far", "Too far away to see who is there."), x, y, width, StorageUi.MUTED);
        }
        if (tavern.people().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.people.none", "Nobody is here now. Guests come in the evening, after work."), x, y, width, StorageUi.MUTED);
        }
        for (Person person : tavern.people()) {
            String sits = person.seated() ? Tr.s("screen.dynamicvillages.tavern.people.sits", "Sitting") : Tr.s("screen.dynamicvillages.tavern.people.stands", "Standing");
            y = count(graphics, nameOf(person), roleOf(person), 0, List.of(targetOf(person)), x, y, width, mouseX, mouseY,
                    List.of(Component.literal(nameOf(person)), Component.literal(sits)));
        }
        return y;
    }

    private int heading(GuiGraphicsExtractor graphics, String label, int x, int y) {
        LegacyGui.text(graphics, font, label, x, y, StorageUi.GOLD, false);
        return y + 11;
    }

    private int drawNote(GuiGraphicsExtractor graphics, String note, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(Component.literal(note), width)) {
            LegacyGui.text(graphics, font, line, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    private String trim(String value, int width) {
        return StorageUi.trim(font, value, width);
    }

    private static int dim(int color) {
        return 0xFF000000 | ((color >> 16 & 255) * 2 / 5) << 16 | ((color >> 8 & 255) * 2 / 5) << 8 | (color & 255) * 2 / 5;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The background, drawn just before this, built the view and this frame's hits. The hover is read after
        // this pass, when the view is painted.
        boolean dragging = view.isDragging() || draggingBar;
        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.setHovered(dragging ? null : view.pick(mouseX, mouseY));
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (dragging) return;
        Hit hit = hitAt(mouseX, mouseY);
        List<Component> lines = hit != null ? hit.tooltip()
                : view.hovered() == null ? List.of() : viewTips.getOrDefault(view.hovered(), List.of());
        if (!lines.isEmpty()) graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    /** The topmost area under the mouse. */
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
        if (view.endDrag(button)) {
            // A click, not a drag: another note block or jukebox becomes the stage.
            BlockPos hit = view.pick(mouseX, mouseY);
            if (hit != null && canPick() && room().stages().contains(hit) && !hit.equals(room().picked()) && menu.rights().mayChange()) {
                pickStage(hit);
            }
        }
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
