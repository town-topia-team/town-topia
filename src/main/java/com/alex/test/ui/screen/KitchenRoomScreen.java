package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.KitchenRoomPayloads;
import com.alex.test.ui.KitchenRoomMenu;
import com.alex.test.ui.KitchenRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.villagers.cook.KitchenBrain;
import com.alex.test.village.villagers.cook.KitchenMenu;
import com.alex.test.village.villagers.cook.KitchenRoomReport;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Cook;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Doing;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Problem;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Room;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Station;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Step;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Use;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One Kitchen, looked at from its token or through the Mayor (12-26), as {@link WorkRoomScreen} shows a room. The side
 * panel counts what is there (hovering a line lights its spots up in the room), says what is worth adding and how, what
 * each cook makes now and next, and has the switch of every dish. Words about dishes come from {@link DishView}, as on
 * the Cook's Menu tab.
 */
public final class KitchenRoomScreen extends WorkRoomScreen<KitchenRoomMenu> {
    private static final int SWITCH_H = 15;
    private static final int TAB_ROOM = 0, TAB_TIPS = 1, TAB_COOKS = 2, TAB_DISHES = 3;

    /** The dish open on the Dishes tab. */
    private Item openDish = KitchenRoomReport.dishes().iterator().next();

    public KitchenRoomScreen(KitchenRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }

    private void switchDish(Item dish, boolean on) {
        PacketDistributor.sendToServer(new KitchenRoomPayloads.SwitchDish(menu.frameId(), dish, on));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.KITCHEN.get(); }
    @Override Item jobToken() { return ModItems.COOK_TOKEN.get(); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.kitchen.key.spot", "Cook's place"); }
    @Override String noSlips() { return Tr.s("screen.dynamicvillages.kitchen.slips.none", "No cook has anything to make now"); }
    @Override String slipTitle() { return Tr.s("screen.dynamicvillages.kitchen.slips", "Now and next"); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.tiledWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        Set<BlockPos> useless = new HashSet<>(room.blocked());
        // It cooks no food.
        useless.addAll(stations(room, HeatSource.BLAST_FURNACE));
        return new Model(room.floor(), room.stations().stream().map(station -> new Place(station.pos(), station.stand())).toList(), useless);
    }

    /** Stoves of one kind, or with null the crafting tables. */
    private static List<BlockPos> stations(Room room, @Nullable HeatSource heat) {
        return room.stations().stream().filter(station -> station.heat() == heat).map(Station::pos).toList();
    }

    @Override Set<BlockPos> used() {
        Set<BlockPos> used = new HashSet<>();
        for (Use use : menu.snapshot().uses()) used.add(use.station());
        return used;
    }

    @Override List<Worker> workers() {
        return menu.snapshot().staff().cooks().stream().map(KitchenRoomScreen::worker).toList();
    }

    private static Worker worker(Cook cook) {
        List<Work> list = new ArrayList<>();
        for (Step step : cook.list()) {
            boolean now = list.isEmpty() && cook.doing() == Doing.COOKING;
            // Bowls, planks and sugar on the way to a dish.
            boolean aside = !step.ordered() && !KitchenRoomReport.dishes().contains(step.dish());
            list.add(new Work(step.dish(), step.count(), now, step.ordered(), aside, stepTip(step, now)));
        }
        return new Worker(cook.entityId(), cook.name(), cook.level(), cook.inside(), doing(cook),
                inkOf(cook.doing() == Doing.COOKING || cook.doing() == Doing.WORKING, cook.doing() == Doing.ASLEEP, cook.reason()),
                cookTip(cook), list);
    }

    // =========================================================================
    // Hover texts of the room
    // =========================================================================

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        Map<BlockPos, String> users = new HashMap<>();
        for (Use use : menu.snapshot().uses()) users.put(use.station(), use.name());
        for (BlockPos pos : room.blocked()) {
            tip(pos, named(world, pos, null), blockedTip());
        }
        for (Station station : room.stations()) {
            if (room.blocked().contains(station.pos())) continue;
            tip(station.pos(), named(world, station.pos(), itemOf(station.heat())), stationTip(station.heat()));
            if (station.heat() != HeatSource.BLAST_FURNACE && room.loaded()) tip(station.pos(), useTip(users.get(station.pos())));
        }
        describeShared(users, Tr.lines("screen.dynamicvillages.kitchen.view.stand", "A cook stands here to work.\nKeep it free."));
    }

    private static Item itemOf(@Nullable HeatSource heat) {
        if (heat == null) return Items.CRAFTING_TABLE;
        return switch (heat) {
            case SMOKER -> Items.SMOKER;
            case FURNACE -> Items.FURNACE;
            case CAMPFIRE -> Items.CAMPFIRE;
            case BLAST_FURNACE -> Items.BLAST_FURNACE;
        };
    }

    /** What a stove, or with null the crafting table, is good for. */
    private static List<Component> stationTip(@Nullable HeatSource heat) {
        if (heat == null) return Tr.lines("screen.dynamicvillages.kitchen.view.table", "For bread, pies, soups and sweets.");
        return switch (heat) {
            case SMOKER -> Tr.lines("screen.dynamicvillages.kitchen.view.smoker", "The fastest stove. Needs fuel.");
            case FURNACE -> Tr.lines("screen.dynamicvillages.kitchen.view.furnace", "Half as fast as a smoker. Needs fuel.");
            case CAMPFIRE -> Tr.lines("screen.dynamicvillages.kitchen.view.campfire", "Slow, but needs no fuel.");
            case BLAST_FURNACE -> Tr.lines("screen.dynamicvillages.kitchen.view.blast", "Cooks no food.\nA smoker, furnace or campfire does.");
        };
    }

    private static List<Component> blockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.view.blocked", "Nobody can use this.\nIt must stand on the floor with\na free tile right beside it.");
    }

    /** Village claims: a player who may only look is told whose say it is. */
    private List<Component> lockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.claim_locked", "%s has not let you change the dishes.", menu.rights().ownerName());
    }

    /** Some villagers are not loaded, so what their old settings say is not known yet. */
    private static List<Component> laterTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.dish.later", "Not every villager is close enough\nto be asked. Try again when you\nare in the village.");
    }

    /** Name, what the cook is at, and if it is not at work why, with what to do about it. */
    private static List<Component> cookTip(Cook cook) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(cook.name()));
        lines.add(Component.literal(doing(cook)).withColor(doingColor(cook)));
        if (cook.doing() == Doing.BREAK) lines.addAll(WorkReasonText.fix(cook.reason(), Profession.COOK));
        if (cook.doing() == Doing.BREAK && cook.needed() != null) lines.add(WorkReasonText.needed(cook.needed()));
        return lines;
    }

    private static String doing(Cook cook) {
        String dish = cook.list().isEmpty() ? null : DishView.name(cook.list().get(0).dish());
        return switch (cook.doing()) {
            case COOKING -> dish == null ? Tr.s("screen.dynamicvillages.kitchen.cook.cooking", "Cooking")
                    : Tr.s("screen.dynamicvillages.kitchen.cook.making", "Making %s", dish);
            case WORKING -> dish == null ? Tr.s("screen.dynamicvillages.kitchen.cook.working", "At work")
                    : Tr.s("screen.dynamicvillages.kitchen.cook.next", "At work, next %s", dish);
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case BREAK -> cook.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(cook.reason(), Profession.COOK);
        };
    }

    private static int doingColor(Cook cook) {
        return switch (cook.doing()) {
            case COOKING, WORKING -> USED;
            case ASLEEP -> StorageUi.MUTED;
            case BREAK -> WorkReasonText.colour(cook.reason());
        };
    }

    // =========================================================================
    // Tips: what is wrong, then what is worth adding
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot kitchen = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : kitchen.problems()) tips.add(tipOf(problem, kitchen.room()));
        for (KitchenMenu.Tip idea : kitchen.menu().tips()) {
            // Said already as something that is wrong.
            boolean said = switch (idea.kind()) {
                case TABLE -> kitchen.problems().contains(Problem.NO_TABLE);
                case CAMPFIRE, SMOKER -> kitchen.problems().contains(Problem.NO_STOVE) || kitchen.problems().contains(Problem.ONLY_BLAST_FURNACE);
                // With villagers out of sight nobody can say whether the cooks keep up.
                case COOK -> kitchen.problems().contains(Problem.NO_COOK) || kitchen.problems().contains(Problem.COOKS_OFF)
                        || kitchen.staff().unseen() > 0;
                default -> false;
            };
            if (said) continue;
            // Some of it is ready, or a cook has the last of its ingredients in hand: not a new dish, only too little of it.
            if (idea.kind() == KitchenMenu.TipKind.INGREDIENTS && !idea.dishes().isEmpty() && idea.dishes().stream().allMatch(dish ->
                    lineOf(kitchen, dish).ready() > 0
                            || kitchen.staff().cooks().stream().anyMatch(cook -> cook.list().stream().anyMatch(step -> step.dish() == dish)))) {
                idea = new KitchenMenu.Tip(KitchenMenu.TipKind.MORE, idea.items(), idea.dishes());
            }
            tips.add(new Tip(false, iconOf(idea), titleOf(idea), howOf(idea), List.of()));
        }
        return tips;
    }

    private static String titleOf(KitchenMenu.Tip idea) {
        return switch (idea.kind()) {
            case INGREDIENTS -> Tr.s("screen.dynamicvillages.kitchen.idea.dish", "New dish: %s", DishView.names(idea.dishes()));
            case MORE -> Tr.s("screen.dynamicvillages.kitchen.idea.more", "More %s", DishView.names(idea.items()));
            case FUEL -> Tr.s("screen.dynamicvillages.kitchen.idea.fuel", "More fuel");
            case CAMPFIRE -> Tr.s("screen.dynamicvillages.kitchen.idea.campfire", "Add a campfire");
            case SMOKER -> Tr.s("screen.dynamicvillages.kitchen.idea.smoker", "Add a smoker");
            case TABLE -> Tr.s("screen.dynamicvillages.kitchen.idea.table", "Add a crafting table");
            case TABLES -> Tr.s("screen.dynamicvillages.kitchen.idea.tables", "One more crafting table");
            case COOK -> Tr.s("screen.dynamicvillages.kitchen.idea.cook", "One more cook");
            case STORAGE -> Tr.s("screen.dynamicvillages.kitchen.idea.storage", "Storage closer by");
            case NONE -> "";
        };
    }

    private static String howOf(KitchenMenu.Tip idea) {
        if (idea.items().isEmpty()) return DishView.tipText(idea);
        return switch (idea.kind()) {
            case INGREDIENTS -> Tr.s("screen.dynamicvillages.kitchen.idea.dish.how", "Needs %1$s. %2$s", DishView.names(idea.items()), DishView.whoBrings(idea.items()));
            case MORE -> Tr.s("screen.dynamicvillages.kitchen.idea.more.how", "For more %1$s. %2$s", DishView.names(idea.dishes()), DishView.whoBrings(idea.items()));
            default -> DishView.tipText(idea);
        };
    }

    private static Item iconOf(KitchenMenu.Tip idea) {
        return switch (idea.kind()) {
            case COOK -> ModItems.COOK_TOKEN.get();
            case INGREDIENTS -> idea.dishes().isEmpty() ? DishView.tipItem(idea) : idea.dishes().get(0);
            default -> DishView.tipItem(idea);
        };
    }

    private static Tip tipOf(Problem problem, Room room) {
        return switch (problem) {
            case ROOM -> broken(Items.OAK_DOOR, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token."));
            case WAY -> broken(Items.OAK_DOOR, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door."));
            case NO_STORAGE -> broken(Items.CHEST, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.storage.how", "Cooks take their ingredients from a storage room and bring the food back to it. Build one with a chest inside."));
            case NO_STOVE -> broken(Items.CAMPFIRE, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.stove.how", "Put a campfire, furnace or smoker inside with a free tile beside it. A campfire needs no fuel."));
            case ONLY_BLAST_FURNACE -> broken(Items.BLAST_FURNACE, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.blast.how", "Add a smoker, a furnace or a campfire for meat and potatoes."));
            case NO_TABLE -> broken(Items.CRAFTING_TABLE, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.table.how", "Put one inside with a free tile beside it, for bread, pies and soups."));
            case BLOCKED -> new Tip(true, Items.SMOKER, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.blocked.how", "Red in the room. A stove or table must stand on the floor with a free tile right beside it."), room.blocked());
            case NO_COOK -> broken(ModItems.COOK_TOKEN.get(), titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.cook.how", "Give a villager the Cook job."));
            case COOKS_OFF -> broken(Items.COMPARATOR, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.cooks_off.how", "Open a cook's settings and switch Working on."));
            case DISHES_OFF -> broken(Items.COMPARATOR, titleOf(problem, room),
                    Tr.s("screen.dynamicvillages.kitchen.tip.dishes_off.how", "Switch on what they may make, on the Dishes tab."));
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
            case NO_STOVE -> Tr.s("screen.dynamicvillages.kitchen.tip.stove", "Nothing to cook on");
            case ONLY_BLAST_FURNACE -> Tr.s("screen.dynamicvillages.kitchen.tip.blast", "This stove cooks no food");
            case NO_TABLE -> Tr.s("screen.dynamicvillages.kitchen.tip.table", "No crafting table");
            case BLOCKED -> Tr.s("screen.dynamicvillages.kitchen.tip.blocked", "Nobody can use: %s", room.blocked().size());
            case NO_COOK -> Tr.s("screen.dynamicvillages.kitchen.tip.cook", "The village has no cook");
            case COOKS_OFF -> Tr.s("screen.dynamicvillages.kitchen.tip.cooks_off", "Cooks are switched off");
            case DISHES_OFF -> Tr.s("screen.dynamicvillages.kitchen.tip.dishes_off", "All dishes are off");
        };
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.SMOKER, Tr.s("screen.dynamicvillages.kitchen.tab.room", "Room"), null),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(ModItems.COOK_TOKEN.get(), Tr.s("screen.dynamicvillages.kitchen.tab.cooks", "Cooks"), null),
                new Tab(Items.CAKE, Tr.s("screen.dynamicvillages.kitchen.tab.dishes", "Dishes"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        Snapshot kitchen = menu.snapshot();
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, kitchen, tips, x, y, width);
            case TAB_COOKS -> renderCooks(graphics, kitchen, x, y, width, mouseX, mouseY, hoverY);
            case TAB_DISHES -> renderDishes(graphics, kitchen, x, y, width, mouseX, hoverY);
            default -> renderRoom(graphics, kitchen, x, y, width, mouseX, hoverY);
        };
    }

    /** Can this kitchen cook, for how many, and how long the food lasts. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot kitchen = menu.snapshot();
        // A stove in a bad corner does not keep the others from cooking.
        Problem trouble = kitchen.problems().stream().filter(problem -> problem != Problem.BLOCKED).findFirst().orElse(null);
        boolean unseen = trouble == null && kitchen.staff().cooks().isEmpty();
        graphics.drawString(font, trim(trouble != null ? titleOf(trouble, kitchen.room())
                : unseen ? Tr.s("screen.dynamicvillages.kitchen.status.unseen", "No cook in sight now")
                : Tr.s("screen.dynamicvillages.kitchen.status.ready", "Ready to cook"), width), x, y,
                trouble != null ? StorageUi.DENIED : unseen ? StorageUi.GOLD : StorageUi.TEXT, false);
        int cooks = kitchen.staff().cooks().size(), people = kitchen.staff().villagers();
        graphics.drawString(font, trim(cooks == 1 ? Tr.s("screen.dynamicvillages.kitchen.status.cook", "1 cook, %s to feed", people)
                : Tr.s("screen.dynamicvillages.kitchen.status.cooks", "%1$s cooks, %2$s to feed", cooks, people), width), x, y + 11, StorageUi.MUTED, false);
        hit(x, y + 10, width, 10, null, Tr.lines("screen.dynamicvillages.kitchen.row.cooks.tip",
                "One cook with a smoker feeds\nabout 30 villagers, and more\nas it gets better."), List.of());
        if (kitchen.counted()) {
            // Full at two days: with that ready the cooks take their time.
            String left = trim(Tr.s("screen.dynamicvillages.kitchen.status.days", "%s days", days(kitchen.menu().days())), 70);
            graphics.renderFakeItem(new ItemStack(Items.BREAD), x - 1, y + 21);
            graphics.drawString(font, left, x + width - font.width(left), y + 25, StorageUi.TEXT, false);
            WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(left) - 6, kitchen.menu().days() / KitchenBrain.DAYS_READY, VillagerScreen.COL_FOOD);
            hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.kitchen.card.tip",
                    "How long the cooked food in storage\nlasts for the whole village.\nTwo days or more is plenty."), List.of());
        }
    }

    private static String days(float days) {
        return days < 10 ? String.format(Locale.ROOT, "%.1f", days) : Integer.toString(Math.round(Math.min(days, 999)));
    }

    /** What the kitchen has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphics graphics, Snapshot kitchen, int x, int y, int width, int mouseX, int mouseY) {
        Room room = kitchen.room();
        if (kitchen.problems().contains(Problem.ROOM)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        for (HeatSource heat : HeatSource.values()) {
            List<BlockPos> spots = stations(room, heat);
            if (heat == HeatSource.BLAST_FURNACE && spots.isEmpty()) continue;
            y = piece(graphics, itemOf(heat), rowName(heat), heat == HeatSource.BLAST_FURNACE, stationTip(heat), spots, x, y, width, mouseX, mouseY);
        }
        y = piece(graphics, itemOf(null), rowName(null), false, stationTip(null), stations(room, null), x, y, width, mouseX, mouseY);
        y += 4;
        if (!room.loaded()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers."), x, y, width, StorageUi.MUTED);
        }
        List<BlockPos> stands = stands();
        y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.stands", "Cook's places"), stands.size(), SPOT, stands, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.kitchen.row.stands.tip", "Where a cook stands to work.\nWith more of them more cooks\ncan work at the same time."));
        List<BlockPos> used = kitchen.uses().stream().map(Use::station).toList();
        y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.used", "In use now"), used.size(), USED, used, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.kitchen.row.used.tip", "Stoves and tables a cook has now."));
        if (!room.blocked().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.blocked", "Nobody can use"), room.blocked().size(), BAD, room.blocked(), x, y, width, mouseX, mouseY, blockedTip());
        }
        if (kitchen.staff().kitchens() > 1) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.kitchens", "Kitchens in the village"), kitchen.staff().kitchens(), 0, List.of(), x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.kitchen.row.kitchens.tip", "Cooks use every kitchen.\nEach one works where there is room."));
        }
        return y;
    }

    private static String rowName(@Nullable HeatSource heat) {
        return heat == null ? Tr.s("screen.dynamicvillages.kitchen.row.tables", "Crafting tables") : switch (heat) {
            case SMOKER -> Tr.s("screen.dynamicvillages.kitchen.row.smokers", "Smokers");
            case FURNACE -> Tr.s("screen.dynamicvillages.kitchen.row.furnaces", "Furnaces");
            case CAMPFIRE -> Tr.s("screen.dynamicvillages.kitchen.row.campfires", "Campfires");
            case BLAST_FURNACE -> Tr.s("screen.dynamicvillages.kitchen.row.blast", "Blast furnaces");
        };
    }

    private int renderTipsPage(GuiGraphics graphics, Snapshot kitchen, List<Tip> tips, int x, int y, int width) {
        if (kitchen.staff().kitchens() > 1) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.tips.shared", "For all %s kitchens of the village together.", kitchen.staff().kitchens()), x, y, width, StorageUi.MUTED) + 5;
        }
        y = renderTips(graphics, tips, x, y, width);
        if (!kitchen.counted()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.tips.far", "The storage room is not loaded, so what else would help can't be said now."), x, y, width, StorageUi.MUTED);
        }
        if (tips.isEmpty() && kitchen.staff().cooks().isEmpty()) {
            return drawNote(graphics, noCookSeen(), x, y, width, StorageUi.MUTED);
        }
        return tips.isEmpty() ? renderWishes(graphics, kitchen, x, y, width) : y;
    }

    /** Nothing that would help much now. What is not on the table, to click on. */
    private int renderWishes(GuiGraphics graphics, Snapshot kitchen, int x, int y, int width) {
        boolean plenty = kitchen.menu().days() >= KitchenBrain.DAYS_READY;
        y = drawNote(graphics, plenty ? Tr.s("screen.dynamicvillages.kitchen.tips.fine", "The village has plenty to eat.")
                : Tr.s("screen.dynamicvillages.kitchen.tips.busy", "The cooks have what they need and are catching up."), x, y, width, plenty ? StorageUi.ACCENT : StorageUi.TEXT) + 5;
        List<KitchenMenu.Line> wishes = KitchenRoomReport.dishes().stream().filter(dish -> !kitchen.off().contains(dish))
                .map(dish -> lineOf(kitchen, dish)).filter(line -> line.ready() <= 0 && !line.missing().isEmpty()).toList();
        if (wishes.isEmpty()) return y;
        y = drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.tips.wishes", "Not on the table now. Click a dish to see what it takes."), x, y, width, StorageUi.MUTED) + 3;
        int slot = WorkRoomLook.SLOT, step = WorkRoomLook.SLOT_STEP, columns = Math.max(1, (width + step - slot) / step), at = 0;
        for (KitchenMenu.Line line : wishes) {
            int slotX = x + 1 + at % columns * step, slotY = y + at / columns * step;
            WorkRoomLook.slot(graphics, slotX, slotY, false, 0);
            DishView.item(graphics, font, line.dish(), null, slotX, slotY, false);
            hit(slotX, slotY, slot, slot, () -> {
                openDish = line.dish();
                openTab(TAB_DISHES);
            }, List.of(Component.literal(DishView.name(line.dish())), Component.literal(DishView.state(line, true))), List.of());
            at++;
        }
        return y + (at + columns - 1) / columns * step;
    }

    /** The cooks of the village: what each is at, and what it makes now and next. */
    private int renderCooks(GuiGraphics graphics, Snapshot kitchen, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return renderWorkers(graphics, workers(), kitchen.staff().unseen(),
                Tr.s("screen.dynamicvillages.kitchen.cooks.none", "There is no cook yet. Give a villager the Cook job."), noCookSeen(),
                Tr.lines("screen.dynamicvillages.kitchen.row.unseen.tip", "Villagers that are not loaded now.\nThere may be a cook among them."),
                x, y, width, mouseX, mouseY, hoverY);
    }

    private static String noCookSeen() {
        return Tr.s("screen.dynamicvillages.kitchen.cooks.unseen", "No cook is near enough to be seen.");
    }

    private static List<Component> stepTip(Step step, boolean now) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(DishView.name(step.dish()) + " x" + step.count()));
        lines.addAll(now ? Tr.lines("screen.dynamicvillages.kitchen.step.now", "Being made now")
                : Tr.lines("screen.dynamicvillages.kitchen.step.next", "To be made next"));
        if (step.ordered()) lines.addAll(Tr.lines("screen.dynamicvillages.kitchen.step.ordered", "Ordered on the Orders tab\nof the storage room"));
        return lines;
    }

    /** Every dish in a slot; below them the open one with its switch, its recipe and how it stands with it. */
    private int renderDishes(GuiGraphics graphics, Snapshot kitchen, int x, int y, int width, int mouseX, int mouseY) {
        Collection<Item> dishes = KitchenRoomReport.dishes();
        int slot = WorkRoomLook.SLOT, step = WorkRoomLook.SLOT_STEP, columns = Math.max(1, (width + step - slot) / step);
        int at = 0;
        for (Item dish : dishes) {
            KitchenMenu.Line line = lineOf(kitchen, dish);
            boolean on = !kitchen.off().contains(dish);
            int slotX = x + 1 + at % columns * step, slotY = y + at / columns * step;
            boolean hover = StorageUi.inside(mouseX, mouseY, slotX, slotY, slot, slot);
            WorkRoomLook.slot(graphics, slotX, slotY, hover, dish == openDish ? StorageUi.ACCENT : 0);
            DishView.item(graphics, font, dish, line.ready() > 0 ? DishView.count(line.ready()) : null, slotX, slotY, false);
            if (!on || DishView.cannotMake(line)) WorkRoomLook.veil(graphics, slotX, slotY);
            if (!on) WorkRoomLook.strike(graphics, slotX, slotY);
            List<Component> words = new ArrayList<>(List.of(Component.literal(DishView.name(dish))));
            if (kitchen.counted() || !on) words.add(Component.literal(DishView.state(line, on)));
            hit(slotX, slotY, slot, slot, () -> openDish = dish, words, List.of());
            at++;
        }
        return renderOpenDish(graphics, kitchen, openDish, x, y + (at + columns - 1) / columns * step + 3, width, mouseX, mouseY);
    }

    /** The card of the dish picked: its switch, its recipe and what there is to say about it. */
    private int renderOpenDish(GuiGraphics graphics, Snapshot kitchen, Item dish, int x, int y, int width, int mouseX, int mouseY) {
        KitchenMenu.Line line = lineOf(kitchen, dish);
        boolean on = !kitchen.off().contains(dish), allowed = menu.rights().mayChange(), mayChange = allowed && kitchen.maySwitch();
        CookActivity.Recipe recipe = DishView.recipe(line);
        List<String> notes = kitchen.counted() ? DishView.about(line, recipe, on)
                : List.of(Tr.s("screen.dynamicvillages.kitchen.dish.far", "The storage room is not loaded, so what is ready can't be counted now."));
        int bottom = y + 4 + SWITCH_H + 5 + (recipe == null ? 0 : WorkRoomLook.SLOT + 7) + 3;
        for (String note : notes) bottom += font.split(Component.literal(note), width - 11).size() * LINE + 1;
        WorkRoomLook.card(graphics, x, y, width, bottom - y);
        x += 5;
        y += 4;
        width -= 9;
        String yes = Tr.s("screen.dynamicvillages.kitchen.dish.on", "On"), no = Tr.s("screen.dynamicvillages.kitchen.dish.off", "Off");
        int switchW = Math.max(font.width(yes), font.width(no)) + 18, switchX = x + width - switchW;
        StorageUi.toggle(graphics, font, switchX, y, switchW, SWITCH_H, on ? yes : no, on,
                mayChange && StorageUi.inside(mouseX, mouseY, switchX, y, switchW, SWITCH_H));
        if (!mayChange) WorkRoomLook.grey(graphics, switchX, y, switchW, SWITCH_H);
        graphics.drawString(font, trim(DishView.name(dish), switchX - x - 6), x + 1, y + 4, StorageUi.GOLD, false);
        hit(switchX, y, switchW, SWITCH_H, mayChange ? () -> switchDish(dish, !on) : null, mayChange
                ? Tr.lines("screen.dynamicvillages.kitchen.dish.switch", "Click to switch it on or off\nfor every cook of the village.") : allowed ? laterTip() : lockedTip(), List.of());
        y += SWITCH_H + 5;
        if (recipe != null) y = renderRecipe(graphics, kitchen.menu(), line, recipe, x, y, width);
        for (String note : notes) y = drawNote(graphics, note, x + 1, y, width - 2, StorageUi.MUTED) + 1;
        return bottom;
    }

    /** One batch as in a recipe book: what goes in, an arrow, what comes out, and at the right end what it is made on. */
    private int renderRecipe(GuiGraphics graphics, KitchenMenu menu, KitchenMenu.Line line, CookActivity.Recipe recipe, int x, int y, int width) {
        int slot = WorkRoomLook.SLOT, slotX = x + 1;
        for (Map.Entry<Item, Integer> part : recipe.inputsPerBatch().entrySet()) {
            boolean missing = line.missing().contains(part.getKey());
            WorkRoomLook.slot(graphics, slotX, y, false, 0);
            DishView.item(graphics, font, part.getKey(), part.getValue() > 1 ? DishView.count(part.getValue()) : null, slotX, y, missing);
            hit(slotX, y, slot, slot, null, lines(DishView.ingredient(menu, part.getKey(), missing)), List.of());
            slotX += WorkRoomLook.SLOT_STEP;
        }
        boolean missing = line.needs() != KitchenMenu.Needs.NOTHING;
        WorkRoomLook.arrow(graphics, slotX + 2, y + 5, DishView.cannotMake(line) ? StorageUi.DENIED : StorageUi.MUTED);
        slotX += 22;
        WorkRoomLook.slot(graphics, slotX, y, false, 0);
        DishView.item(graphics, font, line.dish(), recipe.outputPerBatch() > 1 ? DishView.count(recipe.outputPerBatch()) : null, slotX, y, false);
        int stationX = x + width - slot;
        if (stationX >= slotX + slot + 2) {
            DishView.item(graphics, font, DishView.madeOn(recipe), null, stationX, y, missing);
            hit(stationX, y, slot, slot, null, lines(DishView.madeOnWords(recipe)), List.of());
        }
        return y + slot + 7;
    }

    /** What is known of a dish; with the storage out of sight only that it is on the Menu. */
    private static KitchenMenu.Line lineOf(Snapshot kitchen, Item dish) {
        KitchenMenu.Line line = kitchen.menu().line(BuiltInRegistries.ITEM.getKey(dish).toString());
        return line != null ? line : new KitchenMenu.Line(dish, 0, 0, List.of(), KitchenMenu.Needs.NOTHING, List.of(), 0);
    }

    private static List<Component> lines(String words) {
        return Arrays.stream(words.split("\n")).<Component>map(Component::literal).toList();
    }
}
