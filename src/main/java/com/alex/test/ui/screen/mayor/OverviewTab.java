package com.alex.test.ui.screen.mayor;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.client.ClientVillageLog;
import com.alex.test.client.ClientVillageNames;
import com.alex.test.client.VillageOverviewParts;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.network.VillageLogPayloads;
import com.alex.test.town.BuildingInstanceEntry;
import com.alex.test.town.MayorBook;
import com.alex.test.town.MayorStatsSnapshot;
import com.alex.test.town.VillagerStatsEntry;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.claims.LandView;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.names.FoundedDate;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.logging.LogUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Overview tab, first in the row and the one the Mayor opens on: the village at a glance, for everyone who can
 open the Mayor. On top the name with owner and age, the most urgent warning ("+1 more" lists them all) and the
 * Mayor's gifts; under them five big numbers (and any another mod adds, small), then how the villagers are and
 * "Lately", the last Village Log lines. No progress here: that is the Village Board's
 * job. {@link OverviewLayout} says where each goes. Every block opens its place. Other mods add to it through
 * {@link VillageOverviewParts}.
 *
 * <p>Whatever can be clicked is kept as a {@link Hit} while it is drawn, so drawing and clicking never disagree.
 */
final class OverviewTab extends MayorPart {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int ROW_H = 16;
    /** The Log is asked again this often while the tab shows (as the Log tab does). */
    private static final int ASK_TICKS = 100;
    private static final int HEALTH = 0xFFE0554A;
    private static final int FOOD = 0xFFE08A3A;
    private static final int HAPPY = 0xFF4CC36A;
    private static final int INTELLECT = 0xFF5A8FE0;

    /** Something to click, where it was drawn last. */
    private record Hit(Box box, Runnable action) {}

    private final List<Hit> hits = new ArrayList<>();
    /** Add-on parts that threw, so each is logged once. */
    private final Set<Object> broken = new HashSet<>();
    private int askTicks;
    private int contentBottom;
    /** The warning bar's "+1 more" was clicked: the space under it lists every warning. */
    private boolean allWarnings;

    OverviewTab(MayorStatsScreen screen) {
        super(screen);
    }

    /** The server knows the player looked at this page since it was last opened. */
    private boolean seenSent;

    /** The tab was opened: ask for the Village Log at once. */
    void opened() {
        askTicks = 0;
        seenSent = false;
        allWarnings = false;
        ask();
    }

    void tick() {
        if (++askTicks >= ASK_TICKS) {
            askTicks = 0;
            ask();
        }
    }

    private void ask() {
        int mayor = screen.mayorId();
        PacketDistributor.sendToServer(new VillageLogPayloads.RequestLog(mayor, ClientVillageLog.version(mayor)));
    }

    /** The bottom of the page as last drawn, for the screen's page scroll. */
    int pageBottom() {
        return contentBottom;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        hits.clear();
        UUID villageId = menu.villageId();
        List<Component> extra = headerLines(villageId);
        List<Problem> problems = problems(villageId);
        if (problems.size() < 2) allWarnings = false;
        List<Card> parts = partCards(villageId);
        boolean book = bookOffered();
        boolean board = boardOffered();
        OverviewLayout at = new OverviewLayout(contentBox(), blockGap(), parts.size(), extra.size(), (book ? 1 : 0) + (board ? 1 : 0));

        head(graphics, villageId, at.head, extra, mouseX, mouseY);
        warning(graphics, at.warning, problems, mouseX, mouseY);
        if (allWarnings) {
            warnings(graphics, at.rest, problems, mouseX, mouseY);
        } else {
            if (book) bookRow(graphics, at.gifts[0], mouseX, mouseY);
            if (board) boardRow(graphics, at.gifts[at.gifts.length - 1], mouseX, mouseY);
            List<Card> tiles = tiles();
            int size = pictureSize(at, tiles);
            for (int i = 0; i < tiles.size(); i++) tile(graphics, at.tiles[i], tiles.get(i), size, mouseX, mouseY);
            for (int i = 0; i < parts.size(); i++) part(graphics, at.parts[i], parts.get(i), mouseX, mouseY);
            people(graphics, at, mouseX, mouseY);
            lately(graphics, at, mouseX, mouseY);
        }
        contentBottom = (allWarnings ? contentBox().bottom() : at.bottom()) - top();
        if (!seenSent) {
            // Told once it is really on screen (coming back from a room lands on Info instead): the mark goes.
            seenSent = true;
            PacketDistributor.sendToServer(new MayorBookPayloads.SawOverview(menu.mayorId()));
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        // The last drawn is on top.
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (!inside(mouseX, mouseY, hits.get(i).box())) continue;
            hits.get(i).action().run();
            return true;
        }
        return false;
    }

    /** Hover text for a place on the page. */
    private void tip(Box box, int mouseX, int mouseY, Component... lines) {
        if (inside(mouseX, mouseY, box)) screen.setDeferredTooltip(tooltipLines(lines));
    }

    private static void box(GuiGraphics graphics, Box box, int fill) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), PANEL_BORDER);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, fill);
    }

    /** A box's title, and at its right end the way to the whole of it. */
    private void title(GuiGraphics graphics, Box box, String title, String link, Runnable action, int mouseX, int mouseY) {
        int linkW = font.width(link);
        Box at = new Box(box.right() - OverviewLayout.PAD - linkW - 3, box.y() + 3, linkW + 6, 14);
        hits.add(new Hit(at, action));
        graphics.drawString(font, trim(title, box.w() - 2 * OverviewLayout.PAD - linkW - 8), box.x() + OverviewLayout.PAD,
                box.y() + OverviewLayout.PAD - 1, GOLD, false);
        graphics.drawString(font, link, at.x() + 3, box.y() + OverviewLayout.PAD - 1,
                inside(mouseX, mouseY, at) ? TEXT : ACCENT, false);
    }

    // ---------------------------------------------------------------------
    // The name
    // ---------------------------------------------------------------------

    private List<Component> headerLines(UUID villageId) {
        List<Component> extra = new ArrayList<>();
        for (VillageOverviewParts.HeaderLine part : VillageOverviewParts.headerLines()) {
            try {
                Component line = part.line(villageId);
                if (line != null && !line.getString().isEmpty()) extra.add(line);
            } catch (RuntimeException | LinkageError failed) {
                fail(part, failed);
            }
        }
        return extra;
    }

    /** The name twice as big where it fits, the owner over the age at the right, Customise as a name tag at the end. */
    private void head(GuiGraphics graphics, UUID villageId, Box box, List<Component> extra, int mouseX, int mouseY) {
        int right = box.right();
        if (VillageRenamePanel.mayRename(menu) && menu.pausedTownHall() == null && !menu.unclaimed()) {
            Box tag = new Box(right - 20, box.y(), 20, OverviewLayout.HEAD_H);
            boolean hovered = inside(mouseX, mouseY, tag);
            box(graphics, tag, hovered ? 0xFF4E6F53 : 0xFF3B4E3E);
            graphics.renderFakeItem(new ItemStack(Items.NAME_TAG), tag.x() + 2, tag.y() + 2);
            hits.add(new Hit(tag, screen::openCustomise));
            tip(tag, mouseX, mouseY, linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.customise",
                    "Change the village's name,\nand anything your other mods add.")));
            right = tag.x() - 6;
        }
        Component named = ClientVillageNames.title(villageId);
        String name = named == null ? "" : named.getString();
        LandView land = menu.land();
        String owner = land == null || land.ownerName().isEmpty()
                ? Tr.s("screen.dynamicvillages.mayor.overview.no_owner", "No owner yet")
                : Tr.s("screen.dynamicvillages.mayor.overview.owner", "Owner: %s", land.ownerName());
        long foundedAt = ClientVillageNames.foundedAt(villageId);
        boolean dateOnly = ClientVillageNames.foundedDateOnly(villageId);
        String age = foundedAt > 0 ? FoundedDate.age(foundedAt, dateOnly).getString() : "";
        int room = right - box.x();
        int sideW = Math.min(Math.max(font.width(owner), font.width(age)), room / 2);
        boolean big = 2 * font.width(name) <= room - sideW - 8;
        if (big) {
            graphics.pose().pushPose();
            graphics.pose().translate(box.x(), box.y() + 2, 0);
            graphics.pose().scale(2, 2, 1);
            graphics.drawString(font, name, 0, 0, TEXT, false);
            graphics.pose().popPose();
        } else {
            graphics.drawString(font, trim(name, room - sideW - 8), box.x(), box.y() + 6, TEXT, false);
        }
        owner = trim(owner, sideW);
        age = trim(age, sideW);
        int ownerY = box.y() + (age.isEmpty() ? 6 : 1);
        graphics.drawString(font, owner, right - font.width(owner), ownerY, MUTED, false);
        graphics.drawString(font, age, right - font.width(age), box.y() + 11, DIM, false);
        if (foundedAt > 0) {
            tip(new Box(box.x(), box.y(), room, OverviewLayout.HEAD_H), mouseX, mouseY,
                    linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.founded_on",
                            "Founded on %s.\nThe real-life day a player first claimed this village\nor founded it with a Town Hall token.",
                            FoundedDate.date(foundedAt, dateOnly).getString())));
        }
        int y = box.y() + OverviewLayout.HEAD_H + 2;
        for (Component line : extra) {
            graphics.drawString(font, trim(line.getString(), box.w()), box.x(), y, GOLD, false);
            y += OverviewLayout.LINE_H;
        }
    }

    // ---------------------------------------------------------------------
    // The Mayor's gifts: his book and the first Village Board
    // ---------------------------------------------------------------------

    /** For people of the village who carry no Mayor's Book: how a first one is had, and a lost one replaced. */
    private boolean bookOffered() {
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        return player != null && belongsHere() && !MayorBook.carries(player);
    }

    /** The village's first Village Board, free. */
    private boolean boardOffered() {
        return boardOffered(menu);
    }

    /** Also asked by the shop, whose waiting tokens come with the people on that board. */
    static boolean boardOffered(com.alex.test.ui.MayorStatsMenu menu) {
        return belongsHere(menu) && menu.boardWaiting();
    }

    static void takeBoard(com.alex.test.ui.MayorStatsMenu menu) {
        PacketDistributor.sendToServer(new MayorBookPayloads.Take(menu.mayorId(), true));
        // Without room for it the Mayor keeps it and says so: the button stays.
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && player.getInventory().getFreeSlot() >= 0) menu.markBoardAsked();
    }

    private boolean belongsHere() { return belongsHere(menu); }

    private static boolean belongsHere(com.alex.test.ui.MayorStatsMenu menu) {
        if (menu.remote()) return false;
        ClaimRank rank = MayorStatsScreen.myRank(menu);
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    /** One green row that is a button; its edge glows until this player has taken their first book. */
    private void bookRow(GuiGraphics graphics, Box box, int mouseX, int mouseY) {
        gift(graphics, box, mouseX, mouseY, !menu.bookTaken(), new ItemStack(ModItems.MAYORS_BOOK.get()),
                Tr.s("screen.dynamicvillages.mayor.overview.take_book", "Take the Mayor's Book"),
                Tr.s("screen.dynamicvillages.mayor.overview.take_book.about", "Your village in your pocket"),
                Tr.s("screen.dynamicvillages.mayor.overview.tip.take_book",
                        "Free. It opens this window\nanywhere inside your village.\nLost it? Come back for another."), () -> {
                    PacketDistributor.sendToServer(new MayorBookPayloads.Take(menu.mayorId(), false));
                    menu.markBookAsked();
                });
    }

    private void boardRow(GuiGraphics graphics, Box box, int mouseX, int mouseY) {
        gift(graphics, box, mouseX, mouseY, true, new ItemStack(ModItems.VILLAGE_BOARD.get()),
                Tr.s("screen.dynamicvillages.mayor.overview.take_board", "Take the Village Board"),
                Tr.s("screen.dynamicvillages.mayor.overview.take_board.about", "Letters from newcomers"),
                Tr.s("screen.dynamicvillages.mayor.overview.tip.take_board",
                        "Free, once for each village.\nPeople who want to live here\nhang their letters on it.\nMore can be crafted."), () -> takeBoard(menu));
    }

    private void gift(GuiGraphics graphics, Box box, int mouseX, int mouseY, boolean glows, ItemStack icon, String label,
                      String about, String tip, Runnable take) {
        boolean hovered = inside(mouseX, mouseY, box);
        hits.add(new Hit(box, take));
        if (glows) {
            double wave = 0.5 + 0.5 * Math.sin(net.minecraft.Util.getMillis() / 350.0);
            int glow = (int) (70 + 185 * wave) << 24 | GOLD & 0xFFFFFF;
            graphics.fill(box.x() - 1, box.y() - 1, box.right() + 1, box.bottom() + 1, glow);
        }
        box(graphics, box, hovered ? 0xFF4E6F53 : 0xFF3B4E3E);
        graphics.renderFakeItem(icon, box.x() + 4, box.y() + 2);
        int textY = box.y() + (box.h() - 8) / 2;
        graphics.drawString(font, trim(label, box.w() - 34), box.x() + 24, textY, TEXT, false);
        int room = box.right() - 8 - (box.x() + 24 + font.width(label) + 12);
        if (font.width(about) > room) about = Tr.s("screen.dynamicvillages.mayor.overview.free", "Free");
        if (font.width(about) <= room) graphics.drawString(font, about, box.right() - 8 - font.width(about), textY, GOLD, false);
        tip(box, mouseX, mouseY, linesOf(tip));
    }

    // ---------------------------------------------------------------------
    // The villagers
    // ---------------------------------------------------------------------

    /** The village's average, leaving out those the server could not ask (away); -1 for nobody. */
    private int average(ToIntFunction<VillagerStatsEntry> value) {
        long sum = 0;
        int count = 0;
        for (VillagerStatsEntry each : menu.snapshot().villagers()) {
            int one = value.applyAsInt(each);
            if (one < 0) continue;
            sum += one;
            count++;
        }
        return count == 0 ? -1 : Math.round((float) sum / count);
    }

    private void people(GuiGraphics graphics, OverviewLayout at, int mouseX, int mouseY) {
        Box box = at.people;
        box(graphics, box, ROW);
        Runnable open = () -> screen.showInfo(InfoTab.Section.VILLAGERS);
        hits.add(new Hit(box, open));
        title(graphics, box, Tr.s("screen.dynamicvillages.mayor.overview.how_they_are", "How they are doing"),
                Tr.s("screen.dynamicvillages.mayor.overview.see_all", "See all >"), open, mouseX, mouseY);
        String[] words = {Tr.s("screen.dynamicvillages.mayor.overview.bar.health", "Health"),
                Tr.s("screen.dynamicvillages.mayor.overview.bar.food", "Food"),
                Tr.s("screen.dynamicvillages.mayor.overview.bar.happiness", "Happiness"),
                Tr.s("screen.dynamicvillages.mayor.overview.bar.intellect", "Intellect")};
        int[] values = {average(VillagerStatsEntry::health), average(VillagerStatsEntry::hunger),
                average(VillagerStatsEntry::wellbeing), average(VillagerStatsEntry::intelligence)};
        int[] colours = {HEALTH, FOOD, HAPPY, INTELLECT};
        Component[][] tips = {
                linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.health",
                        "How healthy the villagers are, on average.\n100 means nobody is hurt.")),
                linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.food",
                        "How well fed the villagers are, on average.\n100 is a full belly, 0 is starving.")),
                VillagersPage.happinessTip(),
                linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.intellect",
                        "How clever the villagers are, on average.\nSchool and work make them cleverer."))};
        int wordW = 0;
        for (String word : words) wordW = Math.max(wordW, font.width(word));
        int numberW = font.width("100%");
        for (int i = 0; i < 4; i++) {
            String number = values[i] < 0 ? "-" : values[i] + "%";
            Box line = at.bar(i);
            int y = line.y() + (line.h() - 8) / 2;
            graphics.drawString(font, trim(words[i], line.w() - numberW - 4), line.x(), y, MUTED, false);
            graphics.drawString(font, number, line.right() - font.width(number), y, TEXT, false);
            Box bar = new Box(line.x() + wordW + 8, y + 1, line.w() - wordW - 8 - numberW - 6, 5);
            graphics.fill(bar.x(), bar.y(), bar.right(), bar.bottom(), OUTER);
            graphics.fill(bar.x(), bar.y(), bar.x() + bar.w() * Math.max(0, Math.min(100, values[i])) / 100, bar.bottom(), colours[i]);
            tip(line, mouseX, mouseY, tips[i]);
        }
    }

    // ---------------------------------------------------------------------
    // The village's numbers
    // ---------------------------------------------------------------------

    /** One fact: TownTopia's own (an action) or another mod's. */
    private record Card(ItemStack icon, String label, String value, List<Component> tip, Runnable action, boolean enabled) {}

    /** The five big numbers: what a player opens the Mayor to know. */
    private List<Card> tiles() {
        MayorStatsSnapshot snapshot = menu.snapshot();
        MayorStatsSnapshot.OverviewFacts facts = snapshot.overview();
        boolean manage = MayorStatsScreen.may(menu, ClaimLock.Act.MANAGE);
        int free = 0;
        for (BuildingInstanceEntry each : snapshot.buildingInstances()) {
            if (each.isHouse() && each.operational()) {
                free += Math.max(0, Math.min(each.capacity(), each.bedsFound()) - each.residents().size());
            }
        }
        int jobless = 0;
        for (VillagerStatsEntry each : snapshot.villagers()) if (job(each) == Profession.NONE) jobless++;
        int days = facts.foodDays();
        Runnable people = () -> screen.showInfo(InfoTab.Section.VILLAGERS);
        Runnable buildings = () -> screen.showInfo(InfoTab.Section.BUILDINGS);
        return List.of(
                new Card(new ItemStack(Items.PLAYER_HEAD), Tr.s("screen.dynamicvillages.mayor.overview.villagers", "Villagers"),
                        String.valueOf(snapshot.villagerCount()), List.of(), people, true),
                new Card(new ItemStack(Items.BREAD), Tr.s("screen.dynamicvillages.mayor.overview.food_days", "Food days"),
                        days < 0 ? "-" : days >= 99 ? "99+" : String.valueOf(days),
                        List.of(linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.food_days",
                                "How many days the food in the storages lasts\nif nobody brings in more."))), buildings, true),
                new Card(new ItemStack(Items.RED_BED), Tr.s("screen.dynamicvillages.mayor.overview.beds_free", "Beds free"),
                        String.valueOf(free), List.of(linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.beds_free",
                                "Beds in houses that nobody sleeps in yet.\nNewcomers and children need one."))), buildings, true),
                new Card(new ItemStack(Items.NAME_TAG), Tr.s("screen.dynamicvillages.mayor.overview.no_job", "No job"),
                        String.valueOf(jobless), List.of(linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.no_job",
                                "Grown villagers without a job.\nGive them one with a job token from the Shop."))), people, true),
                new Card(new ItemStack(Items.CROSSBOW), Tr.s("screen.dynamicvillages.mayor.overview.raids", "Raids won"),
                        String.valueOf(facts.raidsWon()),
                        List.of(Component.literal(Tr.s("screen.dynamicvillages.mayor.overview.tip.raids",
                                "%1$s won, %2$s lost", facts.raidsWon(), facts.raidsLost()))),
                        manage ? screen::showRaids : () -> {}, manage));
    }

    /** What other mods add. */
    private List<Card> partCards(UUID villageId) {
        List<Card> out = new ArrayList<>();
        for (VillageOverviewParts.Card part : VillageOverviewParts.cards()) {
            try {
                if (!part.shown(villageId)) continue;
                out.add(new Card(part.icon(), part.label().getString(), part.value(villageId).getString(),
                        part.tooltip(villageId), () -> part.click(screen, villageId), true));
            } catch (RuntimeException | LinkageError failed) {
                fail(part, failed);
            }
        }
        return out;
    }

    @Nullable
    private static Profession job(VillagerStatsEntry villager) {
        for (Profession each : Profession.values()) {
            if (each.displayName().equals(villager.profession())) return each;
        }
        return null;
    }

    /** One item, {@code size} pixels big. */
    private static void icon(GuiGraphics graphics, ItemStack icon, int x, int y, int size) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(size / 16.0F, size / 16.0F, 1);
        graphics.renderFakeItem(icon, 0, 0);
        graphics.pose().popPose();
    }

/** The biggest picture, the same in all five, that leaves every name its room; 0 for none. */
private int pictureSize(OverviewLayout at, List<Card> tiles) {
    for (int size : new int[] {24, 16, 12}) {
        boolean fits = true;
        for (int i = 0; i < tiles.size(); i++) {
            fits &= tileText(at.tiles[i], size) + font.width(tiles.get(i).label()) + 2 <= at.tiles[i].right();
        }
        if (fits) return size;
    }
    return 0;
}

/** Where a tile's text starts, beside a picture this big. */
private static int tileText(Box box, int size) {
    return box.x() + (size == 0 ? 5 : size == 24 ? 32 : size + 4);
}

/** The number twice as big over its name, the picture beside them. */
private void tile(GuiGraphics graphics, Box box, Card card, int size, int mouseX, int mouseY) {
        box(graphics, box, card.enabled() && inside(mouseX, mouseY, box) ? ROW_HOVER : ROW);
        if (size > 0) icon(graphics, card.icon(), box.x() + (size == 24 ? 4 : 2), box.y() + (box.h() - size) / 2, size);
        int x = tileText(box, size);
        int room = box.right() - 2 - x;
        int y = box.y() + (box.h() - 24) / 2;
        if (2 * font.width(card.value()) <= room) {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(2, 2, 1);
            graphics.drawString(font, card.value(), 0, 0, TEXT, false);
            graphics.pose().popPose();
        } else {
            graphics.drawString(font, trim(card.value(), room), x, y + 4, TEXT, false);
        }
        graphics.drawString(font, trim(card.label(), room), x, y + 17, MUTED, false);
        finish(card, box, mouseX, mouseY);
    }

    /** Another mod's number: one thin line. */
    private void part(GuiGraphics graphics, Box box, Card card, int mouseX, int mouseY) {
        box(graphics, box, inside(mouseX, mouseY, box) ? ROW_HOVER : ROW);
        icon(graphics, card.icon(), box.x() + 3, box.y() + 2, 12);
        String value = trim(card.value(), box.w() / 2);
        int valueW = font.width(value);
        graphics.drawString(font, value, box.right() - 5 - valueW, box.y() + 4, TEXT, false);
        graphics.drawString(font, trim(card.label(), box.w() - 26 - valueW), box.x() + 18, box.y() + 4, MUTED, false);
        finish(card, box, mouseX, mouseY);
    }

    /** A drawn card's click and hover text. */
    private void finish(Card card, Box box, int mouseX, int mouseY) {
        if (card.enabled()) hits.add(new Hit(box, card.action()));
        List<Component> tip = new ArrayList<>(card.tip());
        if (tip.isEmpty()) tip.add(Component.literal(card.label() + ": " + card.value()));
        tip(box, mouseX, mouseY, tip.toArray(Component[]::new));
    }

    // ---------------------------------------------------------------------
    // Warnings
    // ---------------------------------------------------------------------

    /**
     * One problem: its picture (or none), its line, what hovering adds, where clicking takes you (null for nowhere), and what "Show me" asks
     * the server to outline in the world (null for no such button).
     */
    private record Problem(@Nullable ItemStack icon, String line, @Nullable String more, @Nullable Runnable action,
                           @Nullable CustomPacketPayload show) {}

    /** Buildings that stopped counting. */
    private List<BuildingInstanceEntry> stopped() {
        List<BuildingInstanceEntry> out = new ArrayList<>();
        for (BuildingInstanceEntry building : menu.snapshot().buildingInstances()) {
            if (!building.operational()) out.add(building);
        }
        return out;
    }

    private static String why(BuildingInstanceEntry building) {
        return building.status() == BuildingInstanceEntry.Status.NO_ROOM
                ? BuildingsPage.isDigSite(building)
                ? Tr.s("screen.dynamicvillages.mayor.overview.no_pit", "the pit or its fence changed")
                : Tr.s("screen.dynamicvillages.mayor.overview.no_room", "no room found")
                : building.status() == BuildingInstanceEntry.Status.TOO_SMALL
                ? Tr.s("screen.dynamicvillages.mayor.overview.pen_too_small", "only %1$s tiles, pens now need %2$s. Make it bigger.",
                        building.roomTiles(), RanchBuilding.REQUIRED_TILES)
                : Tr.s("screen.dynamicvillages.mayor.overview.unreachable", "villagers can't reach it");
    }

    /** The most urgent first: a raid, no bed, hunger, buildings that stopped counting, then what other mods add. */
    private List<Problem> problems(UUID villageId) {
        MayorStatsSnapshot.OverviewFacts facts = menu.snapshot().overview();
        Runnable people = () -> screen.showInfo(InfoTab.Section.VILLAGERS);
        List<Problem> out = new ArrayList<>();
        String raid = facts.raid().getString();
        if (!raid.isEmpty()) {
            out.add(new Problem(new ItemStack(Items.IRON_SWORD), raid, facts.raidMore().getString(),
                    MayorStatsScreen.may(menu, ClaimLock.Act.MANAGE) ? screen::showRaids : null, null));
        }
        if (facts.homeless() > 0) {
            out.add(new Problem(new ItemStack(Items.RED_BED), facts.homeless() == 1
                    ? Tr.s("screen.dynamicvillages.mayor.overview.homeless_one", "1 villager has no bed")
                    : Tr.s("screen.dynamicvillages.mayor.overview.homeless", "%s villagers have no bed", facts.homeless()),
                    null, people, new MayorBookPayloads.ShowHomeless(menu.mayorId())));
        }
        if (facts.hungry() > 0) {
            out.add(new Problem(new ItemStack(Items.BREAD), facts.hungry() == 1
                    ? Tr.s("screen.dynamicvillages.mayor.overview.hungry_one", "1 villager is hungry")
                    : Tr.s("screen.dynamicvillages.mayor.overview.hungry", "%s villagers are hungry", facts.hungry()),
                    null, people, null));
        }
        for (BuildingInstanceEntry building : stopped()) {
            out.add(new Problem(new ItemStack(Items.BRICKS),
                    Tr.s("screen.dynamicvillages.mayor.overview.stopped_one", "%1$s stopped counting: %2$s",
                    building.type(), why(building)), null, () -> screen.showInfo(InfoTab.Section.BUILDINGS),
                    new MayorBuildingPayloads.Locate(menu.mayorId(), building.id(), building.door())));
        }
        for (VillageOverviewParts.Attention part : VillageOverviewParts.attention()) {
            try {
                for (Component line : part.lines(villageId)) out.add(new Problem(null, line.getString(), null, null, null));
            } catch (RuntimeException | LinkageError failed) {
                fail(part, failed);
            }
        }
        return out;
    }

    /** The bar under the name, always there: the first warning, or that all is well. */
    private void warning(GuiGraphics graphics, Box bar, List<Problem> problems, int mouseX, int mouseY) {
        if (problems.isEmpty()) {
            graphics.fill(bar.x(), bar.y(), bar.right(), bar.bottom(), 0xFF233528);
            graphics.fill(bar.x(), bar.y(), bar.x() + 3, bar.bottom(), ACCENT);
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.overview.all_well", "All is well, nothing needs you."),
                    bar.w() - 12), bar.x() + 8, bar.y() + (bar.h() - 8) / 2, 0xFFA9D8AE, false);
            return;
        }
        if (allWarnings) {
            warningRow(graphics, bar, problems.get(0), Tr.s("screen.dynamicvillages.mayor.overview.less", "Less"),
                    () -> allWarnings = false, mouseX, mouseY);
        } else if (problems.size() > 1) {
            warningRow(graphics, bar, problems.get(0), Tr.s("screen.dynamicvillages.mayor.overview.more", "+%s more", problems.size() - 1),
                    () -> allWarnings = true, mouseX, mouseY);
        } else {
            warningRow(graphics, bar, problems.get(0), null, null, mouseX, mouseY);
        }
    }

    /** The other warnings, one under the other, as many as fit; the last line says how many do not. */
    private void warnings(GuiGraphics graphics, Box rest, List<Problem> problems, int mouseX, int mouseY) {
        int fit = Math.max(1, (rest.h() + 2) / (ROW_H + 2));
        int others = problems.size() - 1;
        int shown = others <= fit ? others : fit - 1;
        int y = rest.y();
        for (int i = 1; i <= shown; i++) {
            warningRow(graphics, new Box(rest.x(), y, rest.w(), ROW_H), problems.get(i), null, null, mouseX, mouseY);
            y += ROW_H + 2;
        }
        if (shown < others) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.overview.and_more", "and %s more", others - shown),
                    rest.x() + 8, y + 4, MUTED, false);
        }
    }

    /** One warning; its button is {@code button}, or without one "Show me" where there is something to show. */
    private void warningRow(GuiGraphics graphics, Box row, Problem problem, @Nullable String button,
                            @Nullable Runnable pressed, int mouseX, int mouseY) {
        boolean show = button == null && problem.show() != null;
        String label = show ? Tr.s("screen.dynamicvillages.mayor.overview.show_me", "Show me") : button;
        Box at = label == null ? null : new Box(row.right() - font.width(label) - 12, row.y() + 1, font.width(label) + 11, row.h() - 2);
        boolean onButton = at != null && inside(mouseX, mouseY, at);
        boolean hovered = !onButton && inside(mouseX, mouseY, row);
        graphics.fill(row.x(), row.y(), row.right(), row.bottom(), hovered && problem.action() != null ? 0xFF5A302C : 0xFF452522);
        graphics.fill(row.x(), row.y(), row.x() + 3, row.bottom(), DENIED);
int textX = row.x() + (problem.icon() == null ? 8 : 23);
if (problem.icon() != null) icon(graphics, problem.icon(), row.x() + 6, row.y() + 1, 14);
int textW = (at == null ? row.right() : at.x()) - textX - 4;
graphics.drawString(font, trim(problem.line(), textW), textX, row.y() + (row.h() - 8) / 2, 0xFFF3C6BF, false);
        if (problem.action() != null) hits.add(new Hit(row, problem.action()));
        if (hovered && (problem.more() != null || font.width(problem.line()) > textW)) {
            screen.setDeferredTooltip(tooltipLines(Component.literal(problem.more() != null ? problem.more() : problem.line())));
        }
        if (at == null) return;
        drawToggleButton(graphics, at.x(), at.y(), at.w(), at.h(), label, true, true, onButton);
        hits.add(new Hit(at, show ? () -> {
            // Sent before the window closes: the server answers only someone who has it open.
            PacketDistributor.sendToServer(problem.show());
            screen.onClose();
        } : pressed));
        if (show) {
            tip(at, mouseX, mouseY, linesOf(Tr.s("screen.dynamicvillages.mayor.overview.tip.show_me",
                    "Closes this window and\nshows you where, outlined\nin green for 30 seconds.")));
        }
    }

    // ---------------------------------------------------------------------
    // Lately
    // ---------------------------------------------------------------------

    /**
     * The last few Village Log lines that matter, newest first. A raid shows once, when it ends (won, lost or
     * left), not when it starts.
     */
    private List<VillageLog.Entry> lately(int max) {
        List<VillageLog.Entry> all = ClientVillageLog.entries(screen.mayorId());
        List<VillageLog.Entry> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < max; i--) {
            VillageLog.Entry entry = all.get(i);
            if (entry.kind() == VillageLog.Kind.RAID) continue;
            out.add(entry);
        }
        return out;
    }

    /**
     * How many of the newest log lines happened since this player last looked. Counted back from the newest and stopped
     * at the first older one: the lines carry only the world's day time, which a {@code /time set} can move. Moved back
     * past the last look, nothing is new.
     */
    private int newLines(List<VillageLog.Entry> all) {
        net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        long lastLook = menu.lastLook();
        if (level == null || lastLook < 0 || level.getDayTime() < lastLook) return 0;
        int count = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            long at = all.get(i).dayTime();
            // A little past now: this game's clock may run a few ticks behind the server's.
            if (at <= lastLook || at > level.getDayTime() + 200) break;
            count++;
        }
        return count;
    }

    private void lately(GuiGraphics graphics, OverviewLayout at, int mouseX, int mouseY) {
        Box box = at.lately;
        box(graphics, box, ROW);
        Runnable open = () -> screen.switchTab(MayorStatsScreen.Tab.LOG);
        hits.add(new Hit(box, open));
        title(graphics, box, Tr.s("screen.dynamicvillages.mayor.overview.lately", "Lately"),
                Tr.s("screen.dynamicvillages.mayor.overview.all", "All >"), open, mouseX, mouseY);
        int x = box.x() + OverviewLayout.PAD;
        int width = box.w() - 2 * OverviewLayout.PAD;
        int y = box.y() + OverviewLayout.PAD + OverviewLayout.TITLE_H;
        List<VillageLog.Entry> entries = lately(at.latelyRoom());
        if (entries.isEmpty()) {
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.overview.nothing_yet", "Nothing has happened yet."), width),
                    x, y, DIM, false);
            return;
        }
        List<VillageLog.Entry> log = ClientVillageLog.entries(screen.mayorId());
        List<VillageLog.Entry> fresh = log.subList(log.size() - newLines(log), log.size());
        int dayW = 0;
        for (VillageLog.Entry entry : entries) dayW = Math.max(dayW, font.width(day(entry)));
        for (int i = 0; i < entries.size(); i++) {
            VillageLog.Entry entry = entries.get(i);
            Box line = at.latelyLine(i);
            y = line.y() + (line.h() - 8) / 2;
            boolean raidEnd = entry.kind() == VillageLog.Kind.RAID_WON || entry.kind() == VillageLog.Kind.RAID_LOST
                    || entry.kind() == VillageLog.Kind.RAID_LEFT;
            boolean isNew = fresh.stream().anyMatch(each -> each == entry);
            // New since this player last looked: its day in gold.
            graphics.drawString(font, day(entry), x, y, isNew ? GOLD : DIM, false);
            icon(graphics, new ItemStack(LogTab.icon(entry.kind())), x + dayW + 5, y - 1, 10);
            graphics.drawString(font, trim(entry.line().getString(), width - dayW - 19), x + dayW + 19, y,
                    raidEnd ? ACCENT : TEXT, false);
            hits.add(new Hit(line, open));
            List<Component> tip = new ArrayList<>();
            tip.add(entry.line());
            if (entry.detail() != null) tip.add(entry.detail());
            tip(line, mouseX, mouseY, tip.toArray(Component[]::new));
        }
    }

    private static String day(VillageLog.Entry entry) {
        return Tr.s("screen.dynamicvillages.mayor.overview.day", "Day %s", Math.floorDiv(entry.dayTime(), 24000L) + 1);
    }

    private void fail(Object part, Throwable failed) {
        if (broken.add(part)) {
            LOGGER.warn("[Overview] A part added by another mod failed and is skipped: {}", failed.toString());
        }
    }
}
