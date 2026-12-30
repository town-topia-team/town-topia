package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.InfirmaryRoomPayloads;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.ui.InfirmaryRoomMenu;
import com.alex.test.ui.InfirmaryRoomMenu.Snapshot;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.villagers.cleric.behavior.FightPotions;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Goods;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Healer;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.OrderState;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Ordered;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Patient;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Room;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrderRules;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An Infirmary's window, from its token or the Mayor (12-26): the room as it stands, turning, with whoever is in it
 * live. Patients: who is hurt, how badly, who lies in which bed. Brewing: the clerics' bottles, the brew under way and
 * what is there to brew with. Orders: potions for the player, laid on the Infirmary's shelf. Hovering a line lights up its bed, stand or villager in the room.
 *
 * <p>Built like the Tavern's window: buttons and hover texts are {@code Hit}s made anew every frame.
 */
public final class InfirmaryRoomScreen extends AbstractContainerScreen<InfirmaryRoomMenu> {
    private static final int PAD = 8, HEADER_H = 28, FOOTER_H = 16, SIDE_W = 176, CARD_H = 40, TAB_H = 16, TAB_GAP = 4;
    private static final int LINE = 10, ROW_H = 13, PATIENT_H = 26, ORDER_H = 44, KIND_H = 18, BAR_W = 4, SCROLL_STEP = 14, REBUILD_TICKS = 20;
    private static final int OK = StorageUi.ACCENT, WARN = 0xFFE6B84A, BAD = 0xFFC7342B, HEALTH = 0xFFD9453C, BREW = 0xFF4FA3C7;

    private static final float[] HOVER_TINT = {1f, 0.95f, 0.8f};
    private static final float[] LIT_TINT = {1f, 0.86f, 0.4f};
    private static final float[] DIM_TINT = {0.4f, 0.4f, 0.4f};

    private static final int TAB_PATIENTS = 0, TAB_BREWING = 1, TAB_ORDERS = 2;

    /** A clickable or hoverable area of the last frame; {@code lights}: what it lights up in the room. */
    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                       Collection<BlockPos> lights) {}

    private final RoomSchematicView view = new RoomSchematicView(new RoomSchematicView.Styler() {
        @Override public float[] tint(BlockPos target, boolean hovered) {
            if (!lit.isEmpty()) return lit.contains(target) ? LIT_TINT : DIM_TINT;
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
    /** Everything the last build read from the world: equal keys draw the same blocks. */
    @Nullable private List<Object> builtBlocks;
    private int seenVersion, ticks;
    private int tab, scroll, contentHeight;
    private int hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;
    private boolean draggingBar, roomShown;

    public InfirmaryRoomScreen(InfirmaryRoomMenu menu, Inventory inventory, Component title) {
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

    /** Somebody walking in or a moved chest shows within a second, before the server's next look. */
    @Override protected void containerTick() {
        super.containerTick();
        if (++ticks % REBUILD_TICKS == 0) buildRoom();
    }

    private Room room() { return menu.snapshot().room(); }

    // =========================================================================
    // Room model
    // =========================================================================

    private void buildRoom() {
        Room room = room();
        ClientLevel world = Minecraft.getInstance().level;
        ClientLevel source = world != null && world.isLoaded(menu.doorPos()) ? world : null;
        List<Object> key = blockKey(source, room);
        if (key.equals(builtBlocks)) view.clearKeepingBlocks();
        else view.clear();
        builtBlocks = key;
        viewTips.clear();

        List<BlockPos> tiles = room.floor();
        roomShown = !tiles.isEmpty();
        if (!roomShown) {
            view.finish();
            return;
        }

        // Every piece of furniture, and what hovering it stands for (null: nothing special).
        Map<BlockPos, BlockPos> pieces = new LinkedHashMap<>();
        for (List<BlockPos> beds : List.of(room.beds(), room.spareBeds())) {
            for (BlockPos head : beds) {
                pieces.put(head, head);
                BlockPos foot = TavernRoomScreen.footOf(source, head);
                if (foot != null) pieces.put(foot, head);
            }
        }
        for (BlockPos pos : room.stands()) pieces.put(pos, pos);
        for (BlockPos pos : room.shelves()) pieces.put(pos, pos);
        if (source != null) for (BlockPos pos : TavernRoomScreen.otherFurniture(source, tiles, pieces.keySet())) pieces.putIfAbsent(pos, null);

        Set<BlockPos> objects = pieces.keySet();
        List<BlockPos> doors = RoomSchematicView.doorCells(source, menu.doorPos());
        Set<BlockPos> floor = RoomSchematicView.fillFloor(tiles, objects);
        Set<BlockPos> inside = new HashSet<>(floor);
        inside.addAll(objects);
        inside.addAll(doors);
        view.centerOn(inside);
        view.addShell(source, floor, inside, doors, menu.doorPos(), "D");
        if (source != null) {
            for (BlockPos tile : RanchRoomScreen.coverings(source, floor)) {
                if (!objects.contains(tile)) view.addDraw(source, tile, 0, null);
            }
        }
        pieces.forEach((pos, target) -> addPiece(source, pos, target, objects));
        if (world != null) {
            for (Patient patient : menu.snapshot().patients()) addPerson(world, patient.entityId(), floor);
            for (Healer healer : menu.snapshot().healers()) addPerson(world, healer.entityId(), floor);
        }
        view.finish();
        describe(source, room);
    }

    /** The block itself with what stands on it, or a plain box when the world does not have it. */
    private void addPiece(@Nullable ClientLevel world, BlockPos pos, @Nullable BlockPos target, Set<BlockPos> pieces) {
        if (world != null && view.addDraw(world, pos, 0, target)) {
            view.addBlockBox(pos, 0, 1, target, null);
            BlockPos up = pos.above();
            if (!pieces.contains(up) && TavernRoomScreen.isLow(world, up)) view.addDraw(world, up, 0, target);
            return;
        }
        view.addBox(pos.getX() + 0.1, pos.getY(), pos.getZ() + 0.1, pos.getX() + 0.9, pos.getY() + 0.7, pos.getZ() + 0.9,
                RoomSchematicView.WALL, target, null, 0, true);
    }

    /** Somebody in the room, live: drawn where they are each frame. Those elsewhere are only in the list. */
    private void addPerson(ClientLevel world, int entityId, Set<BlockPos> floor) {
        Entity entity = world.getEntity(entityId);
        if (entity == null) return;
        BlockPos at = entity.blockPosition();
        boolean inside = false;
        for (int up = -1; up <= 1 && !inside; up++) {
            for (int dx = -1; dx <= 1 && !inside; dx++) for (int dz = -1; dz <= 1 && !inside; dz++) {
                inside = (dx == 0 && dz == 0 || entity.getPose() == net.minecraft.world.entity.Pose.SLEEPING) && floor.contains(at.offset(dx, up, dz));
            }
        }
        if (inside) view.addEntity(entityId, entity.getType(), targetOf(entityId), 0);
    }

    /** People have no tile of their own in the view: a made-up cell far below the world names each. */
    private static BlockPos targetOf(int entityId) {
        return new BlockPos(entityId, -100000, 0);
    }

    /** The room's lists and the state of every block in and round the room. */
    private List<Object> blockKey(@Nullable ClientLevel source, Room room) {
        List<Object> key = new ArrayList<>();
        key.add(source != null);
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

    // =========================================================================
    // Hover texts of the room
    // =========================================================================

    private void describe(@Nullable ClientLevel world, Room room) {
        tip(menu.doorPos(), Tr.lines("screen.dynamicvillages.room.door", "Door"));
        for (BlockPos bed : room.beds()) {
            tip(bed, named(world, bed));
            Patient patient = inBed(bed);
            if (patient == null) tip(bed, Tr.lines("screen.dynamicvillages.infirmary.view.bed", "Free. A hurt villager can lie down here."));
            else tip(bed, List.of(Component.literal(patient.name())), List.of(Component.literal(careOf(patient))));
        }
        for (BlockPos bed : room.spareBeds()) {
            tip(bed, named(world, bed), Tr.lines("screen.dynamicvillages.infirmary.view.spare_bed", "Not used.\nAn Infirmary takes six patients at most."));
        }
        for (BlockPos stand : room.stands()) {
            tip(stand, named(world, stand));
            Healer at = null;
            for (Healer healer : menu.snapshot().healers()) if (stand.equals(healer.stand())) at = healer;
            if (at != null && at.percent() >= 0) tip(stand, List.of(Component.literal(at.name())), List.of(Component.literal(brewOf(at) + " " + at.percent() + "%")));
            else tip(stand, Tr.lines("screen.dynamicvillages.infirmary.view.stand", "The cleric brews here.\nWhat you put in stays yours."));
        }
        for (BlockPos shelf : room.shelves()) {
            tip(shelf, named(world, shelf), Tr.lines("screen.dynamicvillages.infirmary.view.shelf", "A chest of the Infirmary.\nPotions you order are laid in here."));
        }
        for (Patient patient : menu.snapshot().patients()) tip(targetOf(patient.entityId()), patientTip(patient));
        for (Healer healer : menu.snapshot().healers()) {
            if (viewTips.containsKey(targetOf(healer.entityId()))) continue;
            tip(targetOf(healer.entityId()), List.of(Component.literal(healer.name()), Component.literal(Profession.CLERIC.shownName())));
        }
    }

    @Nullable private Patient inBed(BlockPos bed) {
        for (Patient patient : menu.snapshot().patients()) if (bed.equals(patient.bed())) return patient;
        return null;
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

    // =========================================================================
    // Words
    // =========================================================================

    private static String careOf(Patient patient) {
        if (patient.visited()) return Tr.s("screen.dynamicvillages.infirmary.care.visited", "The cleric is with them");
        return switch (patient.care()) {
            case ON_THE_GROUND -> Tr.s("screen.dynamicvillages.infirmary.care.ground", "On the ground!");
            case IN_BED -> Tr.s("screen.dynamicvillages.infirmary.care.bed", "In bed");
            case ASLEEP_IN_BED -> Tr.s("screen.dynamicvillages.infirmary.care.asleep", "Asleep in bed");
            case ON_THE_WAY -> Tr.s("screen.dynamicvillages.infirmary.care.way", "On the way to bed");
            case NO_FREE_BED -> Tr.s("screen.dynamicvillages.infirmary.care.no_bed", "Hurt, no free bed");
            case UP -> Tr.s("screen.dynamicvillages.infirmary.care.up", "Hurt, still up");
        };
    }

    private static List<Component> patientTip(Patient patient) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(patient.name()));
        if (patient.job() != Profession.NONE) lines.add(Component.literal(patient.job().shownName()));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.health", "Health: %s of %s", patient.health(), patient.maxHealth())));
        lines.add(Component.literal(careOf(patient)));
        // Only of one who does: up and about, waiting for a bed or a bell, he is not resting.
        boolean toBed = patient.bed() != null;
        if (patient.savedToday() && !toBed) lines.addAll(Tr.lines("screen.dynamicvillages.infirmary.saved_up.tip", "The cleric saved them today."));
        else if (patient.savedToday()) lines.addAll(Tr.lines("screen.dynamicvillages.infirmary.saved.tip", "The cleric saved them today.\nThey rest in bed until morning."));
        else if (patient.secondsLeft() >= 0) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.left", "Up again in about %s s, sooner with the cleric's help", patient.secondsLeft())));
        }
        return lines;
    }

    private static String brewOf(Healer healer) {
        if (healer.order() != null && healer.fight()) return Tr.s("screen.dynamicvillages.infirmary.brew.fight", "For the next fight: %s", nameOf(healer.order()));
        if (healer.order() != null) return Tr.s("screen.dynamicvillages.infirmary.brew.order", "For an order: %s", nameOf(healer.order()));
        return healer.strong() ? Tr.s("screen.dynamicvillages.infirmary.brew.potions", "Brewing healing potions")
                : Tr.s("screen.dynamicvillages.infirmary.brew.herbs", "Brewing herb bottles");
    }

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

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        graphics.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, StorageUi.OUTER);
        graphics.fill(x, y, x + imageWidth, y + imageHeight, StorageUi.PANEL);
        graphics.renderFakeItem(new ItemStack(ModItems.INFIRMARY.get()), x + PAD, y + 6);
        graphics.drawString(font, trim(title.getString(), (fromMayor() ? Math.min(mayorX(), resetX()) : resetX()) - (x + PAD + 20) - 6), x + PAD + 20, y + 10, StorageUi.TEXT, false);
        headerButton(graphics, resetX(), resetWidth(), Items.COMPASS, resetLabel(), false, mouseX, mouseY, view::resetCamera);
        if (fromMayor()) {
            headerButton(graphics, mayorX(), mayorWidth(), Items.WRITABLE_BOOK, mayorLabel(), false, mouseX, mouseY, this::backToMayor);
        }

        view.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
        view.render(graphics, font);
        if (!roomShown) {
            graphics.drawCenteredString(font, trim(Tr.s("screen.dynamicvillages.room.unavailable", "Room unavailable now"),
                    viewRight() - viewLeft() - 8), (viewLeft() + viewRight()) / 2, (viewTop() + viewBottom()) / 2 - 4, StorageUi.MUTED);
        }
        renderKey(graphics);

        graphics.fill(sideLeft(), sideTop(), sideLeft() + SIDE_W, sideBottom(), StorageUi.PANEL_DARK);
        renderSidePanel(graphics, mouseX, mouseY);
    }

    private void backToMayor() {
        MayorStatsScreen.returnToBuilding(menu.mayorId(), menu.frameId());
        PacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(menu.mayorId()));
    }

    private void headerButton(GuiGraphics graphics, int x, int width, @Nullable Item icon, String label, boolean selected,
                              int mouseX, int mouseY, Runnable action) {
        int y = headerY();
        boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, 20);
        graphics.fill(x, y, x + width, y + 20, selected ? StorageUi.ACCENT : hover ? StorageUi.BUTTON_HOVER_BORDER : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 19, selected ? StorageUi.ROW_SELECTED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        int content = x + (width - (icon != null ? 20 : 0) - font.width(label)) / 2;
        if (icon != null) {
            graphics.renderFakeItem(new ItemStack(icon), content, y + 2);
            content += 20;
        }
        graphics.drawString(font, label, content, y + 6, StorageUi.TEXT, false);
        hit(x, y, width, 20, action, List.of(), List.of());
    }

    /** The camera controls, when there is room. */
    private void renderKey(GuiGraphics graphics) {
        String hint = Tr.s("screen.dynamicvillages.storage.view_hint", "Drag: rotate \u2022 Right-drag: pan \u2022 Scroll: zoom");
        if (viewLeft() + font.width(hint) <= viewRight()) {
            graphics.drawString(font, hint, viewRight() - font.width(hint), viewBottom() + 5, StorageUi.MUTED, false);
        }
    }

    /** A clickable or hoverable area, cut to the part of the scrolling band on screen. */
    private void hit(int x, int y, int width, int height, @Nullable Runnable action, List<Component> tooltip,
                     Collection<BlockPos> lights) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip, lights));
    }

    private void renderSidePanel(GuiGraphics graphics, int mouseX, int mouseY) {
        Snapshot now = menu.snapshot();
        int x = contentX(), y = sideTop() + 6, width = fullWidth(), taken = 0;
        for (BlockPos bed : now.room().beds()) if (inBed(bed) != null) taken++;
        boolean ready = now.trouble() == InfirmaryRoomMenu.Trouble.NONE;
        StorageUi.row(graphics, x, y, width, CARD_H, false, false);
        graphics.fill(x + 1, y + 1, x + 3, y + CARD_H - 1, ready ? OK : BAD);
        graphics.renderFakeItem(new ItemStack(ModItems.INFIRMARY.get()), x + 8, y + 12);
        String status = switch (now.trouble()) {
            case NONE -> Tr.s("screen.dynamicvillages.infirmary.status.ready", "Ready for the hurt");
            case ROOM -> Tr.s("screen.dynamicvillages.tavern.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.tavern.tip.way", "Villagers can't get here");
        };
        graphics.drawString(font, trim(status, width - 36), x + 30, y + 6, ready ? StorageUi.TEXT : StorageUi.DENIED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.infirmary.card.beds", "Beds taken: %s of %s", taken, now.room().beds().size()), width - 36),
                x + 30, y + 17, StorageUi.MUTED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.infirmary.card.clerics", "Clerics: %s", now.healers().size()), width - 36),
                x + 30, y + 28, StorageUi.MUTED, false);
        hit(x, y, width, CARD_H, null, Tr.lines("screen.dynamicvillages.infirmary.card.tip",
                "Badly hurt villagers lie down here when it is quiet.\nThey heal in bed, faster with the cleric's help."), List.of());

        int third = (width - 4) / 3;
        tabButton(graphics, TAB_PATIENTS, x, third, Tr.s("screen.dynamicvillages.infirmary.tab.patients", "Patients"), mouseX, mouseY);
        tabButton(graphics, TAB_BREWING, x + third + 2, third, Tr.s("screen.dynamicvillages.infirmary.tab.brewing", "Brewing"), mouseX, mouseY);
        tabButton(graphics, TAB_ORDERS, x + 2 * (third + 2), width - 2 * (third + 2), Tr.s("screen.dynamicvillages.infirmary.tab.orders", "Orders"), mouseX, mouseY);

        scroll = Mth.clamp(scroll, 0, scrollMax());
        int bandTop = bandTop(), bandBottom = bandBottom();
        int hoverY = mouseY >= bandTop && mouseY < bandBottom ? mouseY : Integer.MIN_VALUE / 2;
        int top = bandTop - scroll;
        hitTop = bandTop;
        hitBottom = bandBottom;
        graphics.enableScissor(sideLeft(), bandTop, sideLeft() + SIDE_W, bandBottom);
        int end;
        try {
            end = tab == TAB_BREWING ? renderBrewing(graphics, now, x, top, bandWidth(), mouseX, hoverY)
                    : tab == TAB_ORDERS ? renderOrders(graphics, now, x, top, bandWidth(), mouseX, hoverY)
                    : renderPatients(graphics, now, x, top, bandWidth(), mouseX, hoverY);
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

    private void tabButton(GuiGraphics graphics, int index, int x, int width, String label, int mouseX, int mouseY) {
        boolean hover = tab != index && StorageUi.inside(mouseX, mouseY, x, tabY(), width, TAB_H);
        StorageUi.segment(graphics, font, x, tabY(), width, TAB_H, trim(label, width - 4), tab == index, hover);
        hit(x, tabY(), width, TAB_H, () -> {
            if (tab != index) scroll = 0;
            tab = index;
        }, List.of(), List.of());
    }

    /** Everybody who is hurt or was saved today, worst off first. */
    private int renderPatients(GuiGraphics graphics, Snapshot now, int x, int y, int width, int mouseX, int mouseY) {
        if (now.patients().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.patients.none",
                    "Nobody is badly hurt. Villagers at half their health or less come here when it is quiet."), x, y, width, StorageUi.MUTED);
        }
        for (Patient patient : now.patients()) {
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, PATIENT_H - 2);
            StorageUi.row(graphics, x, y, width, PATIENT_H - 2, false, hover);
            String health = patient.health() + "/" + patient.maxHealth();
            int right = x + width - 5 - font.width(health);
            graphics.drawString(font, trim(patient.name(), right - x - 9), x + 5, y + 4, StorageUi.TEXT, false);
            graphics.drawString(font, health, right, y + 4, StorageUi.TEXT, false);
            boolean bad = patient.care() == com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Care.ON_THE_GROUND;
            graphics.drawString(font, trim(careOf(patient), width - 56), x + 5, y + 14, bad ? StorageUi.DENIED : StorageUi.MUTED, false);
            bar(graphics, x + width - 45, y + 16, 40, patient.health() * 100 / Math.max(1, patient.maxHealth()), HEALTH);
            List<BlockPos> lights = new ArrayList<>(List.of(targetOf(patient.entityId())));
            if (patient.bed() != null) lights.add(patient.bed());
            hit(x, y, width, PATIENT_H - 2, null, patientTip(patient), lights);
            y += PATIENT_H;
        }
        if (now.room().beds().size() < 2) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.more_beds", "Every bed more is a patient more, up to six."), x, y + 4, width, StorageUi.GOLD);
        }
        return y;
    }

    /** Each cleric's bottles and brew, then the stands and what the storages have to brew with. */
    private int renderBrewing(GuiGraphics graphics, Snapshot now, int x, int y, int width, int mouseX, int mouseY) {
        if (now.healers().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.no_cleric", "No cleric is near enough to be seen. Without one nobody brews here."), x, y, width, StorageUi.GOLD) + 5;
        }
        for (Healer healer : now.healers()) {
            List<BlockPos> lights = healer.stand() == null ? List.of(targetOf(healer.entityId())) : List.of(targetOf(healer.entityId()), healer.stand());
            y = heading(graphics, trim(healer.name(), width), x, y);
            y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.herbs", "Herb bottles"), healer.herbs() + "", lights, x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.infirmary.herbs.tip", "Made from herbs, need nothing from storage.\nThrown at the hurt, they heal a little."));
            y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.potions", "Healing potions"), healer.potions() + "", lights, x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.infirmary.potions.tip", "Heal more than herb bottles.\nThree take 1 nether wart and 1 melon slice."));
            y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.belt", "Room on the belt"), Math.max(0, healer.most() - healer.herbs() - healer.potions()) + "",
                    lights, x, y, width, mouseX, mouseY, List.of(Component.literal(Tr.s("screen.dynamicvillages.infirmary.belt.tip",
                            "Level %s: %s bottles at most. A higher level carries more.", healer.level(), healer.most()))));
            if (healer.strength() > 0) {
                y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.fight.strength", "Strength for the guards"), healer.strength() + "", lights, x, y, width, mouseX, mouseY,
                        Tr.lines("screen.dynamicvillages.infirmary.fight.strength.tip", "Brewed when a raid is on its way.\nThe cleric hands one to each guard,\nwho drinks it when the raiders come."));
            }
            if (healer.weakness() > 0 || FightPotions.on && healer.level() >= PotionKind.WEAKNESS.level) {
                y = count(graphics, FightPotions.on ? Tr.s("screen.dynamicvillages.infirmary.fight.weakness", "Weakness to throw")
                                : Tr.s("screen.dynamicvillages.infirmary.cure.weakness", "Weakness for the Cursed"), healer.weakness() + "", lights, x, y, width, mouseX, mouseY,
                        FightPotions.on ? Tr.lines("screen.dynamicvillages.infirmary.fight.weakness.tip", "Thrown at the monster that hits hardest.\nThree take 1 nether wart and 1 spider eye.")
                                : Tr.lines("screen.dynamicvillages.infirmary.cure.weakness.tip", "With a golden apple from storage\nit cures a Cursed villager.\nThree take 1 nether wart and 1 spider eye."));
            }
            if (healer.percent() >= 0) {
                graphics.drawString(font, trim(brewOf(healer), width - 34), x + 3, y + 3, StorageUi.TEXT, false);
                String share = healer.percent() + "%";
                graphics.drawString(font, share, x + width - 3 - font.width(share), y + 3, StorageUi.TEXT, false);
                bar(graphics, x + 3, y + 14, width - 6, healer.percent(), BREW);
                hit(x, y, width, 20, null, Tr.lines("screen.dynamicvillages.infirmary.brew.tip", "Three bottles at a time.\nCalled away, the cleric goes on later."), lights);
                y += 20;
            }
            y += 5;
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.infirmary.section.goods", "To brew with"), x, y);
        Goods goods = now.goods();
        List<Component> free = Tr.lines("screen.dynamicvillages.infirmary.goods.tip", "What the cleric may take from the storages.\nThe Stock tab at the Mayor can keep some back.");
        y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.wart", "Nether wart"), goods.wart() + "", List.of(), x, y, width, mouseX, mouseY, free);
        int melon = goods.of(PotionKind.HEALING);
        y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.melon", "Melon slices"), melon + "", List.of(), x, y, width, mouseX, mouseY, free);
        y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.stands", "Brewing stands"), now.room().stands().size() + "", now.room().stands(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.infirmary.stands.tip", "One cleric works at one stand.\nBrewing by hand takes twice as long."));
        if (goods.wart() <= 0 || melon <= 0) {
            y = drawNote(graphics, goods.wart() <= 0 && melon <= 0
                    ? Tr.s("screen.dynamicvillages.infirmary.missing.both", "Missing for healing potions: nether wart and melon slices. Until then the cleric makes herb bottles.")
                    : goods.wart() <= 0 ? Tr.s("screen.dynamicvillages.infirmary.missing.wart", "Missing for healing potions: nether wart. Until then the cleric makes herb bottles.")
                    : Tr.s("screen.dynamicvillages.infirmary.missing.melon", "Missing for healing potions: melon slices. Until then the cleric makes herb bottles."),
                    x, y + 4, width, StorageUi.GOLD);
        }
        return y;
    }

    // =========================================================================
    // Orders
    // =========================================================================

    /** The short name of a potion; its bottle's own name is in the hover text. */
    private static String nameOf(PotionKind kind) {
        return switch (kind) {
            case HEALING -> Tr.s("screen.dynamicvillages.infirmary.potion.healing", "Healing");
            case SPEED -> Tr.s("screen.dynamicvillages.infirmary.potion.speed", "Speed");
            case NIGHT_VISION -> Tr.s("screen.dynamicvillages.infirmary.potion.night_vision", "Night Vision");
            case FIRE_RESISTANCE -> Tr.s("screen.dynamicvillages.infirmary.potion.fire_resistance", "Fire Resistance");
            case STRENGTH -> Tr.s("screen.dynamicvillages.infirmary.potion.strength", "Strength");
            case WEAKNESS -> Tr.s("screen.dynamicvillages.infirmary.potion.weakness", "Weakness");
        };
    }

    private static String thingOf(PotionKind kind) {
        return PotionOrders.ingredient(kind).getDescription().getString();
    }

    private String stateOf(Ordered order) {
        String now = switch (order.state()) {
            case READY -> Tr.s("screen.dynamicvillages.infirmary.order.ready", "On the shelf: %s", order.stored());
            case SHELVING -> Tr.s("screen.dynamicvillages.infirmary.order.shelving", "On the way to the shelf");
            case BREWING -> Tr.s("screen.dynamicvillages.infirmary.order.brewing", "Brewing, %s", Math.max(0, order.percent()) + "%");
            case FETCHING -> Tr.s("screen.dynamicvillages.infirmary.order.fetching", "Fetching what goes in");
            case NO_CLERIC -> Tr.s("screen.dynamicvillages.infirmary.order.no_cleric", "Waiting for a cleric");
            case SWITCHED_OFF -> Tr.s("screen.dynamicvillages.infirmary.order.off", "Brewing is switched off");
            case LEVEL -> Tr.s("screen.dynamicvillages.infirmary.order.level", "Needs a level %s cleric", order.kind().level);
            case SHELF_FULL -> menu.snapshot().room().shelves().isEmpty() ? Tr.s("screen.dynamicvillages.infirmary.order.no_shelf", "No chest to put them in")
                    : Tr.s("screen.dynamicvillages.infirmary.order.full", "No room in the chests");
            case NO_WART -> Tr.s("screen.dynamicvillages.infirmary.order.wart", "Waiting for nether wart");
            case NO_THING -> Tr.s("screen.dynamicvillages.infirmary.order.thing", "Waiting for: %s", thingOf(order.kind()));
            case OWN_FIRST -> Tr.s("screen.dynamicvillages.infirmary.order.own", "Fills its own belt first");
            case NEXT -> Tr.s("screen.dynamicvillages.infirmary.order.next", "The cleric gets to it soon");
        };
        return order.stored() > 0 && order.state() != OrderState.READY
                ? Tr.s("screen.dynamicvillages.infirmary.order.some_ready", "%s ready. %s", order.stored(), now) : now;
    }

    private static int colorOf(OrderState state) {
        return switch (state) {
            case READY, SHELVING, BREWING, FETCHING -> OK;
            case OWN_FIRST, NEXT -> StorageUi.MUTED;
            default -> WARN;
        };
    }

    /** What three bottles take, and how much of it the clerics may use. */
    private List<Component> recipe(PotionKind kind) {
        Goods goods = menu.snapshot().goods();
        List<Component> lines = new ArrayList<>();
        lines.add(PotionOrders.bottle(kind).getHoverName());
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.recipe", "3 bottles take 1 nether wart and 1 %s", thingOf(kind))));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.spare", "The village's own, to spare: %s and %s", goods.wart(), goods.of(kind))));
        return lines;
    }

    private List<Component> claimLines() {
        return Tr.lines("screen.dynamicvillages.infirmary.order.claim", "%s has not let you order here.", menu.rights().ownerName());
    }

    /** The orders there are, then every potion a cleric can brew. */
    private int renderOrders(GuiGraphics graphics, Snapshot now, int x, int y, int width, int mouseX, int mouseY) {
        boolean may = menu.rights().mayChange();
        if (now.room().shelves().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.order.need_shelf", "Put a chest or a barrel in the Infirmary first. Finished potions are laid in it."),
                    x, y, width, StorageUi.GOLD) + 5;
        }
        for (Ordered order : now.orders()) {
            renderOrder(graphics, order, x, y, width, may, mouseX, mouseY);
            y += ORDER_H;
        }
        if (!now.orders().isEmpty()) y += 3;
        y = heading(graphics, Tr.s("screen.dynamicvillages.infirmary.section.order", "Order potions"), x, y);
        int best = 0;
        for (Healer healer : now.healers()) best = Math.max(best, healer.level());
        for (PotionKind kind : PotionKind.values()) {
            List<Component> full = mostOrdered(now, kind);
            boolean locked = !now.healers().isEmpty() && best < kind.level, can = may && !locked && full.isEmpty();
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, KIND_H - 1);
            StorageUi.row(graphics, x, y, width, KIND_H - 1, false, hover && can);
            graphics.renderFakeItem(PotionOrders.bottle(kind), x + 2, y);
            String right = locked ? Tr.s("screen.dynamicvillages.infirmary.order.from_level", "Level %s", kind.level) : "+" + PotionOrderRules.BATCH;
            int rightX = x + width - 5 - font.width(right);
            graphics.drawString(font, trim(nameOf(kind), rightX - x - 26), x + 21, y + 5, can ? StorageUi.TEXT : StorageUi.MUTED, false);
            graphics.drawString(font, right, rightX, y + 5, can ? OK : StorageUi.MUTED, false);
            List<Component> tip = recipe(kind);
            if (locked) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.locked", "A cleric learns it at level %s", kind.level)));
            else if (may && !full.isEmpty()) tip.addAll(full);
            else if (may) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.click", "Click to order 3")));
            else tip.addAll(claimLines());
            hit(x, y, width, KIND_H - 1, can ? () -> PacketDistributor.sendToServer(new InfirmaryRoomPayloads.Order(menu.frameId(), kind, PotionOrderRules.BATCH)) : null, tip, List.of());
            y += KIND_H;
        }
        return drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.order.note", "The cleric fills its own belt halfway before it brews for you. Ordered potions are yours, no villager uses them."),
                x, y + 4, width, StorageUi.MUTED);
    }

    /** Why no more of this potion can be ordered; empty when it can. A click adds to the player's own order of it, if there is one. */
    private List<Component> mostOrdered(Snapshot now, PotionKind kind) {
        String me = minecraft == null || minecraft.player == null ? "" : minecraft.player.getGameProfile().getName();
        for (Ordered order : now.orders()) {
            if (order.kind() != kind || !order.by().equals(me)) continue;
            int most = order.once() ? PotionOrderRules.MAX_ONCE : PotionOrderRules.MAX_ALWAYS;
            return order.count() < most ? List.of()
                    : List.of(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.most", "You have ordered the most there can be: %s", most)));
        }
        return now.orders().size() < PotionOrderRules.MAX_ROWS ? List.of()
                : Tr.lines("screen.dynamicvillages.infirmary.order.list_full", "The list is full.\nTake an order off it first.");
    }

    private void renderOrder(GuiGraphics graphics, Ordered order, int x, int y, int width, boolean may, int mouseX, int mouseY) {
        int height = ORDER_H - 2;
        StorageUi.row(graphics, x, y, width, height, false, StorageUi.inside(mouseX, mouseY, x, y, width, height));
        List<Component> tip = recipe(order.kind());
        // In full: on the row it is often cut short.
        tip.add(Component.literal(stateOf(order)));
        if (order.once()) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.made", "Made so far: %s of %s", order.made(), order.count())));
        if (!order.by().isEmpty()) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.by", "Ordered by %s", order.by())));
        hit(x, y, width, height, null, tip, menu.snapshot().room().shelves());

        graphics.renderFakeItem(PotionOrders.bottle(order.kind()), x + 3, y + 3);
        graphics.drawString(font, trim(nameOf(order.kind()), width - 40), x + 22, y + 4, StorageUi.TEXT, false);
        if (may) {
            orderButton(graphics, order, x + width - 14, y + 2, 12, "x", 0, order.once(), true, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.infirmary.order.remove", "Take the order off the list.\nWhat is brewed already stays yours."));
        }

        int line = y + 16, right = x + width - 2;
        String kind = order.once() ? Tr.s("screen.dynamicvillages.orders.once", "Once") : Tr.s("screen.dynamicvillages.orders.always", "Always");
        orderButton(graphics, order, x + 22, line, 44, kind, order.count(), !order.once(), may, mouseX, mouseY, order.once()
                ? Tr.lines("screen.dynamicvillages.infirmary.order.once.tip", "Once: brewed one time, then the order is done.\nClick for Always.")
                : Tr.lines("screen.dynamicvillages.infirmary.order.always.tip", "Always: brewed again whenever 3 are gone.\nClick for Once."));
        int most = order.once() ? PotionOrderRules.MAX_ONCE : PotionOrderRules.MAX_ALWAYS;
        int least = PotionOrderRules.count(0, order.once(), order.made());
        orderButton(graphics, order, right - 12, line, 12, "+", order.count() + PotionOrderRules.BATCH, order.once(), may && order.count() < most, mouseX, mouseY, List.of());
        String count = order.count() + "";
        graphics.drawString(font, count, right - 25 - font.width(count) / 2, line + 2, StorageUi.TEXT, false);
        orderButton(graphics, order, right - 50, line, 12, "-", order.count() - PotionOrderRules.BATCH, order.once(), may && order.count() > least, mouseX, mouseY, List.of());
        graphics.drawString(font, trim(stateOf(order), width - 10), x + 5, y + 32, colorOf(order.state()), false);
    }

    /** A small button that sends the order with another count, or Once and Always swapped; {@code count} 0 takes it off. */
    private void orderButton(GuiGraphics graphics, Ordered order, int x, int y, int width, String label, int count, boolean once, boolean enabled,
                             int mouseX, int mouseY, List<Component> tooltip) {
        StorageUi.button(graphics, font, x, y, width, 12, trim(label, width - 4), enabled && StorageUi.inside(mouseX, mouseY, x, y, width, 12), enabled);
        hit(x, y, width, 12, enabled ? () -> PacketDistributor.sendToServer(new InfirmaryRoomPayloads.Change(menu.frameId(), order.id(), count, once)) : null,
                enabled || menu.rights().mayChange() ? tooltip : claimLines(), List.of());
    }

    private static void bar(GuiGraphics graphics, int x, int y, int width, int percent, int color) {
        graphics.fill(x, y, x + width, y + 4, StorageUi.OUTER);
        graphics.fill(x, y, x + Math.round(width * Mth.clamp(percent, 0, 100) / 100f), y + 4, color);
    }

    private int count(GuiGraphics graphics, String label, String value, Collection<BlockPos> lights, int x, int y,
                      int width, int mouseX, int mouseY, List<Component> tooltip) {
        if (StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H)) graphics.fill(x, y, x + width, y + ROW_H, StorageUi.ROW_HOVER);
        int valueX = x + width - 3 - font.width(value);
        graphics.drawString(font, trim(label, valueX - x - 7), x + 3, y + 3, StorageUi.MUTED, false);
        graphics.drawString(font, value, valueX, y + 3, StorageUi.TEXT, false);
        hit(x, y, width, ROW_H, null, tooltip, lights);
        return y + ROW_H;
    }

    private int heading(GuiGraphics graphics, String label, int x, int y) {
        graphics.drawString(font, trim(label, contentX() + fullWidth() - x), x, y, StorageUi.GOLD, false);
        return y + 11;
    }

    private int drawNote(GuiGraphics graphics, String note, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(Component.literal(note), width)) {
            graphics.drawString(font, line, x, y, color, false);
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
