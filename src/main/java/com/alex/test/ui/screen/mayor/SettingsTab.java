package com.alex.test.ui.screen.mayor;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.alex.test.Tr;
import com.alex.test.network.MayorTradePayloads;
import com.alex.test.network.RaidPayloads;
import com.alex.test.village.DefenderTeamRules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Settings tab: Village rules | Professions | Theme | Performance on top. Theme and Performance were tabs of
 * their own; they are sections here so the tab row has room. Their pages ({@link ThemeTab}, {@link PerformanceTab})
 * start under these four buttons, as the rules do. Village rules has a page of its own, Raids, that
 * shows instead of the rules while open. It is a flag here, so the screen's page stays RULES and nothing
 * resets the scroll by itself: it opens at the top and gives back {@link #rulesScroll}.
 */
final class SettingsTab extends MayorPart {

    enum Section { VILLAGE, PROFESSIONS, THEME, PERFORMANCE }

    /** Where the four buttons sit, and where every section's page starts under them. */
    static final int BUTTONS_Y = 61;
    static final int PAGE_Y = 88;
    private static final int BUTTON_GAP = 6;

    private Section section = Section.VILLAGE;
    /** Village rules > Raids row clicked: the Raids page (history, fame) shows instead of the rules. */
    private boolean raidsOpen;
    /**
     * How far the Village rules page was scrolled when Raids or Professions opened: Raids opens at the top
     * (its back link would be hidden under the tabs), and every way back to the rules lands where you were.
     */
    private int rulesScroll;

    private final VillageRulesPage rules;
    private final RaidsPage raids;
    private final ProfessionSettingsPage professions;

    SettingsTab(MayorStatsScreen screen) {
        super(screen);
        rules = new VillageRulesPage(screen, this);
        raids = new RaidsPage(screen, this);
        professions = new ProfessionSettingsPage(screen, this);
    }

    ProfessionSettingsPage professions() {
        return professions;
    }

    Section section() {
        return section;
    }

    MayorStatsScreen.Page page() {
        return switch (section) {
            case VILLAGE -> MayorStatsScreen.Page.RULES;
            case PROFESSIONS -> professions.subPageOpen() ? MayorStatsScreen.Page.MINER : MayorStatsScreen.Page.PROFESSIONS;
            case THEME -> MayorStatsScreen.Page.THEME;
            case PERFORMANCE -> MayorStatsScreen.Page.PERFORMANCE;
        };
    }

    /** The Settings tab was opened from another tab: Performance asks the server at once. */
    void opened() {
        if (section == Section.PERFORMANCE) screen.performance().opened();
    }

    /** Every client tick while Settings shows: Performance asks again every 2 s, Theme's preview villagers age. */
    void tick() {
        if (section == Section.PERFORMANCE) screen.performance().tick();
        else if (section == Section.THEME) screen.theme().tick();
    }

    private static String label(Section each) {
        return switch (each) {
            case VILLAGE -> Tr.s("screen.dynamicvillages.mayor.settings.village_rules", "Village rules");
            case PROFESSIONS -> Tr.s("screen.dynamicvillages.mayor.professions_tab", "Professions");
            case THEME -> Tr.s("screen.dynamicvillages.mayor.tab.theme", "Theme");
            case PERFORMANCE -> Tr.s("screen.dynamicvillages.mayor.tab.performance", "Performance");
        };
    }

    /** Each of the four buttons: the body's inner width shared out, {@link #BUTTON_GAP} apart. */
    private int buttonW() {
        return (innerW() - BUTTON_GAP * 3) / 4;
    }

    private int buttonX(Section each) {
        return left() + CONTENT_X + 6 + each.ordinal() * (buttonW() + BUTTON_GAP);
    }

    /** The section button under the mouse, or null. */
    private Section buttonAt(double mouseX, double mouseY) {
        for (Section each : Section.values()) {
            if (inside(mouseX, mouseY, buttonX(each), top() + BUTTONS_Y, buttonW(), SUBNAV_H)) return each;
        }
        return null;
    }

    /** The bottom of what Village rules shows now (the rules or Raids), for the screen's page scroll. */
    int pageBottom() {
        if (raidsOpen) return raids.contentBottom();
        return VillageRulesPage.RULES_BOTTOM;
    }

    void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int y = top();
        for (Section each : Section.values()) {
            drawSegment(graphics, buttonX(each), y + BUTTONS_Y, buttonW(), section == each,
                    trim(label(each), buttonW() - 6), mouseX, mouseY);
        }

        if (section == Section.THEME) {
            screen.theme().render(graphics, mouseX, mouseY);
        } else if (section == Section.PERFORMANCE) {
            screen.performance().render(graphics, mouseX, mouseY);
        } else if (section == Section.PROFESSIONS) {
            professions.render(graphics, mouseX, mouseY);
        } else if (raidsOpen) {
            raids.render(graphics);
        } else {
            rules.render(graphics, mouseX, mouseY);
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        Section clicked = buttonAt(mouseX, mouseY);
        if (clicked == Section.VILLAGE) {
            // Back from Raids or another section to the rules, where you were.
            boolean backToRules = section != Section.VILLAGE || raidsOpen;
            section = Section.VILLAGE;
            raidsOpen = false;
            professions.closeSubPages();
            if (backToRules) screen.setPageScroll(rulesScroll);
            return true;
        }
        if (clicked != null) {
            // Leaving the rules themselves: remember where they were (Raids already did).
            if (section == Section.VILLAGE && !raidsOpen) rulesScroll = screen.pageScroll();
            boolean changed = clicked != section;
            section = clicked;
            if (changed && clicked == Section.PERFORMANCE) screen.performance().opened();
            return true;
        }
        if (section == Section.THEME) return screen.theme().mouseClicked(mouseX, mouseY, button);
        if (section == Section.PERFORMANCE) return screen.performance().mouseClicked(mouseX, mouseY);
        if (section == Section.PROFESSIONS) return professions.mouseClicked(mouseX, mouseY, button);
        // The Raids page: only its "< Village rules" link does anything.
        if (raidsOpen) return raids.mouseClicked(mouseX, mouseY);
        return rules.mouseClicked(mouseX, mouseY, button);
    }

    /** Village rules with its Raids page open (the Overview's Raids card). */
    void showRaids() {
        if (section != Section.VILLAGE) professions.closeSubPages();
        section = Section.VILLAGE;
        if (!raidsOpen) openRaids();
    }

    /** Opened at the top, whatever the rules page was scrolled to. */
    void openRaids() {
        raidsOpen = true;
        rulesScroll = screen.pageScroll();
        screen.setPageScroll(0);
        ClientPacketDistributor.sendToServer(new RaidPayloads.RequestInfo(menu.mayorId()));
    }

    void closeRaids() {
        raidsOpen = false;
        screen.setPageScroll(rulesScroll);
    }

    /** Sends the defender team rules to the server and shows them at once (Village rules and a defender job's page). */
    void sendDefenderTeams(DefenderTeamRules teams) {
        ClientPacketDistributor.sendToServer(new MayorTradePayloads.SetDefenderTeams(menu.mayorId(), teams));
        menu.setDefenderTeamsLocally(teams);
    }
}
