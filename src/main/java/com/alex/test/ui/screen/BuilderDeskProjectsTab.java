package com.alex.test.ui.screen;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.project.BuildItems;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.OrderToken;
import com.alex.test.village.villagers.builder.settings.BuilderSettingsSchema;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.BUTTON_HOVER_BORDER;
import static com.alex.test.ui.screen.StorageUi.DENIED;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.ROW;
import static com.alex.test.ui.screen.StorageUi.ROW_HOVER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The desk's Projects tab (redesigned 10-25): the village's orders as cards on the left, the
 * picked one on the right with the blocks it still needs, always shown (no Blocks button).
 * Drawn like the other desk tabs (10-25 restyle): framed cards and rows ({@link StorageUi#row}),
 * green titles, framed progress bars. Calm on purpose: text is white or grey; green only for titles,
 * the picked card or row and the bars,
 * gold only for "N short" and "Done except N", red only for a broken file. Buttons appear where they apply: the
 * move arrows on the picked card, Give only when you carry something the order is short of.
 * Finished orders (12-28) stand under the open ones; the right side then lists the blocks left out, with place and reason.
 * Clicking a block line opens the give bar (round 3): that one block, as many as you choose.
 * Over the blocks a slot for the building's token (12-28, {@link OrderToken}), where its token hangs beside a door.
 * Cancel on an order with blocks that stand, and "Take it down" on a finished one, open a box with the question (12-28).
 */
final class BuilderDeskProjectsTab {
    private static final int GHOSTS_H = 16;
    /** The search box shows from this many orders on. */
    private static final int SEARCH_FROM = 6, SEARCH_H = 16;
    private static final int GAP = 8, CARD_H = 38, ROW_H = 20, LINE_H = ROW_H + 2, BUTTON_H = 20, CELL = 18,
            BAR_W = 4;
    // Odd sizes, so the little triangles sit dead centre.
    private static final int ARROW_W = 15, ARROW_H = 11;
    private static final int PAUSE_W = 56, CANCEL_W = 52, ALL_W = 24, MAX_ORDERS = 8;
    /** Finished orders: the line over them, their lower cards (no bar), and a row for a block left out (two lines). */
    private static final int DONE_HEAD_H = 18, DONE_H = 28, GAP_H = 27;
    /** Asked again every 2 s once read; every 0.5 s while the server is still reading the file. */
    private static final int ASK_TICKS = 40, WAIT_TICKS = 10;
    // Progress bars as the mod draws them: grey frame, dark trough, green fill (grey while paused).
    private static final int TROUGH = 0xFF111111, PAUSED_BAR = 0xFF777777;
    private static String giveAll() { return Tr.s("screen.dynamicvillages.builder_desk.give_all", "Give all I carry"); }
    private static String leaveIt() { return Tr.s("screen.dynamicvillages.builder_desk.leave_it", "Leave it"); }
    private static String takeDown() { return Tr.s("screen.dynamicvillages.builder_desk.take_down", "Take it down"); }
    private static String tryAgain() { return Tr.s("screen.dynamicvillages.builder_desk.try_again", "Try again"); }
    private static String resume() { return Tr.s("screen.dynamicvillages.builder_desk.resume", "Resume"); }
    private static String pause() { return Tr.s("screen.dynamicvillages.builder_desk.pause", "Pause"); }
    private static String cancel() { return Tr.s("screen.dynamicvillages.builder_desk.cancel", "Cancel"); }
    private static String close() { return Tr.s("screen.dynamicvillages.builder_desk.close", "Close"); }
    private static String sure() { return Tr.s("screen.dynamicvillages.builder_desk.sure", "Sure?"); }
    private static String allLabel() { return Tr.s("screen.dynamicvillages.builder_desk.all", "All"); }
    private static String goWithout() { return Tr.s("screen.dynamicvillages.builder_desk.without", "Build without these"); }
    private static String takeBack() { return Tr.s("screen.dynamicvillages.builder_desk.take_back", "Take back"); }
    private static String showOnMap() { return Tr.s("screen.dynamicvillages.builder_desk.show_on_map", "Show on map"); }
    private static String buildAgain() { return Tr.s("screen.dynamicvillages.builder_desk.build_again", "Build again"); }
    private static String fetching() { return Tr.s("screen.dynamicvillages.builder_desk.build_again_wait", "Fetching..."); }
    private static String takeList() { return Tr.s("screen.dynamicvillages.builder_desk.take_list", "Take the list"); }
    /** Less room than this for the order's name, and "Show on map" is a little map instead of words. */
    private static final int NAME_ROOM = 120;
    /** "Build again": the file is asked for again after this long (the server may be busy with another), and given up after that. */
    private static final int AGAIN_TICKS = 50, AGAIN_LONGEST = 400;
    /** The give bar under the block list: a line with the block, then a line of buttons. */
    private static final int GIVE_BAR_H = 50, SMALL_H = 15, LIST_BUTTON_H = 12;
    /** Less room than this beside the footer's buttons, and its line is left out. */
    private static final int MIN_LINE = 40;

    /** The give bar's controls; widths of the fixed ones (Give and Take back fit their text). */
    private enum BarControl {
        LESS16("-16", 22), LESS1("-1", 16), AMOUNT("", 32), MORE1("+1", 16), MORE16("+16", 22), ALL("", ALL_W),
        GIVE("", 0), TAKE("", 0), CLOSE("", SMALL_H);

        /** Empty: a drawn cross, or words of their own (All, Give, Take back). */
        final String label;
        final int width;

        BarControl(String label, int width) {
            this.label = label;
            this.width = width;
        }
    }

    /** "All" gets more room in a language with a longer word for it. */
    private int barW(BarControl control) {
        return control == BarControl.ALL ? Math.max(ALL_W, font.width(allLabel()) + 8) : control.width;
    }

    /** What a button here does on the Build tab. */
    interface Desk {
        void showOnMap(VillageModelView.Look place);

        /** False when a copy there is not saved yet: this tab says so, and the next click goes on. */
        boolean mayLeaveCopy();

        void buildAgain(String name, byte[] file);
    }

    private final BuilderDeskMenu menu;
    private final Desk desk;
    private Font font = Minecraft.getInstance().font;
    private int left, top, right, bottom;

    /** The order shown on the right; the one at the same place is picked when it goes. */
    @Nullable private UUID picked;
    private boolean pickedDone;
    private int pickedIndex;
    /** An order just made, picked as soon as the server lists it. */
    @Nullable private UUID wanted;
    /** The picked card is to be scrolled into sight. */
    private boolean showPicked;
    private int cardScroll, blockScroll;
    @Nullable private EditBox search;
    private String query = "";
    /** The cards that show, as places in the server's list: all of them, or what the search finds. */
    private List<Integer> shown = List.of();
    /** How many of them are open, and for which list and search that was worked out. */
    private int shownOpen;
    @Nullable private List<BuildOrderPayloads.ProjectRow> shownOf;
    private String shownFor = "";
    /** Lines of given blocks scrolled past; {@link #GIVEN_LINES} show at once. */
    private int givenScroll;
    private static final int GIVEN_LINES = 2;
    private boolean draggingBar;

    /** The picked order's blocks, most short first; null until the first answer. */
    @Nullable private List<BuildOrderPayloads.BlockNeed> blocks;
    /** What a finished one left out, lowest first. */
    private List<BuildOrderPayloads.GapRow> gaps = List.of();
    private boolean ready;
    private int ticksToAsk;

    /** The order whose Cancel was clicked once; a second click within 3 seconds cancels it. */
    @Nullable private UUID cancelAsked;
    private long cancelAskedUntil;
    /** The order the box asks about: what becomes of the blocks that stand. It stays until it is answered. */
    @Nullable private UUID asking;
    /** The order it is asked of whether it goes on without the blocks it waits for. */
    @Nullable private UUID askingWithout;
    /** Where one is taken down now: the order that does it is picked as soon as the server lists it. */
    @Nullable private BlockPos takingDown;
    /** The order to be built again, while its building's file is on its way here, and for how many ticks that has been. */
    @Nullable private BuildOrderPayloads.ProjectRow again;
    private int againTicks;
    /** The server's answer to Give or a take back, at the bottom for a few seconds. */
    @Nullable private String notice;
    private boolean noticeOk;
    private long noticeUntil;
    /** The bottom lines that were too long for their place in the last frame, and where they stand. */
    private final List<CutLine> cutLines = new ArrayList<>();

    private record CutLine(String text, int x, int y, int width) {}

    /** Over the picture of a token that is not in its slot yet. */
    private static final int TOKEN_VEIL = 0xA0383838;
    /** Players' own blocks lie in storage, unused: said under the bottom line, here in the last frame ({@code ownW} 0: not said). */
    private static String ownUnusedText() {
        return Tr.s("screen.dynamicvillages.builder_desk.own_unused", "Your own blocks in storage are not used.");
    }
    private static String ownGiveText() {
        return Tr.s("screen.dynamicvillages.builder_desk.own_give", "Your own blocks in storage are not used. Right click the Builder with them to give them.");
    }
    /** Most of them named in its hover. */
    private static final int OWN_NAMED = 5;
    private int ownX, ownY, ownW;
    /** The block line clicked to give some of it (the give bar shows), or null. */
    @Nullable private ResourceLocation chosen;
    private int amount;

    BuilderDeskProjectsTab(BuilderDeskMenu menu, Desk desk) {
        this.menu = menu;
        this.desk = desk;
    }

    /** The search box, made anew by the screen at every size; what was typed stays. */
    void attach(EditBox box) {
        search = box;
        box.setValue(query);
        box.setResponder(value -> {
            query = value;
            cardScroll = 0;
        });
    }

    void setVisible(boolean visible) {
        if (search != null) search.visible = visible && searchShown();
        // Somebody who went on to something else is not to be called away from it.
        if (!visible) again = null;
    }

    /** With only a few orders there is nothing to search. */
    private boolean searchShown() {
        return menu.projects() != null && menu.projects().size() >= SEARCH_FROM;
    }

    /** Something is searched: some orders may not show, so none is moved past one you don't see. */
    private boolean searching() {
        return searchShown() && !query.isBlank();
    }

    /** The cards that show, first to last. */
    private List<Integer> shown() {
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        String wanted = searchShown() ? query.strip().toLowerCase(Locale.ROOT) : "";
        if (rows == shownOf && wanted.equals(shownFor)) return shown;
        shownOf = rows;
        shownFor = wanted;
        shownOpen = 0;
        List<Integer> out = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.size(); i++) {
            if (!wanted.isEmpty() && !found(rows.get(i), wanted)) continue;
            out.add(i);
            if (!rows.get(i).finished()) shownOpen++;
        }
        return shown = List.copyOf(out);
    }

    /** Every word stands in its name, who ordered it or what its line says. */
    private boolean found(BuildOrderPayloads.ProjectRow row, String wanted) {
        String all = (row.name() + " " + row.orderedBy() + " " + line(row)).toLowerCase(Locale.ROOT);
        for (String word : wanted.split("\\s+")) {
            if (!all.contains(word)) return false;
        }
        return true;
    }

    // =========================================================================
    // The picked order and its blocks
    // =========================================================================

    /** While the tab shows: keeps a picked order and asks for its blocks on time. */
    void tick() {
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        if (rows == null) return;
        syncPicked(rows);
        if (picked != null && --ticksToAsk <= 0) ask();
        waitForFile();
    }

    /** "Build again": at once when the building's file is here already, else as soon as the server sent it. */
    private void askAgain(BuildOrderPayloads.ProjectRow row) {
        if (again != null || !desk.mayLeaveCopy()) return;
        notice = null;
        againTicks = 0;
        again = row;
        SiteGhosts.askingFor(row.file());
        if (SiteGhosts.bytes(row.file()) == null) action(row, BuildOrderPayloads.FILE);
        waitForFile();
    }

    private void waitForFile() {
        BuildOrderPayloads.ProjectRow row = again;
        if (row == null) return;
        byte[] file = SiteGhosts.bytes(row.file());
        if (file != null) {
            again = null;
            desk.buildAgain(row.name(), file);
        } else if (SiteGhosts.gone(row.file())) {
            again = null;
            notice(false, Tr.s("screen.dynamicvillages.builder_desk.build_again_gone", "The file of this building is gone, so it can't be built again."));
        } else if (++againTicks >= AGAIN_LONGEST) {
            again = null;
            notice(false, Tr.s("screen.dynamicvillages.builder_desk.build_again_late", "The building did not come. Try again in a moment."));
        } else if (againTicks % AGAIN_TICKS == 0) {
            action(row, BuildOrderPayloads.FILE);
        }
    }

    /** The picked order, for the next desk of this Builder. */
    @Nullable
    UUID pickedOrder() {
        return wanted != null ? wanted : picked;
    }

    /** This order is to be picked: at once when it is listed, else when the server sends it. */
    void select(@Nullable UUID order) {
        wanted = order;
    }

    /** The picked order still listed, else the one now at its place (the next one), else none. */
    private void syncPicked(List<BuildOrderPayloads.ProjectRow> rows) {
        if (takingDown != null) {
            for (BuildOrderPayloads.ProjectRow row : rows) {
                if (row.finished() || row.down() != BuildOrderPayloads.Down.IS || !row.origin().equals(takingDown)) continue;
                wanted = row.id();
                takingDown = null;
                break;
            }
        }
        if (wanted != null && rows.stream().anyMatch(row -> row.id().equals(wanted))) {
            picked = null;
            for (BuildOrderPayloads.ProjectRow row : rows) if (row.id().equals(wanted)) pick(row);
            wanted = null;
            showPicked = true;
            // What was searched before may leave it out.
            if (search != null && !query.isEmpty()) search.setValue("");
        }
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).id().equals(picked)) {
                pickedIndex = i;
                // It was finished, or ordered again, while it was looked at: the other list, and no half a Cancel.
                pick(rows.get(i));
                return;
            }
        }
        pick(rows.isEmpty() ? null : rows.get(Math.min(pickedIndex, rows.size() - 1)));
    }

    private void pick(@Nullable BuildOrderPayloads.ProjectRow row) {
        UUID id = row == null ? null : row.id();
        boolean done = row != null && row.finished();
        if (Objects.equals(id, picked) && done == pickedDone) return;
        picked = id;
        pickedDone = done;
        blocks = null;
        gaps = List.of();
        ready = false;
        blockScroll = 0;
        cancelAsked = null;
        asking = null;
        askingWithout = null;
        again = null;
        chosen = null;
        ticksToAsk = 0;
    }

    private void ask() {
        ticksToAsk = ready ? ASK_TICKS : WAIT_TICKS;
        PacketDistributor.sendToServer(new BuildOrderPayloads.OrderBlocksRequest(menu.villagerId(), picked));
    }

    void answer(BuildOrderPayloads.OrderBlocksReply reply) {
        if (!reply.projectId().equals(picked)) return;
        List<BuildOrderPayloads.BlockNeed> sorted = new ArrayList<>(reply.rows());
        // Short first (most short on top), then the ones all there, biggest first.
        sorted.sort(Comparator.comparingInt(BuilderDeskProjectsTab::shortOf).reversed()
                .thenComparing(Comparator.comparingInt(BuildOrderPayloads.BlockNeed::need).reversed())
                .thenComparing(row -> stack(row).getHoverName().getString()));
        blocks = sorted;
        measureRows();
        gaps = reply.gaps();
        ready = reply.ready();
        // The chosen block is all placed: its line is gone, so is the bar.
        if (chosenRow() == null) chosen = null;
    }

    void notice(boolean ok, String message) {
        notice = message;
        noticeOk = ok;
        noticeUntil = System.currentTimeMillis() + 6000;
        if (!ok) takingDown = null;
        // A give or take back changes the numbers: show them soon.
        ticksToAsk = Math.min(ticksToAsk, 5);
    }

    @Nullable
    private BuildOrderPayloads.ProjectRow pickedRow() {
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        if (rows == null) return null;
        for (BuildOrderPayloads.ProjectRow row : rows) {
            if (row.id().equals(picked)) return row;
        }
        return null;
    }

    /** How many of the listed orders are open; those come first. */
    private int openCount() {
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        int count = 0;
        if (rows != null) for (BuildOrderPayloads.ProjectRow row : rows) if (!row.finished()) count++;
        return count;
    }

    /** An order before the picked one takes blocks too: what it still needs is not in the picked one's numbers. */
    private boolean orderBefore() {
        for (BuildOrderPayloads.ProjectRow row : menu.projects() == null ? List.<BuildOrderPayloads.ProjectRow>of() : menu.projects()) {
            if (row.id().equals(picked)) return false;
            if (!row.finished() && !row.paused()) return true;
        }
        return false;
    }

    /** What is still missing after the village's blocks and what players gave. */
    private static int shortOf(BuildOrderPayloads.BlockNeed row) {
        return Math.max(0, row.need() - row.have() - row.given());
    }

    private static ItemStack stack(BuildOrderPayloads.BlockNeed row) {
        return new ItemStack(BuiltInRegistries.ITEM.get(row.item()));
    }

    private static boolean broken(BuildOrderPayloads.ProjectRow row) {
        return row.status().broken();
    }

    /** What an order's line says: its status, or that this Builder has building switched off while nobody is at it. */
    private String line(BuildOrderPayloads.ProjectRow row) {
        BuildStatus.Kind kind = row.status().kind();
        if ((kind == BuildStatus.Kind.WAITING || kind == BuildStatus.Kind.AWAY) && !builds()) {
            return Tr.s("screen.dynamicvillages.build_status.off", "Building is switched off in the Settings tab");
        }
        return row.status().text();
    }

    /** Working and Building Orders are both on in the Settings tab. */
    private boolean builds() {
        for (List<GenericSettingsMenu.RowLine> section : menu.snapshot().settings()) {
            for (GenericSettingsMenu.RowLine line : section) {
                String key = line.row().settingId();
                if ((BuilderSettingsSchema.WORK_ENABLED.equals(key) || BuilderSettingsSchema.BUILD_ENABLED.equals(key))
                        && !line.boolValue()) {
                    return false;
                }
            }
        }
        return true;
    }

    /** "Give all I carry" would take something: the player carries a block the order is short of, or what makes it. */
    private boolean canGiveAny() {
        Player player = Minecraft.getInstance().player;
        if (player == null || !anyShort()) return false;
        for (BuildOrderPayloads.BlockNeed row : blocks) {
            if (shortOf(row) > 0 && (row.other() > 0 || carried(player, BuiltInRegistries.ITEM.get(row.item())) > 0)) return true;
        }
        return false;
    }

    /** The order is short of a block he would take from a player. */
    private boolean anyShort() {
        if (blocks == null || !ready || !menu.freeBy().isEmpty()) return false;
        for (BuildOrderPayloads.BlockNeed row : blocks) if (shortOf(row) > 0) return true;
        return false;
    }

    /** Plain stacks of {@code item} in the main inventory and off hand: what the server's Give takes from. */
    private static int carried(@Nullable Player player, Item item) {
        if (player == null) return 0;
        int count = 0;
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                if (BuildItems.does(stack.getItem(), item) && BuildOrders.plain(stack, stack.getItem())) count += stack.getCount();
            }
        }
        return count;
    }

    // The give bar (round 3): one block, as many as you want.

    @Nullable
    private BuildOrderPayloads.BlockNeed chosenRow() {
        if (chosen == null || blocks == null || !ready) return null;
        for (BuildOrderPayloads.BlockNeed row : blocks) {
            if (row.item().equals(chosen)) return row;
        }
        return null;
    }

    private boolean barOpen() {
        return chosenRow() != null && menu.freeBy().isEmpty() && pickedRow() != null;
    }

    // The question before blocks are taken out again (round 19): in the give bar's place.

    private boolean askOpen() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && row.id().equals(asking) && row.down() == BuildOrderPayloads.Down.CAN;
    }

    private boolean boxOpen() {
        return askOpen() || withoutOpen() || barOpen();
    }

    private void askAbout(BuildOrderPayloads.ProjectRow row) {
        asking = row.id();
        askingWithout = null;
        chosen = null;
        notice = null;
    }

    // "Build without these" (round 4 of the 12-29 plan): in the footer of an order that stands still, and asked once more.

    private boolean standsStill() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && !row.finished() && !row.paused() && row.status().waitsForBlocks() && menu.freeBy().isEmpty();
    }

    private boolean withoutOpen() {
        return askingWithout != null && askingWithout.equals(picked) && standsStill() && !askOpen();
    }

    private boolean withoutShown() {
        return standsStill() && !boxOpen();
    }

    private int withoutW() { return font.width(goWithout()) + 14; }
    private int withoutX() {
        return withoutOpen() ? leaveX() : (giveShown() ? giveX() - 4 : textRight()) - withoutW();
    }
    /**
     * In a narrow window only one of the two buttons fits; single blocks can still be given by their lines. Gray while
     * nothing you carry helps, and then only where the line beside it keeps its room.
     */
    private boolean giveShown() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        if (!anyShort() || row == null || row.finished() || row.down() == BuildOrderPayloads.Down.IS) return false;
        int room = textRight() - textX() - giveW() - (withoutShown() ? withoutW() + 4 : 0);
        return canGiveAny() ? !withoutShown() || room >= 0 : room - 8 >= font.width(shortLine(Integer.MAX_VALUE, false));
    }
    private boolean overWithout(double mouseX, double mouseY) {
        return (withoutShown() || withoutOpen())
                && inside(mouseX, mouseY, withoutX(), withoutOpen() ? askY() : footerY(), withoutW(), BUTTON_H);
    }
    private boolean overWithoutClose(double mouseX, double mouseY) {
        int[] close = barSpot(BarControl.CLOSE);
        return withoutOpen() && inside(mouseX, mouseY, close[0], close[1], close[2], close[3]);
    }

    private int askY() { return barTop() + 25; }
    /** "Leave it": only while it is being built; a finished one stays by closing the box. */
    private int leaveW() { return font.width(leaveIt()) + 14; }
    private int leaveX() { return barLeft() + 6; }
    private int downW() { return font.width(takeDown()) + 14; }
    private int takeDownX() { return pickedDone ? leaveX() : leaveX() + leaveW() + 4; }
    private boolean overLeave(double mouseX, double mouseY) {
        return askOpen() && !pickedDone && inside(mouseX, mouseY, leaveX(), askY(), leaveW(), BUTTON_H);
    }
    private boolean overDown(double mouseX, double mouseY) {
        return askOpen() && inside(mouseX, mouseY, takeDownX(), askY(), downW(), BUTTON_H);
    }
    private boolean overAskClose(double mouseX, double mouseY) {
        int[] close = barSpot(BarControl.CLOSE);
        return askOpen() && inside(mouseX, mouseY, close[0], close[1], close[2], close[3]);
    }

    /** "Take it down" at the bottom of a finished order. */
    private boolean downShown() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && row.finished() && !askOpen()
                && (row.down() == BuildOrderPayloads.Down.CAN || row.down() == BuildOrderPayloads.Down.NOT_KNOWN);
    }
    private int downButtonX() { return textRight() - downW(); }
    private boolean overDownButton(double mouseX, double mouseY) {
        return downShown() && inside(mouseX, mouseY, downButtonX(), footerY(), downW(), BUTTON_H);
    }

    /** "Build again" at the bottom of a finished order, beside "Take it down". */
    private boolean againShown() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && row.finished() && !askOpen();
    }
    private int againEnd() { return downShown() ? downButtonX() - 4 : textRight(); }
    private int againW() {
        return Math.max(20, Math.min(againEnd() - textX(), Math.max(font.width(buildAgain()), font.width(fetching())) + 14));
    }
    private int againX() { return againEnd() - againW(); }
    private boolean overAgain(double mouseX, double mouseY) {
        return againShown() && inside(mouseX, mouseY, againX(), footerY(), againW(), BUTTON_H);
    }

    /** "Take the list" beside the word Blocks: while somebody has to bring something for it. */
    private boolean listShown() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        if (!anyShort() || row == null || row.finished() || row.down() == BuildOrderPayloads.Down.IS) return false;
        for (BuildOrderPayloads.BlockNeed need : blocks) if (shortOf(need) > need.makes() && !without(need)) return true;
        return false;
    }
    private int listButtonX() { return textX() + font.width(blocksHead()) + 6; }
    private int listButtonY() { return listTop() - 14; }
    private int listButtonW() { return font.width(takeList()) + 10; }
    private boolean overListButton(double mouseX, double mouseY) {
        return listShown() && inside(mouseX, mouseY, listButtonX(), listButtonY(), listButtonW(), LIST_BUTTON_H);
    }

    private int carriedChosen() {
        return chosen == null ? 0 : carried(Minecraft.getInstance().player, BuiltInRegistries.ITEM.get(chosen));
    }

    /** What the viewing player gave of the chosen block (all orders of the village). */
    private int givenByMe() {
        for (BuildOrderPayloads.GivenRow pile : menu.given()) {
            if (pile.item().equals(chosen)) return pile.count();
        }
        return 0;
    }

    /** The most to give: what you carry, as it is or to make it from, up to what this order still needs past what players gave. */
    private int maxGive() {
        BuildOrderPayloads.BlockNeed row = chosenRow();
        return row == null ? 0 : Math.max(0, Math.min(carriedChosen() + row.other(), row.need() - row.given()));
    }

    /** Opens the bar for a block line: the amount starts at what is short and you carry. */
    private void choose(BuildOrderPayloads.BlockNeed row) {
        chosen = row.item();
        asking = null;
        askingWithout = null;
        int missing = shortOf(row);
        amount = missing > 0 ? Math.min(missing, maxGive()) : maxGive();
        clampAmount();
    }

    private void clampAmount() {
        int max = maxGive();
        amount = max <= 0 ? 0 : Mth.clamp(amount, 1, max);
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private int ordersRight() { return left + Mth.clamp((right - left) / 3, 150, 190); }
    private int detailLeft() { return ordersRight() + GAP; }

    // Left: the switch for the see-through buildings, the cards, and under them the blocks you gave (only when you gave some).
    private int ghostsY() { return top + 18; }
    private int ghostsW() { return ordersRight() - left - 12; }
    private boolean overGhosts(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, cardX(), ghostsY(), ghostsW(), GHOSTS_H);
    }
    private int searchY() { return ghostsY() + GHOSTS_H + 3; }
    private int cardsTop() { return searchShown() ? searchY() + SEARCH_H + 4 : ghostsY() + GHOSTS_H + 4; }
    private int cardsBottom() { return menu.given().isEmpty() ? bottom - 4 : givenTop() - 6; }
    // Framed cards and rows as on the other tabs: 6 in from the panel, 2 apart, the scrollbar 8 from its edge.
    private int cardX() { return left + 6; }
    private int cardW() { return ordersRight() - left - 12 - (cardMaxScroll() > 0 ? 6 : 0); }
    private int cardY(int index) { return cardsTop() + cardTop(index) - cardScroll; }
    private int cardH(int index) { return index < openCount() ? CARD_H : DONE_H; }

    /** Where one of the cards that show begins in the list; the finished ones stand under their own line. */
    private int cardTop(int index) {
        int place = shown().indexOf(index), open = shownOpen;
        return place < open ? place * (CARD_H + 2) : open * (CARD_H + 2) + DONE_HEAD_H + (place - open) * (DONE_H + 2);
    }

    private int cardMaxScroll() {
        if (shown().isEmpty()) return 0;
        int last = shown.get(shown.size() - 1);
        return Math.max(0, cardTop(last) + cardH(last) - (cardsBottom() - cardsTop()));
    }

    /** Scrolls the list just far enough that this card shows whole. */
    private void showCard(int index) {
        int room = cardsBottom() - cardsTop(), end = cardTop(index) + cardH(index);
        cardScroll = Mth.clamp(cardScroll, Math.min(end - room, cardTop(index)), cardTop(index));
    }

    private int upX() { return cardX() + cardW() - 5 - 2 * ARROW_W - 2; }
    private int downX() { return upX() + ARROW_W + 2; }
    private int arrowY(int index) { return cardY(index) + 4; }

    /** Blocks in a line; a scrollbar beside them takes 6 when there are more lines than show. */
    private int givenPerRow() {
        int room = ordersRight() - left - 12 + 2, all = Math.max(1, room / (CELL + 2));
        return menu.given().size() <= GIVEN_LINES * all ? all : Math.max(1, (room - 6) / (CELL + 2));
    }
    private int givenLines() { return (menu.given().size() + givenPerRow() - 1) / givenPerRow(); }
    private int givenRows() { return Math.min(GIVEN_LINES, givenLines()); }
    private int givenMaxScroll() { return Math.max(0, givenLines() - GIVEN_LINES); }
    private int givenTop() { return bottom - 6 - 16 - givenRows() * (CELL + 2) + 2; }
    private int givenCellX(int index) { return left + 6 + index % givenPerRow() * (CELL + 2); }
    private int givenCellY(int index) { return givenTop() + 16 + (index / givenPerRow() - givenScroll) * (CELL + 2); }
    /** The first given block that shows, and the one after the last. */
    private int givenFrom() { return givenScroll * givenPerRow(); }
    private int givenTo() { return Math.min(menu.given().size(), givenFrom() + givenRows() * givenPerRow()); }

    // Right: header, status line, the block list, and a footer line with Give.
    private int textX() { return detailLeft() + 8; }
    private int textRight() { return right - 8; }
    // Wide enough for the longest word that stands on them, whatever the language.
    private int cancelW() {
        return Math.max(CANCEL_W, Math.max(font.width(cancel()), Math.max(font.width(close()), font.width(sure()))) + 8);
    }
    private int pauseW() {
        return Math.max(PAUSE_W, Math.max(font.width(pause()), Math.max(font.width(resume()), font.width(tryAgain()))) + 8);
    }
    private int cancelX() { return textRight() - cancelW(); }
    private int pauseX() { return cancelX() - 4 - pauseW(); }
    /** Pause, Resume or Try again: not on a finished order that left nothing out. */
    private static boolean pauseShown(BuildOrderPayloads.ProjectRow row) { return !row.finished() || row.missed() > 0; }
    /** "Show on map" stands left of the other buttons: in words where the order's name keeps its room, else as a little map. */
    private int mapEnd(BuildOrderPayloads.ProjectRow row) { return (pauseShown(row) ? pauseX() : cancelX()) - 4; }
    private boolean mapInWords(BuildOrderPayloads.ProjectRow row) {
        return mapEnd(row) - font.width(showOnMap()) - 14 - 8 - textX() >= NAME_ROOM;
    }
    private int mapW(BuildOrderPayloads.ProjectRow row) { return mapInWords(row) ? font.width(showOnMap()) + 14 : BUTTON_H; }
    private int mapX(BuildOrderPayloads.ProjectRow row) { return mapEnd(row) - mapW(row); }
    private boolean overMap(double mouseX, double mouseY) {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && inside(mouseX, mouseY, mapX(row), buttonsY(), mapW(row), BUTTON_H);
    }
    private int buttonsY() { return top + 4; }
    private int listTop() { return slotShown() ? slotY() + ROW_H + 20 : top + 62; }
    /** The token's row, between the status and the blocks. */
    private int slotY() { return top + 46; }
    private int slotW() { return right - 6 - rowX(); }
    private int footerY() { return bottom - 6 - BUTTON_H; }
    /** The block rows: framed, from 6 in on the left to the scrollbar (or 6 in) on the right. */
    private int rowX() { return detailLeft() + 6; }
    private int rowW() { return right - 6 - rowX() - (blockMaxScroll() > 0 ? 6 : 0); }
    /** The give bar (a framed box) takes the footer's place, and a little more, while it is open. */
    private int listBottom() { return boxOpen() ? barTop() - 6 : footerY() - 6; }
    private int barTop() { return bottom - 6 - GIVE_BAR_H; }
    private int barLeft() { return detailLeft() + 6; }
    private int barRight() { return right - 6; }

    /** Where a give bar control sits: {x, y, width, height}, or null when it isn't shown. */
    @Nullable
    private int[] barSpot(BarControl control) {
        int lineY = barTop() + 5, buttonsY = barTop() + 25, inLeft = barLeft() + 6, inRight = barRight() - 6;
        switch (control) {
            case CLOSE -> { return new int[] {inRight - SMALL_H, lineY, SMALL_H, SMALL_H}; }
            case TAKE -> {
                if (givenByMe() <= 0) return null;
                int w = font.width(takeBack()) + 10;
                return new int[] {inRight - SMALL_H - 4 - w, lineY, w, SMALL_H};
            }
            case GIVE -> { return new int[] {inRight - giveItemW(), buttonsY, giveItemW(), BUTTON_H}; }
            default -> { }
        }
        // The steppers from the left; -16 and +16 only when they fit beside Give.
        int all = 0;
        for (BarControl each : BarControl.values()) {
            if (each.ordinal() <= BarControl.ALL.ordinal()) all += barW(each) + 2;
        }
        boolean wide = inLeft + all + 4 + 8 <= inRight - giveItemW();
        int x = inLeft;
        for (BarControl each : List.of(BarControl.LESS16, BarControl.LESS1, BarControl.AMOUNT, BarControl.MORE1,
                BarControl.MORE16, BarControl.ALL)) {
            boolean big = each == BarControl.LESS16 || each == BarControl.MORE16;
            if (big && !wide) {
                if (each == control) return null;
                continue;
            }
            if (each == BarControl.ALL) x += 4;
            if (each == control) return new int[] {x, buttonsY, barW(each), BUTTON_H};
            x += barW(each) + 2;
        }
        return null;
    }

    /** Give fits its biggest label, so it doesn't change width while the amount steps. */
    private int giveItemW() {
        return Math.max(44, font.width(Tr.s("screen.dynamicvillages.builder_desk.give_n", "Give %s", BuilderWords.n(Math.max(1, maxGive())))) + 12);
    }
    private int giveW() { return font.width(giveAll()) + 14; }
    private int giveX() { return textRight() - giveW(); }
    private int listBarX() { return right - 8; }
    private int shortRight() { return rowX() + rowW() - 6; }
    private int pairRight() { return shortRight() - (makesShown() ? shortMakesW : shortW) - 10; }

    /** The widest name, "64 / 128", and what is short of the list, alone and with what he can make: the columns fit them. */
    private int nameW, pairW, shortW, shortMakesW;

    private void measureRows() {
        nameW = pairW = shortW = shortMakesW = 0;
        for (BuildOrderPayloads.BlockNeed row : blocks) {
            nameW = Math.max(nameW, font.width(stack(row).getHoverName()));
            pairW = Math.max(pairW, font.width(pair(row)));
            shortW = Math.max(shortW, font.width(shortText(row, false)));
            shortMakesW = Math.max(shortMakesW, font.width(shortText(row, true)));
        }
    }

    /** What he can make stands in the rows where every name still has its room; else only in the hover text. */
    private boolean makesShown() {
        return shortMakesW > shortW && 22 + nameW + 8 + pairW + 10 + shortMakesW + 6 <= rowW();
    }

    /** "64 / 128". Have counts storage, the Builder's pack and what players gave; never shown over the need. */
    private static String pair(BuildOrderPayloads.BlockNeed row) {
        return String.format(Locale.ROOT, "%,d / %,d", Math.min(row.need(), row.have() + row.given()), row.need());
    }

    /** "56 short", with {@code makes} "56 short · makes 40"; empty when all of them are there. */
    private String shortText(BuildOrderPayloads.BlockNeed row, boolean makes) {
        int missing = shortOf(row);
        if (missing <= 0) return "";
        if (without(row)) return Tr.s("screen.dynamicvillages.builder_desk.left_out", "left out");
        String text = Tr.s("screen.dynamicvillages.builder_desk.short_n", "%s short", BuilderWords.n(missing));
        return !makes || row.makes() <= 0 ? text
                : text + " · " + Tr.s("screen.dynamicvillages.builder_desk.part_makes", "makes %s", BuilderWords.n(row.makes()));
    }

    private int blockMaxScroll() {
        if (blocks == null || !ready) return 0;
        int height = gaps.isEmpty() ? blocks.size() * LINE_H : gaps.size() * (GAP_H + 2);
        return Math.max(0, height - 2 - (listBottom() - listTop()));
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    void render(GuiGraphics graphics, Font font, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        this.font = font;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        cutLines.clear();
        ownW = 0;
        if (rows != null) syncPicked(rows);
        givenScroll = Mth.clamp(givenScroll, 0, givenMaxScroll());
        if (showPicked && picked != null && shown().contains(pickedIndex)) showCard(pickedIndex);
        showPicked = false;
        cardScroll = Mth.clamp(cardScroll, 0, cardMaxScroll());
        blockScroll = Mth.clamp(blockScroll, 0, blockMaxScroll());
        renderOrders(graphics, rows, mouseX, mouseY);
        renderGiven(graphics, mouseX, mouseY);
        renderDetail(graphics, rows, mouseX, mouseY);
    }

    private void renderOrders(GuiGraphics graphics, @Nullable List<BuildOrderPayloads.ProjectRow> rows,
                              int mouseX, int mouseY) {
        graphics.fill(left, top, ordersRight(), bottom, PANEL_DARK);
        int open = openCount();
        String count = Tr.s("screen.dynamicvillages.builder_desk.of", "%s of %s", open, MAX_ORDERS);
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.orders", "Orders"), ordersRight() - left - 22 - font.width(count)), left + 8, top + 6,
                ACCENT, false);
        graphics.drawString(font, count, ordersRight() - 8 - font.width(count), top + 6, MUTED, false);
        String ghosts = ClientConfig.showBuildGhosts() ? Tr.s("screen.dynamicvillages.builder_desk.ghosts_on", "Ghosts in world: On") : Tr.s("screen.dynamicvillages.builder_desk.ghosts_off", "Ghosts in world: Off");
        StorageUi.button(graphics, font, cardX(), ghostsY(), ghostsW(), GHOSTS_H, StorageUi.trim(font, ghosts, ghostsW() - 6),
                overGhosts(mouseX, mouseY), true);
        if (search != null) {
            search.setPosition(cardX(), searchY());
            search.setWidth(ghostsW());
        }
        if (rows == null || rows.isEmpty()) return;
        List<Integer> shown = shown();
        if (shown.isEmpty()) {
            graphics.drawString(font, BuilderWords.nothingFound(), left + 8, cardsTop() + 4, MUTED, false);
            return;
        }
        int x = cardX(), w = cardW();
        graphics.enableScissor(left, cardsTop(), ordersRight(), cardsBottom());
        if (shownOpen < shown.size()) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.builder_desk.finished", "Finished"), left + 8, cardY(shown.get(shownOpen)) - DONE_HEAD_H + 6, ACCENT, false);
        }
        for (int i : shown) {
            int y = cardY(i);
            if (y + cardH(i) <= cardsTop() || y >= cardsBottom()) continue;
            BuildOrderPayloads.ProjectRow row = rows.get(i);
            boolean isPicked = row.id().equals(picked);
            if (row.finished()) {
                StorageUi.row(graphics, x, y, w, DONE_H, isPicked,
                        overCards(mouseX, mouseY) && inside(mouseX, mouseY, x, y, w, DONE_H));
                cardLine(graphics, row.name(), x + 6, y + 5, w - 12, TEXT);
                cardLine(graphics, line(row), x + 6, y + 16, w - 12, row.missed() > 0 ? GOLD : MUTED);
                continue;
            }
            // The mod's card: grey frame; the picked one green with the green line along its bottom.
            StorageUi.row(graphics, x, y, w, CARD_H, isPicked,
                    overCards(mouseX, mouseY) && inside(mouseX, mouseY, x, y, w, CARD_H));
            graphics.drawString(font, Integer.toString(i + 1), x + 6, y + 5, MUTED, false);
            boolean arrows = isPicked && !searching();
            int nameW = w - 18 - 6 - (arrows ? 2 * ARROW_W + 6 : 0);
            cardLine(graphics, row.name(), x + 18, y + 5, nameW, TEXT);
            String percent = row.progress() + "%";
            int percentX = x + w - 6 - font.width(percent);
            graphics.drawString(font, StorageUi.trim(font, line(row), percentX - 6 - (x + 18)), x + 18, y + 16,
                    broken(row) ? DENIED : MUTED, false);
            graphics.drawString(font, percent, percentX, y + 16, MUTED, false);
            bar(graphics, x + 18, y + 27, x + w - 6, 6, row.progress(), row.paused());
            if (arrows) {
                arrowButton(graphics, upX(), arrowY(i), true, i > 0, mouseX, mouseY);
                arrowButton(graphics, downX(), arrowY(i), false, i < open - 1, mouseX, mouseY);
            }
        }
        graphics.disableScissor();
        if (cardMaxScroll() > 0) {
            StorageUi.scrollbar(graphics, ordersRight() - 8, cardsTop(), cardsBottom() - cardsTop(), cardScroll,
                    cardMaxScroll(), cardsBottom() - cardsTop());
        }
    }

    /** A progress bar: grey frame, dark trough, green fill (grey while paused). */
    private static void bar(GuiGraphics graphics, int x0, int y, int x1, int height, int progress, boolean paused) {
        if (x1 - x0 < 3) return;
        graphics.fill(x0, y, x1, y + height, PANEL_BORDER);
        graphics.fill(x0 + 1, y + 1, x1 - 1, y + height - 1, TROUGH);
        int fill = (x1 - x0 - 2) * Mth.clamp(progress, 0, 100) / 100;
        if (fill > 0) graphics.fill(x0 + 1, y + 1, x0 + 1 + fill, y + height - 1, paused ? PAUSED_BAR : ACCENT);
    }

    /** A small button with a 5 by 3 triangle in its middle. */
    private void arrowButton(GuiGraphics graphics, int x, int y, boolean up, boolean enabled, int mouseX, int mouseY) {
        StorageUi.button(graphics, font, x, y, ARROW_W, ARROW_H, "", inside(mouseX, mouseY, x, y, ARROW_W, ARROW_H),
                enabled);
        int color = enabled ? TEXT : MUTED, cx = x + ARROW_W / 2, ty = y + (ARROW_H - 3) / 2;
        for (int row = 0; row < 3; row++) {
            int half = up ? row : 2 - row;
            graphics.fill(cx - half, ty + row, cx + half + 1, ty + row + 1, color);
        }
    }

    private void renderGiven(GuiGraphics graphics, int mouseX, int mouseY) {
        List<BuildOrderPayloads.GivenRow> given = menu.given();
        if (given.isEmpty()) return;
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.your_blocks", "Your blocks with the Builder"), ordersRight() - left - 16),
                left + 8, givenTop() + 4, ACCENT, false);
        if (givenMaxScroll() > 0) {
            int line = CELL + 2;
            StorageUi.scrollbar(graphics, ordersRight() - 8, givenTop() + 16, givenRows() * line - 2, givenScroll * line,
                    givenMaxScroll() * line, givenRows() * line);
        }
        for (int i = givenFrom(); i < givenTo(); i++) {
            int cx = givenCellX(i), cy = givenCellY(i);
            ItemStack stack = givenStack(given.get(i));
            boolean hover = inside(mouseX, mouseY, cx, cy, CELL, CELL);
            graphics.fill(cx, cy, cx + CELL, cy + CELL, hover ? BUTTON_HOVER_BORDER : PANEL_BORDER);
            graphics.fill(cx + 1, cy + 1, cx + CELL - 1, cy + CELL - 1, hover ? ROW_HOVER : ROW);
            graphics.renderFakeItem(stack, cx + 1, cy + 1);
            graphics.renderItemDecorations(font, stack, cx + 1, cy + 1, shortCount(given.get(i).count()));
        }
    }

    private void renderDetail(GuiGraphics graphics, @Nullable List<BuildOrderPayloads.ProjectRow> rows,
                              int mouseX, int mouseY) {
        graphics.fill(detailLeft(), top, right, bottom, PANEL_DARK);
        int x = textX(), width = textRight() - x, middle = (detailLeft() + right) / 2;
        BuildOrderPayloads.ProjectRow row = pickedRow();
        if (row == null) {
            if (rows == null) {
                graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.loading_orders", "Loading the orders..."), middle, (top + bottom) / 2 - 4, MUTED);
            } else {
                graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.nothing_ordered", "Nothing ordered yet."), middle, (top + bottom) / 2 - 10, TEXT);
                graphics.drawCenteredString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.nothing_ordered_help", "Pick a building on the Build or Themes tab."), width),
                        middle, (top + bottom) / 2 + 2, MUTED);
            }
            renderFooter(graphics, mouseX, mouseY, false);
            return;
        }
        // Header: name and who ordered it where; Show on map, Pause and Cancel on the right (finished: Try again and Close).
        boolean both = pauseShown(row), map = BuilderDeskBuildTab.noMap(menu) == null;
        int textW = mapX(row) - 8 - x;
        // The order's name is this pane's title, green like "Orders" and the other tabs' titles.
        drawLine(graphics, row.name(), x, top + 6, textW, ACCENT);
        String spot = row.origin().getX() + ", " + row.origin().getY() + ", " + row.origin().getZ();
        String where = row.orderedBy().isEmpty() ? Tr.s("screen.dynamicvillages.builder_desk.at", "at %s", spot) : Tr.s("screen.dynamicvillages.builder_desk.by_at", "by %s · at %s", row.orderedBy(), spot);
        drawLine(graphics, where, x, top + 17, textW, MUTED);
        StorageUi.button(graphics, font, mapX(row), buttonsY(), mapW(row), BUTTON_H, mapInWords(row) ? showOnMap() : "", overMap(mouseX, mouseY), map);
        if (!mapInWords(row)) {
            graphics.renderFakeItem(new ItemStack(Items.FILLED_MAP), mapX(row) + 2, buttonsY() + 2);
            if (!map) graphics.fill(RenderType.guiGhostRecipeOverlay(), mapX(row) + 2, buttonsY() + 2, mapX(row) + 18, buttonsY() + 18, TOKEN_VEIL);
        }
        if (both) {
            StorageUi.button(graphics, font, pauseX(), buttonsY(), pauseW(), BUTTON_H,
                    row.finished() ? tryAgain() : row.paused() ? resume() : pause(),
                    inside(mouseX, mouseY, pauseX(), buttonsY(), pauseW(), BUTTON_H), true);
        }
        boolean sure = row.id().equals(cancelAsked) && System.currentTimeMillis() < cancelAskedUntil;
        StorageUi.button(graphics, font, cancelX(), buttonsY(), cancelW(), BUTTON_H,
                sure ? sure() : row.finished() ? close() : cancel(),
                inside(mouseX, mouseY, cancelX(), buttonsY(), cancelW(), BUTTON_H), true);
        if (row.finished()) {
            drawLine(graphics, line(row), x, top + 32, width, row.missed() > 0 ? GOLD : MUTED);
            renderGaps(graphics, row, mouseX, mouseY);
            if (askOpen()) renderAsk(graphics, Tr.s("screen.dynamicvillages.builder_desk.ask_down", "Take this building down again?"), mouseX, mouseY);
            else renderFooter(graphics, mouseX, mouseY, true);
            return;
        }

        // Status, a wide thin bar, the percent.
        int statusW = width * 2 / 5;
        String percent = row.progress() + "%";
        graphics.drawString(font, StorageUi.trim(font, line(row), statusW), x, top + 32,
                broken(row) ? DENIED : MUTED, false);
        graphics.drawString(font, percent, textRight() - font.width(percent), top + 32, MUTED, false);
        bar(graphics, x + statusW + 8, top + 33, textRight() - font.width(percent) - 6, 6, row.progress(),
                row.paused());

        if (row.down() == BuildOrderPayloads.Down.IS) {
            // Nothing to give and nothing to place: only what becomes of the blocks.
            List<String> lines = wrap(Tr.s("screen.dynamicvillages.builder_desk.down_text", "The Builder takes out only the blocks it put there. They go to the village storage, and blocks players gave go back to them. What players added stays."),
                    Math.min(260, width));
            int y = (listTop() + listBottom()) / 2 - 4 - lines.size() * 11 / 2;
            for (int i = 0; i < lines.size(); i++) graphics.drawCenteredString(font, lines.get(i), middle, y + i * 11, MUTED);
            renderFooter(graphics, mouseX, mouseY, true);
            return;
        }
        if (slotShown()) renderSlot(graphics, row.token(), mouseX, mouseY);

        // The blocks it still needs.
        graphics.drawString(font, blocksHead(), x, listTop() - 12, ACCENT, false);
        boolean list = listShown();
        if (list) {
            StorageUi.button(graphics, font, listButtonX(), listButtonY(), listButtonW(), LIST_BUTTON_H, takeList(), overListButton(mouseX, mouseY), true);
        }
        String pairHead = Tr.s("screen.dynamicvillages.builder_desk.have_need", "have / need");
        // Long words of another language: over the numbers, or a little further right, never on the heading.
        int pairX = Math.max(pairRight() - font.width(pairHead), (list ? listButtonX() + listButtonW() : x + font.width(blocksHead())) + 6);
        graphics.drawString(font, StorageUi.trim(font, pairHead, textRight() - pairX), pairX, listTop() - 12, MUTED, false);
        renderBlocks(graphics, mouseX, mouseY);
        if (askOpen()) {
            renderAsk(graphics, Tr.s("screen.dynamicvillages.builder_desk.ask_blocks", "What about the blocks so far?"), mouseX, mouseY);
        } else if (withoutOpen()) {
            askBox(graphics, Tr.s("screen.dynamicvillages.builder_desk.ask_without", "Go on without %s?", row.status().lacks()), mouseX, mouseY);
            StorageUi.button(graphics, font, withoutX(), askY(), withoutW(), BUTTON_H, goWithout(), overWithout(mouseX, mouseY), true);
        } else if (barOpen()) {
            renderGiveBar(graphics, mouseX, mouseY);
        } else {
            renderFooter(graphics, mouseX, mouseY, true);
        }
    }

    private static String blocksHead() { return Tr.s("screen.dynamicvillages.builder_desk.blocks", "Blocks"); }

    /** The question, "Leave it" and "Take it down" under it, and a cross to leave all as it was. */
    private void renderAsk(GuiGraphics graphics, String question, int mouseX, int mouseY) {
        askBox(graphics, question, mouseX, mouseY);
        if (!pickedDone) {
            StorageUi.button(graphics, font, leaveX(), askY(), leaveW(), BUTTON_H, leaveIt(), overLeave(mouseX, mouseY), true);
        }
        StorageUi.button(graphics, font, takeDownX(), askY(), downW(), BUTTON_H, takeDown(), overDown(mouseX, mouseY), true);
    }

    /** The framed box of a question, with its cross. */
    private void askBox(GuiGraphics graphics, String question, int mouseX, int mouseY) {
        int y0 = barTop(), x = barLeft() + 6;
        graphics.fill(barLeft(), y0, barRight(), y0 + GIVE_BAR_H, PANEL_BORDER);
        graphics.fill(barLeft() + 1, y0 + 1, barRight() - 1, y0 + GIVE_BAR_H - 1, PANEL);
        int[] close = barSpot(BarControl.CLOSE);
        drawLine(graphics, question, x, y0 + 9, close[0] - 6 - x, TEXT);
        closeButton(graphics, close, mouseX, mouseY);
    }

    private void closeButton(GuiGraphics graphics, int[] spot, int mouseX, int mouseY) {
        StorageUi.button(graphics, font, spot[0], spot[1], spot[2], spot[3], "",
                inside(mouseX, mouseY, spot[0], spot[1], spot[2], spot[3]), true);
        // A small cross, drawn like the arrows so it sits dead centre.
        int cx = spot[0] + spot[2] / 2, cy = spot[1] + spot[3] / 2;
        for (int i = -2; i <= 2; i++) {
            graphics.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, TEXT);
            graphics.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, TEXT);
        }
    }

    /** The picked order takes a building token (or holds one): the Builder hangs it when the building stands. */
    private boolean slotShown() {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && row.token().slot() && row.token().kind() != null;
    }

    private boolean overSlot(double mouseX, double mouseY) {
        return slotShown() && inside(mouseX, mouseY, rowX(), slotY(), slotW(), ROW_H);
    }

    /** "Kitchen Token, optional" with a pale token; once it is in: the token, and what becomes of it. */
    private void renderSlot(GuiGraphics graphics, BuildOrderPayloads.TokenRow token, int mouseX, int mouseY) {
        int x = rowX(), y = slotY(), w = slotW(), textX = x + 22, end = x + w - 6;
        TokenType shown = token.in() == null ? token.kind() : token.in();
        StorageUi.row(graphics, x, y, w, ROW_H, false, overSlot(mouseX, mouseY));
        Item item = ItemFrameTokenRegistry.item(shown);
        if (item != null) graphics.renderFakeItem(new ItemStack(item), x + 2, y + 2);
        String name = OrderToken.name(shown).getString();
        if (token.in() == null) {
            graphics.fill(RenderType.guiGhostRecipeOverlay(), x + 2, y + 2, x + 18, y + 18, TOKEN_VEIL);
            String put = carriesFor(token) ? Tr.s("screen.dynamicvillages.builder_desk.token_put", "Click to put yours in") : "", optional = Tr.s("screen.dynamicvillages.builder_desk.token_optional", "%s, optional", name);
            graphics.drawString(font, StorageUi.trim(font, optional, end - textX), textX, y + 6, MUTED, false);
            if (!put.isEmpty() && textX + font.width(optional) + 10 + font.width(put) <= end) {
                graphics.drawString(font, put, end - font.width(put), y + 6, TEXT, false);
            }
            return;
        }
        graphics.drawString(font, StorageUi.trim(font, name, end - textX), textX, y + 6, TEXT, false);
        String then = Tr.s("screen.dynamicvillages.builder_desk.token_then", "The Builder hangs it when done");
        if (textX + font.width(name) + 10 + font.width(then) <= end) {
            graphics.drawString(font, then, end - font.width(then), y + 6, MUTED, false);
        }
    }

    /** A token lies in your inventory that would do here. */
    private static boolean carriesFor(BuildOrderPayloads.TokenRow token) {
        Player player = Minecraft.getInstance().player;
        if (player == null || token.kind() == null) return false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (OrderToken.fit(token.kind(), token.sure(), ItemFrameTokenRegistry.tokenType(stack)) > 0) return true;
        }
        return false;
    }

    private static List<Component> slotTooltip(BuildOrderPayloads.TokenRow token) {
        TokenType shown = token.in() == null ? token.kind() : token.in();
        List<Component> lines = BuilderWords.tip(OrderToken.name(shown).getString(),
                Tr.s("screen.dynamicvillages.builder_desk.token_tip", "The Builder hangs it next to the door\nwhen the building is done, so it counts."));
        if (token.in() != null) {
            lines.add(gray(token.yours() ? Tr.s("screen.dynamicvillages.builder_desk.token_take", "Click to take it back.") : Tr.s("screen.dynamicvillages.builder_desk.token_other", "Another player put it in.")));
            return lines;
        }
        // Only guessed from its blocks: the player may know better.
        if (!token.sure()) lines.add(gray(Tr.s("screen.dynamicvillages.builder_desk.token_unsure", "Another building's token works too.")));
        lines.add(gray(carriesFor(token) ? Tr.s("screen.dynamicvillages.builder_desk.token_put_tip", "Click to put yours in.") : Tr.s("screen.dynamicvillages.builder_desk.token_buy", "The Mayor sells them.")));
        return lines;
    }

    /** The blocks a finished order left out (or left standing), a row each: name and place, and why under it. */
    private void renderGaps(GuiGraphics graphics, BuildOrderPayloads.ProjectRow order, int mouseX, int mouseY) {
        int middle = (detailLeft() + right) / 2;
        boolean down = order.down() == BuildOrderPayloads.Down.IS;
        String stands = Tr.s("screen.dynamicvillages.builder_desk.all_stands", "All of it stands."), all = down ? Tr.s("screen.dynamicvillages.builder_desk.all_out", "All of its blocks are out.") : stands;
        if (order.missed() == 0 && !order.token().words().isEmpty()) {
            // All of it stands, and one thing is left for the player to do.
            List<String> lines = wrap(order.token().words(), Math.min(260, textRight() - textX()));
            int y = (listTop() + listBottom()) / 2 - 4 - (lines.size() * 11 + 5) / 2;
            graphics.drawCenteredString(font, stands, middle, y, MUTED);
            for (int i = 0; i < lines.size(); i++) graphics.drawCenteredString(font, lines.get(i), middle, y + 16 + i * 11, TEXT);
            return;
        }
        if (order.missed() == 0 || !ready || gaps.isEmpty()) {
            graphics.drawCenteredString(font, order.missed() == 0 ? all : Tr.s("screen.dynamicvillages.builder_desk.looking_spots", "Looking at the spots..."), middle,
                    (listTop() + listBottom()) / 2 - 4, MUTED);
            return;
        }
        graphics.drawString(font, down ? Tr.s("screen.dynamicvillages.builder_desk.still_there_head", "Blocks still there") : Tr.s("screen.dynamicvillages.builder_desk.left_out_head", "Blocks left out"), textX(), listTop() - 12,
                ACCENT, false);
        if (order.missed() > gaps.size()) {
            String some = Tr.s("screen.dynamicvillages.builder_desk.first_of", "the first %s of %s", BuilderWords.n(gaps.size()), BuilderWords.n(order.missed()));
            graphics.drawString(font, some, textRight() - font.width(some), listTop() - 12, MUTED, false);
        }
        int x = rowX(), w = rowW();
        graphics.enableScissor(detailLeft(), listTop(), right, listBottom());
        for (int i = 0; i < gaps.size(); i++) {
            int y = listTop() + i * (GAP_H + 2) - blockScroll;
            if (y + GAP_H <= listTop()) continue;
            if (y >= listBottom()) break;
            BuildOrderPayloads.GapRow gap = gaps.get(i);
            StorageUi.row(graphics, x, y, w, GAP_H, false,
                    overList(mouseX, mouseY) && inside(mouseX, mouseY, x, y, w, GAP_H));
            graphics.renderFakeItem(gapStack(gap), x + 3, y + 5);
            String place = gap.pos().toShortString();
            int placeX = x + w - 6 - font.width(place);
            graphics.drawString(font, StorageUi.trim(font, gapName(gap), placeX - 8 - (x + 24)), x + 24, y + 4, TEXT, false);
            graphics.drawString(font, place, placeX, y + 4, MUTED, false);
            graphics.drawString(font, StorageUi.trim(font, gapWhy(gap), x + w - 6 - (x + 24)), x + 24, y + 15, MUTED, false);
        }
        graphics.disableScissor();
        if (blockMaxScroll() > 0) {
            StorageUi.scrollbar(graphics, listBarX(), listTop(), listBottom() - listTop(), blockScroll,
                    blockMaxScroll(), listBottom() - listTop());
        }
    }

    private static ItemStack gapStack(BuildOrderPayloads.GapRow gap) {
        return new ItemStack(BuiltInRegistries.BLOCK.containsKey(gap.block()) ? BuiltInRegistries.BLOCK.get(gap.block())
                : BuiltInRegistries.ITEM.get(gap.block()));
    }

    /** "Torch"; "Bedrock, still there" for what should be gone; "A block" when its name is not known. */
    private static String gapName(BuildOrderPayloads.GapRow gap) {
        Block block = BuiltInRegistries.BLOCK.get(gap.block());
        ItemStack stack = gapStack(gap);
        String name = block == Blocks.AIR && stack.isEmpty() ? Tr.s("screen.dynamicvillages.builder_desk.a_block", "A block")
                : (stack.isEmpty() ? block.getName() : stack.getHoverName()).getString();
        return gap.clear() ? Tr.s("screen.dynamicvillages.builder_desk.still_there", "%s, still there", name) : name;
    }

    private static String gapWhy(BuildOrderPayloads.GapRow gap) {
        return switch (gap.why()) {
            case NONE -> gap.clear() ? Tr.s("screen.dynamicvillages.builder_desk.gap_not_out", "It could not be taken out.") : Tr.s("screen.dynamicvillages.builder_desk.gap_not_in", "It could not be put in.");
            case SOMEBODY -> Tr.s("screen.dynamicvillages.builder_desk.gap_somebody", "Somebody stood there.");
            case NO_HOLD -> Tr.s("screen.dynamicvillages.builder_desk.gap_no_hold", "There is nothing to hold it.");
            case OUT_OF_REACH -> Tr.s("screen.dynamicvillages.builder_desk.gap_no_place", "The Builder found no place to do it from.");
            case TOO_HARD -> Tr.s("screen.dynamicvillages.builder_desk.gap_too_hard", "What stands there can't be broken.");
            case HOLDS_SOMETHING -> Tr.s("screen.dynamicvillages.builder_desk.gap_holds", "What stands there has something in it.");
            case ROOM -> Tr.s("screen.dynamicvillages.builder_desk.gap_room", "The room of another building is there.");
            case OTHER_HALF -> Tr.s("screen.dynamicvillages.builder_desk.gap_other_half", "There is no room for its other half.");
            case WONT_STAY -> Tr.s("screen.dynamicvillages.builder_desk.gap_wont_stay", "It was put in, but gone again each time.");
            case HOLDS_UP -> Tr.s("screen.dynamicvillages.builder_desk.gap_holds_up", "Something else hangs or stands on it.");
            case IN_USE -> Tr.s("screen.dynamicvillages.builder_desk.gap_in_use", "Somebody was asleep in this bed.");
            case NO_ROOM -> Tr.s("screen.dynamicvillages.builder_desk.gap_no_room", "Something else stands there.");
            case DRESSED -> Tr.s("screen.dynamicvillages.builder_desk.gap_dressed", "There is armor on it.");
            case YOURS -> Tr.s("screen.dynamicvillages.builder_desk.gap_yours", "Something of yours stands there.");
            case NONE_HAD -> Tr.s("screen.dynamicvillages.builder_desk.gap_none_had", "The village had none of it.");
        };
    }

    private void renderBlocks(GuiGraphics graphics, int mouseX, int mouseY) {
        int middle = (detailLeft() + right) / 2;
        BuildOrderPayloads.ProjectRow order = pickedRow();
        boolean unreadable = order != null && (broken(order) || order.status().kind() == BuildStatus.Kind.UNREADABLE);
        String empty = (blocks == null || !ready) && unreadable ? Tr.s("screen.dynamicvillages.builder_desk.no_list", "No list: the blueprint file can't be read.")
                : blocks == null || !ready ? Tr.s("screen.dynamicvillages.builder_desk.counting", "Counting the blocks...")
                : blocks.isEmpty() ? Tr.s("screen.dynamicvillages.builder_desk.nothing_left", "Nothing left to place.") : null;
        if (empty != null) {
            graphics.drawCenteredString(font, empty, middle, (listTop() + listBottom()) / 2 - 4, MUTED);
            return;
        }
        int x = rowX(), w = rowW(), shortRight = shortRight(), pairRight = pairRight();
        graphics.enableScissor(detailLeft(), listTop(), right, listBottom());
        for (int i = 0; i < blocks.size(); i++) {
            int y = listTop() + i * LINE_H - blockScroll;
            if (y + ROW_H <= listTop()) continue;
            if (y >= listBottom()) break;
            BuildOrderPayloads.BlockNeed row = blocks.get(i);
            // A framed row each; the one the give bar is open for shows as picked.
            StorageUi.row(graphics, x, y, w, ROW_H, barOpen() && row.item().equals(chosen),
                    overList(mouseX, mouseY) && inside(mouseX, mouseY, x, y, w, ROW_H));
            int missing = shortOf(row);
            ItemStack stack = stack(row);
            graphics.renderFakeItem(stack, x + 2, y + 2);
            graphics.drawString(font, StorageUi.trim(font, stack.getHoverName().getString(), pairRight - pairW - 8 - (x + 22)), x + 22, y + 6,
                    missing > 0 ? TEXT : MUTED, false);
            String pair = pair(row);
            graphics.drawString(font, pair, pairRight - font.width(pair), y + 6, missing > 0 ? TEXT : MUTED, false);
            if (missing > 0) {
                // Green: short, but he can make every one of them.
                String text = shortText(row, makesShown());
                graphics.drawString(font, text, shortRight - font.width(text), y + 6,
                        without(row) ? MUTED : row.makes() >= missing ? ACCENT : GOLD, false);
            }
        }
        graphics.disableScissor();
        if (blockMaxScroll() > 0) {
            StorageUi.scrollbar(graphics, listBarX(), listTop(), listBottom() - listTop(), blockScroll,
                    blockMaxScroll(), listBottom() - listTop());
        }
    }

    /** The bottom line: the latest answer, else free building, else how much is short; Give on the right. */
    private void renderFooter(GuiGraphics graphics, int mouseX, int mouseY, boolean orderShown) {
        boolean give = orderShown && giveShown(), down = orderShown && downShown(), without = orderShown && withoutShown(),
                once = orderShown && againShown();
        int x = textX(), y = footerY() + 6;
        int width = (without ? withoutX() - 8 : give ? giveX() - 8 : once ? againX() - 8 : textRight()) - x;
        String line = null, said = notice != null && System.currentTimeMillis() < noticeUntil ? notice : null;
        int color = MUTED;
        // Too long for the room beside the buttons: over the end of the list instead.
        boolean box = said != null && font.width(said) > width;
        if (box) renderAnswer(graphics, said);
        if (said != null && !box) {
            line = said;
            color = noticeOk ? TEXT : GOLD;
        } else if (orderShown && pickedRow() != null && pickedRow().finished()) {
            if (pickedRow().missed() > 0) {
                line = Tr.s("screen.dynamicvillages.builder_desk.fix_spots", "Fix these spots, then press Try again.");
                String token = pickedRow().token().words();
                if (!token.isEmpty()) {
                    y -= 5;
                    drawLine(graphics, token, x, y + 11, width, TEXT);
                }
            }
        } else if (orderShown && !menu.freeBy().isEmpty() && pickedRow() != null
                && pickedRow().down() != BuildOrderPayloads.Down.IS) {
            line = Tr.s("screen.dynamicvillages.builder_desk.free_none", "Free building is on (%s): the Builder uses none of these.", menu.freeBy());
            color = TEXT;
        } else if (orderShown && blocks != null && ready && !blocks.isEmpty()) {
            line = shortLine(width, true);
            if (ownUnused() && width >= MIN_LINE) {
                // Two lines: he may not take what players put in storage, and nobody would guess it.
                y -= 5;
                ownX = x;
                ownY = y + 11;
                String own = font.width(ownGiveText()) <= width ? ownGiveText() : ownUnusedText();
                ownW = Math.min(width, font.width(own));
                graphics.drawString(font, StorageUi.trim(font, own, width), ownX, ownY, GOLD, false);
            }
        }
        if (line != null && width >= MIN_LINE) drawLine(graphics, line, x, y, width, color);
        if (without) {
            StorageUi.button(graphics, font, withoutX(), footerY(), withoutW(), BUTTON_H, goWithout(), overWithout(mouseX, mouseY), true);
        }
        if (give) {
            StorageUi.button(graphics, font, giveX(), footerY(), giveW(), BUTTON_H, giveAll(),
                    inside(mouseX, mouseY, giveX(), footerY(), giveW(), BUTTON_H), canGiveAny());
        }
        if (down) {
            StorageUi.button(graphics, font, downButtonX(), footerY(), downW(), BUTTON_H, takeDown(),
                    overDownButton(mouseX, mouseY), pickedRow().down() == BuildOrderPayloads.Down.CAN);
        }
        if (once) {
            StorageUi.button(graphics, font, againX(), footerY(), againW(), BUTTON_H, StorageUi.trim(font, again != null ? fetching() : buildAgain(), againW() - 6),
                    overAgain(mouseX, mouseY), again == null);
        }
    }

    /** The latest answer in a box of its own, over the end of the list (above its item pictures). */
    private void renderAnswer(GuiGraphics graphics, String said) {
        List<String> lines = wrap(said, barRight() - barLeft() - 12);
        int y1 = footerY() - 4, y0 = y1 - lines.size() * 11 - 7;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        graphics.fill(barLeft(), y0, barRight(), y1, PANEL_BORDER);
        graphics.fill(barLeft() + 1, y0 + 1, barRight() - 1, y1 - 1, PANEL);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), barLeft() + 6, y0 + 5 + i * 11, noticeOk ? TEXT : GOLD, false);
        graphics.pose().popPose();
    }

    /** How much is short; with {@code makes} also what he can make of it, where {@code width} has room for that. */
    private String shortLine(int width, boolean makes) {
        int total = 0, kinds = 0, made = 0;
        for (BuildOrderPayloads.BlockNeed row : blocks) {
            if (shortOf(row) <= 0 || without(row)) continue;
            total += shortOf(row);
            made += Math.min(shortOf(row), row.makes());
            kinds++;
        }
        if (total == 0) return Tr.s("screen.dynamicvillages.builder_desk.everything", "Everything is there.");
        if (makes && made > 0) {
            String line = made >= total ? Tr.s("screen.dynamicvillages.builder_desk.short_makes_all", "%s blocks short, the Builder can make them", BuilderWords.n(total))
                    : Tr.s("screen.dynamicvillages.builder_desk.short_makes", "%s blocks short, the Builder can make %s", BuilderWords.n(total), BuilderWords.n(made));
            if (font.width(line) <= width) return line;
        }
        return kinds == 1 ? Tr.s("screen.dynamicvillages.builder_desk.short_one_kind", "%s blocks short (1 kind)", BuilderWords.n(total))
                : Tr.s("screen.dynamicvillages.builder_desk.short_kinds", "%s blocks short (%s kinds)", BuilderWords.n(total), kinds);
    }

    /** He doesn't wait for more of this block. */
    private boolean without(BuildOrderPayloads.BlockNeed row) {
        return row.without() && menu.freeBy().isEmpty();
    }

    /** Some of what the order is short of lies in storage, but belongs to players. */
    private boolean ownUnused() {
        for (BuildOrderPayloads.BlockNeed row : blocks) if (shortOf(row) > 0 && row.own() + row.ownMakes() > 0) return true;
        return false;
    }

    /** A line on a card; half behind the list's edge it has no hover text. */
    private void cardLine(GuiGraphics graphics, String line, int x, int y, int width, int color) {
        if (y >= cardsTop() && y + 9 <= cardsBottom()) drawLine(graphics, line, x, y, width, color);
        else graphics.drawString(font, StorageUi.trim(font, line, width), x, y, color, false);
    }

    /** One line of text; what doesn't fit is told on hovering it. */
    private void drawLine(GuiGraphics graphics, String line, int x, int y, int width, int color) {
        graphics.drawString(font, StorageUi.trim(font, line, width), x, y, color, false);
        if (font.width(line) <= width) return;
        cutLines.add(new CutLine(line, x, y, width));
    }

    /**
     * The give bar: the block with what you carry and gave (the server's answer in their place for
     * a few seconds), then the amount with its steppers, All, and Give.
     */
    private void renderGiveBar(GuiGraphics graphics, int mouseX, int mouseY) {
        BuildOrderPayloads.BlockNeed row = chosenRow();
        if (row == null) return;
        clampAmount();
        // A framed box, like the Mayor's rule rows; its buttons and the dark amount field sit inside.
        int y0 = barTop(), x = barLeft() + 6;
        graphics.fill(barLeft(), y0, barRight(), y0 + GIVE_BAR_H, PANEL_BORDER);
        graphics.fill(barLeft() + 1, y0 + 1, barRight() - 1, y0 + GIVE_BAR_H - 1, PANEL);
        ItemStack stack = stack(row);
        graphics.renderFakeItem(stack, x, y0 + 4);
        int[] take = barSpot(BarControl.TAKE), close = barSpot(BarControl.CLOSE);
        int textEnd = (take != null ? take[0] : close[0]) - 6;
        if (notice != null && System.currentTimeMillis() < noticeUntil) {
            drawLine(graphics, notice, x + 20, y0 + 9, textEnd - (x + 20), noticeOk ? TEXT : GOLD);
        } else {
            String name = StorageUi.trim(font, stack.getHoverName().getString(), textEnd - (x + 20));
            graphics.drawString(font, name, x + 20, y0 + 9, TEXT, false);
            int carry = carriedChosen(), gave = givenByMe();
            String info = carry > 0 ? Tr.s("screen.dynamicvillages.builder_desk.you_carry", "you carry %s", BuilderWords.n(carry)) : Tr.s("screen.dynamicvillages.builder_desk.you_carry_none", "you carry none");
            if (row.other() > 0) info += " · " + Tr.s("screen.dynamicvillages.builder_desk.enough_for", "enough to make %s", BuilderWords.n(row.other()));
            if (gave > 0) info += " · " + Tr.s("screen.dynamicvillages.builder_desk.you_gave", "you gave %s", BuilderWords.n(gave));
            int infoX = x + 20 + font.width(name) + 8;
            graphics.drawString(font, StorageUi.trim(font, info, textEnd - infoX), infoX, y0 + 9, MUTED, false);
        }
        if (take != null) {
            StorageUi.button(graphics, font, take[0], take[1], take[2], take[3], takeBack(),
                    inside(mouseX, mouseY, take[0], take[1], take[2], take[3]), true);
        }
        closeButton(graphics, close, mouseX, mouseY);

        boolean can = maxGive() > 0;
        for (BarControl control : BarControl.values()) {
            if (control == BarControl.TAKE || control == BarControl.CLOSE) continue;
            int[] spot = barSpot(control);
            if (spot == null) continue;
            boolean hover = inside(mouseX, mouseY, spot[0], spot[1], spot[2], spot[3]);
            if (control == BarControl.AMOUNT) {
                // The amount: a plain dark field, not a button.
                graphics.fill(spot[0], spot[1], spot[0] + spot[2], spot[1] + spot[3], PANEL_BORDER);
                graphics.fill(spot[0] + 1, spot[1] + 1, spot[0] + spot[2] - 1, spot[1] + spot[3] - 1, PANEL_DARK);
                String text = BuilderWords.n(amount);
                graphics.drawString(font, text, spot[0] + (spot[2] - font.width(text) + 1) / 2, spot[1] + 6,
                        can ? TEXT : MUTED, false);
                continue;
            }
            String label = control == BarControl.GIVE ? Tr.s("screen.dynamicvillages.builder_desk.give_n", "Give %s", BuilderWords.n(amount))
                    : control == BarControl.ALL ? allLabel() : control.label;
            StorageUi.button(graphics, font, spot[0], spot[1], spot[2], spot[3], label, hover, can);
        }
    }

    private static ItemStack givenStack(BuildOrderPayloads.GivenRow row) {
        return new ItemStack(BuiltInRegistries.ITEM.get(row.item()));
    }

    private static String shortCount(int count) {
        return count < 1000 ? Integer.toString(count) : String.format(Locale.ROOT, "%.1fk", count / 1000f);
    }

    // =========================================================================
    // Hit tests and hover text
    // =========================================================================

    private boolean overCards(double mouseX, double mouseY) {
        return mouseX >= left && mouseX < ordersRight() && mouseY >= cardsTop() && mouseY < cardsBottom();
    }

    private boolean overList(double mouseX, double mouseY) {
        return mouseX >= detailLeft() && mouseX < right && mouseY >= listTop() && mouseY < listBottom();
    }

    /** The card under the mouse, or -1. */
    private int cardAt(double mouseX, double mouseY) {
        if (menu.projects() == null || !overCards(mouseX, mouseY)) return -1;
        for (int i : shown()) {
            if (inside(mouseX, mouseY, cardX(), cardY(i), cardW(), cardH(i))) return i;
        }
        return -1;
    }

    /** -1 up, 1 down, 0 neither: the arrows on the picked card. */
    private int arrowAt(double mouseX, double mouseY) {
        if (searching() || !overCards(mouseX, mouseY) || pickedRow() == null || pickedRow().finished() || !shown().contains(pickedIndex)) return 0;
        if (inside(mouseX, mouseY, upX(), arrowY(pickedIndex), ARROW_W, ARROW_H)) return -1;
        if (inside(mouseX, mouseY, downX(), arrowY(pickedIndex), ARROW_W, ARROW_H)) return 1;
        return 0;
    }

    private int givenAt(double mouseX, double mouseY) {
        for (int i = givenFrom(); i < givenTo(); i++) {
            if (inside(mouseX, mouseY, givenCellX(i), givenCellY(i), CELL, CELL)) return i;
        }
        return -1;
    }

    private boolean overGiven(double mouseX, double mouseY) {
        return !menu.given().isEmpty() && mouseX >= left && mouseX < ordersRight() && mouseY >= givenTop() && mouseY < bottom;
    }

    @Nullable
    private BuildOrderPayloads.BlockNeed blockAt(double mouseX, double mouseY) {
        if (blocks == null || !ready || !overList(mouseX, mouseY)) return null;
        int index = (int) Math.floor((mouseY - listTop() + blockScroll) / LINE_H);
        return index >= 0 && index < blocks.size() ? blocks.get(index) : null;
    }

    /** Over Pause, or Try again on a finished order with blocks left out. */
    private boolean overPause(double mouseX, double mouseY) {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        return row != null && pauseShown(row)
                && inside(mouseX, mouseY, pauseX(), buttonsY(), pauseW(), BUTTON_H);
    }

    @Nullable
    private BuildOrderPayloads.GapRow gapAt(double mouseX, double mouseY) {
        if (gaps.isEmpty() || !ready || !overList(mouseX, mouseY)) return null;
        int index = (int) Math.floor((mouseY - listTop() + blockScroll) / (GAP_H + 2));
        return index >= 0 && index < gaps.size() ? gaps.get(index) : null;
    }

    private boolean overCancel(double mouseX, double mouseY) {
        return pickedRow() != null && inside(mouseX, mouseY, cancelX(), buttonsY(), cancelW(), BUTTON_H);
    }

    private boolean overGive(double mouseX, double mouseY) {
        return pickedRow() != null && !boxOpen() && giveShown()
                && inside(mouseX, mouseY, giveX(), footerY(), giveW(), BUTTON_H);
    }

    /** The full status under the mouse when its line had to be cut short (the picked order's, or a card's), or null. */
    @Nullable
    private String cutStatusAt(int mouseX, int mouseY) {
        BuildOrderPayloads.ProjectRow row = pickedRow();
        if (row != null && !row.finished()) {
            int x = textX(), statusW = (textRight() - x) * 2 / 5;
            if (inside(mouseX, mouseY, x, top + 31, statusW, 10) && font.width(line(row)) > statusW) return line(row);
        }
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        if (rows == null || !overCards(mouseX, mouseY)) return null;
        int x = cardX(), w = cardW();
        for (int i : shown()) {
            BuildOrderPayloads.ProjectRow card = rows.get(i);
            if (card.finished()) break;
            int y = cardY(i);
            String percent = card.progress() + "%";
            int statusW = x + w - 6 - font.width(percent) - 6 - (x + 18);
            if (inside(mouseX, mouseY, x + 18, y + 15, statusW, 10) && font.width(line(card)) > statusW) return line(card);
        }
        return null;
    }

    /** Splits {@code text} into lines no wider than {@code width}, at spaces where it can. */
    private List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        String rest = text.trim();
        while (!rest.isEmpty()) {
            if (font.width(rest) <= width) {
                out.add(rest);
                break;
            }
            String part = font.plainSubstrByWidth(rest, width);
            int space = part.lastIndexOf(' ');
            if (space > 0) part = part.substring(0, space);
            if (part.isEmpty()) part = rest.substring(0, 1);
            out.add(part);
            rest = rest.substring(part.length()).trim();
        }
        return out;
    }

    /** The give bar control under the mouse, or null. */
    @Nullable
    private BarControl barAt(double mouseX, double mouseY) {
        if (!barOpen()) return null;
        for (BarControl control : BarControl.values()) {
            int[] spot = barSpot(control);
            if (spot != null && inside(mouseX, mouseY, spot[0], spot[1], spot[2], spot[3])) return control;
        }
        return null;
    }

    @Nullable
    List<Component> tooltip(int mouseX, int mouseY) {
        int arrow = arrowAt(mouseX, mouseY);
        if (arrow < 0) return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.sooner", "Sooner"), Tr.s("screen.dynamicvillages.builder_desk.sooner_tip", "Moves this order up. The Builder\nstarts with the top one.\nShift and click: straight to the top."));
        if (arrow > 0) return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.later", "Later"), Tr.s("screen.dynamicvillages.builder_desk.later_tip", "Moves this order one place down."));
        if (overGhosts(mouseX, mouseY)) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.ghosts", "Ghosts in world"),
                    Tr.s("screen.dynamicvillages.builder_desk.ghosts_tip", "Shows ordered buildings see-through\nwhere they will stand. Amber: no block\nfor it yet. Red: left for later."));
        }
        BuildOrderPayloads.ProjectRow row = pickedRow();
        if (overMap(mouseX, mouseY)) {
            return BuilderDeskBuildTab.noMap(menu) != null ? BuilderDeskBuildTab.noMapTooltip(menu)
                    : BuilderWords.tip(showOnMap(), Tr.s("screen.dynamicvillages.builder_desk.order_on_map_tip", "Opens the village map\nright at this building."));
        }
        if (overAgain(mouseX, mouseY)) {
            return BuilderWords.tip(buildAgain(), Tr.s("screen.dynamicvillages.builder_desk.build_again_tip",
                    "Adds this building to your copies\nand opens the map, so you can\norder it for another spot."));
        }
        if (overListButton(mouseX, mouseY)) {
            return BuilderWords.tip(takeList(), Tr.s("screen.dynamicvillages.builder_desk.take_list_tip",
                    "A book with the blocks still missing.\nCarry it yourself or hand it to a friend.\nIt says the day and stays as it is."));
        }
        if (overPause(mouseX, mouseY) && row != null && row.finished()) {
            return BuilderWords.tip(tryAgain(),
                    Tr.s("screen.dynamicvillages.builder_desk.try_again_tip", "The Builder has another go at these blocks.\nNothing else in the building is touched."));
        }
        if (overPause(mouseX, mouseY) && row != null) {
            return row.paused()
                    ? BuilderWords.tip(resume(), Tr.s("screen.dynamicvillages.builder_desk.resume_tip", "The Builder picks this order up again."))
                    : BuilderWords.tip(pause(), Tr.s("screen.dynamicvillages.builder_desk.pause_tip", "The Builder skips this order\nuntil you press Resume."));
        }
        String status = cutStatusAt(mouseX, mouseY);
        if (status != null) {
            // A status too long for its line ("Waiting for: Granite (couldn't...") is shown whole here.
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.builder_desk.status", "Status")));
            for (String part : wrap(status, 200)) lines.add(gray(part));
            return lines;
        }
        boolean goes = row != null && row.down() == BuildOrderPayloads.Down.IS;
        if (overCancel(mouseX, mouseY) && row != null && row.finished()) {
            return BuilderWords.tip(close(), goes
                    ? Tr.s("screen.dynamicvillages.builder_desk.close_down_tip", "Takes it off this list. Click twice\nto be sure. What still stands stays.")
                    : Tr.s("screen.dynamicvillages.builder_desk.close_order_tip", "Takes it off this list. Click twice\nto be sure. The building stays."));
        }
        if (overCancel(mouseX, mouseY) && goes) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.cancel_order", "Cancel this order"),
                    Tr.s("screen.dynamicvillages.builder_desk.cancel_down_tip", "The Builder stops taking it down.\nWhat still stands stays.\nClick twice to be sure."));
        }
        if (overCancel(mouseX, mouseY) && row != null && row.down() == BuildOrderPayloads.Down.CAN) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.cancel_order", "Cancel this order"),
                    Tr.s("screen.dynamicvillages.builder_desk.cancel_ask_tip", "Asks you first what happens to\nthe blocks that stand already."));
        }
        if (overLeave(mouseX, mouseY)) {
            return BuilderWords.tip(leaveIt(), Tr.s("screen.dynamicvillages.builder_desk.leave_it_tip", "The order ends. The blocks\nstay where they are."));
        }
        if (overWithout(mouseX, mouseY)) {
            return BuilderWords.tip(goWithout(), Tr.s("screen.dynamicvillages.builder_desk.without_tip",
                    "The Builder stops waiting for them\nand builds the rest. Any that come\nin time still go in."));
        }
        if (overWithoutClose(mouseX, mouseY)) {
            return BuilderWords.tip(close(), Tr.s("screen.dynamicvillages.builder_desk.without_close", "The Builder waits for them."));
        }
        if (overAskClose(mouseX, mouseY)) {
            return BuilderWords.tip(close(), pickedDone ? Tr.s("screen.dynamicvillages.builder_desk.ask_close_done", "The building stays.")
                    : Tr.s("screen.dynamicvillages.builder_desk.ask_close_open", "The Builder goes on building."));
        }
        if (overDownButton(mouseX, mouseY) && row != null && row.down() == BuildOrderPayloads.Down.NOT_KNOWN) {
            return BuilderWords.tip(takeDown(),
                    Tr.s("screen.dynamicvillages.builder_desk.take_down_not", "Not for this one: it was begun before\nthe Builder kept note of its blocks."));
        }
        if (overDown(mouseX, mouseY) || overDownButton(mouseX, mouseY)) {
            return BuilderWords.tip(takeDown(),
                    Tr.s("screen.dynamicvillages.builder_desk.take_down_tip", "The Builder takes its own blocks out\nagain and brings them to storage.\nBlocks you gave come back to you."));
        }
        if (overCancel(mouseX, mouseY)) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.cancel_order", "Cancel this order"),
                    Tr.s("screen.dynamicvillages.builder_desk.cancel_order_tip", "Click twice to be sure.\nThe spot is free again after."));
        }
        BuildOrderPayloads.GapRow gap = gapAt(mouseX, mouseY);
        if (gap != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(gapName(gap)));
            for (String part : wrap(gapWhy(gap), 200)) lines.add(gray(part));
            lines.add(gray(Tr.s("screen.dynamicvillages.builder_desk.gap_at", "At %s", gap.pos().toShortString())));
            return lines;
        }
        if (overGive(mouseX, mouseY)) {
            return !canGiveAny() ? BuilderWords.tip(giveAll(),
                    Tr.s("screen.dynamicvillages.builder_desk.give_all_none", "You carry none of the blocks\nthis order is short of."))
                    : BuilderWords.tip(giveAll(),
                    Tr.s("screen.dynamicvillages.builder_desk.give_all_tip", "Hands the Builder every block this order\nis short of from your inventory, and wood\nor blocks it can make the others from.\nThey stay yours."));
        }
        int given = givenAt(mouseX, mouseY);
        if (given >= 0) {
            BuildOrderPayloads.GivenRow pile = menu.given().get(given);
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.amount_of", "%s %s", BuilderWords.n(pile.count()), givenStack(pile).getHoverName().getString()),
                    Tr.s("screen.dynamicvillages.builder_desk.given_tip", "Still yours. The Builder uses them\nbefore the village's blocks.\nClick to take them back."));
        }
        BarControl control = barAt(mouseX, mouseY);
        if (control != null) return barTooltip(control);
        for (CutLine cut : cutLines) {
            if (!inside(mouseX, mouseY, cut.x(), cut.y() - 1, cut.width(), 10)) continue;
            List<Component> lines = new ArrayList<>();
            for (String part : wrap(cut.text(), 200)) lines.add(Component.literal(part));
            return lines;
        }
        if (overSlot(mouseX, mouseY)) return slotTooltip(row.token());
        if (ownW > 0 && inside(mouseX, mouseY, ownX, ownY - 1, ownW, 10)) {
            List<Component> lines = BuilderWords.tip(ownUnusedText(),
                    Tr.s("screen.dynamicvillages.builder_desk.own_tip", "Right click the Builder with them\nto give them."));
            if (blocks != null) {
                blocks.stream().filter(own -> shortOf(own) > 0 && own.own() + own.ownMakes() > 0).limit(OWN_NAMED).forEach(own -> {
                    String name = stack(own).getHoverName().getString();
                    lines.add(gray(own.own() > 0 ? Tr.s("screen.dynamicvillages.builder_desk.amount_of", "%s %s", BuilderWords.n(own.own()), name)
                            : Tr.s("screen.dynamicvillages.builder_desk.own_enough", "enough to make %s %s", BuilderWords.n(own.ownMakes()), name)));
                });
            }
            return lines;
        }
        BuildOrderPayloads.BlockNeed block = blockAt(mouseX, mouseY);
        if (block != null) {
            // How "have" is made up; the line itself already says how many are short.
            String name = stack(block).getHoverName().getString();
            List<Component> out = BuilderWords.tip(name, Tr.s("screen.dynamicvillages.builder_desk.still_to_place", "%s still to place", BuilderWords.n(block.need())));
            out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.block_counts", "%s in storage or the pack, %s given", BuilderWords.n(block.have()), BuilderWords.n(block.given()))));
            if (!menu.freeBy().isEmpty()) return out;
            if (orderBefore()) out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.orders_before", "The orders before this one come first.")));
            if (shortOf(block) > 0 && block.without()) {
                out.add(gray(BuildItems.neverHad(BuiltInRegistries.ITEM.get(block.item()))
                        ? Tr.s("screen.dynamicvillages.builder_desk.never_had", "Nobody can get this block, so it is left out.")
                        : Tr.s("screen.dynamicvillages.builder_desk.not_waited", "The Builder doesn't wait for more.")));
            }
            if (shortOf(block) > 0 && block.own() > 0) {
                out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.more_own", "%s more in storage are a player's own.", BuilderWords.n(block.own()))));
            }
            if (shortOf(block) > 0 && block.ownMakes() > 0) {
                out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.own_makes", "A player's own things in storage would make %s.", BuilderWords.n(block.ownMakes()))));
            }
            if (shortOf(block) > 0) {
                if (block.makes() > 0) {
                    out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.row_makes", "%s short, the Builder can make %s.", BuilderWords.n(shortOf(block)), BuilderWords.n(block.makes()))));
                }
                if (block.bring() != null) {
                    out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.row_bring", "Or bring %s %s: the Builder makes them.", BuilderWords.n(block.count()),
                            new ItemStack(BuiltInRegistries.ITEM.get(block.bring())).getHoverName().getString())));
                }
                if (block.other() > 0) {
                    out.add(gray(Tr.s("screen.dynamicvillages.builder_desk.row_other", "You carry enough to make %s.", BuilderWords.n(block.other()))));
                }
            }
            boolean open = block.item().equals(chosen) && barOpen();
            out.add(gray(open ? Tr.s("screen.dynamicvillages.builder_desk.click_close", "Click again to close.") : Tr.s("screen.dynamicvillages.builder_desk.click_give", "Click to give some of yours.")));
            return out;
        }
        return null;
    }

    @Nullable
    private List<Component> barTooltip(BarControl control) {
        BuildOrderPayloads.BlockNeed row = chosenRow();
        if (row == null) return null;
        String name = stack(row).getHoverName().getString();
        return switch (control) {
            case ALL -> BuilderWords.tip(allLabel(), Tr.s("screen.dynamicvillages.builder_desk.all_tip", "As many as you carry and\nthis order still needs."));
            case GIVE -> maxGive() > 0
                    ? BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.give_n_of", "Give %s %s", BuilderWords.n(amount), name),
                            Tr.s("screen.dynamicvillages.builder_desk.give_tip", "They stay yours. The Builder uses\nthem before the village's blocks."))
                    : carriedChosen() <= 0 && row.other() <= 0
                            ? BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.carry_none", "You carry none"), Tr.s("screen.dynamicvillages.builder_desk.carry_none_tip", "Pick some up, then come back."))
                            : BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.nothing_to_give", "Nothing to give"), Tr.s("screen.dynamicvillages.builder_desk.nothing_to_give_tip", "Players already gave all of these."));
            case TAKE -> BuilderWords.tip(takeBack(),
                    Tr.s("screen.dynamicvillages.builder_desk.take_back_tip", "Returns all %s %s you gave\nto your inventory.", BuilderWords.n(givenByMe()), name));
            case CLOSE -> BuilderWords.tip(close(), Tr.s("screen.dynamicvillages.builder_desk.hide_bar", "Hides this bar."));
            default -> null;
        };
    }

    private static Component gray(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    // =========================================================================
    // Input
    // =========================================================================

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int arrow = arrowAt(mouseX, mouseY);
        BuildOrderPayloads.ProjectRow row = pickedRow();
        List<BuildOrderPayloads.ProjectRow> rows = menu.projects();
        if (arrow != 0 && row != null && rows != null) {
            boolean can = arrow < 0 ? pickedIndex > 0 : pickedIndex < openCount() - 1;
            if (can) action(row, arrow > 0 ? BuildOrderPayloads.DOWN : Screen.hasShiftDown() ? BuildOrderPayloads.FIRST : BuildOrderPayloads.UP);
            return true;
        }
        if (overGhosts(mouseX, mouseY)) {
            ClientConfig.setShowBuildGhosts(!ClientConfig.showBuildGhosts());
            return true;
        }
        int card = cardAt(mouseX, mouseY);
        if (card >= 0 && rows != null) {
            wanted = null;
            takingDown = null;
            pickedIndex = card;
            pick(rows.get(card));
            return true;
        }
        int given = givenAt(mouseX, mouseY);
        if (given >= 0) {
            PacketDistributor.sendToServer(new BuildOrderPayloads.GivenTakeBack(menu.villagerId(),
                    menu.given().get(given).item()));
            return true;
        }
        if (row == null) return false;
        if (overMap(mouseX, mouseY)) {
            if (BuilderDeskBuildTab.noMap(menu) == null) {
                desk.showOnMap(new VillageModelView.Look(row.origin(), row.sizeX(), row.sizeY(), row.sizeZ(), row.name()));
            }
            return true;
        }
        if (overAgain(mouseX, mouseY)) {
            askAgain(row);
            return true;
        }
        if (overListButton(mouseX, mouseY)) {
            action(row, BuildOrderPayloads.LIST);
            return true;
        }
        if (overPause(mouseX, mouseY)) {
            action(row, row.finished() ? BuildOrderPayloads.RETRY : row.paused() ? BuildOrderPayloads.RESUME : BuildOrderPayloads.PAUSE);
            return true;
        }
        if (overCancel(mouseX, mouseY) && !row.finished() && row.down() == BuildOrderPayloads.Down.CAN) {
            if (askOpen()) asking = null;
            else askAbout(row);
            return true;
        }
        if (overDownButton(mouseX, mouseY)) {
            if (row.down() == BuildOrderPayloads.Down.CAN) askAbout(row);
            return true;
        }
        if (overWithoutClose(mouseX, mouseY)) {
            askingWithout = null;
            return true;
        }
        if (overWithout(mouseX, mouseY)) {
            if (withoutOpen()) {
                action(row, BuildOrderPayloads.WITHOUT);
                askingWithout = null;
            } else {
                askingWithout = row.id();
                notice = null;
            }
            return true;
        }
        if (askOpen() && (overAskClose(mouseX, mouseY) || overLeave(mouseX, mouseY) || overDown(mouseX, mouseY))) {
            if (overLeave(mouseX, mouseY)) {
                PacketDistributor.sendToServer(new BuildOrderPayloads.ProjectCancel(menu.villagerId(), row.id()));
            } else if (overDown(mouseX, mouseY)) {
                takingDown = row.origin();
                action(row, BuildOrderPayloads.TAKE_DOWN);
            }
            asking = null;
            return true;
        }
        if (overCancel(mouseX, mouseY)) {
            if (row.id().equals(cancelAsked) && System.currentTimeMillis() < cancelAskedUntil) {
                cancelAsked = null;
                PacketDistributor.sendToServer(new BuildOrderPayloads.ProjectCancel(menu.villagerId(), row.id()));
            } else {
                cancelAsked = row.id();
                cancelAskedUntil = System.currentTimeMillis() + 3000;
            }
            return true;
        }
        if (overGive(mouseX, mouseY)) {
            action(row, BuildOrderPayloads.GIVE);
            return true;
        }
        if (overSlot(mouseX, mouseY)) {
            // What goes in, and whether it may be taken out, the server decides and says.
            action(row, row.token().in() == null ? BuildOrderPayloads.TOKEN_IN : BuildOrderPayloads.TOKEN_OUT);
            return true;
        }
        BarControl control = barAt(mouseX, mouseY);
        if (control != null) {
            barClicked(row, control);
            return true;
        }
        if (blockMaxScroll() > 0 && mouseX >= listBarX() - 2 && mouseX < listBarX() + BAR_W + 2
                && mouseY >= listTop() && mouseY < listBottom()) {
            draggingBar = true;
            scrollTo(mouseY);
            return true;
        }
        BuildOrderPayloads.BlockNeed block = blockAt(mouseX, mouseY);
        if (block != null && menu.freeBy().isEmpty()) {
            // A block line opens the give bar for it; the same line again closes it.
            if (block.item().equals(chosen) && barOpen()) {
                chosen = null;
            } else {
                choose(block);
            }
            return true;
        }
        return false;
    }

    private void barClicked(BuildOrderPayloads.ProjectRow row, BarControl control) {
        switch (control) {
            case LESS16 -> amount -= 16;
            case LESS1 -> amount -= 1;
            case MORE1 -> amount += 1;
            case MORE16 -> amount += 16;
            case ALL -> amount = maxGive();
            case GIVE -> {
                if (maxGive() > 0 && amount > 0) {
                    PacketDistributor.sendToServer(new BuildOrderPayloads.GiveItem(menu.villagerId(), row.id(),
                            chosen, amount));
                }
            }
            case TAKE -> PacketDistributor.sendToServer(new BuildOrderPayloads.GivenTakeBack(menu.villagerId(),
                    chosen));
            case CLOSE -> chosen = null;
            default -> { }
        }
        clampAmount();
    }

    private void action(BuildOrderPayloads.ProjectRow row, int action) {
        PacketDistributor.sendToServer(new BuildOrderPayloads.ProjectAction(menu.villagerId(), row.id(), action));
    }

    boolean mouseDragged(double mouseY) {
        if (!draggingBar) return false;
        scrollTo(mouseY);
        return true;
    }

    boolean mouseReleased() {
        boolean was = draggingBar;
        draggingBar = false;
        return was;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (overCards(mouseX, mouseY)) {
            cardScroll = Mth.clamp(cardScroll - (int) Math.round(scrollY * (CARD_H + 2)), 0, cardMaxScroll());
            return true;
        }
        if (overGiven(mouseX, mouseY)) {
            givenScroll = Mth.clamp(givenScroll - (int) Math.signum(scrollY), 0, givenMaxScroll());
            return true;
        }
        if (overList(mouseX, mouseY)) {
            blockScroll = Mth.clamp(blockScroll - (int) Math.round(scrollY * LINE_H), 0, blockMaxScroll());
            return true;
        }
        return false;
    }

    private void scrollTo(double mouseY) {
        double part = (mouseY - listTop()) / Math.max(1, listBottom() - listTop());
        blockScroll = (int) Math.round(Mth.clamp(part, 0, 1) * blockMaxScroll());
    }
}
