package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillagerLogs;
import com.alex.test.network.VillagerLogsPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import com.alex.test.network.compat.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The villager screen's Logs tab, for operators only (tabs round B of
 * docs/features/village-life/2026-12-04-villager-diary-and-work-reasons.plan.md): a "Now" line,
 * then the raw diary lines from the server, small, newest at the bottom, scrolled to the end
 * when they arrive. Refresh asks again; Copy puts everything on the clipboard for a bug report.
 * The server checks the permission on every request; this page only asks.
 */
final class LogsPage {

    private static final float SCALE = 0.75F;
    private static final int PAD = 6, BUTTON_H = 14, SCROLLBAR = 3;

    private final Font font;
    private final int villagerId;
    private int shownVersion = -1;
    private boolean asked;
    /** Wrapped lines in small text, rebuilt when an answer arrives or the width changes. */
    private List<FormattedCharSequence> lines = List.of();
    private List<FormattedCharSequence> nowLines = List.of();
    private int builtWidth = -1;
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
        PacketDistributor.sendToServer(new VillagerLogsPayloads.Request(villagerId));
    }

    void render(GuiGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
        if (!asked) request();
        int textWidth = (int) ((width - PAD * 2 - SCROLLBAR - 2) / SCALE);
        boolean fresh = ClientVillagerLogs.villagerId() == villagerId;
        if (fresh && (ClientVillagerLogs.version() != shownVersion || textWidth != builtWidth)) {
            if (ClientVillagerLogs.version() != shownVersion) stickToEnd = true;
            shownVersion = ClientVillagerLogs.version();
            builtWidth = textWidth;
            nowLines = font.split(Component.literal(ClientVillagerLogs.now()).withStyle(s -> s.withColor(VillagerScreen.COL_ACCENT)), textWidth);
            List<FormattedCharSequence> out = new ArrayList<>();
            for (String line : ClientVillagerLogs.lines()) {
                out.addAll(font.split(Component.literal(line).withStyle(s -> s.withColor(colour(line))), textWidth));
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
        graphics.drawString(font, Tr.c("screen.dynamicvillages.logs.title", "Logs (operators only)"),
                x + PAD, y + PAD + 1, VillagerScreen.COL_MUTED, false);

        int small = Math.round(font.lineHeight * SCALE);
        int top = y + PAD + BUTTON_H + 3;
        if (!fresh) {
            graphics.drawString(font, Tr.c("screen.dynamicvillages.logs.asking", "Asking the server..."),
                    x + PAD, top, VillagerScreen.COL_MUTED, false);
            return;
        }
        top = drawSmall(graphics, nowLines, 0, nowLines.size(), x + PAD, top, small) + 3;
        graphics.fill(x + PAD, top - 2, x + width - PAD, top - 1, VillagerScreen.COL_SLOT_OUTLINE);
        int bottom = y + height - PAD;
        int visible = Math.max(1, (bottom - top) / small);
        int max = Math.max(0, lines.size() - visible);
        lastMax = max;
        if (stickToEnd) scroll = max;
        scroll = com.alex.test.compat.J21.clamp(scroll, 0, max);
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

    /** Draws lines {@code from} to {@code to} at {@link #SCALE}; returns the y under the last. */
    private int drawSmall(GuiGraphics graphics, List<FormattedCharSequence> list, int from, int to, int x, int y, int step) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(SCALE, SCALE, 1.0F);
        for (int i = from; i < to; i++) {
            graphics.drawString(font, list.get(i), 0, Math.round((i - from) * step / SCALE), VillagerScreen.COL_TEXT, false);
        }
        graphics.pose().popPose();
        return y + (to - from) * step;
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int width, Component label, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + BUTTON_H;
        graphics.fill(x, y, x + width, y + BUTTON_H, hovered ? 0xFF666666 : VillagerScreen.COL_OUTLINE);
        graphics.fill(x + 1, y + 1, x + width - 1, y + BUTTON_H - 1, hovered ? VillagerScreen.COL_SLOT_HOVER : VillagerScreen.COL_ROW);
        graphics.drawCenteredString(font, label, x + width / 2, y + 3, VillagerScreen.COL_TEXT);
    }

    /** True when the click hit Refresh or Copy. */
    boolean mouseClicked(double mouseX, double mouseY) {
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
        scroll = com.alex.test.compat.J21.clamp(scroll - (int) Math.signum(scrollY) * 3, 0, lastMax);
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
