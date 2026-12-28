package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Village Info tab: the Buildings and Villagers cards on top, and under them the open one's page
 * ({@link BuildingsPage} or {@link VillagersPage}). The two pages link to each other: a resident's line
 * opens that villager, a villager's home opens that house.
 */
final class InfoTab extends MayorPart {

    enum Section { BUILDINGS, VILLAGERS }

    private Section section = Section.BUILDINGS;
    private final BuildingsPage buildings;
    private final VillagersPage villagers;

    InfoTab(MayorStatsScreen screen) {
        super(screen);
        buildings = new BuildingsPage(screen, this);
        villagers = new VillagersPage(screen, this);
    }

    BuildingsPage buildings() {
        return buildings;
    }

    VillagersPage villagers() {
        return villagers;
    }

    MayorStatsScreen.Page page() {
        return section == Section.BUILDINGS
                ? buildings.selected() >= 0 ? MayorStatsScreen.Page.BUILDING_DETAIL : MayorStatsScreen.Page.BUILDINGS
                : villagers.selected() >= 0 ? MayorStatsScreen.Page.VILLAGER_DETAIL : MayorStatsScreen.Page.VILLAGERS;
    }

    boolean buildingListShown() {
        return section == Section.BUILDINGS && buildings.selected() < 0;
    }

    boolean buildingDetailShown() {
        return section == Section.BUILDINGS && buildings.selected() >= 0;
    }

    boolean villagerListShown() {
        return section == Section.VILLAGERS && villagers.selected() < 0;
    }

    /** The Buildings or Villagers list itself, nothing picked (a card or problem on the Overview). */
    void showList(Section target) {
        section = target;
        if (target == Section.BUILDINGS) buildings.back();
        else villagers.select(-1);
    }

    /** Opens one building's page (from the house screen's Back, or a villager's home). */
    void showBuilding(int index) {
        section = Section.BUILDINGS;
        buildings.select(index);
    }

    /** Opens one villager's card (from a resident's line on a house's page). */
    void showVillager(int index) {
        section = Section.VILLAGERS;
        villagers.select(index);
    }

    // ---------------------------------------------------------------------
    // The row over one building's or villager's card: Back, sometimes a green button, Locate
    // ---------------------------------------------------------------------

    private static final int BACK_W = 66;
    private static final int LOCATE_W = 72;

    Box navRow() {
        return underBox(barBox(), SUBNAV_H);
    }

    Box backButton() {
        Box row = navRow();
        return new Box(row.x(), row.y(), BACK_W, row.h());
    }

    Box locateButton() {
        Box row = navRow();
        return new Box(row.right() - LOCATE_W, row.y(), LOCATE_W, row.h());
    }

    /** The button left of Locate, as wide as its text ("Manage beds"). */
    Box manageButton(String label) {
        int w = font.width(label) + 20;
        return new Box(locateButton().x() - blockGap() - w, navRow().y(), w, navRow().h());
    }

    /** {@code manage}: the middle button's text, or null for none; greyed when {@code refused}. */
    void drawNav(GuiGraphics graphics, @Nullable String manage, boolean refused, int mouseX, int mouseY) {
        drawTextButton(graphics, backButton(), Tr.s("screen.dynamicvillages.mayor.back", "< Back"), false, true, mouseX, mouseY);
        if (manage != null) drawTextButton(graphics, manageButton(manage), manage, true, !refused, mouseX, mouseY);
        drawTextButton(graphics, locateButton(), Tr.s("screen.dynamicvillages.mayor.locate", "Locate"), true, true, mouseX, mouseY);
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        drawBarButton(graphics, barButton(0, 2), Items.BRICKS,
                menu.snapshot().buildingCount() == 1 ? Tr.s("screen.dynamicvillages.mayor.n_buildings_one", "1 Building")
                        : Tr.s("screen.dynamicvillages.mayor.n_buildings", "%s Buildings", menu.snapshot().buildingCount()),
                section == Section.BUILDINGS, mouseX, mouseY);
        drawBarButton(graphics, barButton(1, 2), Items.NAME_TAG,
                menu.snapshot().villagerCount() == 1 ? Tr.s("screen.dynamicvillages.mayor.n_of_villagers_one", "1 Villager")
                        : Tr.s("screen.dynamicvillages.mayor.n_of_villagers", "%s Villagers", menu.snapshot().villagerCount()),
                section == Section.VILLAGERS, mouseX, mouseY);

        if (section == Section.BUILDINGS) buildings.render(graphics, mouseX, mouseY);
        else villagers.render(graphics, mouseX, mouseY);
    }

    /** Hover boxes drawn after the window (the screen's render), outside any clipping. */
    void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (villagerListShown()) villagers.renderBadgeTooltip(graphics, mouseX, mouseY);
        if (buildingListShown()) buildings.renderProblemTooltip(graphics, mouseX, mouseY);
        if (buildingDetailShown()) buildings.renderHeaderStatTooltip(graphics, mouseX, mouseY);
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inside(mouseX, mouseY, barButton(0, 2))) {
            section = Section.BUILDINGS;
            buildings.back();
            return true;
        }
        if (inside(mouseX, mouseY, barButton(1, 2))) {
            section = Section.VILLAGERS;
            return true;
        }
        if (section == Section.BUILDINGS) return button == 0 && buildings.mouseClicked(mouseX, mouseY);
        return villagers.mouseClicked(mouseX, mouseY, button);
    }
}
