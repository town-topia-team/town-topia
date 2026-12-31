package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.HouseRoomPayloads;
import com.alex.test.town.TownStatsService;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.ui.HouseRoomMenu.BedMarker;
import com.alex.test.ui.HouseRoomMenu.BedStatus;
import com.alex.test.ui.HouseRoomMenu.HomeKind;
import com.alex.test.ui.HouseRoomMenu.Resident;
import com.alex.test.ui.HouseRoomMenu.StudySpot;
import com.alex.test.village.building.BedRoomTips;
import com.alex.test.village.building.MageTowerBuilding;
import com.alex.test.village.stats.CrowdingBalance;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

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

/**
 * A House, a Barracks or a Mage Tower (12-29), as {@link WorkRoomScreen} shows a room: its beds in the colour of what they are,
 * what is wrong, and who lives here (in a tower: the study). In a House and a Mage Tower a picked bed can be given to somebody
 * or freed; a Barracks hands out its beds by its own rules and is only looked at.
 */
public final class BedRoomScreen extends WorkRoomScreen<HouseRoomMenu> {
    private static final int TAB_BEDS = 0, TAB_TIPS = 1;
    /** As the dyes the beds are drawn in. */
    private static final int CLAIMED = 0xFF80C71F, FREE = 0xFFF9801D, SPARE = 0xFF7C8488, GONE = 0xFFC7342B, CAPTAIN = 0xFFFED83D, IN_USE = 0xFFA05CC8;
    private static final int STUDYING = 0xFF9C6FDE;
    private static final int BED_ROW_H = 20, SEARCH_H = 16, FREE_W = 52, CARD_GAP = 3;
    /** Beds besides the picked one, while one is picked. */
    private static final float[] OTHER_TINT = {0.6f, 0.6f, 0.6f};

    private final boolean barracks, tower;
    @Nullable private BlockPos picked;
    /** The list of villagers stands in place of the beds: somebody is being chosen for the picked one. */
    private boolean choosing;
    /** Counts of the server's answers: the buttons wait for the one to the last click. */
    private int answersSeen;
    private boolean asking;
    /** Said under the list until something else is picked. */
    @Nullable private String refused;
    private EditBox search;
    private String query = "";

    public BedRoomScreen(HouseRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        barracks = menu.isBarracks();
        tower = menu.isMageTower();
        answersSeen = menu.answers();
    }

    @Override protected void init() {
        search = new EditBox(font, 0, 0, 100, SEARCH_H, Tr.c("screen.dynamicvillages.room.search_villagers", "Search villagers"));
        search.setHint(Tr.c("screen.dynamicvillages.room.search_villagers.hint", "Search villagers..."));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(value -> {
            if (!value.equals(query)) scrollTo(0);
            query = value;
        });
        search.visible = false;
        super.init();
        addRenderableWidget(search);
    }

    // =========================================================================
    // What there is
    // =========================================================================

    private List<BedMarker> beds() { return menu.beds(); }

    @Nullable private BedMarker bedAt(@Nullable BlockPos head) {
        for (BedMarker bed : beds()) if (bed.head().equals(head)) return bed;
        return null;
    }

    private int numberOf(BedMarker bed) { return beds().indexOf(bed) + 1; }
    private String bedName(BedMarker bed) { return Tr.s("screen.dynamicvillages.room.bed", "Bed %s", numberOf(bed)); }

    private int many(BedStatus status) { return (int) beds().stream().filter(bed -> bed.status() == status).count(); }
    private int claimed() { return (int) beds().stream().filter(bed -> bed.owner() != null).count(); }
    private int standing() { return beds().size() - many(BedStatus.MISSING); }

    /** Who has a bed here, in the order of the beds. */
    private List<Resident> living() { return menu.residents().stream().filter(one -> one.home() == HomeKind.HERE).toList(); }

    /** "house" or "tower" as it stands within a sentence. */
    private String roomWord() {
        return tower ? Tr.s("screen.dynamicvillages.room.word.tower", "tower") : Tr.s("screen.dynamicvillages.room.word.house", "house");
    }

    private static String jobOf(Resident one) {
        return one.job() == null ? Tr.s("screen.dynamicvillages.beds.villager", "Villager") : one.job().shownName();
    }

    private static Item tokenOf(Resident one) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(TownStatsService.professionIcon(one.job())));
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() {
        return barracks ? ModItems.BARRACKS.get() : tower ? ModItems.MAGE_TOWER.get()
                : menu.capacity() <= 2 ? ModItems.TWO_BED_HOUSE.get() : menu.capacity() <= 4 ? ModItems.FOUR_BED_HOUSE.get() : ModItems.SIX_BED_HOUSE.get();
    }

    @Override Item jobToken() { return token(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        if (barracks) RoomWalls.barracks(graphics, x, y, width, height, headH);
        else if (tower) RoomWalls.mageTower(graphics, x, y, width, height, headH);
        else RoomWalls.house(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return Tr.s("screen.dynamicvillages.beds.key.spot", "Study spot"); }

    @Override List<Key> keys() {
        Map<Integer, Key> keys = new LinkedHashMap<>();
        for (BedStatus status : new BedStatus[] {BedStatus.CLAIMED, BedStatus.CAPTAIN, BedStatus.RESERVED, BedStatus.FREE, BedStatus.FULL, BedStatus.OCCUPIED, BedStatus.MISSING}) {
            if (many(status) > 0) keys.putIfAbsent(colorOf(status), new Key(colorOf(status), keyName(status)));
        }
        List<Key> all = new ArrayList<>(keys.values());
        if (menu.tower().spots().stream().anyMatch(spot -> spot.stand() != null)) {
            all.add(new Key(SPOT, placeName()));
            if (!used().isEmpty()) all.add(new Key(USED, Tr.s("screen.dynamicvillages.beds.key.studying", "Studying")));
        }
        return all;
    }

    private static int colorOf(BedStatus status) {
        return switch (status) {
            case CLAIMED -> CLAIMED;
            case FREE -> FREE;
            case FULL -> SPARE;
            case MISSING -> GONE;
            case RESERVED, CAPTAIN -> CAPTAIN;
            case OCCUPIED -> IN_USE;
        };
    }

    private static DyeColor dyeOf(BedStatus status) {
        return switch (status) {
            case CLAIMED -> DyeColor.LIME;
            case FREE -> DyeColor.ORANGE;
            case FULL -> DyeColor.GRAY;
            case MISSING -> DyeColor.RED;
            case RESERVED, CAPTAIN -> DyeColor.YELLOW;
            case OCCUPIED -> DyeColor.PURPLE;
        };
    }

    private static String keyName(BedStatus status) {
        return switch (status) {
            case CLAIMED -> Tr.s("screen.dynamicvillages.room.key.claimed", "Claimed");
            case FREE -> Tr.s("screen.dynamicvillages.room.free", "Free");
            case FULL -> Tr.s("screen.dynamicvillages.beds.spare", "Spare");
            case MISSING -> Tr.s("screen.dynamicvillages.room.key.missing", "Missing");
            case RESERVED, CAPTAIN -> Tr.s("screen.dynamicvillages.room.key.captain", "Captain");
            case OCCUPIED -> Tr.s("screen.dynamicvillages.beds.in_use", "In use");
        };
    }

    /** What stands beside the bed's number: whose it is, else what it is. */
    private static String whose(BedMarker bed) {
        return switch (bed.status()) {
            case CLAIMED, CAPTAIN -> bed.ownerName();
            case MISSING -> Tr.s("screen.dynamicvillages.room.owner_missing", "%s (missing)", bed.ownerName());
            case RESERVED -> Tr.s("screen.dynamicvillages.room.for_captain", "For captain");
            case FREE, FULL, OCCUPIED -> keyName(bed.status());
        };
    }

    /** What a bed is, in full. */
    private String bedWords(BedMarker bed) {
        String owner = bed.ownerName();
        if (barracks) {
            return switch (bed.status()) {
                case CLAIMED -> Tr.s("screen.dynamicvillages.beds.barracks.claimed", "%s sleeps here and keeps this bed.", owner);
                case FREE -> Tr.s("screen.dynamicvillages.beds.barracks.free", "Free for the next captain, guard or archer who can walk to it.");
                case FULL -> menu.captainSlotReserved()
                        ? Tr.s("screen.dynamicvillages.beds.barracks.full_reserved", "Spare. Nine soldiers live here, and the tenth place is kept for the captain.")
                        : Tr.s("screen.dynamicvillages.beds.barracks.full", "Spare. Ten live here already, and a Barracks holds no more.");
                case MISSING -> Tr.s("screen.dynamicvillages.beds.barracks.missing", "%s's bed is gone or outside the room. Put it back, or add another one.", owner);
                case RESERVED -> Tr.s("screen.dynamicvillages.beds.barracks.reserved", "Kept for the captain, so nobody has to move out when one comes.");
                case OCCUPIED -> Tr.s("screen.dynamicvillages.beds.occupied", "Somebody is lying in it now, but it is nobody's bed.");
                case CAPTAIN -> Tr.s("screen.dynamicvillages.beds.barracks.captain", "The captain's bed. %s keeps it.", owner);
            };
        }
        return switch (bed.status()) {
            case CLAIMED, CAPTAIN -> bed.given() && menu.residents().stream().anyMatch(one -> one.id().equals(bed.owner()) && movesOn(one))
                    ? Tr.s("screen.dynamicvillages.beds.claimed.given_until", "%s sleeps here until a Barracks or Mage Tower bed is free.", owner)
                    : bed.given() ? Tr.s("screen.dynamicvillages.beds.claimed.given", "%s sleeps here and stays, as a player chose this house.", owner)
                    : Tr.s("screen.dynamicvillages.beds.claimed", "%s sleeps here.", owner);
            case FREE -> tower ? Tr.s("screen.dynamicvillages.beds.free_tower", "Free. The next mage without a tower bed takes it, or you choose one.")
                    : Tr.s("screen.dynamicvillages.beds.free", "Free. The next villager without a bed takes it, or you choose one.");
            case FULL -> tower ? Tr.s("screen.dynamicvillages.beds.full_tower", "Spare. %s mages live here already, and a tower holds no more.", menu.capacity())
                    : Tr.s("screen.dynamicvillages.beds.full", "Spare. This house's token is for %s villagers.", menu.capacity());
            case MISSING -> Tr.s("screen.dynamicvillages.beds.missing", "%s's bed is gone or outside the room. Put it back, or free it so they find another one.", owner);
            case RESERVED, OCCUPIED -> Tr.s("screen.dynamicvillages.beds.occupied", "Somebody is lying in it now, but it is nobody's bed.");
        };
    }

    @Override Model model() {
        List<Place> places = new ArrayList<>();
        Set<BlockPos> useless = new HashSet<>();
        for (BedMarker bed : beds()) {
            places.add(new Place(bed.head(), null));
            if (bed.foot() != null) places.add(new Place(bed.foot(), null));
        }
        for (StudySpot spot : menu.tower().spots()) {
            places.add(new Place(spot.pos(), spot.stand()));
            if (isBlocked(spot)) useless.add(spot.pos());
        }
        for (BlockPos crystal : menu.tower().crystals()) places.add(new Place(crystal, null));
        for (BlockPos shelf : menu.tower().bookshelves()) places.add(new Place(shelf, null));
        return new Model(menu.floor(), places, useless);
    }

    /** No tile beside it a mage can walk to; not known while the room is far away. */
    private boolean isBlocked(StudySpot spot) { return menu.loaded() && spot.stand() == null; }

    /** The study spots somebody is at. */
    @Override Set<BlockPos> used() {
        Set<BlockPos> used = new HashSet<>();
        for (StudySpot spot : menu.tower().spots()) if (!spot.user().isEmpty()) used.add(spot.pos());
        return used;
    }

    @Override boolean addPlace(RoomSchematicView view, @Nullable ClientLevel world, BlockPos pos, Set<BlockPos> pieces) {
        BedMarker bed = bedAt(pos);
        if (bed != null) {
            BedModel.add(view, world, bed.head(), bed.foot(), dyeOf(bed.status()), colorOf(bed.status()), Integer.toString(numberOf(bed)), menu.floor());
            return true;
        }
        // A foot is drawn with its head.
        return beds().stream().anyMatch(one -> pos.equals(one.foot()));
    }

    /** A picked bed keeps its colour while the others go dark. */
    @Override @Nullable float[] tintOf(BlockPos target, boolean hovered) {
        if (tab() != TAB_BEDS || hovered || bedAt(picked) == null || target.equals(picked) || bedAt(target) == null) return null;
        return OTHER_TINT;
    }

    /** Everybody of the village who is in the room now. */
    @Override Map<Integer, List<Component>> others() {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return Map.of();
        Map<Integer, List<Component>> here = new HashMap<>();
        Set<BlockPos> floor = new HashSet<>(menu.floor());
        for (Resident one : menu.residents()) {
            if (isHere(world, one, floor)) here.put(one.entityId(), personWords(one));
        }
        return here;
    }

    private static boolean isHere(ClientLevel world, Resident one, Set<BlockPos> floor) {
        Entity body = one.entityId() < 0 ? null : world.getEntity(one.entityId());
        if (body == null) return false;
        // Somebody in a bed is on no floor tile.
        for (BlockPos near : BlockPos.betweenClosed(body.blockPosition().offset(-1, -1, -1), body.blockPosition().offset(1, 1, 1))) {
            if (floor.contains(near)) return true;
        }
        return false;
    }

    @Override void describe(@Nullable ClientLevel world) {
        for (BedMarker bed : beds()) {
            tip(bed.head(), List.of(Component.literal(bedName(bed)), Component.literal(whose(bed))));
            tip(bed.head(), barracks ? Tr.lines("screen.dynamicvillages.beds.click.look", "Click to look at it")
                    : Tr.lines("screen.dynamicvillages.beds.click", "Click to pick it"));
        }
        Map<BlockPos, String> users = new HashMap<>();
        for (StudySpot spot : menu.tower().spots()) {
            tip(spot.pos(), spotTip(spot));
            if (!spot.user().isEmpty()) users.put(spot.pos(), spot.user());
        }
        for (BlockPos crystal : menu.tower().crystals()) {
            tip(crystal, Tr.lines("screen.dynamicvillages.beds.crystal", "Focus crystal\nGlows while a mage studies"));
        }
        for (BlockPos shelf : menu.tower().bookshelves()) tip(shelf, Tr.lines("screen.dynamicvillages.beds.shelf", "Bookshelf\nMakes mages study faster"));
        describeShared(users, Tr.lines("screen.dynamicvillages.beds.stand", "Where a mage stands to study"));
    }

    private List<Component> spotTip(StudySpot spot) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(spotName(spot))));
        lines.addAll(isBlocked(spot) ? Tr.lines("screen.dynamicvillages.beds.spot.blocked", "No mage can stand here.\nClear a block beside it.")
                : spot.user().isEmpty() ? Tr.lines("screen.dynamicvillages.beds.spot.free", "Free. One mage at a time\nstudies here.")
                : Tr.lines("screen.dynamicvillages.beds.spot.used", "%s is studying here", spot.user()));
        return lines;
    }

    private static String spotName(StudySpot spot) {
        return (spot.lectern() ? Items.LECTERN : Items.ENCHANTING_TABLE).getDescription().getString();
    }

    @Override void clicked(@Nullable BlockPos target, boolean shift) {
        // The door stands for the whole room, as before.
        if (menu.doorPos().equals(target)) {
            pick(null);
            choosing = false;
            return;
        }
        BedMarker bed = bedAt(target);
        if (bed == null) return;
        if (tab() != TAB_BEDS) openTab(TAB_BEDS);
        pick(bed);
    }

    private void pick(@Nullable BedMarker bed) {
        picked = bed == null ? null : bed.head();
        refused = null;
        if (bed == null || bed.status() == BedStatus.MISSING || bed.status() == BedStatus.OCCUPIED) choosing = false;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Worker> workers() { return List.of(); }

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.RED_BED, Tr.s("screen.dynamicvillages.room.beds", "Beds"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                barracks ? new Tab(Items.IRON_HELMET, Tr.s("screen.dynamicvillages.beds.tab.soldiers", "Soldiers"), null)
                        : tower ? new Tab(Items.ENCHANTED_BOOK, Tr.s("screen.dynamicvillages.beds.tab.study", "Study"), null)
                        : new Tab(Items.NAME_TAG, Tr.s("screen.dynamicvillages.beds.tab.people", "People"), null));
    }

    @Override void tabOpened(int index) { choosing = false; }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        WorkRoomLook.face(graphics, x - 2, y - 1, 36, 36);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y + 1, 0);
        graphics.pose().scale(2, 2, 1);
        graphics.renderFakeItem(new ItemStack(token()), 0, 0);
        graphics.pose().popPose();
        int text = x + 40, room = width - 40, free = Math.min(many(BedStatus.FREE), Math.max(0, menu.capacity() - claimed()));
        String first, second, third;
        int ink = StorageUi.ACCENT;
        if (barracks) {
            first = Tr.s("screen.dynamicvillages.beds.card.soldiers", "%1$s of %2$s soldiers", claimed(), menu.capacity());
            BedMarker captain = beds().stream().filter(bed -> bed.status() == BedStatus.CAPTAIN).findFirst().orElse(null);
            third = captain != null ? Tr.s("screen.dynamicvillages.beds.card.captain", "The captain has bed %s", numberOf(captain))
                    : menu.captainSlotReserved() ? Tr.s("screen.dynamicvillages.beds.card.no_captain", "No captain yet") : bedsStanding();
        } else if (tower) {
            first = Tr.s("screen.dynamicvillages.beds.card.mages", "%1$s of %2$s mages live here", claimed(), menu.capacity());
            int studying = used().size();
            third = studying == 0 ? Tr.s("screen.dynamicvillages.beds.card.idle", "Nobody studies now") : Tr.s("screen.dynamicvillages.beds.card.studying", "%s studying now", studying);
        } else {
            first = Tr.s("screen.dynamicvillages.room.beds_claimed", "%1$s of %2$s beds claimed", claimed(), menu.capacity());
            third = bedsStanding();
        }
        if (!menu.houseValid()) {
            second = Tr.s("screen.dynamicvillages.beds.card.not_ready", "Not ready, see Tips");
            ink = StorageUi.DENIED;
        } else if (many(BedStatus.MISSING) > 0) {
            second = many(BedStatus.MISSING) == 1 ? Tr.s("screen.dynamicvillages.beds.card.gone.one", "A bed is missing")
                    : Tr.s("screen.dynamicvillages.beds.card.gone", "%s beds are missing", many(BedStatus.MISSING));
            ink = StorageUi.DENIED;
        } else if (free > 0) {
            second = free == 1 ? Tr.s("screen.dynamicvillages.beds.card.free.one", "1 bed is free") : Tr.s("screen.dynamicvillages.beds.card.free", "%s beds are free", free);
        } else {
            second = claimed() >= menu.capacity() ? Tr.s("screen.dynamicvillages.beds.card.full", "Full") : Tr.s("screen.dynamicvillages.beds.card.no_free", "No free bed");
            ink = claimed() >= menu.capacity() ? StorageUi.ACCENT : StorageUi.GOLD;
        }
        graphics.drawString(font, trim(first, room), text, y, StorageUi.TEXT, false);
        graphics.drawString(font, trim(second, room), text, y + 12, ink, false);
        graphics.drawString(font, trim(third, room), text, y + 24, StorageUi.MUTED, false);
    }

    private String bedsStanding() {
        return standing() == 1 ? Tr.s("screen.dynamicvillages.beds.card.standing.one", "1 bed in the room") : Tr.s("screen.dynamicvillages.beds.card.standing", "%s beds in the room", standing());
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_BEDS -> choosing ? renderChoice(graphics, x, y, width, mouseX, hoverY) : renderBeds(graphics, x, y, width, mouseX, hoverY);
            case TAB_TIPS -> tips.isEmpty() ? drawNote(graphics, allWell(), x, y, width, StorageUi.MUTED) : renderTips(graphics, tips, x, y, width);
            default -> tower ? renderStudy(graphics, x, y, width, mouseX, mouseY, hoverY) : renderPeople(graphics, x, y, width, mouseX, mouseY, hoverY);
        };
    }

    // ------------------------------------------------------------- beds

    private int renderBeds(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        for (BedMarker bed : beds()) {
            boolean chosen = bed.head().equals(picked), hover = StorageUi.inside(mouseX, mouseY, x, y, width, BED_ROW_H - 2);
            StorageUi.row(graphics, x, y, width, BED_ROW_H - 2, chosen, hover);
            graphics.fill(x + 1, y + 1, x + 4, y + BED_ROW_H - 3, colorOf(bed.status()));
            int whoX = x + 16 + font.width(bedName(bed));
            String who = trim(whose(bed), x + width - 6 - whoX);
            graphics.drawString(font, bedName(bed), x + 10, y + 5, StorageUi.TEXT, false);
            graphics.drawString(font, who, x + width - 6 - font.width(who), y + 5, bed.status() == BedStatus.MISSING ? StorageUi.DENIED
                    : bed.status() == BedStatus.FREE ? SPOT : bed.owner() != null ? StorageUi.TEXT : StorageUi.MUTED, false);
            hit(x, y, width, BED_ROW_H - 2, () -> pick(chosen ? null : bed), List.of(), List.of(bed.head()));
            y += BED_ROW_H;
        }
        return y;
    }

    /** Why it was refused, who may change beds, what the picked bed is, else what to do here. */
    private String bedNote() {
        BedMarker chosen = bedAt(picked);
        if (refused != null) return refused;
        if (chosen != null) return bedWords(chosen);
        if (beds().isEmpty()) return menu.loaded() ? Tr.s("screen.dynamicvillages.beds.none", "No bed here yet. Put one in with a free block beside it.")
                : Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers.");
        if (barracks) return Tr.s("screen.dynamicvillages.beds.barracks.pick", "Soldiers choose their own beds. Pick a bed to see more about it.");
        return tower ? Tr.s("screen.dynamicvillages.beds.pick_tower", "Only mages sleep here. Pick a bed to choose who gets it.")
                : Tr.s("screen.dynamicvillages.beds.pick", "Pick a bed to choose who gets it.");
    }

    private int linesOf(String note) { return font.split(Component.literal(note), SIDE_W - 14).size() * LINE; }

    @Override int headHeight(int tab) { return tab == TAB_BEDS && choosing ? LINE + SEARCH_H + 8 : 0; }

    @Override void renderHead(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        BedMarker bed = bedAt(picked);
        if (bed == null) return;
        String title = bed.status() == BedStatus.FULL ? Tr.s("screen.dynamicvillages.beds.choose.full", "Who moves to bed %s?", numberOf(bed))
                : Tr.s("screen.dynamicvillages.beds.choose", "Who gets bed %s?", numberOf(bed));
        graphics.drawString(font, trim(title, width - 4), x + 2, y + 1, StorageUi.GOLD, false);
        StoreroomScreen.place(search, x + 1, y + LINE + 3, width - 2);
    }

    @Override int footHeight(int tab) {
        if (tab != TAB_BEDS) return 0;
        if (choosing) return (refused == null ? 0 : LINE + 4) + BIG_BUTTON_H + 4;
        return linesOf(bedNote()) + 6 + (barracks ? 0 : BIG_BUTTON_H + 3);
    }

    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + 1, StorageUi.PANEL_BORDER);
        if (choosing) {
            if (refused != null) {
                // One line, so names stay in sight in a small window; the mouse reads the rest.
                graphics.drawString(font, trim(refused, width - 4), x + 2, y + 4, StorageUi.DENIED, false);
                hit(x, y + 2, width, LINE + 2, null, wrapped(refused, StorageUi.DENIED), List.of());
                y += LINE + 4;
            }
            plainButton(graphics, Tr.s("screen.dynamicvillages.beds.back", "Back to the beds"), true, x, y + 3, width, mouseX, mouseY, () -> {
                choosing = false;
                refused = null;
                scrollTo(0);
            }, List.of());
            return;
        }
        String note = bedNote();
        drawNote(graphics, note, x + 2, y + 4, width - 4, refused != null ? StorageUi.DENIED : StorageUi.MUTED);
        if (barracks) return;
        y += linesOf(note) + 8;
        BedMarker bed = bedAt(picked);
        boolean freeable = bed != null && bed.owner() != null;
        boolean on = whyNot(bed) == null && !asking;
        int wide = freeable ? width - FREE_W - 4 : width;
        bigButton(graphics, new ItemStack(Items.NAME_TAG), freeable ? Tr.s("screen.dynamicvillages.beds.choose_short", "Choose who") : Tr.s("screen.dynamicvillages.beds.choose_button", "Choose who sleeps here"), on, x, y, wide, mouseX, mouseY, this::choose,
                whyNot(bed) != null ? whyNot(bed) : Tr.lines("screen.dynamicvillages.beds.choose_button.tip", "Choose who sleeps here"));
        if (freeable) {
            boolean may = menu.mayChange() && !asking;
            plainButton(graphics, Tr.s("screen.dynamicvillages.beds.free_button", "Free it"), may, x + width - FREE_W, y, FREE_W, mouseX, mouseY, this::free,
                    menu.mayChange() ? Tr.lines("screen.dynamicvillages.beds.free_button.tip", "%s loses this bed and\nfinds another one at bedtime.", bed.ownerName()) : lookOnly());
        }
    }

    /** Why nobody can be chosen for the bed now, or null. */
    @Nullable private List<Component> whyNot(@Nullable BedMarker bed) {
        if (!menu.mayChange()) return lookOnly();
        if (bed == null) return Tr.lines("screen.dynamicvillages.hall.give.pick", "Pick a bed first.");
        if (bed.status() == BedStatus.MISSING) return Tr.lines("screen.dynamicvillages.hall.give.gone", "This bed is gone. Pick another one.");
        if (bed.status() == BedStatus.OCCUPIED) return Tr.lines("screen.dynamicvillages.beds.occupied.wait", "Somebody is lying in it.\nWait until they get up.");
        return null;
    }

    private List<Component> lookOnly() {
        return Tr.lines("screen.dynamicvillages.hall.give.not_yours", "You can only look.\n%s decides who sleeps where.",
                menu.lockOwner().isEmpty() ? Tr.s("screen.dynamicvillages.hall.give.owner", "The owner") : menu.lockOwner());
    }

    private void choose() {
        BedMarker bed = bedAt(picked);
        if (bed == null || whyNot(bed) != null) return;
        choosing = true;
        refused = null;
        query = "";
        search.setValue("");
        scrollTo(0);
    }

    private void free() {
        BedMarker bed = bedAt(picked);
        // Two clicks can come before the next frame.
        if (bed == null || bed.owner() == null || asking || !menu.mayChange()) return;
        asking = true;
        refused = null;
        PacketDistributor.sendToServer(new HouseRoomPayloads.Unassign(menu.frameId(), bed.owner()));
    }

    /** A button beside the main one. */
    // ------------------------------------------------------------- choosing somebody

    private List<Resident> found() {
        String needle = query.trim().toLowerCase(Locale.ROOT);
        return menu.residents().stream().filter(one -> needle.isEmpty() || one.name().toLowerCase(Locale.ROOT).contains(needle)
                || jobOf(one).toLowerCase(Locale.ROOT).contains(needle)).toList();
    }

    /** The server has the final say. */
    private static boolean mayTake(BedMarker bed, Resident one) {
        return switch (bed.status()) {
            case CLAIMED, FREE -> true;
            // Free, but the house is full: only who lives here already can move over.
            case FULL -> one.home() == HomeKind.HERE;
            case MISSING, RESERVED, OCCUPIED, CAPTAIN -> false;
        };
    }

    private int renderChoice(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        BedMarker bed = bedAt(picked);
        if (bed == null) return y;
        List<Resident> found = found();
        if (found.isEmpty()) {
            return drawNote(graphics, !menu.residents().isEmpty() ? Tr.s("screen.dynamicvillages.room.no_match", "No villager matches")
                    : tower ? Tr.s("screen.dynamicvillages.room.no_mages", "No mages in the village") : Tr.s("screen.dynamicvillages.room.no_villagers", "No villagers in the village"),
                    x + 2, y + 3, width - 4, StorageUi.MUTED);
        }
        for (Resident one : found) {
            if (inSight(y, BED_ROW_H)) renderCandidate(graphics, bed, one, x, y, width, mouseX, mouseY);
            y += BED_ROW_H;
        }
        return y;
    }

    /** A soldier or mage: goes to a free Barracks or Mage Tower bed even from a house a player chose (user, 2026-12-29). */
    private static boolean movesOn(Resident one) {
        return one.job() != null && (one.job().isDefender() || one.job() == Profession.MAGE);
    }

    private void renderCandidate(GuiGraphics graphics, BedMarker bed, Resident one, int x, int y, int width, int mouseX, int mouseY) {
        // Its own bed again: from then on it stays in this house. A tower has no such choice.
        boolean has = one.id().equals(bed.owner()), keep = has && !tower && !bed.given();
        boolean may = (!has || keep) && mayTake(bed, one) && menu.mayChange() && !asking;
        StorageUi.row(graphics, x, y, width, BED_ROW_H - 2, has, may && StorageUi.inside(mouseX, mouseY, x, y, width, BED_ROW_H - 2));
        graphics.renderFakeItem(new ItemStack(tokenOf(one)), x + 2, y + 1);
        String home = homeOf(one);
        int homeX = x + width - 5 - font.width(home);
        graphics.drawString(font, home, homeX, y + 5, one.home() == HomeKind.HERE ? StorageUi.ACCENT : one.home() == HomeKind.NONE ? StorageUi.GOLD : StorageUi.MUTED, false);
        graphics.drawString(font, trim(one.name(), homeX - x - 26), x + 22, y + 5, has || mayTake(bed, one) ? StorageUi.TEXT : StorageUi.MUTED, false);
        List<Component> words = new ArrayList<>(List.of(Component.literal(one.name()), Component.literal(jobOf(one)).withColor(StorageUi.MUTED),
                Component.literal(homeWords(one)).withColor(StorageUi.MUTED)));
        if (has) words.addAll(keep && movesOn(one) ? Tr.lines("screen.dynamicvillages.beds.choose.keep_until", "This is their bed.\nClick to keep them in this house until\na Barracks or Mage Tower bed is free.")
                : keep ? Tr.lines("screen.dynamicvillages.beds.choose.keep", "This is their bed.\nClick to keep them in this house,\neven when it is too crowded.")
                : Tr.lines("screen.dynamicvillages.beds.choose.has", "This is their bed"));
        else if (!mayTake(bed, one)) words.addAll(Tr.lines("screen.dynamicvillages.beds.choose.no_room", "No room for one more here.\nPick a bed that is taken to swap."));
        else if (bed.owner() == null) words.addAll(Tr.lines("screen.dynamicvillages.beds.choose.give", "Click to give them this bed"));
        else if (one.home() == HomeKind.HERE) words.addAll(Tr.lines("screen.dynamicvillages.beds.choose.swap", "Click to swap beds with %s", bed.ownerName()));
        else words.addAll(Tr.lines("screen.dynamicvillages.beds.choose.replace", "Click to give them this bed.\n%s has to find another one.", bed.ownerName()));
        hit(x, y, width, BED_ROW_H - 2, may ? () -> give(one) : null, words, bedLights(one));
    }

    private void give(Resident one) {
        BedMarker bed = bedAt(picked);
        if (bed == null || asking || !menu.mayChange() || !mayTake(bed, one)) return;
        asking = true;
        refused = null;
        PacketDistributor.sendToServer(new HouseRoomPayloads.Assign(menu.frameId(), bed.head(), one.id()));
    }

    private String homeOf(Resident one) {
        BedMarker own = one.home() == HomeKind.HERE ? bedAt(one.bed()) : null;
        return switch (one.home()) {
            case HERE -> own != null ? bedName(own) : Tr.s("screen.dynamicvillages.room.home.here", "Here");
            case NONE -> Tr.s("screen.dynamicvillages.room.home.none", "No bed");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.room.home.elsewhere", "Elsewhere");
        };
    }

    private String homeWords(Resident one) {
        return switch (one.home()) {
            case HERE -> Tr.s("screen.dynamicvillages.room.sleeps_here", "Sleeps in this %s", roomWord());
            case NONE -> Tr.s("screen.dynamicvillages.room.no_bed_yet", "Has no bed yet");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.room.sleeps_elsewhere", "Sleeps somewhere else");
        };
    }

    private List<BlockPos> bedLights(Resident one) { return one.home() == HomeKind.HERE && one.bed() != null ? List.of(one.bed()) : List.of(); }

    // ------------------------------------------------------------- people

    /** What the game before the player shows of them: nothing is told that is not known. */
    private String doingOf(Resident one) {
        ClientLevel world = Minecraft.getInstance().level;
        Entity body = world == null || one.entityId() < 0 ? null : world.getEntity(one.entityId());
        if (body == null) return Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
        if (body instanceof LivingEntity who && who.isSleeping()) return Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
        for (StudySpot spot : menu.tower().spots()) if (spot.user().equals(one.name()) && spot.pos().closerThan(body.blockPosition(), 3)) return Tr.s("screen.dynamicvillages.beds.doing.studying", "Studying");
        if (!isHere(world, one, new HashSet<>(menu.floor()))) return Tr.s("screen.dynamicvillages.beds.doing.out", "Out and about");
        return barracks ? Tr.s("screen.dynamicvillages.beds.doing.barracks", "In the Barracks") : tower ? Tr.s("screen.dynamicvillages.beds.doing.tower", "In the tower")
                : Tr.s("screen.dynamicvillages.beds.doing.home", "At home");
    }

    private List<Component> personWords(Resident one) {
        return List.of(Component.literal(one.name()), Component.literal(jobOf(one)).withColor(StorageUi.MUTED), Component.literal(doingOf(one)).withColor(StorageUi.MUTED));
    }

    private int renderLiving(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        for (Resident one : living()) {
            if (inSight(y, FACE_H + 8)) {
                WorkRoomLook.card(graphics, x, y, width, FACE_H + 8);
                renderFace(graphics, one.entityId(), tokenOf(one), x + 4, y + 4, mouseX, mouseY);
                int text = x + FACE_W + 10, room = width - FACE_W - 14;
                BedMarker own = bedAt(one.bed());
                graphics.drawString(font, trim(one.name(), room), text, y + 5, StorageUi.TEXT, false);
                graphics.drawString(font, trim(own == null ? jobOf(one) : Tr.s("screen.dynamicvillages.beds.person", "%1$s, bed %2$s", jobOf(one), numberOf(own)), room), text, y + 17, StorageUi.MUTED, false);
                graphics.drawString(font, trim(doingOf(one), room), text, y + 31, one.entityId() < 0 || Minecraft.getInstance().level == null || Minecraft.getInstance().level.getEntity(one.entityId()) == null ? StorageUi.MUTED : StorageUi.ACCENT, false);
                List<BlockPos> lights = new ArrayList<>(bedLights(one));
                if (one.entityId() >= 0) lights.add(targetOf(one.entityId()));
                hit(x, y, width, FACE_H + 8, null, personWords(one), lights);
            }
            y += FACE_H + 8 + CARD_GAP;
        }
        return y;
    }

    private int renderPeople(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderLiving(graphics, x, y, width, mouseX, mouseY);
        if (living().isEmpty()) {
            y = drawNote(graphics, barracks ? Tr.s("screen.dynamicvillages.beds.people.none_barracks", "No soldier lives here yet. Guards, archers and a captain take a free bed at bedtime.")
                    : Tr.s("screen.dynamicvillages.beds.people.none", "Nobody lives here yet. A villager without a bed takes a free one at bedtime."), x, y, width, StorageUi.MUTED) + 5;
        }
        List<Resident> homeless = menu.residents().stream().filter(one -> one.home() == HomeKind.NONE && (!barracks || isSoldier(one))).toList();
        return without(graphics, barracks ? Tr.s("screen.dynamicvillages.beds.people.soldiers_without", "Soldiers without a bed")
                : Tr.s("screen.dynamicvillages.beds.people.without", "Villagers without a bed"), homeless, x, y, width, mouseX, hoverY);
    }

    private static boolean isSoldier(Resident one) {
        return one.job() == Profession.GUARD || one.job() == Profession.ARCHER || one.job() == Profession.CAPTAIN;
    }

    /** Who still needs a bed, by name on hover. */
    private int without(GuiGraphics graphics, String label, List<Resident> homeless, int x, int y, int width, int mouseX, int mouseY) {
        List<Component> names = new ArrayList<>(List.of(Component.literal(label)));
        for (Resident one : homeless.subList(0, Math.min(8, homeless.size()))) names.add(Component.literal(one.name()).withColor(StorageUi.MUTED));
        if (homeless.size() > 8) names.add(Component.literal(Tr.s("screen.dynamicvillages.beds.people.more", "and %s more", homeless.size() - 8)).withColor(StorageUi.MUTED));
        return thing(graphics, Items.RED_BED, label, homeless.size() + "", homeless.isEmpty(), false, names, List.of(), x, y, width, mouseX, mouseY);
    }

    // ------------------------------------------------------------- a tower's study

    private int renderStudy(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        HouseRoomMenu.TowerInfo study = menu.tower();
        y = heading(graphics, Tr.s("screen.dynamicvillages.beds.study.spots", "Study spots"), x, y);
        for (StudySpot spot : study.spots()) {
            String who = isBlocked(spot) ? Tr.s("screen.dynamicvillages.beds.study.blocked", "Blocked")
                    : spot.user().isEmpty() ? Tr.s("screen.dynamicvillages.room.free", "Free") : trim(spot.user(), width / 2);
            y = thing(graphics, spot.lectern() ? Items.LECTERN : Items.ENCHANTING_TABLE, spotName(spot), who, false, isBlocked(spot), spotTip(spot), List.of(spot.pos()), x, y, width, mouseX, hoverY);
        }
        if (study.spots().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.beds.study.none", "None yet. Mages study at an enchanting table or a lectern."), x + 2, y, width - 4, StorageUi.MUTED) + 2;
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.beds.study.speed", "Study speed"), x, y + 4);
        int most = MageTowerBuilding.MAX_USEFUL_BOOKSHELVES, shelves = study.bookshelves().size();
        List<Component> tip = Tr.lines("screen.dynamicvillages.beds.study.shelves.tip", "Mages study at %1$s%% of a small\ntower's speed here. %2$s shelves\nare the most that help.", study.studyPercent(), most);
        y = thing(graphics, Items.BOOKSHELF, Tr.s("screen.dynamicvillages.beds.study.shelves", "Bookshelves"), Tr.s("screen.dynamicvillages.beds.study.of", "%1$s of %2$s", Math.min(shelves, most), most),
                shelves == 0, false, tip, study.bookshelves(), x, y, width, mouseX, hoverY);
        WorkRoomLook.bar(graphics, x + 1, y + 2, width - 2, Math.min(1.0, shelves / (double) most), STUDYING);
        y += 12;
        y = thing(graphics, Items.AMETHYST_CLUSTER, Tr.s("screen.dynamicvillages.beds.study.crystals", "Focus crystals"), study.crystals().size() + "", study.crystals().isEmpty(), false,
                Tr.lines("screen.dynamicvillages.beds.study.crystals.tip", "Amethyst. It glows and chimes\nwhile a mage studies here."), study.crystals(), x, y, width, mouseX, hoverY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.beds.study.mages", "Who lives here"), x, y + 4);
        y = renderLiving(graphics, x, y, width, mouseX, mouseY);
        if (living().isEmpty()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.beds.study.no_mage", "No mage yet. One moves in when a bed is free."), x + 2, y, width - 4, StorageUi.MUTED) + 4;
        return without(graphics, Tr.s("screen.dynamicvillages.beds.people.mages_without", "Mages without a bed"),
                menu.residents().stream().filter(one -> one.home() == HomeKind.NONE).toList(), x, y, width, mouseX, hoverY);
    }

    // =========================================================================
    // Tips
    // =========================================================================

    private int fits() { return CrowdingBalance.fits(menu.space()); }

    @Override List<Tip> tips() {
        HouseRoomMenu.TowerInfo study = menu.tower();
        BedRoomTips.Room room = barracks ? BedRoomTips.Room.BARRACKS : tower ? BedRoomTips.Room.MAGE_TOWER : BedRoomTips.Room.HOUSE;
        List<Tip> tips = new ArrayList<>();
        for (BedRoomTips.Kind kind : BedRoomTips.of(new BedRoomTips.Facts(room, menu.houseValid(), menu.loaded(), many(BedStatus.MISSING), claimed(), standing(), menu.capacity(), fits(),
                barracks && menu.captainSlotReserved(), study.spots().size(), (int) study.spots().stream().filter(this::isBlocked).count(), study.bookshelves().size(),
                MageTowerBuilding.MAX_USEFUL_BOOKSHELVES, study.crystals().size()))) tips.add(tipOf(kind));
        return tips;
    }

    private Set<BlockPos> bedsThatAre(BedStatus... wanted) {
        Set<BlockPos> heads = new LinkedHashSet<>();
        for (BedStatus status : wanted) for (BedMarker bed : beds()) if (bed.status() == status) heads.add(bed.head());
        return heads;
    }

    private Tip tipOf(BedRoomTips.Kind kind) {
        int missing = many(BedStatus.MISSING);
        return switch (kind) {
            case NOT_READY -> new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.beds.tip.not_ready", "The room is not ready"),
                    Tr.s("screen.dynamicvillages.hall.not_ready.how", "A wall may be open, or nobody can walk up to its door. Close the walls and clear the way to the door."), List.of());
            case BED_GONE -> new Tip(true, Items.RED_BED, missing == 1 ? Tr.s("screen.dynamicvillages.beds.tip.gone.one", "%s's bed is gone", ownerOf(BedStatus.MISSING))
                    : Tr.s("screen.dynamicvillages.beds.tip.gone", "%s beds are gone", missing),
                    barracks ? Tr.s("screen.dynamicvillages.beds.tip.gone.barracks", "Put a bed back in the same place, or add another one.")
                            : Tr.s("screen.dynamicvillages.beds.tip.gone.how", "Put a bed back in the same place, or free it on the Beds tab."), bedsThatAre(BedStatus.MISSING));
            case NO_BED -> new Tip(true, Items.RED_BED, Tr.s("screen.dynamicvillages.beds.tip.no_bed", "No bed yet"),
                    Tr.s("screen.dynamicvillages.beds.tip.no_bed.how", "Put a bed in with a free block beside it, and a villager moves in."), List.of());
            case CROWDED -> new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.beds.tip.crowded", "Too crowded"),
                    Tr.s("screen.dynamicvillages.beds.tip.crowded.how", "The %s villagers who live here are unhappy.", claimed()) + " " + biggerRoom() + " "
                            + Tr.s("screen.dynamicvillages.beds.tip.crowded.move", "Or build another big house with free beds: some may move there within a day. Villagers you gave a bed yourself stay."), List.of());
            case TOO_SMALL -> new Tip(false, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.beds.tip.small", "Small for so many beds"),
                    Tr.s("screen.dynamicvillages.beds.tip.small.how", "With %s villagers in here they will be unhappy.", Math.min(menu.capacity(), standing())) + " " + biggerRoom(), List.of());
            case MORE_BEDS -> new Tip(false, Items.RED_BED, Tr.s("screen.dynamicvillages.beds.tip.more", "Room for more beds"),
                    Tr.s("screen.dynamicvillages.beds.tip.more.how", "%1$s can live here, and there are %2$s beds.", menu.capacity(), standing()), List.of());
            case SPARE_BEDS -> new Tip(false, Items.GRAY_BED, Tr.s("screen.dynamicvillages.beds.tip.spare", "More beds than needed"),
                    Tr.s("screen.dynamicvillages.beds.tip.spare.how", "Only %1$s can live here, and there are %2$s beds.", menu.capacity(), standing()), bedsThatAre(BedStatus.FULL));
            case NO_CAPTAIN -> new Tip(false, ModItems.CAPTAIN_TOKEN.get(), Tr.s("screen.dynamicvillages.beds.tip.captain", "No captain yet"),
                    Tr.s("screen.dynamicvillages.beds.tip.captain.how", "One place is kept for a captain, who fights better than a guard."), bedsThatAre(BedStatus.RESERVED));
            case SPOT_BLOCKED -> new Tip(true, Items.ENCHANTING_TABLE, Tr.s("screen.dynamicvillages.beds.tip.spot", "A study spot is blocked"),
                    Tr.s("screen.dynamicvillages.beds.tip.spot.how", "No mage can stand beside it. Clear a block next to it."), menu.tower().spots().stream().filter(this::isBlocked).map(StudySpot::pos).toList());
            case NO_SPOT -> new Tip(false, Items.ENCHANTING_TABLE, Tr.s("screen.dynamicvillages.beds.tip.no_spot", "Nothing to study at"),
                    Tr.s("screen.dynamicvillages.beds.tip.no_spot.how", "Add an enchanting table or a lectern. One mage studies at each."), List.of());
            case MORE_SHELVES -> new Tip(false, Items.BOOKSHELF, Tr.s("screen.dynamicvillages.beds.tip.shelves", "More bookshelves"),
                    Tr.s("screen.dynamicvillages.room.tower.more_shelves", "More shelves, up to %s, make it faster.", MageTowerBuilding.MAX_USEFUL_BOOKSHELVES), menu.tower().bookshelves());
            case NO_CRYSTAL -> new Tip(false, Items.AMETHYST_CLUSTER, Tr.s("screen.dynamicvillages.beds.tip.crystal", "No focus crystal"),
                    Tr.s("screen.dynamicvillages.beds.tip.crystal.how", "Put amethyst on the floor, not on a table. It glows and chimes while a mage studies."), List.of());
        };
    }

    private String ownerOf(BedStatus status) {
        return beds().stream().filter(bed -> bed.status() == status).map(BedMarker::ownerName).findFirst().orElse("");
    }

    private String biggerRoom() {
        return menu.lowCeilingTiles() > 0 ? Tr.s("screen.dynamicvillages.beds.tip.bigger_low", "Make the room bigger, or the ceiling at least 3 blocks high.")
                : Tr.s("screen.dynamicvillages.beds.tip.bigger", "Make the room bigger.");
    }

    private String allWell() {
        return barracks ? Tr.s("screen.dynamicvillages.beds.tips.none_barracks", "Nothing is wrong here. The soldiers sleep well.")
                : tower ? Tr.s("screen.dynamicvillages.beds.tips.none_tower", "Nothing is wrong here. The mages have all they need.")
                : Tr.s("screen.dynamicvillages.beds.tips.none", "Nothing is wrong here. Everybody sleeps well.");
    }

    // =========================================================================
    // Answers and typing
    // =========================================================================

    @Override protected void containerTick() {
        super.containerTick();
        if (picked != null && bedAt(picked) == null) pick(null);
        // The bed was taken away, or somebody lay down in it, while a villager was being chosen.
        if (choosing && whyNot(bedAt(picked)) != null) choosing = false;
        if (menu.answers() == answersSeen) return;
        answersSeen = menu.answers();
        asking = false;
        refused = menu.refusal() == null ? null : menu.refusal().getString();
        if (refused == null && choosing) {
            choosing = false;
            scrollTo(0);
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The page shows it again while it draws.
        search.visible = false;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!search.visible && getFocused() == search) setFocused(null);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Typing in the box must not close the window (E) or trigger other keys.
        if (getFocused() == search && search.isVisible() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (getFocused() == search && !search.isMouseOver(mouseX, mouseY)) setFocused(null);
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
