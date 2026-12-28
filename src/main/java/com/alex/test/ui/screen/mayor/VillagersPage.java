package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.network.LocateVillagerPayload;
import com.alex.test.town.VillagerStatsEntry;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.stats.WellbeingSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * Village Info > Villagers: the profession search, the happiness badge and two columns of villager
 * cards; a click opens one villager's card (Back, Locate, task, home, bars). On a small screen the card
 * page scrolls (the screen does that) and its four bars sit two by two.
 */
final class VillagersPage extends MayorPart {

    /** A villager's card in the list and the gap under it, at the least. */
    private static final int ROW_STEP = 26;
    /** One villager's card: its lines start here, then its bars; as far apart as the card has room for, within these. */
    private static final int LINES_Y = 39;
    private static final int TEXT_LINES = 5;
    private static final int LINE_MIN = 12;
    private static final int LINE_MAX = 16;
    private static final int CARD_BOTTOM = 5;
    /** Narrower than this, what a villager is doing is left off its card in the list. */
    private static final int ACTIVITY_MIN_W = 40;

    private final InfoTab infoTab;
    /** What is typed in the search box; it matches professions. */
    private String searchText = "";
    private int selected = -1;

    /** The list of cards. */
    final CardList list = new CardList(COLUMNS, ROW_STEP) {
        @Override public boolean shown() { return screen.tab() == MayorStatsScreen.Tab.INFO && infoTab.villagerListShown(); }
        @Override Box area() { return belowBox(searchRow()); }
        @Override int size() { return menu.snapshot().villagers().size(); }
    };

    VillagersPage(MayorStatsScreen screen, InfoTab infoTab) {
        super(screen);
        this.infoTab = infoTab;
    }

    /** The search box over the list; the screen adds it as a widget (it calls this from its init). */
    EditBox makeSearch() {
        EditBox search = new EditBox(font, searchBox().x(), searchBox().y(), searchBox().w(), searchBox().h(),
                Tr.c("screen.dynamicvillages.mayor.search_professions", "Search professions"));
        search.setHint(Tr.c("screen.dynamicvillages.mayor.search_professions_224", "Search professions..."));
        search.setMaxLength(128);
        search.setValue(searchText);
        search.setResponder(value -> {
            searchText = value;
            list.toTop();
        });
        return search;
    }

    /** Under the two buttons: the search box and the happiness badge, side by side. */
    private Box searchRow() {
        return underBox(barBox(), SUBNAV_H);
    }

    private Box searchBox() {
        return layout().share(searchRow(), 0, 2);
    }

    private Box badge() {
        return layout().share(searchRow(), 1, 2);
    }

    /** The villager whose card is open, or -1 for the list. */
    int selected() {
        return selected;
    }

    void select(int index) {
        selected = index;
    }

    // ---------------------------------------------------------------------
    // The list
    // ---------------------------------------------------------------------

    private String averageWellbeingValue() {
        List<VillagerStatsEntry> villagers = menu.snapshot().villagers();
        if (villagers.isEmpty()) return "--";
        int total = 0;
        for (VillagerStatsEntry villager : villagers) total += villager.wellbeing();
        return Math.round((float) total / villagers.size()) + "%";
    }

    /** Matching professions first, then (while searching) everyone else. */
    private List<Integer> orderedIndexes() {
        List<Integer> ordered = new ArrayList<>();
        String query = searchText.trim().toLowerCase(Locale.ROOT);
        List<VillagerStatsEntry> entries = menu.snapshot().villagers();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).profession().toLowerCase(Locale.ROOT).contains(query)) {
                ordered.add(i);
            }
        }
        if (!query.isEmpty()) {
            for (int i = 0; i < entries.size(); i++) {
                if (!entries.get(i).profession().toLowerCase(Locale.ROOT).contains(query)) {
                    ordered.add(i);
                }
            }
        }
        return ordered;
    }

    /** The list, or the open villager's card. */
    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        if (selected >= menu.snapshot().villagers().size()) selected = -1;
        if (selected >= 0) renderDetails(graphics, mouseX, mouseY);
        else renderList(graphics, mouseX, mouseY);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<VillagerStatsEntry> entries = menu.snapshot().villagers();
        List<Integer> ordered = orderedIndexes();

        Box badge = badge();
        graphics.fill(badge.x(), badge.y(), badge.right(), badge.bottom(), PANEL_BORDER);
        graphics.fill(badge.x() + 1, badge.y() + 1, badge.right() - 1, badge.bottom() - 1, ROW_SELECTED);
        graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.mayor.average_happiness_badge", "Average happiness %s", averageWellbeingValue()),
                badge.x() + badge.w() / 2, badge.y() + 5, ACCENT);

        list.drawFrame(graphics);
        String query = searchText.trim().toLowerCase(Locale.ROOT);
        for (int i = list.first(); i < list.end(); i++) {
            VillagerStatsEntry entry = entries.get(ordered.get(i));
            Box card = list.card(i);
            boolean hovered = inside(mouseX, mouseY, card);
            graphics.fill(card.x(), card.y(), card.right(), card.bottom(), hovered ? ROW_HOVER : ROW);
            graphics.renderFakeItem(icon(entry.iconItemId()), card.x() + 4, card.y() + (card.h() - 16) / 2);
            int textY = twoLinesY(card, 11);
            int textX = card.x() + 24;
            String happiness = happinessText(entry);
            int happinessX = card.right() - 5 - font.width(happiness);
            graphics.drawString(font, happiness, happinessX, textY, happinessColour(entry.wellbeing()), false);
            graphics.drawString(font, trim(entry.name(), happinessX - 5 - textX), textX, textY, TEXT, false);
            boolean matchesSearch = !query.isEmpty() && entry.profession().toLowerCase(Locale.ROOT).contains(query);
            // The job whole, then what they are doing in the room left at the right.
            String job = trim(entry.profession(), card.right() - 5 - textX);
            graphics.drawString(font, job, textX, textY + 11, matchesSearch ? ACCENT : MUTED, false);
            int room = card.right() - 5 - (textX + font.width(job) + 8);
            if (room >= Math.min(ACTIVITY_MIN_W, font.width(doing(entry)))) {
                String doing = trim(doing(entry), room);
                graphics.drawString(font, doing, card.right() - 5 - font.width(doing), textY + 11, DIM, false);
            }
        }
        if (entries.isEmpty()) {
            Box frame = list.frame();
            drawEmpty(graphics, frame.x(), frame.y(), frame.w(), frame.h(),
                    Tr.s("screen.dynamicvillages.mayor.no_villagers_registered", "No villagers registered"));
        }
        list.drawBar(graphics);
    }

    /** What they are doing in everyday words; the server sends the name the code has for it ("Leisure:admire"). */
    private static String doing(VillagerStatsEntry entry) {
        String name = entry.activity();
        String known = name.substring(name.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        return switch (known) {
            case "sleep" -> Tr.s("screen.dynamicvillages.mayor.doing.sleep", "Sleeping");
            case "eat", "pre task hunger" -> Tr.s("screen.dynamicvillages.mayor.doing.eat", "Eating");
            case "work" -> Tr.s("screen.dynamicvillages.mayor.doing.work", "Working");
            case "archer", "guard", "mage" -> Tr.s("screen.dynamicvillages.mayor.doing.duty", "On duty");
            case "go home" -> Tr.s("screen.dynamicvillages.mayor.doing.go_home", "Going home");
            case "leisure", "wander" -> Tr.s("screen.dynamicvillages.mayor.doing.stroll", "Strolling");
            case "admire" -> Tr.s("screen.dynamicvillages.mayor.doing.admire", "Looking around");
            case "socialize", "converse" -> Tr.s("screen.dynamicvillages.mayor.doing.chat", "Chatting");
            case "flee" -> Tr.s("screen.dynamicvillages.mayor.doing.flee", "Fleeing");
            case "play" -> Tr.s("screen.dynamicvillages.mayor.doing.play", "Playing");
            default -> known.isEmpty() ? name : Character.toUpperCase(known.charAt(0)) + known.substring(1);
        };
    }

    private static String happinessText(VillagerStatsEntry entry) {
        return entry.wellbeing() < 0 ? "?" : entry.wellbeing() + "%";
    }

    /** Red while sad, as the villager's own rules see it; gold in between. */
    private static int happinessColour(int happiness) {
        return happiness < 0 ? MUTED : WellbeingSystem.isSad(happiness) ? DENIED : happiness < 50 ? GOLD : ACCENT;
    }

    /** Hover on the average, or on a card's percentage: what the number is. */
    void renderBadgeTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (inside(mouseX, mouseY, badge())) {
            graphics.renderTooltip(font, tooltipLines(join(new Component[] {
                    Tr.c("screen.dynamicvillages.mayor.average_happiness", "Average happiness of this village: %s", averageWellbeingValue())},
                    happinessTip())), mouseX, mouseY);
            return;
        }
        int hit = list.at(mouseX, mouseY);
        if (hit < 0) return;
        VillagerStatsEntry entry = menu.snapshot().villagers().get(orderedIndexes().get(hit));
        Box card = list.card(hit);
        int w = font.width(happinessText(entry)) + 10;
        if (!inside(mouseX, mouseY, card.right() - w, card.y(), w, card.h() / 2)) return;
        graphics.renderTooltip(font, tooltipLines(join(new Component[] {
                Tr.c("screen.dynamicvillages.mayor.happiness_of", "Happiness: %s", happinessText(entry))},
                happinessTip())), mouseX, mouseY);
    }

    static Component[] happinessTip() {
        return linesOf(Tr.s("screen.dynamicvillages.mayor.happiness_tip",
                "0 is miserable, 100 is as happy as can be.\nSleep, good food and company raise it.\nWork, hunger and crowded homes lower it."),
                ChatFormatting.GRAY);
    }

    // ---------------------------------------------------------------------
    // One villager's card
    // ---------------------------------------------------------------------

    private Box card() {
        Box room = belowBox(infoTab.navRow());
        return new Box(room.x(), room.y(), room.w(), Math.max(room.h(), cardNeeds(twoByTwo())));
    }

    /** On a small screen the villager's four bars sit two by two, two rows shorter. */
    private boolean twoByTwo() {
        return belowBox(infoTab.navRow()).h() < cardNeeds(false);
    }

    private static int cardNeeds(boolean twoByTwo) {
        return LINES_Y + cardLines(twoByTwo) * LINE_MIN + CARD_BOTTOM;
    }

    private static int cardLines(boolean twoByTwo) {
        return TEXT_LINES + (twoByTwo ? 2 : 4);
    }

    /** From one line of the card to the next. */
    private int lineStep() {
        return Math.max(LINE_MIN, Math.min(LINE_MAX, (card().h() - LINES_Y - CARD_BOTTOM) / cardLines(twoByTwo())));
    }

    /** Line {@code index} of the open villager's card. */
    private int lineY(int index) {
        return card().y() + LINES_Y + index * lineStep();
    }

    /** The card's bottom from the window's top; past the page's margin the screen scrolls it. */
    int cardBottom() {
        return card().bottom() - top();
    }

    private void renderDetails(GuiGraphics graphics, int mouseX, int mouseY) {
        List<VillagerStatsEntry> entries = menu.snapshot().villagers();
        if (selected < 0 || selected >= entries.size()) {
            selected = -1;
            return;
        }

        VillagerStatsEntry entry = entries.get(selected);
        infoTab.drawNav(graphics, null, false, mouseX, mouseY);

        Box card = card();
        int x = card.x();
        int cardY = card.y();
        int width = card.w();
        drawListFrame(graphics, x, cardY, width, card.h());
        int textX = x + 9;
        int textW = width - 18;
        graphics.renderFakeItem(icon(entry.iconItemId()), textX, cardY + 7);
        graphics.drawString(font, trim(entry.name(), textW - 24), textX + 24, cardY + 7, TEXT, false);
        String role = entry.profession() + " - " + entry.status();
        graphics.drawString(font, trim(role, textW - 24), textX + 24, cardY + 19,
                "Active".equals(entry.status()) ? ACCENT : MUTED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.task", "Task: %s", doing(entry)), textW), textX, lineY(0), MUTED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.work", "Work: %s", entry.workplace()), textW), textX, lineY(1), MUTED, false);
        if (infoTab.buildings().homeOf(entry.id()) >= 0) {
            // Links to the house's own card in the Buildings list.
            boolean homeHovered = inside(mouseX, mouseY, textX - 2, lineY(2) - 2, textW + 2, 11);
            if (homeHovered) graphics.fill(textX - 2, lineY(2) - 2, textX + textW, lineY(2) + 9, ROW_HOVER);
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.home", "Home: %s", entry.home()) + " >", textW), textX, lineY(2),
                    homeHovered ? TEXT : ACCENT, false);
        } else {
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.home", "Home: %s", entry.home()), textW), textX, lineY(2), MUTED, false);
        }
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.bed", "Claimed bed: %s", entry.bed()), textW), textX, lineY(3), MUTED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.card.diet", "Diet: %s", entry.diet()), textW), textX, lineY(4), MUTED, false);
        if (twoByTwo()) {
            // Small screen: the four bars two by two, two rows shorter.
            int columnW = (textW - 10) / 2;
            int rightX = textX + columnW + 10;
            drawMiniStat(graphics, textX, lineY(5), columnW, Tr.s("screen.dynamicvillages.mayor.stat.health", "Health"), entry.health(), 0xFFE64B45);
            drawMiniStat(graphics, rightX, lineY(5), columnW, Tr.s("screen.dynamicvillages.mayor.stat.food", "Food"), entry.hunger(), 0xFFE58A32);
            drawMiniStat(graphics, textX, lineY(6), columnW, Tr.s("screen.dynamicvillages.mayor.stat.happiness", "Happiness"), entry.wellbeing(), 0xFF4CCB68);
            drawMiniStat(graphics, rightX, lineY(6), columnW, Tr.s("screen.dynamicvillages.mayor.stat.intellect", "Intellect"), entry.intelligence(), 0xFF4B85DE);
        } else {
            drawMiniStat(graphics, textX, lineY(5), textW, Tr.s("screen.dynamicvillages.mayor.stat.health", "Health"), entry.health(), 0xFFE64B45);
            drawMiniStat(graphics, textX, lineY(6), textW, Tr.s("screen.dynamicvillages.mayor.stat.food", "Food"), entry.hunger(), 0xFFE58A32);
            drawMiniStat(graphics, textX, lineY(7), textW, Tr.s("screen.dynamicvillages.mayor.stat.happiness", "Happiness"), entry.wellbeing(), 0xFF4CCB68);
            drawMiniStat(graphics, textX, lineY(8), textW, Tr.s("screen.dynamicvillages.mayor.stat.intellect", "Intellect"), entry.intelligence(), 0xFF4B85DE);
        }
    }

    private void drawMiniStat(GuiGraphics graphics, int x, int y, int width,
                              String label, int value, int color) {
        String valueText = value < 0 ? "?" : value + "%";
        graphics.drawString(font, label, x, y, MUTED, false);
        graphics.drawString(font, valueText, x + width - font.width(valueText), y, TEXT, false);
        int barX = x + 62;
        int barW = Math.max(12, width - 92);
        graphics.fill(barX, y + 2, barX + barW, y + 6, 0xFF090909);
        if (value >= 0) {
            int fill = Math.max(0, Math.min(barW - 2, value * (barW - 2) / 100));
            graphics.fill(barX + 1, y + 3, barX + 1 + fill, y + 5, color);
        }
    }

    // ---------------------------------------------------------------------
    // Clicks
    // ---------------------------------------------------------------------

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (selected >= 0 && inside(mouseX, mouseY, infoTab.backButton())) {
            selected = -1;
            return true;
        }
        if (selected >= 0 && inside(mouseX, mouseY, infoTab.locateButton())) {
            List<VillagerStatsEntry> villagers = menu.snapshot().villagers();
            if (selected < villagers.size()) {
                PacketDistributor.sendToServer(new LocateVillagerPayload(
                        menu.mayorId(), villagers.get(selected).id()));
            }
            return true;
        }
        if (selected >= 0 && button == 0 && clickHome(mouseX, mouseY)) {
            return true;
        }
        if (selected < 0 && inside(mouseX, mouseY, list.frame())) {
            int hit = list.at(mouseX, mouseY);
            if (hit >= 0) selected = orderedIndexes().get(hit);
            return true;
        }
        return false;
    }

    /** "Home: ..." on a villager's card opens that house's card. */
    private boolean clickHome(double mouseX, double mouseY) {
        List<VillagerStatsEntry> villagers = menu.snapshot().villagers();
        if (selected < 0 || selected >= villagers.size()) return false;
        Box card = card();
        int textX = card.x() + 9;
        int textW = card.w() - 18;
        if (!inside(mouseX, mouseY, textX - 2, lineY(2) - 2, textW + 2, 11)) return false;
        int home = infoTab.buildings().homeOf(villagers.get(selected).id());
        if (home < 0) return false;
        infoTab.showBuilding(home);
        return true;
    }
}
