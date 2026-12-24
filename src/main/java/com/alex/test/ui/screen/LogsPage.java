package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillagerLogs;
import com.alex.test.network.VillagerLogsPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.alex.test.client.gui.LegacyGui;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The villager screen's Logs tab, for operators only (tabs round B of
 * docs/features/village-life/2026-12-04-villager-diary-and-work-reasons.plan.md): a "Now" line,
 * then the raw diary lines from the server, small, newest at the bottom, scrolled to the end
 * when they arrive. Refresh asks again; Copy puts everything on the clipboard for a bug report.
 * The search box (in the strip beside the tabs, above the window, so the log keeps its room) shows only the lines that contain what is typed (any case),
 * e.g. "FOOD" or "WHY"; it keeps its text between villagers, so one search can be checked on
 * several of them. Esc in the box empties it first.
 * The server checks the permission on every request; this page only asks.
 */
final class LogsPage {

    private static final float SCALE = 0.75F;
    private static final int PAD = 6, BUTTON_H = 14, SCROLLBAR = 3, MAX_QUERY = 64;
    static final int SEARCH_H = BUTTON_H;
    /** The search text, kept between villagers and screens. */
    private static String query = "";

    private final Font font;
    private final int villagerId;
    private int shownVersion = -1;
    private boolean asked;
    /** Wrapped lines in small text, rebuilt when an answer arrives or the width changes. */
    private List<FormattedCharSequence> lines = List.of();
    private List<FormattedCharSequence> nowLines = List.of();
    private int builtWidth = -1;
    private String builtQuery = "";
    private int matches;
    private boolean searchFocused;
    private int searchX, searchY, searchW;
    private int scroll;
    private boolean stickToEnd = true;
    private int lastMax;
    /** Last frame's buttons (screen coordinates): clicks read what was drawn. */
    private int refreshX, copyX, buttonY, refreshW, copyW;

    LogsPage(Font font, int villagerId) {
        this.font = font;
        this.villagerId = villagerId;
    }

    /** Asks the server for the logs (tab opened, Refresh). */
    void request() {
        asked = true;
        ClientPacketDistributor.sendToServer(new VillagerLogsPayloads.Request(villagerId));
    }

    void render(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
        if (!asked) request();
        int textWidth = (int) ((width - PAD * 2 - SCROLLBAR - 2) / SCALE);
        boolean fresh = ClientVillagerLogs.villagerId() == villagerId;
        if (fresh && (ClientVillagerLogs.version() != shownVersion || textWidth != builtWidth || !query.equals(builtQuery))) {
            if (ClientVillagerLogs.version() != shownVersion || !query.equals(builtQuery)) stickToEnd = true;
            shownVersion = ClientVillagerLogs.version();
            builtWidth = textWidth;
            builtQuery = query;
            nowLines = font.split(Component.literal(ClientVillagerLogs.now()).withColor(VillagerScreen.COL_ACCENT), textWidth);
            List<FormattedCharSequence> out = new ArrayList<>();
            String find = query.trim().toLowerCase(Locale.ROOT);
            matches = 0;
            for (String line : ClientVillagerLogs.lines()) {
                if (!find.isEmpty() && !line.toLowerCase(Locale.ROOT).contains(find)) continue;
                matches++;
                out.addAll(font.split(Component.literal(line).withColor(colour(line)), textWidth));
            }
            lines = out;
        }

        // Buttons on the top right: Refresh, Copy.
        Component refresh = Tr.c("screen.dynamicvillages.logs.refresh", "Refresh");
        Component copy = Tr.c("screen.dynamicvillages.logs.copy", "Copy");
        refreshW = font.width(refresh) + 10;
        copyW = font.width(copy) + 10;
        buttonY = y + PAD - 2;
        copyX = x + width - PAD - copyW;
        refreshX = copyX - 3 - refreshW;
        drawButton(graphics, refreshX, buttonY, refreshW, refresh, mouseX, mouseY);
        drawButton(graphics, copyX, buttonY, copyW, copy, mouseX, mouseY);
        LegacyGui.text(graphics, font, Tr.c("screen.dynamicvillages.logs.title", "Logs (operators only)"),
                x + PAD, y + PAD + 1, VillagerScreen.COL_MUTED, false);

        int small = Math.round(font.lineHeight * SCALE);
        if (searchW > 0) drawSearch(graphics, mouseX, mouseY);
        int top = y + PAD + BUTTON_H + 3;
        if (!fresh) {
            LegacyGui.text(graphics, font, Tr.c("screen.dynamicvillages.logs.asking", "Asking the server..."),
                    x + PAD, top, VillagerScreen.COL_MUTED, false);
            return;
        }
        top = drawSmall(graphics, nowLines, 0, nowLines.size(), x + PAD, top, small) + 3;
        if (!builtQuery.isBlank() && matches == 0) {
            graphics.fill(x + PAD, top - 2, x + width - PAD, top - 1, VillagerScreen.COL_SLOT_OUTLINE);
            LegacyGui.text(graphics, font, Tr.c("screen.dynamicvillages.logs.no_match", "No lines match."),
                    x + PAD, top + 2, VillagerScreen.COL_MUTED, false);
            return;
        }
        graphics.fill(x + PAD, top - 2, x + width - PAD, top - 1, VillagerScreen.COL_SLOT_OUTLINE);
        int bottom = y + height - PAD;
        int visible = Math.max(1, (bottom - top) / small);
        int max = Math.max(0, lines.size() - visible);
        lastMax = max;
        if (stickToEnd) scroll = max;
        scroll = Math.clamp(scroll, 0, max);
        graphics.enableScissor(x + 1, top, x + width - 1, bottom);
        drawSmall(graphics, lines, scroll, Math.min(lines.size(), scroll + visible), x + PAD, top, small);
        graphics.disableScissor();
        if (lines.size() > visible) {
            int trackHeight = bottom - top;
            int barHeight = Math.max(10, trackHeight * visible / lines.size());
            int barTop = top + (trackHeight - barHeight) * scroll / Math.max(1, max);
            int barX = x + width - PAD + 2 - SCROLLBAR;
            graphics.fill(barX, top, barX + SCROLLBAR, bottom, VillagerScreen.COL_TRACK);
            graphics.fill(barX, barTop, barX + SCROLLBAR, barTop + barHeight, VillagerScreen.COL_OUTLINE);
        }
    }

    /**
     * Where the search box goes this frame: the free strip right of the tabs. It is inside the
     * window's width and the tab row is always kept on screen, so it fits at every GUI scale.
     * A width under 40 hides it.
     */
    void placeSearch(int x, int y, int width) {
        searchX = x;
        searchY = y;
        searchW = width >= 40 ? width : 0;
        if (searchW == 0) searchFocused = false;
    }

    private void drawSearch(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        boolean hovered = mouseX >= searchX && mouseX < searchX + searchW && mouseY >= searchY && mouseY < searchY + BUTTON_H;
        graphics.fill(searchX, searchY, searchX + searchW, searchY + BUTTON_H,
                searchFocused ? VillagerScreen.COL_ACCENT : hovered ? 0xFF666666 : VillagerScreen.COL_OUTLINE);
        graphics.fill(searchX + 1, searchY + 1, searchX + searchW - 1, searchY + BUTTON_H - 1, VillagerScreen.COL_SLOT);
        int textX = searchX + 4, textY = searchY + 3, room = searchW - 8;
        if (query.isEmpty() && !searchFocused) {
            LegacyGui.text(graphics, font, Tr.c("screen.dynamicvillages.logs.search", "Search the logs..."), textX, textY, VillagerScreen.COL_MUTED, false);
            return;
        }
        String shown = query;
        // A long search shows its end, where the typing is.
        while (shown.length() > 0 && font.width(shown + "_") > room) shown = shown.substring(1);
        LegacyGui.text(graphics, font, shown, textX, textY, VillagerScreen.COL_TEXT, false);
        if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
            LegacyGui.text(graphics, font, "_", textX + font.width(shown), textY, VillagerScreen.COL_TEXT, false);
        }
        if (!query.isBlank() && ClientVillagerLogs.villagerId() == villagerId) {
            String count = matches + " / " + ClientVillagerLogs.lines().size();
            int countX = searchX + searchW - 4 - font.width(count);
            if (countX > textX + font.width(shown) + 8) LegacyGui.text(graphics, font, count, countX, textY, VillagerScreen.COL_MUTED, false);
        }
    }

    /** Typing in the search box. True when the key was used (so E or the hotbar keys don't act). */
    boolean keyPressed(int keyCode) {
        if (!searchFocused) return false;
        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (query.isEmpty()) searchFocused = false;
            else query = "";
            return true;
        }
        if (keyCode == InputConstants.KEY_BACKSPACE) {
            if (!query.isEmpty()) query = LegacyGui.hasControlDown() ? "" : query.substring(0, query.length() - 1);
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            searchFocused = false;
            return true;
        }
        // Ctrl+V alone, as the game's own paste test (the screen hands over the key only, so the held keys are asked now).
        if (keyCode == InputConstants.KEY_V && LegacyGui.hasControlDown() && !LegacyGui.hasShiftDown() && !LegacyGui.hasAltDown()) {
            add(Minecraft.getInstance().keyboardHandler.getClipboard());
            return true;
        }
        return true;
    }

    boolean charTyped(char c) {
        if (!searchFocused) return false;
        if (c >= ' ' && c != 127) add(String.valueOf(c));
        return true;
    }

    private void add(String text) {
        String clean = text.replaceAll("[\\p{Cntrl}]", "");
        query = (query + clean).substring(0, Math.min(MAX_QUERY, query.length() + clean.length()));
    }

    /** Draws lines {@code from} to {@code to} at {@link #SCALE}; returns the y under the last. */
    private int drawSmall(GuiGraphicsExtractor graphics, List<FormattedCharSequence> list, int from, int to, int x, int y, int step) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(SCALE, SCALE);
        for (int i = from; i < to; i++) {
            LegacyGui.text(graphics, font, list.get(i), 0, Math.round((i - from) * step / SCALE), VillagerScreen.COL_TEXT, false);
        }
        graphics.pose().popMatrix();
        return y + (to - from) * step;
    }

    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int width, Component label, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + BUTTON_H;
        graphics.fill(x, y, x + width, y + BUTTON_H, hovered ? 0xFF666666 : VillagerScreen.COL_OUTLINE);
        graphics.fill(x + 1, y + 1, x + width - 1, y + BUTTON_H - 1, hovered ? VillagerScreen.COL_SLOT_HOVER : VillagerScreen.COL_ROW);
        LegacyGui.centeredText(graphics, font, label, x + width / 2, y + 3, VillagerScreen.COL_TEXT);
    }

    /** True when the click hit Refresh, Copy or the search box (a click anywhere else leaves the box). */
    boolean mouseClicked(double mouseX, double mouseY) {
        boolean onSearch = searchW > 0 && mouseX >= searchX && mouseX < searchX + searchW && mouseY >= searchY && mouseY < searchY + BUTTON_H;
        searchFocused = onSearch;
        if (onSearch) return true;
        if (mouseY < buttonY || mouseY >= buttonY + BUTTON_H) return false;
        if (mouseX >= refreshX && mouseX < refreshX + refreshW) {
            click();
            request();
            return true;
        }
        if (mouseX >= copyX && mouseX < copyX + copyW) {
            click();
            StringBuilder all = new StringBuilder(ClientVillagerLogs.now()).append('\n');
            if (ClientVillagerLogs.villagerId() == villagerId) {
                for (String line : ClientVillagerLogs.lines()) all.append(line).append('\n');
            }
            Minecraft.getInstance().keyboardHandler.setClipboard(all.toString());
            return true;
        }
        return false;
    }

    void mouseScrolled(double scrollY) {
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY) * 3, 0, lastMax);
        // Scrolled back to the bottom: follow new lines again.
        stickToEnd = scroll >= lastMax;
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** Problem lines stand out: why it stopped, failures and give-ups in red, overrides in gold. */
    private static int colour(String line) {
        if (line.contains(" WHY ") || line.contains("FAIL") || line.contains("STUCK") || line.contains("ABANDON")
                || line.contains("UNREACHABLE")) {
            return WorkReasonText.COL_STUCK;
        }
        if (line.contains("OVERRIDE")) return WorkReasonText.COL_WAITING;
        return VillagerScreen.COL_MUTED;
    }
}
