package com.alex.test.ui.screen.mayor;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.performance.PerformanceOption.Group;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Items;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * Settings > Performance (a tab of its own before): Server | This computer, under the Settings tab's own buttons. Server is
 * {@link MayorPerformancePage} (world-wide options, server owner only). This computer holds the settings saved
 * on this computer only ({@link ClientConfig}): "Villager limbs" (moved here from Village rules, 10-22) and
 * "Village border" (12-04: hides the blue wall at village edges).
 */
final class PerformanceTab extends MayorPart {

    /** This computer's first row, from the page's top: under two lines, as on the Server side. */
    private static final int CLIENT_ROWS_Y = 24;
    /** The "Village border" row, under "Villager limbs", 2 px apart as on Village rules. */
    private static final int BORDER_ROW_Y = CLIENT_ROWS_Y + RULE_ROW_H + 2;

    private Group section = Group.SERVER;
    /** Ticks since the Server page last asked the server. */
    private int askTicks;
    private final MayorPerformancePage server;

    PerformanceTab(MayorStatsScreen screen) {
        super(screen);
        server = new MayorPerformancePage(screen);
    }

    /** The tab was opened: drop the last answer (maybe another world's), then ask. */
    void opened() {
        askTicks = 0;
        server.open();
    }

    /** Server | This computer, under the Settings buttons. */
    private Box groupButton(Group group) {
        return layout().share(underBox(barBox(), SUBNAV_H), group == Group.SERVER ? 0 : 1, 2);
    }

    /** The page under those two buttons. */
    private Box pageBox() {
        return belowBox(underBox(barBox(), SUBNAV_H));
    }

    /** The bottom of what the tab shows now, for the screen's page scroll. */
    int pageBottom() {
        return pageBox().y() - top() + (section == Group.SERVER ? MayorPerformancePage.height() : BORDER_ROW_Y + RULE_ROW_H);
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = innerX();
        int y = pageBox().y();
        int width = innerW();
        for (Group group : Group.values()) {
            drawBarButton(graphics, groupButton(group), null, group.title(), section == group, mouseX, mouseY);
        }
        if (section == Group.SERVER) {
            server.render(graphics, x, y, width, mouseX, mouseY);
        } else {
            renderThisComputer(graphics, x, y, width, mouseX, mouseY);
        }
    }

    /** Settings saved on this computer: they change only this player's game, at once, and need no server. */
    private void renderThisComputer(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.performance.client_text",
                "These change only your own game, on this computer."), width - 4), x + 2, y, MUTED, false);
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.mayor.performance.client_others",
                "Other players pick their own."), width - 4), x + 2, y + 11, DIM, false);
        int rowY = y + CLIENT_ROWS_Y;
        ClientConfig.LimbStyle limbs = ClientConfig.limbStyle();
        drawRuleRow(graphics, x, rowY, width, Items.ARMOR_STAND, Tr.s("screen.dynamicvillages.mayor.rule.limbs", "Villager limbs"),
                limbs == ClientConfig.LimbStyle.SMOOTH ? Tr.s("screen.dynamicvillages.mayor.rule.limbs.smooth", "Arms and legs bend in a curve")
                        : Tr.s("screen.dynamicvillages.mayor.rule.limbs.blocky", "Straight boxes, like classic"),
                ruleWord(limbs.label()), limbs == ClientConfig.LimbStyle.SMOOTH, mouseX, mouseY);
        if (inside(mouseX, mouseY, x, rowY, width, RULE_ROW_H)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.tip.limbs", "How villagers' arms and legs look.\nSmooth: they bend in a curve.\nBlocky: straight boxes, like\nclassic Minecraft. Only you see it."))));
        }
        int borderY = y + BORDER_ROW_Y;
        boolean border = ClientConfig.showVillageBorder();
        drawRuleRow(graphics, x, borderY, width, Items.LIGHT_BLUE_STAINED_GLASS_PANE,
                Tr.s("screen.dynamicvillages.mayor.rule.border", "Village border"),
                border ? Tr.s("screen.dynamicvillages.mayor.rule.border.on", "Blue wall at the village edge")
                        : Tr.s("screen.dynamicvillages.mayor.rule.border.off", "Hidden"),
                ruleWord(border ? "On" : "Off"), border, mouseX, mouseY);
        if (inside(mouseX, mouseY, x, borderY, width, RULE_ROW_H)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.tip.border",
                    "The blue wall at the village edge,\nseen when you walk near it.\nOff hides it. Only you see it."))));
        }
    }

    boolean mouseClicked(double mouseX, double mouseY) {
        int x = innerX();
        int y = pageBox().y();
        if (inside(mouseX, mouseY, groupButton(Group.SERVER))) {
            // Back to Server: ask at once instead of showing a value up to 2 s old.
            if (section != Group.SERVER) {
                section = Group.SERVER;
                askTicks = 0;
                server.ask();
            }
            return true;
        }
        if (inside(mouseX, mouseY, groupButton(Group.CLIENT))) {
            section = Group.CLIENT;
            return true;
        }
        if (section == Group.CLIENT) {
            int width = innerW();
            // The row's button, where drawRuleRow puts it (as on Village rules, where this row was before).
            if (inside(mouseX, mouseY, x + width - RULE_TOGGLE_W - 6, y + CLIENT_ROWS_Y + 5, RULE_TOGGLE_W, 18)) {
                ClientConfig.setLimbStyle(ClientConfig.limbStyle().next());
                return true;
            }
            // The Village border row's button, one row lower.
            if (inside(mouseX, mouseY, x + width - RULE_TOGGLE_W - 6, y + BORDER_ROW_Y + 5, RULE_TOGGLE_W, 18)) {
                ClientConfig.setShowVillageBorder(!ClientConfig.showVillageBorder());
                return true;
            }
            return false;
        }
        return server.mouseClicked(mouseX, mouseY, x, y, innerW());
    }

    /** Every client tick while this tab shows: the Server page asks again every 2 s (a command or the safety cut-out may change a value). */
    void tick() {
        if (section != Group.SERVER) return;
        if (++askTicks >= 40) {
            askTicks = 0;
            server.ask();
        }
    }
}
