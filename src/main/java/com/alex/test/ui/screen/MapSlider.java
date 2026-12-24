package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.VillageMapPayloads;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.cartography.MapPage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.alex.test.client.gui.LegacyGui;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The village's history under the map: a slider over the days there is an old map of, today at its right end, and Play
 * to watch the village grow. An old map is asked for when it is wanted and kept while the window is open.
 */
final class MapSlider {

    static final int HEIGHT = 15;
    /** With one old map there is nothing to compare yet. */
    private static final int FEWEST = 2;
    private static final int DAY_W = 46, PLAY_W = 34;
    private static final long STEP_MS = 700, ASK_AGAIN_MS = 3000;

    private final VillageMapMenu menu;
    /** The day picked, or null for today. */
    @Nullable private Long picked;
    /** The old map on screen; the last one stays until the next is here. Null for today's. */
    @Nullable private MapPage shown;
    private boolean playing, sliding;
    private long steppedAt, askedDay, askedAt;
    private String news = "";
    private int left, top, width;

    MapSlider(VillageMapMenu menu) {
        this.menu = menu;
    }

    boolean isThere() { return menu.days().size() >= FEWEST; }
    boolean isPast() { return picked != null; }
    @Nullable MapPage shown() { return shown; }

    void toToday() {
        picked = null;
        playing = false;
    }

    /** Before every frame: moves Play along, asks for the map that is wanted and turns to it once it is here. */
    void update() {
        List<Long> days = menu.days();
        long now = System.currentTimeMillis();
        if (picked != null && (!isThere() || !days.contains(picked))) picked = null;
        if (playing && picked == null) playing = false;
        if (playing && menu.hasPage(picked) && now - steppedAt >= STEP_MS) {
            int next = days.indexOf(picked) + 1;
            picked = next < days.size() ? days.get(next) : null;
            steppedAt = now;
        }
        if (picked == null) {
            shown = null;
            news = "";
            return;
        }
        if (!menu.hasPage(picked)) {
            // One at a time: the village reads one for this window and leaves out what is asked meanwhile.
            boolean waiting = askedAt != 0 && !menu.hasPage(askedDay) && now - askedAt < ASK_AGAIN_MS;
            if (!waiting) {
                askedDay = picked;
                askedAt = now;
                ClientPacketDistributor.sendToServer(new VillageMapPayloads.AskPage(menu.villageId(), picked));
            }
            return;
        }
        MapPage page = menu.page(picked);
        if (page != null && page != shown) {
            shown = page;
            news = builtSince(page, days);
        }
    }

    /** The buildings that are new against the old map before this one, when that one was looked at too. */
    private String builtSince(MapPage page, List<Long> days) {
        int at = days.indexOf(page.day());
        MapPage before = at > 0 ? menu.page(days.get(at - 1)) : null;
        if (before == null) return "";
        Set<String> names = new LinkedHashSet<>();
        for (MapPage.Mark mark : page.marks()) {
            boolean stood = before.marks().stream().anyMatch(old -> old.icon().equals(mark.icon()) && old.minX() <= mark.maxX()
                    && old.maxX() >= mark.minX() && old.minZ() <= mark.maxZ() && old.maxZ() >= mark.minZ());
            if (!stood && !(mark.name().isBlank() && mark.icon().isBlank())) names.add(VillageMapScreen.nameOf(mark));
        }
        return String.join(", ", names);
    }

    /** The line under the map while an old one is looked at. */
    String say() {
        if (picked != null && menu.hasPage(picked) && menu.page(picked) == null) {
            return Tr.s("screen.dynamicvillages.village_map.history.broken", "The map of that day can't be read any more.");
        }
        return news.isEmpty() ? Tr.s("screen.dynamicvillages.village_map.history.past", "An old map. Slide right for today.")
                : Tr.s("screen.dynamicvillages.village_map.history.built", "New: %s", news);
    }

    // =========================================================================
    // Drawing and the mouse
    // =========================================================================

    void render(GuiGraphicsExtractor graphics, Font font, int x, int y, int fullWidth, int mouseX, int mouseY) {
        List<Long> days = menu.days();
        left = x + DAY_W;
        top = y;
        width = fullWidth - DAY_W - PLAY_W - 6;
        String day = picked == null ? Tr.s("screen.dynamicvillages.village_map.history.today", "Today")
                : Tr.s("screen.dynamicvillages.diary.day_short", "Day %s", picked + 1);
        LegacyGui.text(graphics, font, StorageUi.trim(font, day, DAY_W - 4), x, y + 3, picked == null ? StorageUi.MUTED : StorageUi.GOLD, false);
        graphics.fill(left, y + 6, left + width, y + 8, StorageUi.PANEL_BORDER);
        for (int slot = 0; slot <= days.size(); slot++) {
            int at = spot(slot, days.size());
            graphics.fill(at, y + 5, at + 1, y + 9, StorageUi.PANEL_BORDER);
        }
        int at = spot(slot(days), days.size());
        boolean hover = sliding || holdsBar(mouseX, mouseY);
        graphics.fill(at - 3, y + 1, at + 4, y + 13, StorageUi.OUTER);
        graphics.fill(at - 2, y + 2, at + 3, y + 12, hover ? StorageUi.TEXT : StorageUi.GOLD);
        String label = playing ? Tr.s("screen.dynamicvillages.village_map.history.stop", "Stop")
                : Tr.s("screen.dynamicvillages.village_map.history.play", "Play");
        StorageUi.button(graphics, font, playX(), y, PLAY_W, 14, label, holdsPlay(mouseX, mouseY), true);
    }

    private int playX() { return left + width + 6; }
    private int slot(List<Long> days) { return picked == null ? days.size() : days.indexOf(picked); }
    private int spot(int slot, int last) { return left + 3 + Math.round((width - 7) * (slot / (float) Math.max(1, last))); }
    private boolean holdsPlay(double mouseX, double mouseY) { return StorageUi.inside(mouseX, mouseY, playX(), top, PLAY_W, 14); }
    private boolean holdsBar(double mouseX, double mouseY) { return StorageUi.inside(mouseX, mouseY, left - 2, top, width + 4, 14); }

    boolean press(double mouseX, double mouseY) {
        if (!isThere()) return false;
        if (holdsPlay(mouseX, mouseY)) {
            playing = !playing;
            if (playing && picked == null) picked = menu.days().get(0);
            steppedAt = System.currentTimeMillis();
            return true;
        }
        if (!holdsBar(mouseX, mouseY)) return false;
        sliding = true;
        playing = false;
        slide(mouseX);
        return true;
    }

    boolean isSliding() { return sliding; }
    void release() { sliding = false; }

    void slide(double mouseX) {
        List<Long> days = new ArrayList<>(menu.days());
        int slot = Mth.clamp((int) Math.round((mouseX - left - 3) / Math.max(1, width - 7) * days.size()), 0, days.size());
        picked = slot < days.size() ? days.get(slot) : null;
    }
}
