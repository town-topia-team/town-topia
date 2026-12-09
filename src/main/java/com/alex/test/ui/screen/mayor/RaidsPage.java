package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.client.ClientRaidInfo;
import com.alex.test.network.RaidPayloads;
import com.alex.test.village.raid.RaidDifficulty;
import com.alex.test.village.raid.RaidOmenMath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/** Settings > Village rules > Raids: how things stand, fame, and the last raids. */
final class RaidsPage extends MayorPart {

    /** The page's top, its "< Village rules" link. */
    private static final int PAGE_Y = 88;

    private final SettingsTab settings;
    /** Where the Difficulty row was last laid out, for clicks; -1 before the first layout. */
    private int difficultyRowY = -1;

    RaidsPage(MayorStatsScreen screen, SettingsTab settings) {
        super(screen);
        this.settings = settings;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        walk(graphics);
    }

    private int mouseX, mouseY;

    /**
     * The page's bottom edge, from the window's top, for the screen's page scroll: a long raid list
     * scrolls, a short page does not. Measured by the same steps that draw it, so the two agree.
     */
    int contentBottom() {
        return walk(null) - top();
    }

    /** Lays the page out from its top, drawing it when {@code graphics} is given; returns its last line's bottom. */
    private int walk(@Nullable GuiGraphics graphics) {
        boolean draw = graphics != null;
        int x = left() + CONTENT_X + 6;
        int y = top() + PAGE_Y;
        int width = innerW();
        int mayor = menu.mayorId();
        if (draw) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.village_rules", "< Village rules"), x, y, GOLD, false);
            graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.raids", "Raids"), x, y + 18, TEXT, false);
        }
        int lineY = y + 31;
        for (FormattedCharSequence line : font.split(Component.literal(ClientRaidInfo.status(mayor)), width - 4)) {
            if (draw) graphics.drawString(font, line, x + 2, lineY, MUTED, false);
            lineY += 10;
        }

        // How hard raids are (Normal, Hard, Very hard); the server may not allow the harder ones.
        lineY += 4;
        difficultyRowY = lineY;
        if (draw) {
            RaidDifficulty difficulty = ClientRaidInfo.difficulty(mayor);
            boolean allowed = ClientRaidInfo.hardAllowed(mayor);
            String desc = !allowed
                    ? Tr.s("screen.dynamicvillages.mayor.raids.difficulty.off", "The server keeps raids at Normal")
                    : switch (difficulty) {
                        case NORMAL -> Tr.s("screen.dynamicvillages.mayor.raids.difficulty.normal", "Raids sized to the village");
                        case HARD -> Tr.s("screen.dynamicvillages.mayor.raids.difficulty.hard", "Raids half as big again");
                        case VERY_HARD -> Tr.s("screen.dynamicvillages.mayor.raids.difficulty.very_hard", "Raids twice as big");
                    };
            drawRuleRow(graphics, x, lineY, width, Items.IRON_SWORD,
                    Tr.s("screen.dynamicvillages.mayor.raids.difficulty", "Difficulty"), desc,
                    Tr.s("screen.dynamicvillages.mayor.raids.difficulty." + difficulty.name().toLowerCase(java.util.Locale.ROOT) + ".label",
                            difficulty.label()),
                    difficulty.isHard(), allowed && ClientRaidInfo.isFor(mayor), mouseX, mouseY);
        }
        lineY += RULE_ROW_H + 6;
        if (draw) {
            int fame = ClientRaidInfo.fame(mayor);
            graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.raids.fame_value", "Fame %s / 100", fame),
                    x, lineY, TEXT, false);
            int barX = x + 92;
            int barW = width - 94;
            graphics.fill(barX, lineY + 1, barX + barW, lineY + 7, PANEL_BORDER);
            graphics.fill(barX + 1, lineY + 2, barX + 1 + Math.round((barW - 2) * Math.min(1f, fame / 100f)),
                    lineY + 6, GOLD);
        }
        lineY += 12;
        for (FormattedCharSequence line : font.split(Tr.c("screen.dynamicvillages.mayor.raids.fame", "Won raids make the village famous: more nomads come, and bigger raids. Fame fades slowly."),
                width - 4)) {
            if (draw) graphics.drawString(font, line, x + 2, lineY, MUTED, false);
            lineY += 10;
        }

        lineY += 6;
        if (draw) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.past_raids", "Past raids"), x, lineY, GOLD, false);
            String totals = ClientRaidInfo.totals(mayor);
            graphics.drawString(font, totals, x + width - font.width(totals), lineY, MUTED, false);
        }
        lineY += 13;
        int bestOmen = ClientRaidInfo.bestOmen(mayor);
        if (bestOmen > 0) {
            if (draw) {
                graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.raids.best_omen", "Strongest Bad Omen beaten: %s", RaidOmenMath.roman(bestOmen)),
                        x + 2, lineY, MUTED, false);
            }
            lineY += 13;
        }
        List<String> history = ClientRaidInfo.history(mayor);
        if (history.isEmpty()) {
            if (draw) graphics.drawString(font, Tr.s("screen.dynamicvillages.mayor.none_yet", "None yet."), x + 2, lineY, MUTED, false);
            return lineY + 9;
        }
        for (String entry : history) {
            if (draw) {
                graphics.fill(x, lineY - 2, x + width, lineY + 10, ROW);
                graphics.drawString(font, trim(entry, width - 6), x + 3, lineY, TEXT, false);
            }
            lineY += 13;
        }
        // The last row's background ends 3 px above the next row's start.
        return lineY - 3;
    }

    /** Only the "< Village rules" link does anything; the rest of the page swallows nothing. */
    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inside(mouseX, mouseY, left() + CONTENT_X + 6, top() + PAGE_Y, 90, 12)) {
            settings.closeRaids();
            return true;
        }
        int mayor = menu.mayorId();
        int buttonX = left() + CONTENT_X + 6 + innerW() - RULE_TOGGLE_W - 6;
        if (difficultyRowY >= 0 && inside(mouseX, mouseY, buttonX, difficultyRowY + 5, RULE_TOGGLE_W, 18)) {
            // Not until the server has said the real setting, nor when it keeps raids at Normal.
            if (!ClientRaidInfo.isFor(mayor) || !ClientRaidInfo.hardAllowed(mayor)) return true;
            RaidDifficulty now = ClientRaidInfo.difficulty(mayor);
            RaidDifficulty next = button == 1 ? now.previous() : now.next();
            PacketDistributor.sendToServer(new RaidPayloads.SetDifficulty(mayor, next.ordinal()));
            ClientRaidInfo.setDifficultyLocally(mayor, next);
            return true;
        }
        return false;
    }
}
