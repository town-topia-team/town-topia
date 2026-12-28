package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.StallRoomMenu;
import com.alex.test.ui.StallRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Box;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Doing;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Good;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Load;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Merchant;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Outlook;
import com.alex.test.village.villagers.tradesman.StallRoomReport.People;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Problem;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Room;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Sale;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Tradesman;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Visit;
import com.alex.test.village.villagers.tradesman.StallTips;
import com.alex.test.village.villagers.tradesman.TradesmanLedger;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Merchant Stall, looked at from its token or through the Mayor (12-28), as {@link WorkRoomScreen} shows a room: one
 * in the open without walls, on its own bit of ground. What the tradesman sells the merchant next hangs under the awning.
 * The side panel shows what lies in the barrels, what is wrong or would help, the tradesmen, and what they sold.
 */
public final class StallRoomScreen extends WorkRoomScreen<StallRoomMenu> {
    private static final int TAB_TIPS = 1, TAB_TRADESMEN = 2, TAB_SALES = 3;
    private static final int SALE_H = 24;
    private static final int TOKEN = 0xFFE6D49A;

    public StallRoomScreen(StallRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private People people() { return menu.snapshot().people(); }
    private Merchant merchant() { return people().merchant(); }
    private Outlook outlook() { return menu.snapshot().outlook(); }
    private Box box() { return outlook().box(); }

    // =========================================================================
    // The stall
    // =========================================================================

    @Override Item token() { return ModItems.STALL.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.TRADESMAN); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.stall.key.ground", "The merchant's ground"); }
    @Override List<Key> keys() {
        return List.of(new Key(SPOT, placeName()), new Key(USED, Tr.s("screen.dynamicvillages.stall.key.tradesman", "Tradesman")));
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.stallWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (BlockPos pos : room.barrels()) places.add(new Place(pos, null));
        return new Model(room.floor(), places, new HashSet<>(room.blocked()));
    }

    @Override boolean walled() { return !room().openAir(); }

    /** The post or wall the token hangs on down to the ground, the token itself, and whatever stands in the square. */
    @Override void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {
        if (walled()) return;
        Set<BlockPos> done = new HashSet<>(drawn);
        int ground = room().floor().stream().mapToInt(BlockPos::getY).min().orElse(menu.doorPos().getY());
        for (BlockPos gap : room().gaps()) {
            for (int up = -1; up <= 1; up++) addWhole(view, world, gap.above(up), done);
        }
        BlockPos post = menu.doorPos();
        for (int y = Math.min(ground - 1, post.getY()); y <= post.getY(); y++) addWhole(view, world, post.atY(y), done);
        // The frame itself, as it hangs there; a small box where the game does not have it (yet).
        BlockPos frame = menu.framePos();
        boolean hangs = false;
        for (ItemFrame one : world.getEntitiesOfClass(ItemFrame.class, new AABB(frame))) {
            hangs |= view.addEntity(one.getId(), one.getType(), menu.doorPos(), 0);
        }
        view.addBox(frame.getX() + 0.34, frame.getY() + 0.34, frame.getZ() + 0.34, frame.getX() + 0.66, frame.getY() + 0.66, frame.getZ() + 0.66,
                TOKEN, menu.doorPos(), null, 0, !hangs);
    }

    private static void addWhole(RoomSchematicView view, ClientLevel world, BlockPos pos, Set<BlockPos> done) {
        if (done.add(pos) && view.addDraw(world, pos, 0, null)) view.addBlockBox(pos, 0, 1, null, null);
    }

    @Override List<Component> doorWords() {
        return walled() ? super.doorWords() : Tr.lines("screen.dynamicvillages.stall.view.token", "The stall's token hangs here");
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    /** The tradesmen's tiles first: the first colour of a tile stays. */
    @Override Map<BlockPos, Integer> morePads() {
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (Tradesman one : people().tradesmen()) if (one.place() != null) pads.put(one.place(), USED);
        for (BlockPos tile : room().ground()) pads.putIfAbsent(tile, SPOT);
        return pads;
    }

    @Override Map<Integer, List<Component>> others() {
        Merchant merchant = merchant();
        return merchant.inside() ? Map.of(merchant.entityId(), List.of(Component.literal(merchant.name().isEmpty() ? Tr.s("screen.dynamicvillages.stall.merchant", "Merchant") : merchant.name()), Component.literal(visit(merchant)).withColor(USED))) : Map.of();
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        for (BlockPos pos : room.barrels()) tip(pos, named(world, pos, Items.BARREL), barrelTip());
        for (BlockPos pos : room.blocked()) tip(pos, named(world, pos, Items.BARREL), blockedTip());
        for (BlockPos tile : room.ground()) tip(tile, groundTip());
        for (Tradesman one : people().tradesmen()) if (one.place() != null) tip(one.place(), List.of(Component.literal(one.name())));
        describeShared(Map.of(), List.of());
    }

    private static List<Component> barrelTip() {
        return Tr.lines("screen.dynamicvillages.stall.view.barrel", "Put village goods in here. The\ntradesman sells them to the merchant\nand brings the emeralds back.");
    }

    private static List<Component> groundTip() {
        return Tr.lines("screen.dynamicvillages.stall.view.ground", "The merchant sets up here.\nKeep it free.");
    }

    private static List<Component> blockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.view.blocked", "Nobody can use this.\nIt must stand on the floor with\na free tile right beside it.");
    }

    // =========================================================================
    // The tradesmen
    // =========================================================================

    @Override List<Worker> workers() {
        return people().tradesmen().stream().map(StallRoomScreen::worker).toList();
    }

    private static Worker worker(Tradesman one) {
        List<Work> pack = new ArrayList<>();
        for (Load load : one.pack()) {
            List<Component> words = new ArrayList<>(List.of(counted(load.item(), load.count())));
            boolean now = load.item() == one.selling();
            words.addAll(now ? Tr.lines("screen.dynamicvillages.stall.pack.now", "Being sold now") : Tr.lines("screen.dynamicvillages.stall.pack", "Carried to the merchant"));
            pack.add(new Work(load.item(), load.count(), now, false, false, words));
        }
        return new Worker(one.entityId(), one.name(), 0, one.inside(), doing(one),
                one.doing() == Doing.FAR ? StorageUi.MUTED : inkOf(isAtWork(one), one.doing() == Doing.ASLEEP, one.reason()), tradesmanTip(one), pack);
    }

    private static Component counted(Item item, int count) {
        String name = item.getDescription().getString();
        return Component.literal(count > 1 ? name + " x" + count : name);
    }

    private static boolean isAtWork(Tradesman one) {
        return switch (one.doing()) {
            case LOADING, STORING, BOX, PAYING, ON_THE_WAY, WAITING, SELLING -> true;
            case ASLEEP, BREAK, FAR -> false;
        };
    }

    private static String doing(Tradesman one) {
        return switch (one.doing()) {
            case LOADING -> Tr.s("screen.dynamicvillages.stall.tradesman.loading", "Fetching goods to sell");
            case STORING -> Tr.s("screen.dynamicvillages.stall.tradesman.storing", "Putting things in storage");
            case BOX -> Tr.s("screen.dynamicvillages.stall.tradesman.box", "Emptying the barrels");
            case PAYING -> Tr.s("screen.dynamicvillages.stall.tradesman.paying", "Bringing the emeralds back");
            case ON_THE_WAY -> Tr.s("screen.dynamicvillages.stall.tradesman.way", "Going to the merchant");
            case WAITING -> Tr.s("screen.dynamicvillages.stall.tradesman.waiting", "Waiting for its turn");
            case SELLING -> one.selling() == null ? Tr.s("screen.dynamicvillages.stall.tradesman.talking", "Talking to the merchant")
                    : Tr.s("screen.dynamicvillages.stall.tradesman.selling", "Selling: %s", one.selling().getDescription().getString());
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case FAR -> Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
            case BREAK -> one.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(one.reason(), Profession.TRADESMAN);
        };
    }

    private static List<Component> tradesmanTip(Tradesman one) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(one.name()));
        boolean idle = one.doing() == Doing.BREAK;
        lines.add(Component.literal(doing(one)).withColor(isAtWork(one) ? USED : idle ? WorkReasonText.colour(one.reason()) : StorageUi.MUTED));
        if (idle && one.reason() != WorkReason.NONE) lines.addAll(WorkReasonText.fix(one.reason(), Profession.TRADESMAN));
        return lines;
    }

    // =========================================================================
    // Goods for sale, on slips under the awning
    // =========================================================================

    /** With the merchant here what the tradesman sells next, else the village goods that wait in the barrels. */
    @Override List<Slip> workSlips() {
        List<Slip> slips = new ArrayList<>();
        Set<Item> selling = new HashSet<>();
        for (Tradesman one : people().tradesmen()) if (one.selling() != null) selling.add(one.selling());
        for (Sale sale : outlook().sales()) {
            List<Component> words = new ArrayList<>(List.of(counted(sale.item(), sale.units())));
            boolean now = selling.contains(sale.item());
            words.add((now ? Tr.c("screen.dynamicvillages.stall.pack.now", "Being sold now")
                    : Tr.c("screen.dynamicvillages.stall.slip.next", "Sold to the merchant next")).withColor(now ? USED : StorageUi.MUTED));
            words.add((sale.box() == 0 ? Tr.c("screen.dynamicvillages.stall.slip.surplus", "Spare goods from storage")
                    : sale.box() >= sale.units() ? Tr.c("screen.dynamicvillages.stall.slip.box", "Out of the barrels")
                    : Tr.c("screen.dynamicvillages.stall.slip.both", "%s of them out of the barrels", sale.box())).withColor(StorageUi.MUTED));
            slips.add(new Slip(new ItemStack(sale.item()), sale.units() > 1 ? DishView.count(sale.units()) : null, now ? WorkRoomLook.SLIP_NOW : 0, 1, false,
                    words, sale.box() > 0 ? room().barrels() : List.of()));
        }
        if (merchant().visit() == Visit.HERE || !slips.isEmpty()) return slips;
        for (Good good : box().contents()) {
            if (good.foreign() || good.item() == Items.EMERALD) continue;
            List<Component> words = new ArrayList<>(List.of(counted(good.item(), good.count())));
            words.add(Tr.c("screen.dynamicvillages.stall.slip.waits", "Waits for the merchant").withColor(StorageUi.GOLD));
            slips.add(new Slip(new ItemStack(good.item()), good.count() > 1 ? DishView.count(good.count()) : null, 0, 1, false, words, room().barrels()));
        }
        return slips;
    }

    @Override List<Slip> moreSlips(boolean anyWork) { return List.of(); }

    @Override String noSlips() {
        return merchant().visit() != Visit.HERE ? Tr.s("screen.dynamicvillages.stall.slips.empty", "No goods wait in the barrels")
                : outlook().counted() ? Tr.s("screen.dynamicvillages.stall.slips.none", "Nothing to sell to the merchant now")
                : Tr.s("screen.dynamicvillages.library.slips.far", "The storage room is not loaded");
    }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot stall = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : stall.problems()) tips.add(tipOf(problem, stall.room()));
        for (StallTips.Tip idea : stall.outlook().tips()) tips.add(tipOf(idea));
        return tips;
    }

    private static Tip tipOf(Problem problem, Room room) {
        Item icon = switch (problem) {
            case ROOM, WAY -> Items.OAK_DOOR;
            case SECOND -> ModItems.STALL.get();
            case NO_BARREL, BLOCKED -> Items.BARREL;
            case NO_TRADESMAN -> VillagerJobManager.tokenItem(Profession.TRADESMAN);
            case TRADESMEN_OFF -> Items.COMPARATOR;
        };
        String how = switch (problem) {
            case ROOM -> room.openAir() ? Tr.s("screen.dynamicvillages.stall.tip.ground.how", "Clear the 5 by 5 blocks in front of the token.")
                    : Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token.");
            case WAY -> room.openAir() ? Tr.s("screen.dynamicvillages.stall.tip.way.how", "Clear or repair the path to the stall.")
                    : Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door.");
            case SECOND -> Tr.s("screen.dynamicvillages.stall.tip.second.how", "A village uses one stall. The merchant and the tradesman go to the one that was there first.");
            case NO_BARREL -> Tr.s("screen.dynamicvillages.stall.tip.barrel.how", "Put one inside with a free tile beside it. The merchant sets up around it.");
            case BLOCKED -> Tr.s("screen.dynamicvillages.stall.tip.blocked.how", "Red in the room. A barrel must stand on the floor with a free tile right beside it.");
            case NO_TRADESMAN -> Tr.s("screen.dynamicvillages.stall.tip.tradesman.how", "Give a villager the Tradesman job. Until then nobody sells for the village.");
            case TRADESMEN_OFF -> Tr.s("screen.dynamicvillages.stall.tip.off.how", "Open a tradesman's settings and switch Working on.");
        };
        return new Tip(true, icon, titleOf(problem, room), how, problem == Problem.BLOCKED ? room.blocked() : List.of());
    }

    private static String titleOf(Problem problem, Room room) {
        return switch (problem) {
            case ROOM -> room.openAir() ? Tr.s("screen.dynamicvillages.stall.tip.ground", "Not enough free ground") : Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here");
            case SECOND -> Tr.s("screen.dynamicvillages.stall.tip.second", "Another stall is used");
            case NO_BARREL -> Tr.s("screen.dynamicvillages.stall.tip.barrel", "No barrel");
            case BLOCKED -> Tr.s("screen.dynamicvillages.kitchen.tip.blocked", "Nobody can use: %s", room.blocked().size());
            case NO_TRADESMAN -> Tr.s("screen.dynamicvillages.stall.tip.tradesman", "The village has no tradesman");
            case TRADESMEN_OFF -> Tr.s("screen.dynamicvillages.stall.tip.off", "Selling is switched off");
        };
    }

    private Tip tipOf(StallTips.Tip idea) {
        return switch (idea.kind()) {
            case FOREIGN -> new Tip(false, box().contents().stream().filter(Good::foreign).findFirst().map(Good::item).orElse(Items.BARREL),
                    idea.count() == 1 ? Tr.s("screen.dynamicvillages.stall.idea.foreign.one", "1 item will never sell") : Tr.s("screen.dynamicvillages.stall.idea.foreign", "%s items will never sell", idea.count()),
                    Tr.s("screen.dynamicvillages.stall.idea.foreign.how", "The merchant only buys what this village made. Take the rest out to free the space."), room().barrels());
            case FULL -> new Tip(false, Items.BARREL, Tr.s("screen.dynamicvillages.stall.idea.full", "The barrels are full"),
                    Tr.s("screen.dynamicvillages.stall.idea.full.how", "Take something out or add a barrel, so there is room for the emeralds."), room().barrels());
            case BARREL -> new Tip(false, Items.BARREL, Tr.s("screen.dynamicvillages.stall.idea.barrel", "A barrel to sell from"),
                    Tr.s("screen.dynamicvillages.stall.idea.barrel.how", "Put one on the stall's ground. Village goods you put in it are sold too, and the emeralds come back to it."), List.of());
            case PURSE -> new Tip(false, Items.EMERALD, Tr.s("screen.dynamicvillages.stall.idea.purse", "The merchant is out of emeralds"),
                    Tr.s("screen.dynamicvillages.stall.idea.purse.how", "It buys nothing more on this visit. The next merchant brings new ones."), List.of());
        };
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.BARREL, Tr.s("screen.dynamicvillages.stall.tab.stall", "Stall"), null),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.stall.tab.tradesmen", "Tradesman"), null),
                new Tab(Items.EMERALD, Tr.s("screen.dynamicvillages.stall.tab.sales", "Sales"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_TRADESMEN -> renderTradesmen(graphics, x, y, width, mouseX, mouseY, hoverY);
            case TAB_SALES -> renderSales(graphics, x, y, width, mouseX, hoverY);
            default -> renderStall(graphics, x, y, width, mouseX, hoverY);
        };
    }

    private static String visit(Merchant merchant) {
        return switch (merchant.visit()) {
            case NONE -> Tr.s("screen.dynamicvillages.stall.visit.none", "No merchant is here now");
            case AWAY -> Tr.s("screen.dynamicvillages.stall.visit.away", "The merchant is out of sight");
            case COMING -> Tr.s("screen.dynamicvillages.stall.visit.coming", "The merchant is coming");
            case HERE -> Tr.s("screen.dynamicvillages.stall.visit.here", "The merchant is here");
            case DONE -> Tr.s("screen.dynamicvillages.stall.visit.done", "The merchant is done for today");
            case LEAVING -> Tr.s("screen.dynamicvillages.stall.visit.leaving", "The merchant is leaving");
        };
    }

    /** Whether the merchant is here, what kind of stall it is, and how full the barrels are. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot stall = menu.snapshot();
        // A barrel in a bad corner does not keep the others from being used.
        Problem trouble = stall.problems().stream().filter(problem -> problem != Problem.BLOCKED || stall.room().barrels().isEmpty()).findFirst().orElse(null);
        boolean here = merchant().visit() == Visit.HERE;
        graphics.drawString(font, trim(trouble != null ? titleOf(trouble, stall.room()) : visit(merchant()), width), x, y,
                trouble != null ? StorageUi.DENIED : here ? StorageUi.ACCENT : StorageUi.TEXT, false);

        int tradesmen = stall.people().tradesmen().size();
        String kind = stall.room().openAir()
                ? tradesmen == 1 ? Tr.s("screen.dynamicvillages.stall.status.open.one", "Open-air stall, 1 tradesman") : Tr.s("screen.dynamicvillages.stall.status.open", "Open-air stall, %s tradesmen", tradesmen)
                : tradesmen == 1 ? Tr.s("screen.dynamicvillages.stall.status.room.one", "Stall in a room, 1 tradesman") : Tr.s("screen.dynamicvillages.stall.status.room", "Stall in a room, %s tradesmen", tradesmen);
        graphics.drawString(font, trim(kind, width), x, y + 11, StorageUi.MUTED, false);

        Box box = box();
        graphics.renderFakeItem(new ItemStack(Items.BARREL), x - 1, y + 21);
        if (box.slots() == 0) {
            graphics.drawString(font, trim(stall.room().loaded() ? Tr.s("screen.dynamicvillages.stall.tip.barrel", "No barrel")
                    : Tr.s("screen.dynamicvillages.stall.status.far", "Not loaded now"), width - 19), x + 19, y + 25, StorageUi.MUTED, false);
            return;
        }
        String share = Tr.s("screen.dynamicvillages.stall.status.full", "%1$s of %2$s full", box.used(), box.slots());
        graphics.drawString(font, share, x + width - font.width(share), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(share) - 6, box.used() / (double) box.slots(),
                box.used() >= box.slots() ? StorageUi.DENIED : StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.stall.card.tip", "Slots of the barrels with\nsomething in them."), room().barrels());
    }

    /** What the stall has, then what lies in its barrels; hovering a line lights its spots up. */
    private int renderStall(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Room room = room();
        if (menu.snapshot().problems().contains(Problem.ROOM) && !room.openAir()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        y = piece(graphics, Items.BARREL, Tr.s("screen.dynamicvillages.stall.row.barrels", "Sell barrels"), false, barrelTip(), room.barrels(), x, y, width, mouseX, mouseY);
        y = count(graphics, Tr.s("screen.dynamicvillages.stall.row.ground", "Tiles for the merchant"), room.ground().size(), SPOT, room.ground(), x, y, width, mouseX, mouseY, groundTip());
        if (!room.blocked().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.blocked", "Nobody can use"), room.blocked().size(), BAD, room.blocked(), x, y, width, mouseX, mouseY, blockedTip());
        }
        if (!room.loaded()) {
            return drawNote(graphics, notLoaded(), x, y + 4, width, StorageUi.MUTED);
        }
        Box box = box();
        if (box.slots() == 0) return y;
        graphics.drawString(font, Tr.s("screen.dynamicvillages.stall.box", "In the barrels"), x + 1, y + 5, StorageUi.GOLD, false);
        y = renderBox(graphics, box, x + 1, y + 17, width - 2, mouseX, mouseY) + 3;
        y = thing(graphics, Items.CHEST, Tr.s("screen.dynamicvillages.stall.row.goods", "Goods to sell"), box.goods() + "", box.goods() == 0, false,
                Tr.lines("screen.dynamicvillages.stall.row.goods.tip", "Sold to the merchant in half\nstacks. What it doesn't want that\nday goes to storage."), room.barrels(), x, y, width, mouseX, mouseY);
        y = thing(graphics, Items.EMERALD, Tr.s("screen.dynamicvillages.stall.row.emeralds", "Emeralds to collect"), box.emeralds() + "", box.emeralds() == 0, false,
                Tr.lines("screen.dynamicvillages.stall.row.emeralds.tip", "What the barrels' goods sold\nfor. Take them out yourself."), room.barrels(), x, y, width, mouseX, mouseY);
        if (box.foreign() == 0) return y;
        y = count(graphics, Tr.s("screen.dynamicvillages.stall.row.foreign", "Never sold"), box.foreign(), BAD, room.barrels(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.stall.foreign", "Not from this village.\nThe tradesman leaves it alone."));
        return drawNote(graphics, Tr.s("screen.dynamicvillages.stall.row.note", "Red things did not come from this village. The tradesman leaves them alone."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    /** One slot for each kind of thing, then empty ones to the end of the line. */
    private int renderBox(GuiGraphics graphics, Box box, int x, int y, int width, int mouseX, int mouseY) {
        int across = Math.max(1, (width + WorkRoomLook.SLOT_STEP - WorkRoomLook.SLOT) / WorkRoomLook.SLOT_STEP), kinds = box.contents().size();
        int rows = Math.max(2, (kinds + across - 1) / across);
        for (int i = 0; i < rows * across; i++) {
            int slotX = x + i % across * WorkRoomLook.SLOT_STEP, slotY = y + i / across * WorkRoomLook.SLOT_STEP;
            Good good = i < kinds ? box.contents().get(i) : null;
            boolean hover = good != null && StorageUi.inside(mouseX, mouseY, slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT);
            WorkRoomLook.slot(graphics, slotX, slotY, hover, good != null && good.foreign() ? BAD : 0);
            if (good == null) continue;
            DishView.item(graphics, font, good.item(), good.count() > 1 ? DishView.count(good.count()) : null, slotX, slotY, false);
            hit(slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, goodTip(good), room().barrels());
        }
        return y + rows * WorkRoomLook.SLOT_STEP;
    }

    private List<Component> goodTip(Good good) {
        List<Component> lines = new ArrayList<>(List.of(counted(good.item(), good.count())));
        if (good.foreign()) {
            lines.addAll(Tr.lines("screen.dynamicvillages.stall.foreign", "Not from this village.\nThe tradesman leaves it alone."));
        } else if (good.item() == Items.EMERALD) {
            lines.addAll(Tr.lines("screen.dynamicvillages.stall.good.emerald", "Yours to take out"));
        } else if (merchant().visit() != Visit.HERE) {
            lines.addAll(Tr.lines("screen.dynamicvillages.stall.slip.waits", "Waits for the merchant"));
        } else if (outlook().counted()) {
            int sells = outlook().sales().stream().filter(sale -> sale.item() == good.item()).mapToInt(Sale::box).sum();
            lines.addAll(sells > 0 ? Tr.lines("screen.dynamicvillages.stall.good.sells", "The merchant buys %s of it now", sells)
                    : Tr.lines("screen.dynamicvillages.stall.good.unwanted", "Not sold to this merchant now"));
        }
        return lines;
    }

    private static String notLoaded() {
        return Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers.");
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!room().loaded()) return drawNote(graphics, notLoaded(), x, y, width, StorageUi.MUTED);
        return tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.stall.tips.fine", "All is well. The stall has everything it needs."), x, y, width, StorageUi.ACCENT) : y;
    }

    // ------------------------------------------------------------- the tradesmen

    private int renderTradesmen(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), people().unseen(), Tr.s("screen.dynamicvillages.stall.tradesmen.none", "Nobody sells for the village yet. Give a villager the Tradesman job."),
                Tr.s("screen.dynamicvillages.stall.tradesmen.unseen", "No tradesman is near enough to be seen."),
                Tr.lines("screen.dynamicvillages.stall.unseen.tip", "Villagers in parts of the village\nthat are not loaded now."), x, y, width, mouseX, mouseY, hoverY);
        String leaves = switch (merchant().leaves()) {
            case UNKNOWN -> null;
            case NOW -> Tr.s("screen.dynamicvillages.stall.leaves.now", "now");
            case EVENING -> Tr.s("screen.dynamicvillages.stall.leaves.evening", "this evening");
            case MORNING -> Tr.s("screen.dynamicvillages.stall.leaves.morning", "in the morning");
        };
        if (leaves != null) {
            y = thing(graphics, Items.CLOCK, Tr.s("screen.dynamicvillages.stall.row.leaves", "Merchant leaves"), leaves, false, false,
                    Tr.lines("screen.dynamicvillages.stall.row.leaves.tip", "Until then the tradesman\nsells to it."), List.of(), x, y, width, mouseX, hoverY);
        }
        return drawNote(graphics, Tr.s("screen.dynamicvillages.stall.tradesmen.note", "What is sold and what is kept is up to you, in the tradesman's settings."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    // ------------------------------------------------------------- what was sold

    private int renderSales(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        TradesmanLedger.Snapshot sales = menu.snapshot().sales();
        WorkRoomLook.card(graphics, x, y, width, 22);
        graphics.drawString(font, Tr.s("screen.dynamicvillages.stall.sales.all", "Earned in all"), x + 6, y + 7, StorageUi.TEXT, false);
        emeralds(graphics, sales.totalEmeralds(), x + width - 4, y + 3, StorageUi.GOLD);
        hit(x, y, width, 22, null, Tr.lines("screen.dynamicvillages.stall.sales.all.tip", "Emeralds your tradesmen earned\nfor %s items.", sales.totalItems()), List.of());
        y += 25;
        if (sales.entries().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.stall.sales.none", "Nothing sold yet. The tradesman sells when a merchant visits."), x + 1, y + 2, width - 2, StorageUi.MUTED);
        }
        for (TradesmanLedger.Entry sale : sales.entries()) {
            if (inSight(y, SALE_H)) renderSale(graphics, sale, x, y, width, mouseX, mouseY);
            y += SALE_H;
        }
        return y;
    }

    private void renderSale(GuiGraphics graphics, TradesmanLedger.Entry sale, int x, int y, int width, int mouseX, int mouseY) {
        Item item = BuiltInRegistries.ITEM.getOptional(sale.item()).orElse(Items.AIR);
        WorkRoomLook.band(graphics, x, y, width, SALE_H - 1, StorageUi.inside(mouseX, mouseY, x, y, width, SALE_H));
        graphics.renderFakeItem(new ItemStack(item), x + 3, y + 3);
        int right = emeralds(graphics, sale.emeralds(), x + width - 4, y + 3, StorageUi.TEXT);
        graphics.drawString(font, trim(counted(item, sale.count()).getString(), right - x - 28), x + 24, y + 3, StorageUi.TEXT, false);
        long today = menu.snapshot().today();
        graphics.drawString(font, sale.day() == today ? Tr.s("screen.dynamicvillages.stall.sales.today", "Today")
                : Tr.s("screen.dynamicvillages.trade.log.day", "Day %s", sale.day()), x + 24, y + 13, StorageUi.MUTED, false);
        List<Component> words = new ArrayList<>(List.of(counted(item, sale.count())));
        words.add((sale.sellBox() ? Tr.c("screen.dynamicvillages.stall.slip.box", "Out of the barrels")
                : Tr.c("screen.dynamicvillages.stall.slip.surplus", "Spare goods from storage")).withColor(StorageUi.MUTED));
        if (sale.percent() != 100) words.addAll(Tr.lines("screen.dynamicvillages.stall.sales.percent", "Sold at %s%% of the normal price", sale.percent()));
        hit(x, y, width, SALE_H, null, words, List.of());
    }

    /** The number and an emerald, ending at {@code right}; returns where they begin. */
    private int emeralds(GuiGraphics graphics, int count, int right, int y, int color) {
        String text = count + "";
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), right - 16, y);
        int left = right - 18 - font.width(text);
        graphics.drawString(font, text, left, y + 4, color, false);
        return left;
    }
}
