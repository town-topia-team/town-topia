package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.client.ClientVillageNames;
import com.alex.test.network.TownHallPayloads;
import com.alex.test.town.MayorBook.HallWay;
import com.alex.test.ui.TownHallMenu;
import com.alex.test.village.building.TownHallReport.Bed;
import com.alex.test.village.building.TownHallReport.BedState;
import com.alex.test.village.building.TownHallReport.Mayor;
import com.alex.test.village.building.TownHallReport.Night;
import com.alex.test.village.building.TownHallReport.Snapshot;
import com.alex.test.village.building.TownHallReport.Where;
import com.alex.test.village.building.TownHallTips;
import com.alex.test.village.names.FoundedDate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Town Hall (12-29), as {@link WorkRoomScreen} shows a room: the Mayor and its village, the beds in the colour of
 * what they are, and what is wrong. Only the Mayor sleeps here, so a bed can only be given to it.
 */
public final class TownHallScreen extends WorkRoomScreen<TownHallMenu> {
    private static final int TAB_MAYOR = 0, TAB_TIPS = 1, TAB_BEDS = 2;
    private static final int SPARE = 0xFF9A9A9A, IN_USE = 0xFFA06CD0;
    private static final int BED_ROW_H = 20;
    /** Beds besides the picked one, while one is picked. */
    private static final float[] OTHER_TINT = {0.55f, 0.55f, 0.55f};

    @Nullable private BlockPos picked;
    /** Counts of the server's answers: the button waits for the one to its click. */
    private int answersSeen;
    private boolean asking;
    /** Said under the list until another bed is picked. */
    @Nullable private String refused;
    /** Where the mouse is, for the Mayor's picture, which looks at it. */
    private int mouseX, mouseY;

    public TownHallScreen(TownHallMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, titleOf(menu, title));
        answersSeen = menu.answers();
        // "Manage beds" in the Mayor's window.
        if (menu.mayorId() >= 0) openTab(TAB_BEDS);
    }

    private static Component titleOf(TownHallMenu menu, Component plain) {
        Component village = ClientVillageNames.title(menu.villageId());
        return village == null ? Tr.c("screen.dynamicvillages.hall.title.plain", "Town Hall")
                : Tr.c("screen.dynamicvillages.hall.title", "%s Town Hall", village);
    }

    @Override Component shortTitle() { return Tr.c("screen.dynamicvillages.hall.title.plain", "Town Hall"); }

    private Snapshot now() { return menu.snapshot(); }
    private Mayor mayor() { return now().mayor(); }
    private List<Bed> beds() { return now().beds(); }

    @Nullable private Bed bedAt(@Nullable BlockPos head) {
        for (Bed bed : beds()) if (bed.head().equals(head)) return bed;
        return null;
    }

    @Nullable private Bed mayorsBed() {
        for (Bed bed : beds()) if (bed.state() == BedState.MAYOR || lost(bed)) return bed;
        return null;
    }

    /** The Mayor's, but it cannot sleep there. */
    private static boolean lost(@Nullable Bed bed) { return bed != null && (bed.state() == BedState.GONE || bed.state() == BedState.BLOCKED); }

    private int numberOf(Bed bed) { return beds().indexOf(bed) + 1; }

    /** The Mayor's name, or what it is while it is not loaded. */
    private String mayorName() {
        if (!mayor().name().isEmpty()) return mayor().name();
        Bed own = mayorsBed();
        return own != null && !own.owner().isEmpty() ? own.owner() : Tr.s("screen.dynamicvillages.hall.mayor", "The Mayor");
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.TOWN_HALL.get(); }
    @Override Item jobToken() { return ModItems.TOWN_HALL.get(); }
    @Override String placeName() { return ""; }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.hallWall(graphics, x, y, width, height, headH);
    }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>();
        for (BedState state : BedState.values()) {
            if (beds().stream().anyMatch(bed -> bed.state() == state)) keys.add(new Key(colorOf(state), stateName(state)));
        }
        return keys;
    }

    private static int colorOf(BedState state) {
        return switch (state) {
            case MAYOR -> USED;
            case FREE -> SPOT;
            case SPARE -> SPARE;
            case IN_USE -> IN_USE;
            case BLOCKED, GONE -> BAD;
        };
    }

    private static DyeColor dyeOf(BedState state) {
        return switch (state) {
            case MAYOR -> DyeColor.LIME;
            case FREE -> DyeColor.ORANGE;
            case SPARE -> DyeColor.LIGHT_GRAY;
            case IN_USE -> DyeColor.PURPLE;
            case BLOCKED, GONE -> DyeColor.RED;
        };
    }

    private static String stateName(BedState state) {
        return switch (state) {
            case MAYOR -> Tr.s("screen.dynamicvillages.hall.bed.mayor", "The Mayor's");
            case FREE -> Tr.s("screen.dynamicvillages.hall.bed.free", "Free");
            case SPARE -> Tr.s("screen.dynamicvillages.hall.bed.spare", "Spare");
            case IN_USE -> Tr.s("screen.dynamicvillages.hall.bed.in_use", "In use");
            case BLOCKED -> Tr.s("screen.dynamicvillages.hall.bed.blocked", "Blocked");
            case GONE -> Tr.s("screen.dynamicvillages.hall.bed.gone", "Gone");
        };
    }

    /** What a bed is, in full. */
    private String stateWords(Bed bed) {
        return switch (bed.state()) {
            case MAYOR -> Tr.s("screen.dynamicvillages.hall.bed.mayor.words", "%s sleeps here.", mayorName());
            case FREE -> Tr.s("screen.dynamicvillages.hall.bed.free.words", "Free. At bedtime the Mayor takes a free bed it can walk to.");
            case SPARE -> Tr.s("screen.dynamicvillages.hall.bed.spare.words", "Spare. The Mayor already has a bed, and nobody else sleeps in the Town Hall.");
            case IN_USE -> Tr.s("screen.dynamicvillages.hall.bed.in_use.words", "Somebody is lying in this bed, so the Mayor will not take it by itself.");
            case BLOCKED -> Tr.s("screen.dynamicvillages.hall.bed.blocked.words", "The Mayor's bed, but something stands on every side of it. Clear one block beside it.");
            case GONE -> Tr.s("screen.dynamicvillages.hall.bed.gone.words", "The Mayor's bed stood here. Put one back, or it picks another free bed at bedtime.");
        };
    }

    @Override Model model() {
        List<Place> places = new ArrayList<>();
        for (Bed bed : beds()) {
            places.add(new Place(bed.head(), null));
            if (bed.foot() != null) places.add(new Place(bed.foot(), null));
        }
        return new Model(now().floor(), places, Set.of());
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    /** A bed in the dye of what it is, its number on it. Its foot is drawn with its head. */
    @Override boolean addPlace(RoomSchematicView view, @Nullable ClientLevel world, BlockPos pos, Set<BlockPos> pieces) {
        Bed bed = bedAt(pos);
        if (bed == null) return beds().stream().anyMatch(one -> pos.equals(one.foot()));
        BedModel.add(view, world, bed.head(), bed.foot(), dyeOf(bed.state()), colorOf(bed.state()), Integer.toString(numberOf(bed)), now().floor());
        return true;
    }

    /** A picked bed keeps its colour while the others go dark. */
    @Override @Nullable float[] tintOf(BlockPos target, boolean hovered) {
        if (tab() != TAB_BEDS || hovered || bedAt(picked) == null || target.equals(picked) || bedAt(target) == null) return null;
        return OTHER_TINT;
    }

    /** The Mayor itself, while it is in the hall. */
    @Override Map<Integer, List<Component>> others() {
        ClientLevel world = Minecraft.getInstance().level;
        Entity body = world == null || mayor().entityId() < 0 ? null : world.getEntity(mayor().entityId());
        if (body == null || !isHere(body.blockPosition())) return Map.of();
        return Map.of(mayor().entityId(), List.of(Component.literal(mayor().name()), Component.literal(whereWords())));
    }

    /** On a tile of the hall, or in a bed beside one. */
    private boolean isHere(BlockPos at) {
        for (BlockPos tile : now().floor()) {
            if (Math.abs(tile.getX() - at.getX()) <= 1 && Math.abs(tile.getZ() - at.getZ()) <= 1 && Math.abs(tile.getY() - at.getY()) <= 1) return true;
        }
        return false;
    }

    @Override void describe(@Nullable ClientLevel world) {
        for (Bed bed : beds()) {
            tip(bed.head(), List.of(Component.literal(bedName(bed)), Component.literal(stateName(bed.state()))));
            tip(bed.head(), Tr.lines("screen.dynamicvillages.hall.bed.whose", "Only the Mayor sleeps in the Town Hall.\nVillagers sleep in their houses."));
            if (bed.giveable()) tip(bed.head(), Tr.lines("screen.dynamicvillages.hall.bed.click", "Click to pick it"));
        }
        describeShared(Map.of(), List.of());
    }

    private String bedName(Bed bed) { return Tr.s("screen.dynamicvillages.hall.bed", "Bed %s", numberOf(bed)); }

    @Override void clicked(@Nullable BlockPos target, boolean shift) {
        Bed bed = bedAt(target);
        if (bed == null) return;
        if (tab() != TAB_BEDS) openTab(TAB_BEDS);
        pick(bed);
    }

    private void pick(Bed bed) {
        picked = bed.head();
        refused = null;
    }

    // =========================================================================
    // Nobody works here
    // =========================================================================

    @Override List<Worker> workers() { return List.of(); }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.GOLDEN_HELMET, Tr.s("screen.dynamicvillages.hall.tab.mayor", "Mayor"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(Items.RED_BED, Tr.s("screen.dynamicvillages.hall.tab.beds", "Beds"), null));
    }

    private String whereWords() {
        return switch (mayor().where()) {
            case AWAY -> Tr.s("screen.dynamicvillages.hall.where.away", "Not nearby");
            case IN_HALL -> switch (mayor().night()) {
                case FLOOR -> Tr.s("screen.dynamicvillages.hall.where.floor", "On the hall floor tonight");
                case STANDING -> Tr.s("screen.dynamicvillages.hall.where.standing", "Stands in the hall tonight");
                case FINE -> Tr.s("screen.dynamicvillages.hall.where.in_hall", "In the Town Hall");
            };
            case OUT -> Tr.s("screen.dynamicvillages.hall.where.out", "Out in the village");
            case ASLEEP -> Tr.s("screen.dynamicvillages.hall.where.asleep", "Asleep");
        };
    }

    private String bedWords() {
        Bed own = mayorsBed();
        if (own != null) return own.state() == BedState.BLOCKED ? Tr.s("screen.dynamicvillages.hall.own.blocked", "Its bed is blocked")
                : own.state() == BedState.GONE ? Tr.s("screen.dynamicvillages.hall.own.gone", "Its bed is gone")
                : Tr.s("screen.dynamicvillages.hall.own.bed", "Sleeps in bed %s", numberOf(own));
        return Tr.s("screen.dynamicvillages.hall.own.none", "No bed yet");
    }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        // Lying on the floor its face is out of the picture: the token then, as for one asleep in a bed.
        renderFace(graphics, mayor().night() == Night.FLOOR ? -1 : mayor().entityId(), x - 3, y - 3, mouseX, mouseY);
        int text = x + FACE_W + 4, room = width - FACE_W - 4;
        Bed own = mayorsBed();
        graphics.drawString(font, trim(mayorName(), room), text, y, StorageUi.TEXT, false);
        graphics.drawString(font, trim(whereWords(), room), text, y + 12,
                mayor().night() != Night.FINE ? StorageUi.DENIED : mayor().where() == Where.AWAY ? StorageUi.MUTED : StorageUi.ACCENT, false);
        graphics.drawString(font, trim(bedWords(), room), text, y + 24, lost(own) ? StorageUi.DENIED : StorageUi.MUTED, false);
        hit(x, y, width, FACE_H - 7, null, List.of(), own == null ? List.of() : List.of(own.head()));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_MAYOR -> renderMayor(graphics, x, y, width, mouseX, hoverY);
            case TAB_BEDS -> renderBeds(graphics, x, y, width, mouseX, hoverY);
            default -> tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.hall.tips.none", "Nothing is wrong here. The Mayor is well housed."), x, y, width, StorageUi.MUTED)
                    : renderTips(graphics, tips, x, y, width);
        };
    }

    private int renderMayor(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        if (menu.mayorId() < 0) {
            boolean opens = now().way().opens();
            bigButton(graphics, new ItemStack(ModItems.MAYORS_BOOK.get()), Tr.s("screen.dynamicvillages.hall.open", "Open the Mayor's window"), opens, x, y, width,
                    mouseX, mouseY, () -> PacketDistributor.sendToServer(new TownHallPayloads.OpenMayor(menu.frameId())), wayWords(now().way()));
            y += BIG_BUTTON_H + 4;
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.hall.village", "This village"), x, y);
        if (!now().owner().isEmpty() || now().claims()) {
            y = thing(graphics, Items.PLAYER_HEAD, Tr.s("screen.dynamicvillages.hall.owner", "Owner"),
                    now().owner().isEmpty() ? Tr.s("screen.dynamicvillages.hall.owner.none", "Nobody yet") : trim(now().owner(), width / 2), now().owner().isEmpty(), false,
                    now().owner().isEmpty() ? Tr.lines("screen.dynamicvillages.hall.owner.none.tip", "Nobody has claimed this village.\nTalk to the Mayor to claim it.")
                            : List.of(Component.literal(now().owner())), List.of(), x, y, width, mouseX, mouseY);
        }
        long founded = ClientVillageNames.foundedAt(menu.villageId());
        if (founded > 0) {
            boolean dateOnly = ClientVillageNames.foundedDateOnly(menu.villageId());
            y = thing(graphics, Items.CLOCK, Tr.s("screen.dynamicvillages.hall.age", "Age"), FoundedDate.age(founded, dateOnly).getString(), false, false,
                    Tr.lines("screen.dynamicvillages.hall.age.tip", "Founded on %s,\ncounted in real days.", FoundedDate.date(founded, dateOnly).getString()),
                    List.of(), x, y, width, mouseX, mouseY);
        }
        y = thing(graphics, Items.EMERALD, Tr.s("screen.dynamicvillages.hall.villagers", "Villagers"), now().villagers() + "", false, false,
                Tr.lines("screen.dynamicvillages.hall.villagers.tip", "Everybody who lives here.\nThe Mayor is not counted."), List.of(), x, y, width, mouseX, mouseY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.hall.room", "This room"), x, y + 2);
        int fits = now().room().fits(), crowded = now().room().crowded();
        if (fits > 0) {
            y = thing(graphics, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.hall.fits", "Room to breathe"), Tr.s("screen.dynamicvillages.hall.fits.value", "for %s", fits), false, crowded > 0,
                    crowded > 0 ? Tr.lines("screen.dynamicvillages.hall.fits.crowded", "%1$s were in here at once today.\nOnly %2$s fit without feeling crowded.", crowded, fits)
                            : Tr.lines("screen.dynamicvillages.hall.fits.tip", "This many can be in the hall at once\nbefore it feels crowded."),
                    List.of(), x, y, width, mouseX, mouseY);
        }
        return y;
    }

    private static List<Component> wayWords(HallWay way) {
        return switch (way) {
            case HERE -> Tr.lines("screen.dynamicvillages.hall.open.here", "The same as talking to the Mayor.");
            case FAR -> Tr.lines("screen.dynamicvillages.hall.open.far", "Look after the village from here.\nTo buy something, go to the Mayor.");
            case MAYOR_AWAY -> Tr.lines("screen.dynamicvillages.hall.open.away", "The Mayor is not nearby.");
            case NOT_YOURS -> Tr.lines("screen.dynamicvillages.hall.open.not_yours", "This is not your village.\nTalk to the Mayor itself to look around.");
            case NO_OWNER -> Tr.lines("screen.dynamicvillages.hall.open.no_owner", "Nobody owns this village yet.\nTalk to the Mayor to claim it.");
            case NOT_NOW -> Tr.lines("screen.dynamicvillages.hall.open.not_now", "The Town Hall is not ready.\nThe Tips tab says what to do.");
        };
    }

    // =========================================================================
    // Beds
    // =========================================================================

    private int renderBeds(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        for (Bed bed : beds()) {
            boolean chosen = bed.head().equals(picked), hover = StorageUi.inside(mouseX, mouseY, x, y, width, BED_ROW_H - 2);
            StorageUi.row(graphics, x, y, width, BED_ROW_H - 2, chosen, hover);
            graphics.fill(x + 1, y + 1, x + 4, y + BED_ROW_H - 3, colorOf(bed.state()));
            String state = stateName(bed.state());
            graphics.drawString(font, bedName(bed), x + 10, y + 5, StorageUi.TEXT, false);
            graphics.drawString(font, state, x + width - 6 - font.width(state), y + 5, lost(bed) ? StorageUi.DENIED : StorageUi.MUTED, false);
            hit(x, y, width, BED_ROW_H - 2, () -> pick(bed), List.of(), List.of(bed.head()));
            y += BED_ROW_H;
        }
        // With beds in the list it stands above the button, where a long list cannot push it out of sight.
        return beds().isEmpty() ? drawNote(graphics, bedNote(), x + 2, y + 3, width - 4, StorageUi.MUTED) + 2 : y;
    }

    /** Why it was refused, else what the picked bed is, else what to do here. */
    private String bedNote() {
        Bed chosen = bedAt(picked);
        return refused != null ? refused : chosen != null ? stateWords(chosen)
                : !now().valid() ? notReady()
                : beds().isEmpty() ? Tr.s("screen.dynamicvillages.hall.beds.none", "No bed here the Mayor can get into. Put one in with a free block beside it, or it sleeps on the floor.")
                : Tr.s("screen.dynamicvillages.hall.beds.pick", "Pick a bed to give it to the Mayor. Only the Mayor sleeps in the Town Hall.");
    }

    private int noteHeight() { return font.split(Component.literal(bedNote()), SIDE_W - 14).size() * LINE + 6; }

    private static String notReady() {
        return Tr.s("screen.dynamicvillages.hall.not_ready.how", "A wall may be open, or nobody can walk up to its door. Close the walls and clear the way to the door.");
    }

    @Override int footHeight(int tab) { return tab == TAB_BEDS && !beds().isEmpty() ? noteHeight() + BIG_BUTTON_H + 3 : 0; }

    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + 1, StorageUi.PANEL_BORDER);
        drawNote(graphics, bedNote(), x + 2, y + 4, width - 4, refused != null ? StorageUi.DENIED : StorageUi.MUTED);
        y += noteHeight();
        Bed bed = bedAt(picked);
        boolean on = bed != null && bed.giveable() && now().valid() && now().mayGive() && mayor().npcId() != null && !asking;
        bigButton(graphics, new ItemStack(Items.RED_BED), Tr.s("screen.dynamicvillages.hall.give", "Give to the Mayor"), on, x, y + 2, width, mouseX, mouseY, this::give, giveWords(bed));
    }

    private List<Component> giveWords(@Nullable Bed bed) {
        if (!now().mayGive()) {
            return Tr.lines("screen.dynamicvillages.hall.give.not_yours", "You can only look.\n%s decides who sleeps where.",
                    now().owner().isEmpty() ? Tr.s("screen.dynamicvillages.hall.give.owner", "The owner") : now().owner());
        }
        if (mayor().npcId() == null) return Tr.lines("screen.dynamicvillages.hall.give.away", "The Mayor is not nearby.\nCome closer to the Town Hall to change its bed.");
        if (!now().valid()) return wayWords(HallWay.NOT_NOW);
        if (bed == null) return Tr.lines("screen.dynamicvillages.hall.give.pick", "Pick a bed first.");
        if (bed.state() == BedState.MAYOR) return Tr.lines("screen.dynamicvillages.hall.give.has", "The Mayor already sleeps in this bed.");
        if (bed.state() == BedState.BLOCKED) return Tr.lines("screen.dynamicvillages.hall.give.blocked", "This is the Mayor's bed.\nClear one block beside it.");
        if (bed.state() == BedState.GONE) return Tr.lines("screen.dynamicvillages.hall.give.gone", "This bed is gone. Pick another one.");
        return Tr.lines("screen.dynamicvillages.hall.give.tip", "The Mayor gets this bed for good.\nIts old bed comes free.");
    }

    private void give() {
        Bed bed = bedAt(picked);
        // Two clicks can come before the next frame.
        if (bed == null || !bed.giveable() || asking) return;
        asking = true;
        refused = null;
        PacketDistributor.sendToServer(new TownHallPayloads.GiveBed(menu.frameId(), bed.head()));
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (menu.answers() == answersSeen) return;
        answersSeen = menu.answers();
        asking = false;
        refused = menu.refusal() == null ? null : menu.refusal().getString();
    }

    // =========================================================================
    // Tips
    // =========================================================================

    @Override List<Tip> tips() {
        List<Tip> tips = new ArrayList<>();
        for (TownHallTips.Kind kind : now().tips()) tips.add(tipOf(kind));
        return tips;
    }

    private Tip tipOf(TownHallTips.Kind kind) {
        Bed own = mayorsBed();
        List<BlockPos> lights = own == null ? List.of() : List.of(own.head());
        return switch (kind) {
            case NOT_READY -> new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.hall.not_ready", "The Town Hall is not ready"), notReady(), List.of());
            case NO_BED -> new Tip(true, Items.RED_BED, Tr.s("screen.dynamicvillages.hall.tip.no_bed", "No bed for the Mayor"),
                    Tr.s("screen.dynamicvillages.hall.tip.no_bed.how", "Put a bed in the Town Hall with a free block beside it, or it sleeps on the floor."), List.of());
            case BED_GONE -> new Tip(true, Items.RED_BED, Tr.s("screen.dynamicvillages.hall.tip.gone", "The Mayor's bed is gone"),
                    Tr.s("screen.dynamicvillages.hall.tip.gone.how", "Put a bed back in the same place, or give it another one on the Beds tab."), lights);
            case BED_BLOCKED -> new Tip(true, Items.CHEST, Tr.s("screen.dynamicvillages.hall.tip.blocked", "It cannot get into bed"),
                    Tr.s("screen.dynamicvillages.hall.tip.blocked.how", "Something stands on every side of the bed. Clear one block beside it."), lights);
            case ON_FLOOR -> new Tip(true, Items.WHITE_CARPET, Tr.s("screen.dynamicvillages.hall.tip.floor", "It sleeps on the floor tonight"),
                    Tr.s("screen.dynamicvillages.hall.tip.floor.how", "It found no way to a free bed. Clear the way, or give it a bed it can walk to."), lights);
            case STANDING -> new Tip(true, Items.BARRIER, Tr.s("screen.dynamicvillages.hall.tip.standing", "No place to lie down"),
                    Tr.s("screen.dynamicvillages.hall.tip.standing.how", "It has no bed and no free floor tonight, so it stands. Make some room."), List.of());
            case CROWDED -> new Tip(false, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.hall.tip.crowded", "Too many people at once"),
                    Tr.s("screen.dynamicvillages.hall.tip.crowded.how", "%1$s were in here together today, and %2$s fit. A bigger hall helps.", now().room().crowded(), now().room().fits()), List.of());
            case LOW_CEILING -> new Tip(false, Items.LADDER, Tr.s("screen.dynamicvillages.hall.tip.low", "The ceiling is low"),
                    Tr.s("screen.dynamicvillages.hall.tip.low.how", "A higher ceiling makes the hall feel bigger, so more people fit."), List.of());
        };
    }
}
