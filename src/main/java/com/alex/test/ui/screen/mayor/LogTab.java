package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillageLog;
import com.alex.test.network.VillageLogPayloads;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.log.VillageLog;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Village Log tab: what happened in this village, newest first, one row each (icon, line, day), with the
 * details on hover, and filter buttons on top. The list comes from the server ({@link ClientVillageLog}): asked
 * when the tab opens and every 5 s while it shows; the server only answers when something changed.
 */
final class LogTab extends MayorPart {

    /** Which rows show: all of them, or one group; each {@link VillageLog.Kind} is in exactly one ({@link #group}). */
    enum Filter { ALL, DEATHS, VILLAGERS, RAIDS, BUILDINGS }

    /** A row and the gap under it, at the least. */
    private static final int ROW_STEP = 30;
    private static final int ASK_TICKS = 100;

    private Filter filter = Filter.ALL;
    private int askTicks;

    final CardList list = new CardList(1, ROW_STEP) {
        @Override public boolean shown() { return screen.tab() == MayorStatsScreen.Tab.LOG; }
        @Override Box area() { return belowBox(barBox()); }
        @Override int size() { return ClientVillageLog.isFor(screen.mayorId()) ? filteredEntries().size() : 0; }
    };

    LogTab(MayorStatsScreen screen) {
        super(screen);
    }

    private Box filterButton(Filter target) {
        return barButton(target.ordinal(), Filter.values().length);
    }

    /** The tab was clicked open: ask at once (the server stays quiet when the window already has the newest list). */
    void opened() {
        askTicks = 0;
        ask();
    }

    /** Every client tick while this tab shows. */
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

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    /** The rows the filter lets through, newest first. */
    private List<VillageLog.Entry> filteredEntries() {
        List<VillageLog.Entry> all = ClientVillageLog.entries(screen.mayorId());
        List<VillageLog.Entry> out = new ArrayList<>(all.size());
        for (int i = all.size() - 1; i >= 0; i--) {
            if (filter == Filter.ALL || group(all.get(i).kind()) == filter) out.add(all.get(i));
        }
        return out;
    }

    /** The filter each kind of row is under. */
    private static Filter group(VillageLog.Kind kind) {
        return switch (kind) {
            case DEATH -> Filter.DEATHS;
            case BIRTH, GREW_UP, JOINED, TAKEN, JOB, DISH -> Filter.VILLAGERS;
            case RAID, RAID_WON, RAID_LOST, RAID_LEFT -> Filter.RAIDS;
            case BUILDING, BUILDING_LOST, TOWN_HALL, MAP -> Filter.BUILDINGS;
        };
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        String[] names = new String[Filter.values().length];
        for (Filter target : Filter.values()) names[target.ordinal()] = filterLabel(target);
        // Icons only when every button has room for its icon beside its whole name, never on a few of them.
        boolean icons = iconsFit(filterButton(Filter.BUILDINGS).w(), names);
        for (Filter target : Filter.values()) {
            Box button = filterButton(target);
            drawBarButton(graphics, button, icons ? filterIcon(target) : null, names[target.ordinal()], filter == target, mouseX, mouseY);
            if (inside(mouseX, mouseY, button)) screen.setDeferredTooltip(tooltipLines(filterTip(target)));
        }

        list.drawFrame(graphics);
        Box frame = list.frame();
        if (!ClientVillageLog.isFor(screen.mayorId())) {
            drawEmpty(graphics, frame.x(), frame.y(), frame.w(), frame.h(), Tr.s("screen.dynamicvillages.mayor.log.asking", "Asking the Mayor..."));
            return;
        }
        List<VillageLog.Entry> entries = filteredEntries();
        if (entries.isEmpty()) {
            drawEmpty(graphics, frame.x(), frame.y(), frame.w(), frame.h(), filter == Filter.ALL
                    ? Tr.s("screen.dynamicvillages.mayor.log.empty", "Nothing has happened here yet.")
                    : Tr.s("screen.dynamicvillages.mayor.log.empty_filter", "Nothing like this has happened here yet."));
            return;
        }
        VillageLog.Entry hovered = null;
        for (int i = list.first(); i < list.end(); i++) {
            Box row = list.card(i);
            boolean over = inside(mouseX, mouseY, row);
            renderRow(graphics, entries.get(i), row, over);
            if (over) hovered = entries.get(i);
        }
        list.drawBar(graphics);
        if (hovered != null) screen.setDeferredTooltip(tooltipLines(details(hovered)));
    }

    private void renderRow(GuiGraphics graphics, VillageLog.Entry entry, Box row, boolean hovered) {
        graphics.fill(row.x(), row.y(), row.right(), row.bottom(), hovered ? ROW_HOVER : ROW);
        graphics.renderFakeItem(new ItemStack(icon(entry.kind())), row.x() + 5, row.y() + (row.h() - 16) / 2);
        int textY = twoLinesY(row, 11);
        graphics.drawString(font, trim(entry.line().getString(), row.w() - 31), row.x() + 26, textY, TEXT, false);
        graphics.drawString(font, when(entry.dayTime()), row.x() + 26, textY + 11, MUTED, false);
    }

    static Item icon(VillageLog.Kind kind) {
        return switch (kind) {
            case DEATH -> Items.SKELETON_SKULL;
            case BIRTH -> Items.CAKE;
            case GREW_UP -> Items.BOOK;
            case JOINED -> Items.OAK_DOOR;
            case TAKEN -> Items.LEAD;
            case JOB -> Items.IRON_PICKAXE;
            case RAID -> Items.CROSSBOW;
            case RAID_WON -> Items.TOTEM_OF_UNDYING;
            case RAID_LOST -> Items.WITHER_SKELETON_SKULL;
            case RAID_LEFT -> Items.WHITE_BANNER;
            case BUILDING -> Items.BRICKS;
            case BUILDING_LOST -> Items.BARRIER;
            case TOWN_HALL -> Items.BELL;
            case MAP -> Items.FILLED_MAP;
            case DISH -> Items.PUMPKIN_PIE;
        };
    }

    // ---------------------------------------------------------------------
    // Filter buttons
    // ---------------------------------------------------------------------

    private static String filterLabel(Filter target) {
        return switch (target) {
            case ALL -> Tr.s("screen.dynamicvillages.mayor.log.filter.all", "All");
            case DEATHS -> Tr.s("screen.dynamicvillages.mayor.log.filter.deaths", "Deaths");
            case VILLAGERS -> Tr.s("screen.dynamicvillages.mayor.log.filter.villagers", "Villagers");
            case RAIDS -> Tr.s("screen.dynamicvillages.mayor.log.filter.raids", "Raids");
            case BUILDINGS -> Tr.s("screen.dynamicvillages.mayor.log.filter.buildings", "Buildings");
        };
    }

    private static Item filterIcon(Filter target) {
        return switch (target) {
            case ALL -> Items.LECTERN;
            case DEATHS -> Items.SKELETON_SKULL;
            case VILLAGERS -> Items.CAKE;
            case RAIDS -> Items.CROSSBOW;
            case BUILDINGS -> Items.BRICKS;
        };
    }

    private static Component[] filterTip(Filter target) {
        return switch (target) {
            case ALL -> linesOf(Tr.s("screen.dynamicvillages.mayor.log.filter.all_tip",
                    "Everything that happened here, newest first.\nThe village keeps the last %s lines.",
                    VillageLog.MAX_ENTRIES));
            case DEATHS -> linesOf(Tr.s("screen.dynamicvillages.mayor.log.filter.deaths_tip",
                    "Villagers, visitors and the Mayor\nwho died."));
            case VILLAGERS -> linesOf(Tr.s("screen.dynamicvillages.mayor.log.filter.villagers_tip",
                    "Babies born, children growing up,\nnewcomers, new jobs from a token,\nand villagers carried off by kidnappers."));
            case RAIDS -> linesOf(Tr.s("screen.dynamicvillages.mayor.log.filter.raids_tip",
                    "Raids that came, and how each one ended.\nHover an ending to see how it went."));
            case BUILDINGS -> linesOf(Tr.s("screen.dynamicvillages.mayor.log.filter.buildings_tip",
                    "Buildings that started or stopped working,\nbuildings taken away, and the Town Hall:\nthe village founded, paused or back."));
        };
    }

    /** "Day 41, evening": the day as the world counts it, and a rough time of day. */
    private static String when(long dayTime) {
        long day = Math.floorDiv(dayTime, 24000L) + 1;
        long time = Math.floorMod(dayTime, 24000L);
        // The day starts at 6:00: 0 is sunrise, 6000 noon, 12000 sunset, 18000 midnight.
        String part = time < 6000 ? Tr.s("screen.dynamicvillages.mayor.log.morning", "morning")
                : time < 12000 ? Tr.s("screen.dynamicvillages.mayor.log.afternoon", "afternoon")
                : time < 14000 ? Tr.s("screen.dynamicvillages.mayor.log.evening", "evening")
                : Tr.s("screen.dynamicvillages.mayor.log.night", "night");
        return Tr.s("screen.dynamicvillages.mayor.log.when", "Day %s, %s", day, part);
    }

    /** The hover: the whole line, the detail (for a death, the game's own death line), when and where. */
    private static Component[] details(VillageLog.Entry entry) {
        List<Component> lines = new ArrayList<>();
        lines.add(entry.line());
        Component detail = entry.detail();
        if (detail != null) lines.add(detail.copy().withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.log.when_where", "%s, at %s %s %s",
                when(entry.dayTime()), entry.pos().getX(), entry.pos().getY(), entry.pos().getZ()))
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines.toArray(Component[]::new);
    }

    // ---------------------------------------------------------------------
    // Clicks
    // ---------------------------------------------------------------------

    /** A filter button picks its rows (from the top of the list); a click on the list itself is used up, as in the Shop. */
    boolean mouseClicked(double mouseX, double mouseY) {
        for (Filter target : Filter.values()) {
            if (inside(mouseX, mouseY, filterButton(target))) {
                filter = target;
                list.toTop();
                return true;
            }
        }
        return inside(mouseX, mouseY, list.frame());
    }
}
