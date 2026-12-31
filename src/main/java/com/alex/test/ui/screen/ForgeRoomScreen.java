package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.ForgeRoomMenu;
import com.alex.test.ui.ForgeRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Doing;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Kind;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Outlook;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Person;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Piece;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Problem;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Room;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Smith;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.State;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Station;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Use;
import com.alex.test.village.villagers.blacksmith.ForgeTips;
import com.alex.test.village.villagers.blacksmith.behavior.BlacksmithActivity.Making;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Forge, looked at from its token or through the Mayor (12-27), as {@link WorkRoomScreen} shows a room. The side
 * panel counts what is there, says what would have the smiths make more, what each smith is at and what iron is kept
 * for, and shows everybody's tools and armour: what is missing or worn out first. It only shows; the smith chooses by
 * himself, and what the player may set is on the smith's own page.
 */
public final class ForgeRoomScreen extends WorkRoomScreen<ForgeRoomMenu> {
    private static final int TAB_TIPS = 1, TAB_SMITHS = 2, TAB_GEAR = 3;
    private static final int WORN = 0xFFE08A3C, BETTER = StorageUi.GOLD;
    private static final int PERSON_H = 40;
    /** What the coloured frames round the gear mean. */
    private static final State[] KEY = {State.MISSING, State.WORN, State.BETTER};

    public ForgeRoomScreen(ForgeRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private Outlook outlook() { return menu.snapshot().outlook(); }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.FORGE.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.BLACKSMITH); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.forge.key.spot", "Smith's place"); }
    @Override String noSlips() { return Tr.s("screen.dynamicvillages.forge.slips.none", "No smith has anything to make now"); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.platedWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        return new Model(room.floor(), room.stations().stream().map(station -> new Place(station.pos(), station.stand())).toList(),
                Set.copyOf(room.blocked()));
    }

    @Override Set<BlockPos> used() {
        Set<BlockPos> used = new HashSet<>();
        for (Use use : menu.snapshot().uses()) used.add(use.station());
        return used;
    }

    private static List<BlockPos> stations(Room room, Kind kind) {
        return room.stations().stream().filter(station -> station.kind() == kind).map(Station::pos).toList();
    }

    @Override List<Worker> workers() {
        return menu.snapshot().staff().smiths().stream().map(ForgeRoomScreen::worker).toList();
    }

    private static Worker worker(Smith smith) {
        List<Work> list = new ArrayList<>();
        for (Making making : smith.list()) {
            boolean now = list.isEmpty() && (smith.doing() == Doing.FORGING || smith.doing() == Doing.SMELTING);
            list.add(work(making, now));
        }
        return new Worker(smith.entityId(), smith.name(), smith.level(), smith.inside(), doing(smith),
                inkOf(isAtWork(smith), smith.doing() == Doing.ASLEEP, smith.reason()), smithTip(smith), list);
    }

    private static boolean isAtWork(Smith smith) {
        return smith.doing() != Doing.ASLEEP && smith.doing() != Doing.BREAK;
    }

    private static Work work(Making making, boolean now) {
        List<Component> words = new ArrayList<>();
        words.add(Component.literal(making.count() > 1 ? DishView.name(making.item()) + " x" + making.count() : DishView.name(making.item())));
        if (making.melting()) {
            words.addAll(now ? Tr.lines("screen.dynamicvillages.forge.melt.now", "Old and unused. Being melted\ndown for its metal.")
                    : Tr.lines("screen.dynamicvillages.forge.melt.next", "Old and unused. Will be melted\ndown for its metal."));
        } else {
            words.addAll(now ? Tr.lines("screen.dynamicvillages.kitchen.step.now", "Being made now")
                    : Tr.lines("screen.dynamicvillages.kitchen.step.next", "To be made next"));
        }
        if (making.ordered()) {
            words.addAll(Tr.lines("screen.dynamicvillages.kitchen.step.ordered", "Ordered on the Orders tab\nof the storage room"));
        }
        return new Work(making.item(), making.count(), now, making.ordered(), false, words);
    }

    /** While nobody is at it: what a smith would make next. Then what iron is kept for. */
    @Override String slipTitle() { return Tr.s("screen.dynamicvillages.kitchen.slips", "Now and next"); }

    @Override List<Slip> moreSlips(boolean anyWork) {
        List<Slip> slips = new ArrayList<>();
        Outlook outlook = outlook();
        if (!anyWork) {
            for (Making making : outlook.next()) {
                Work work = work(making, false);
                slips.add(slipOf(work, work.words(), List.of()));
            }
        }
        if (outlook.saving() != null) {
            slips.add(new Slip(new ItemStack(outlook.saving()), null, WorkRoomLook.SLIP_SAVING, ironShare(outlook), false,
                    savingTip(outlook), List.of()));
        }
        return slips;
    }

    private static String share(Outlook outlook) {
        return Math.min(outlook.iron(), outlook.needed()) + "/" + outlook.needed();
    }

    private static double ironShare(Outlook outlook) {
        return outlook.needed() == 0 ? 1 : outlook.iron() / (double) outlook.needed();
    }

    private static List<Component> savingTip(Outlook outlook) {
        List<Component> words = new ArrayList<>(List.of(Component.literal(DishView.name(outlook.saving()))));
        words.addAll(Tr.lines("screen.dynamicvillages.forge.saving.tip",
                "Iron is kept for this: %1$s of %2$s.\nAfter two days without new iron the\nsmith makes what there is enough for.",
                Math.min(outlook.iron(), outlook.needed()), outlook.needed()));
        return words;
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        Map<BlockPos, String> users = new HashMap<>();
        for (Use use : menu.snapshot().uses()) users.put(use.station(), use.name());
        for (BlockPos pos : room.blocked()) tip(pos, named(world, pos, null), blockedTip());
        for (Station station : room.stations()) {
            if (room.blocked().contains(station.pos())) continue;
            tip(station.pos(), named(world, station.pos(), itemOf(station.kind())), stationTip(station.kind()));
            if (room.loaded()) tip(station.pos(), useTip(users.get(station.pos())));
        }
        describeShared(users, Tr.lines("screen.dynamicvillages.forge.view.stand", "A smith stands here to work.\nKeep it free."));
    }

    private static Item itemOf(Kind kind) {
        return switch (kind) {
            case ANVIL -> Items.ANVIL;
            case BLAST_FURNACE -> Items.BLAST_FURNACE;
            case FURNACE -> Items.FURNACE;
            case SMITHING_TABLE -> Items.SMITHING_TABLE;
        };
    }

    private static List<Component> stationTip(Kind kind) {
        return switch (kind) {
            case ANVIL -> Tr.lines("screen.dynamicvillages.forge.view.anvil", "Tools, shields and armour\nare made here.");
            case BLAST_FURNACE -> Tr.lines("screen.dynamicvillages.forge.view.blast", "Melts ore twice as fast\nas a furnace. Needs fuel.");
            case FURNACE -> Tr.lines("screen.dynamicvillages.forge.view.furnace", "Melts ore into ingots.\nNeeds fuel.");
            case SMITHING_TABLE -> Tr.lines("screen.dynamicvillages.forge.view.table", "Turns diamond gear into netherite.\nTakes a smith of level 75.");
        };
    }

    private static List<Component> blockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.view.blocked", "Nobody can use this.\nIt must stand on the floor with\na free tile right beside it.");
    }

    /** Name, what the smith is at, and if it is not at work why, with what to do about it. */
    private static List<Component> smithTip(Smith smith) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(smith.name()));
        int color = isAtWork(smith) ? USED : smith.doing() == Doing.ASLEEP ? StorageUi.MUTED : WorkReasonText.colour(smith.reason());
        lines.add(Component.literal(doing(smith)).withColor(color));
        if (smith.doing() == Doing.BREAK) {
            lines.addAll(WorkReasonText.fix(smith.reason(), Profession.BLACKSMITH));
            if (smith.needed() != null) lines.add(WorkReasonText.needed(smith.needed()));
        }
        return lines;
    }

    private static String doing(Smith smith) {
        String thing = smith.list().isEmpty() ? null : DishView.name(smith.list().get(0).item());
        boolean old = thing != null && smith.list().get(0).melting();
        return switch (smith.doing()) {
            case FORGING -> thing == null ? Tr.s("screen.dynamicvillages.forge.smith.forging", "At the anvil")
                    : old ? Tr.s("screen.dynamicvillages.forge.smith.melting_down", "Melting down %s", thing)
                    : Tr.s("screen.dynamicvillages.kitchen.cook.making", "Making %s", thing);
            case SMELTING -> Tr.s("screen.dynamicvillages.forge.smith.melting", "Melting metal");
            case WORKING -> thing == null || old ? Tr.s("screen.dynamicvillages.kitchen.cook.working", "At work")
                    : Tr.s("screen.dynamicvillages.kitchen.cook.next", "At work, next %s", thing);
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case BREAK -> smith.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(smith.reason(), Profession.BLACKSMITH);
        };
    }

    // =========================================================================
    // Tips: what is wrong, then what would have the smiths make more
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot forge = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : forge.problems()) tips.add(tipOf(problem, forge.room()));
        for (ForgeTips.Tip idea : forge.outlook().tips()) {
            // Nobody can say how many smiths there are while some villagers are out of sight.
            if (idea.kind() == ForgeTips.Kind.SMITH && forge.staff().unseen() > 0) continue;
            // It is counted for the best smith's forge; this one may have what that one lacks.
            if (idea.kind() == ForgeTips.Kind.BLAST_FURNACE && has(forge, Kind.BLAST_FURNACE)) continue;
            tips.add(new Tip(false, iconOf(idea.kind()), titleOf(idea.kind()), howOf(idea), List.of()));
        }
        return tips;
    }

    private static boolean has(Snapshot forge, Kind kind) {
        return forge.room().stations().stream().anyMatch(station -> station.kind() == kind);
    }

    private static String titleOf(ForgeTips.Kind kind) {
        return switch (kind) {
            case WOOD -> Tr.s("screen.dynamicvillages.forge.idea.wood", "More wood");
            case STONE -> Tr.s("screen.dynamicvillages.forge.idea.stone", "More cobblestone");
            case FUEL -> Tr.s("screen.dynamicvillages.forge.idea.fuel", "More coal");
            case IRON -> Tr.s("screen.dynamicvillages.forge.idea.iron", "More iron");
            case LEATHER -> Tr.s("screen.dynamicvillages.forge.idea.leather", "More leather");
            case TABLE -> Tr.s("screen.dynamicvillages.forge.idea.table", "Add a smithing table");
            case BLAST_FURNACE -> Tr.s("screen.dynamicvillages.forge.idea.blast", "Add a blast furnace");
            case SMITH -> Tr.s("screen.dynamicvillages.forge.idea.smith", "One more blacksmith");
            case DIAMONDS -> Tr.s("screen.dynamicvillages.forge.idea.diamonds", "More diamonds");
            case RESERVE -> Tr.s("screen.dynamicvillages.forge.idea.reserve", "Leave less for yourself");
            case PRODUCTS -> Tr.s("screen.dynamicvillages.forge.idea.products", "Switch on more products");
            case MATERIAL -> Tr.s("screen.dynamicvillages.forge.idea.material", "Allow better materials");
        };
    }

    private static Item iconOf(ForgeTips.Kind kind) {
        return switch (kind) {
            case WOOD -> Items.OAK_LOG;
            case STONE -> Items.COBBLESTONE;
            case FUEL -> Items.COAL;
            case IRON -> Items.RAW_IRON;
            case LEATHER -> Items.LEATHER;
            case TABLE -> Items.SMITHING_TABLE;
            case BLAST_FURNACE -> Items.BLAST_FURNACE;
            case SMITH -> VillagerJobManager.tokenItem(Profession.BLACKSMITH);
            case DIAMONDS -> Items.DIAMOND;
            case RESERVE -> Items.CHEST;
            case PRODUCTS, MATERIAL -> Items.COMPARATOR;
        };
    }

    private String howOf(ForgeTips.Tip idea) {
        String pieces = pieces(idea.pieces());
        return switch (idea.kind()) {
            case WOOD -> Tr.s("screen.dynamicvillages.forge.idea.wood.how", "Handles and shields take wood. With enough of it the smith makes %s.", pieces)
                    + " " + who(Tr.s("screen.dynamicvillages.forge.who.wood", "A Lumberjack brings it."), Profession.LUMBERJACK);
            case STONE -> Tr.s("screen.dynamicvillages.forge.idea.stone.how", "The first tools are of stone. With enough of it the smith makes %s.", pieces)
                    + " " + who(minerDigs(), Profession.MINER);
            case FUEL -> Tr.s("screen.dynamicvillages.forge.idea.fuel.how", "Raw iron has to be melted. With enough coal the smith makes %s.", pieces)
                    + " " + who(minerDigs(), Profession.MINER);
            case IRON -> Tr.s("screen.dynamicvillages.forge.idea.iron.how", "With enough of it the smith makes %s.", pieces)
                    + " " + who(minerDigs(), Profession.MINER);
            case DIAMONDS -> Tr.s("screen.dynamicvillages.forge.idea.iron.how", "With enough of it the smith makes %s.", pieces)
                    + " " + who(minerDigs(), Profession.MINER);
            case LEATHER -> Tr.s("screen.dynamicvillages.forge.idea.leather.how", "Leather armour is better than none until there is iron. With enough of it the smith makes %s.", pieces)
                    + " " + who(Tr.s("screen.dynamicvillages.forge.who.leather", "A Butcher or a Rancher with cows brings it."), Profession.BUTCHER, Profession.RANCHER);
            case TABLE -> Tr.s("screen.dynamicvillages.forge.idea.table.how", "There is netherite in storage. With a table in the Forge the smith makes %s.", pieces);
            case BLAST_FURNACE -> Tr.s("screen.dynamicvillages.forge.idea.blast.how", "It melts iron twice as fast as a furnace, and there is a lot to make.");
            case SMITH -> Tr.s("screen.dynamicvillages.forge.idea.smith.how", "There is material for a lot more gear than your smiths can make in a day.");
            case RESERVE -> Tr.s("screen.dynamicvillages.forge.idea.reserve.how", "The smith leaves iron and diamonds for you. With Leave for me on None in the smith's settings it makes %s.", pieces);
            case PRODUCTS -> Tr.s("screen.dynamicvillages.forge.idea.products.how", "Some are off in the smith's settings. With all of them on it makes %s.", pieces);
            case MATERIAL -> Tr.s("screen.dynamicvillages.forge.idea.material.how", "Best material in the smith's settings holds it back. With Netherite there it makes %s.", pieces);
        };
    }

    private static String pieces(int pieces) {
        return pieces == 1 ? Tr.s("screen.dynamicvillages.forge.pieces.one", "one new or better piece")
                : pieces >= ForgeTips.MOST_PIECES ? Tr.s("screen.dynamicvillages.forge.pieces.most", "%s or more new or better pieces", ForgeTips.MOST_PIECES)
                : Tr.s("screen.dynamicvillages.forge.pieces.some", "%s new or better pieces", pieces);
    }

    private static String minerDigs() {
        return Tr.s("screen.dynamicvillages.forge.who.miner", "A Miner digs it up.");
    }

    /** Who brings it, and when the village has nobody with that job that too; not while some villagers are out of sight. */
    private String who(String words, Profession... jobs) {
        if (menu.snapshot().staff().unseen() > 0) return words;
        for (Profession job : jobs) if (outlook().jobs().contains(job)) return words;
        return words + " " + Tr.s("screen.dynamicvillages.forge.who.none", "The village has none yet.");
    }

    private static Tip tipOf(Problem problem, Room room) {
        String title = titleOf(problem, room);
        return switch (problem) {
            case ROOM -> broken(Items.OAK_DOOR, title,
                    Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token."));
            case WAY -> broken(Items.OAK_DOOR, title,
                    Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door."));
            case NO_STORAGE -> broken(Items.CHEST, title,
                    Tr.s("screen.dynamicvillages.forge.tip.storage.how", "Smiths take their materials from a storage room and bring the gear back to it. Build one with a chest inside."));
            case NO_ANVIL -> broken(Items.ANVIL, title,
                    Tr.s("screen.dynamicvillages.forge.tip.anvil.how", "Put one inside with a free tile beside it. Everything is made on it."));
            case NO_FURNACE -> broken(Items.FURNACE, title,
                    Tr.s("screen.dynamicvillages.forge.tip.furnace.how", "Put a furnace or a blast furnace inside with a free tile beside it, to melt the ore."));
            case BLOCKED -> new Tip(true, Items.ANVIL, title,
                    Tr.s("screen.dynamicvillages.forge.tip.blocked.how", "Red in the room. It must stand on the floor with a free tile right beside it."), room.blocked());
            case NO_SMITH -> broken(VillagerJobManager.tokenItem(Profession.BLACKSMITH), title,
                    Tr.s("screen.dynamicvillages.forge.tip.smith.how", "Give a villager the Blacksmith job."));
            case SMITHS_OFF -> broken(Items.COMPARATOR, title,
                    Tr.s("screen.dynamicvillages.forge.tip.smiths_off.how", "Open a smith's settings and switch Working on."));
            case PRODUCTS_OFF -> broken(Items.COMPARATOR, title,
                    Tr.s("screen.dynamicvillages.forge.tip.products_off.how", "Open a smith's settings and switch on what it may make, under Products."));
        };
    }

    private static Tip broken(Item icon, String title, String how) {
        return new Tip(true, icon, title, how, List.of());
    }

    private static String titleOf(Problem problem, Room room) {
        return switch (problem) {
            case ROOM -> Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here");
            case NO_STORAGE -> Tr.s("screen.dynamicvillages.kitchen.tip.storage", "No storage room");
            case NO_ANVIL -> Tr.s("screen.dynamicvillages.forge.tip.anvil", "No anvil");
            case NO_FURNACE -> Tr.s("screen.dynamicvillages.forge.tip.furnace", "No furnace");
            case BLOCKED -> Tr.s("screen.dynamicvillages.kitchen.tip.blocked", "Nobody can use: %s", room.blocked().size());
            case NO_SMITH -> Tr.s("screen.dynamicvillages.forge.tip.smith", "The village has no blacksmith");
            case SMITHS_OFF -> Tr.s("screen.dynamicvillages.forge.tip.smiths_off", "Smiths are switched off");
            case PRODUCTS_OFF -> Tr.s("screen.dynamicvillages.forge.tip.products_off", "All products are off");
        };
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        int missing = outlook().people().stream().mapToInt(person -> person.count(State.MISSING)).sum();
        return List.of(new Tab(Items.ANVIL, Tr.s("screen.dynamicvillages.kitchen.tab.room", "Room"), null),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.forge.tab.smiths", "Smiths"), null),
                new Tab(Items.IRON_CHESTPLATE, Tr.s("screen.dynamicvillages.forge.tab.gear", "Gear"), missing == 0 ? null : DishView.count(missing)));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_SMITHS -> renderSmiths(graphics, x, y, width, mouseX, mouseY, hoverY);
            case TAB_GEAR -> renderGear(graphics, x, y, width);
            default -> renderRoom(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** Can this forge work, for how many, and how many of them have all they need. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot forge = menu.snapshot();
        Outlook outlook = forge.outlook();
        // An anvil in a bad corner does not keep the others from being used.
        Problem trouble = forge.problems().stream().filter(problem -> problem != Problem.BLOCKED).findFirst().orElse(null);
        boolean unseen = trouble == null && forge.staff().smiths().isEmpty();
        graphics.drawString(font, trim(trouble != null ? titleOf(trouble, forge.room())
                : unseen ? Tr.s("screen.dynamicvillages.forge.status.unseen", "No smith in sight now")
                : Tr.s("screen.dynamicvillages.forge.status.ready", "Ready to forge"), width), x, y,
                trouble != null ? StorageUi.DENIED : unseen ? StorageUi.GOLD : StorageUi.TEXT, false);
        int smiths = forge.staff().smiths().size(), people = outlook.people().size();
        if (!outlook.counted()) return;
        graphics.drawString(font, trim(smiths == 1 ? Tr.s("screen.dynamicvillages.forge.status.smith", "1 smith, %s to equip", people)
                : Tr.s("screen.dynamicvillages.forge.status.smiths", "%1$s smiths, %2$s to equip", smiths, people), width), x, y + 11, StorageUi.MUTED, false);
        if (people == 0) return;
        int ready = (int) outlook.people().stream().filter(person -> person.count(State.MISSING) + person.count(State.WORN) == 0).count();
        String share = Tr.s("screen.dynamicvillages.forge.status.share", "%1$s of %2$s", ready, people);
        graphics.renderFakeItem(new ItemStack(Items.IRON_CHESTPLATE), x - 1, y + 21);
        graphics.drawString(font, share, x + width - font.width(share), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(share) - 6, ready / (double) people, StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.forge.card.tip",
                "Villagers with every tool and armour\npiece their job needs, none of it\nworn out. The Gear tab shows who\nlacks what."), List.of());
    }

    /** What the forge has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot forge = menu.snapshot();
        Room room = forge.room();
        if (forge.problems().contains(Problem.ROOM)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        for (Kind kind : Kind.values()) {
            y = piece(graphics, itemOf(kind), rowName(kind), false, stationTip(kind), stations(room, kind), x, y, width, mouseX, mouseY);
        }
        y += 4;
        if (!room.loaded()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers."), x, y, width, StorageUi.MUTED);
        }
        List<BlockPos> stands = stands();
        y = count(graphics, Tr.s("screen.dynamicvillages.forge.row.stands", "Smith's places"), stands.size(), SPOT, stands, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.forge.row.stands.tip", "Where a smith stands to work.\nWith more of them more smiths\ncan work at the same time."));
        List<BlockPos> used = forge.uses().stream().map(Use::station).toList();
        y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.used", "In use now"), used.size(), USED, used, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.forge.row.used.tip", "What a smith has now."));
        if (!room.blocked().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.blocked", "Nobody can use"), room.blocked().size(), BAD, room.blocked(), x, y, width, mouseX, mouseY, blockedTip());
        }
        if (forge.staff().forges() > 1) {
            y = count(graphics, Tr.s("screen.dynamicvillages.forge.row.forges", "Forges in the village"), forge.staff().forges(), 0, List.of(), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.forge.row.forges.tip", "Every smith takes a forge of\nits own while there is one free."));
        }
        return y;
    }

    private static String rowName(Kind kind) {
        return switch (kind) {
            case ANVIL -> Tr.s("screen.dynamicvillages.forge.row.anvils", "Anvils");
            case BLAST_FURNACE -> Tr.s("screen.dynamicvillages.kitchen.row.blast", "Blast furnaces");
            case FURNACE -> Tr.s("screen.dynamicvillages.kitchen.row.furnaces", "Furnaces");
            case SMITHING_TABLE -> Tr.s("screen.dynamicvillages.forge.row.tables", "Smithing tables");
        };
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        Snapshot forge = menu.snapshot();
        y = renderTips(graphics, tips, x, y, width);
        if (!forge.outlook().counted()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.tips.far", "The storage room is not loaded, so what else would help can't be said now."), x, y, width, StorageUi.MUTED);
        }
        if (!tips.isEmpty()) return y;
        if (forge.staff().smiths().isEmpty()) return drawNote(graphics, noSmithSeen(), x, y, width, StorageUi.MUTED);
        List<Piece> poor = forge.outlook().people().stream().flatMap(person -> person.gear().stream()).filter(piece -> piece.state() != State.GOOD).toList();
        if (poor.isEmpty()) return drawNote(graphics, Tr.s("screen.dynamicvillages.forge.tips.fine", "Everybody has good gear. Nothing is missing."), x, y, width, StorageUi.ACCENT);
        // Worn armour that nobody mends is worn until it breaks: nothing to catch up with.
        boolean busy = poor.stream().anyMatch(piece -> piece.state() != State.WORN || piece.mended() || piece.thing().isTool());
        return drawNote(graphics, busy ? Tr.s("screen.dynamicvillages.forge.tips.busy", "The smiths have what they need and are catching up.")
                : Tr.s("screen.dynamicvillages.forge.tips.worn", "Nobody lacks anything. Worn armor is replaced when it breaks."), x, y, width, StorageUi.TEXT);
    }

    private static String noSmithSeen() {
        return Tr.s("screen.dynamicvillages.forge.smiths.unseen", "No smith is near enough to be seen.");
    }

    /** The smiths of the village, and under them what iron is kept for. */
    private int renderSmiths(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), menu.snapshot().staff().unseen(),
                Tr.s("screen.dynamicvillages.forge.smiths.none", "There is no smith yet. Give a villager the Blacksmith job."), noSmithSeen(),
                Tr.lines("screen.dynamicvillages.forge.row.unseen.tip", "Villagers that are not loaded now.\nThere may be a smith among them."),
                x, y, width, mouseX, mouseY, hoverY);
        Outlook outlook = outlook();
        if (outlook.saving() == null) return y;
        y += 2;
        int high = 26;
        WorkRoomLook.card(graphics, x, y, width, high);
        graphics.renderFakeItem(new ItemStack(outlook.saving()), x + 5, y + 5);
        String share = share(outlook);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.forge.saving", "Iron kept for this"), width - 34 - font.width(share)), x + 26, y + 4, StorageUi.GOLD, false);
        graphics.drawString(font, share, x + width - 5 - font.width(share), y + 4, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 27, y + 16, width - 33, ironShare(outlook), WorkRoomLook.SLIP_SAVING);
        hit(x, y, width, high, null, savingTip(outlook), List.of());
        return y + high + 3;
    }

    // ------------------------------------------------------------- everybody's gear

    /** One card for everybody the smiths make gear for, those who lack most first. */
    private int renderGear(GuiGraphics graphics, int x, int y, int width) {
        Outlook outlook = outlook();
        if (!outlook.counted()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.forge.gear.far", "The storage room is not loaded, so the gear can't be counted now."), x, y, width, StorageUi.MUTED);
        }
        if (outlook.people().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.forge.gear.none", "Nobody here has a job that needs tools or armour."), x, y, width, StorageUi.MUTED);
        }
        int words = 0;
        for (State state : KEY) words += 12 + font.width(wordOf(state));
        int gap = Mth.clamp((width - 3 - words) / (KEY.length - 1), 3, 8);
        int keyX = x + 1;
        for (State state : KEY) {
            WorkRoomLook.swatch(graphics, keyX, y, ringOf(state));
            graphics.drawString(font, wordOf(state), keyX + 12, y + 1, StorageUi.MUTED, false);
            keyX += 12 + font.width(wordOf(state)) + gap;
        }
        y += 14;
        for (Person person : outlook.people()) {
            // A big village: only those in sight are drawn, the others keep their place.
            if (!inSight(y, PERSON_H)) {
                y += PERSON_H;
                continue;
            }
            WorkRoomLook.card(graphics, x, y, width, PERSON_H - 3);
            graphics.renderFakeItem(new ItemStack(VillagerJobManager.tokenItem(person.job())), x + 4, y + 10);
            String job = person.job().shownName();
            int jobX = x + width - 5 - font.width(job);
            graphics.drawString(font, trim(person.name(), jobX - x - 30), x + 25, y + 4, StorageUi.TEXT, false);
            graphics.drawString(font, job, jobX, y + 4, StorageUi.MUTED, false);
            for (int i = 0; i < person.gear().size(); i++) {
                renderPiece(graphics, person.gear().get(i), x + 25 + i * WorkRoomLook.SLOT_STEP, y + 15);
            }
            y += PERSON_H;
        }
        return y;
    }

    private void renderPiece(GuiGraphics graphics, Piece piece, int x, int y) {
        WorkRoomLook.slot(graphics, x, y, false, ringOf(piece.state()));
        if (piece.has() == null) {
            DishView.item(graphics, font, ForgeRoomReport.ironOf(piece.thing()), null, x, y, true);
        } else {
            ItemStack stack = new ItemStack(piece.has());
            if (stack.isDamageableItem()) stack.setDamageValue(stack.getMaxDamage() * (100 - piece.left()) / 100);
            if (piece.enchanted()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            graphics.renderFakeItem(stack, x + 1, y + 1);
            graphics.renderItemDecorations(font, stack, x + 1, y + 1);
        }
        hit(x, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, pieceTip(piece), List.of());
    }

    private static int ringOf(State state) {
        return switch (state) {
            case MISSING -> BAD;
            case WORN -> WORN;
            case BETTER -> BETTER;
            case GOOD -> 0;
        };
    }

    private static String wordOf(State state) {
        return switch (state) {
            case MISSING -> Tr.s("screen.dynamicvillages.forge.state.missing", "Missing");
            case WORN -> Tr.s("screen.dynamicvillages.forge.state.worn", "Worn");
            case BETTER -> Tr.s("screen.dynamicvillages.forge.state.better", "Can be better");
            case GOOD -> Tr.s("screen.dynamicvillages.forge.state.good", "Good");
        };
    }

    private static List<Component> pieceTip(Piece piece) {
        List<Component> words = new ArrayList<>();
        if (piece.has() == null) {
            words.add(Component.literal(nameOf(piece.thing())));
            words.addAll(Tr.lines("screen.dynamicvillages.forge.piece.missing", "Has none"));
            return words;
        }
        words.add(Component.literal(DishView.name(piece.has())));
        if (piece.state() == State.WORN) {
            words.addAll(Tr.lines("screen.dynamicvillages.forge.piece.worn", "Nearly worn out: %s%% left", piece.left()));
        } else {
            words.addAll(Tr.lines("screen.dynamicvillages.forge.piece.left", "%s%% left", piece.left()));
        }
        if (piece.mended()) {
            words.addAll(Tr.lines("screen.dynamicvillages.forge.piece.mended", "To be mended: that takes a smith\nand more of what it is made of."));
        }
        if (piece.state() == State.BETTER) {
            words.addAll(Tr.lines("screen.dynamicvillages.forge.piece.better", "The smith makes one of iron\nonce its turn comes."));
        }
        return words;
    }

    private static String nameOf(Thing thing) {
        return switch (thing) {
            case PICKAXE -> Tr.s("screen.dynamicvillages.forge.thing.pickaxe", "Pickaxe");
            case AXE -> Tr.s("screen.dynamicvillages.forge.thing.axe", "Axe");
            case HOE -> Tr.s("screen.dynamicvillages.forge.thing.hoe", "Hoe");
            case SWORD -> Tr.s("screen.dynamicvillages.forge.thing.sword", "Sword");
            case SHIELD -> Tr.s("screen.dynamicvillages.forge.thing.shield", "Shield");
            case CHESTPLATE -> Tr.s("screen.dynamicvillages.forge.thing.chestplate", "Chestplate");
            case LEGGINGS -> Tr.s("screen.dynamicvillages.forge.thing.leggings", "Leggings");
            case BOOTS -> Tr.s("screen.dynamicvillages.forge.thing.boots", "Boots");
            case HELMET -> Tr.s("screen.dynamicvillages.forge.thing.helmet", "Helmet");
        };
    }
}
