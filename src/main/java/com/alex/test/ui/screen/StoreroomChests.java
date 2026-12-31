package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.StorageRoomPayloads;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.ui.StorageRoomMenu.ContainerMarker;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageBuilding.DepositFilter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The storage window's Chests tab: what the picked chest, several of them or the whole room (its door) may hold. Kinds
 * (off, taken, kept out), single items, the lock, a chest an item frame decides for, and what a Discard Bin does.
 */
final class StoreroomChests {
    private static final int BUTTON_H = 14, STEP = 16, COLUMNS = 9, SHELF_STEP = 20;
    private static final int KEPT_OUT_FILL = 0xFF5A3030, KEPT_OUT = 0xFFC0504D;

    private final StoreroomScreen screen;
    private final StorageRoomMenu menu;
    /** A container's own place, or the door for the whole room. */
    @Nullable private BlockPos selected;
    /** Every picked container; shift+click adds and removes. Empty for the door. */
    private final Set<BlockPos> selection = new LinkedHashSet<>();
    private boolean items;
    private EditBox search;
    private String query = "";
    private final Map<Item, String> names = new HashMap<>();

    StoreroomChests(StoreroomScreen screen, StorageRoomMenu menu) {
        this.screen = screen;
        this.menu = menu;
        // Opened from the room's token rather than a chest: the whole room.
        selected = menu.initialSelection() != null ? menu.initialSelection() : menu.doorPos();
        if (!wholeRoom() && marker(selected) != null) selection.add(selected);
    }

    EditBox makeSearch(Font font) {
        search = new EditBox(font, 0, 0, 100, 16, Tr.c("screen.dynamicvillages.storage.search_items", "Search items"));
        search.setHint(Tr.c("screen.dynamicvillages.storage.search_items.hint", "Search items..."));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            screen.scrollTo(0);
        });
        search.visible = false;
        return search;
    }

    // =========================================================================
    // What is picked
    // =========================================================================

    private boolean wholeRoom() { return menu.doorPos().equals(selected); }

    @Nullable ContainerMarker marker(@Nullable BlockPos pos) {
        for (ContainerMarker marker : menu.containers()) if (marker.pos().equals(pos)) return marker;
        return null;
    }

    boolean isBin(BlockPos pos) {
        ContainerMarker marker = marker(pos);
        return marker != null && marker.discard();
    }

    boolean isPicked(BlockPos target) {
        if (target.equals(menu.doorPos())) return wholeRoom();
        if (!wholeRoom()) return selection.contains(target);
        ContainerMarker marker = marker(target);
        return marker != null && reached(marker);
    }

    /** Whether the whole room's kinds reach this one: item frames decide for their own chest, locked ones keep their settings. */
    private static boolean reached(ContainerMarker marker) {
        return marker.framed().isEmpty() && !marker.locked() && !marker.discard();
    }

    private List<ContainerMarker> reached() { return menu.containers().stream().filter(StoreroomChests::reached).toList(); }
    /** The room's storage, Discard Bins left out. */
    private List<ContainerMarker> storage() { return menu.containers().stream().filter(marker -> !marker.discard()).toList(); }

    /** The picked containers, in the order of the room. */
    private List<ContainerMarker> picked() {
        return wholeRoom() ? List.of() : menu.containers().stream().filter(marker -> selection.contains(marker.pos())).toList();
    }

    @Nullable private ContainerMarker one() {
        List<ContainerMarker> picked = picked();
        return picked.size() == 1 ? picked.getFirst() : null;
    }

    private boolean binPicked() { return one() != null && one().discard(); }
    private boolean framed() { return one() != null && !one().framed().isEmpty(); }
    private static boolean allLocked(List<ContainerMarker> markers) {
        return !markers.isEmpty() && markers.stream().allMatch(ContainerMarker::locked);
    }

    void select(BlockPos hit, boolean shift) {
        // A Discard Bin has none of the storage settings, so it is never picked together with others.
        boolean bin = isBin(hit) || selection.stream().anyMatch(this::isBin);
        if (hit.equals(menu.doorPos())) {
            selected = hit;
            selection.clear();
        } else if (shift && !wholeRoom() && !bin) {
            if (!selection.remove(hit)) {
                selection.add(hit);
                selected = hit;
            } else if (hit.equals(selected)) {
                selected = selection.isEmpty() ? null : selection.iterator().next();
            }
        } else {
            selection.clear();
            selection.add(hit);
            selected = hit;
        }
        screen.scrollTo(0);
        screen.buildRoom();
    }

    /** A picked chest that was broken meanwhile is no longer picked. */
    void dropMissing() {
        if (selection.removeIf(pos -> marker(pos) == null) && !wholeRoom()) selected = selection.isEmpty() ? null : selection.iterator().next();
    }

    // =========================================================================
    // Changes: the same messages as ever, shown here at once
    // =========================================================================

    /** Below Officer the kinds, picked items and locks are look only. */
    private boolean mayChange() { return menu.rights().mayChange(); }

    private void toggleLock() {
        List<ContainerMarker> markers = picked();
        if (markers.isEmpty() || !mayChange()) return;
        boolean lock = !allLocked(markers);
        List<BlockPos> positions = markers.stream().map(ContainerMarker::pos).toList();
        for (BlockPos pos : positions) menu.setLockedLocally(pos, lock);
        PacketDistributor.sendToServer(new StorageRoomPayloads.SetLocked(menu.frameId(), positions, lock));
        screen.buildRoom();
    }

    /** Picks or drops {@code item} for every unlocked picked container. */
    private void togglePicked(Item item) {
        List<ContainerMarker> markers = picked().stream().filter(marker -> !marker.locked()).toList();
        if (!mayChange() || markers.isEmpty()) return;
        boolean remove = markers.stream().allMatch(marker -> marker.chosen().contains(item));
        for (ContainerMarker marker : markers) {
            List<Item> chosen = new ArrayList<>(marker.chosen());
            if (remove) chosen.remove(item);
            else if (!chosen.contains(item) && chosen.size() < StorageBuilding.MAX_CHOSEN_ITEMS) chosen.add(item);
            sendPicked(marker.pos(), chosen);
        }
        screen.buildRoom();
    }

    private void clearPicked() {
        if (!mayChange()) return;
        for (ContainerMarker marker : picked()) if (!marker.locked() && !marker.chosen().isEmpty()) sendPicked(marker.pos(), List.of());
        screen.buildRoom();
    }

    private void sendPicked(BlockPos pos, List<Item> chosen) {
        menu.setChosenLocally(pos, chosen);
        List<ResourceLocation> ids = chosen.stream().map(BuiltInRegistries.ITEM::getKey).toList();
        PacketDistributor.sendToServer(new StorageRoomPayloads.SetItems(menu.frameId(), List.of(pos), ids));
    }

    /**
     * A click moves a kind one step: off, taken (green), kept out (red), off again; Anything and Nothing only go between
     * off and taken. The door sets the room's shared kinds on every container (a mixed room starts over with this one
     * taken); several picked ones keep their other kinds, and one that differs takes it first.
     */
    private void step(DepositFilter filter) {
        if (!mayChange()) return;
        if (wholeRoom()) {
            DepositFilter.Choice shared = shared();
            DepositFilter.Choice choice = shared == null
                    ? DepositFilter.withState(EnumSet.of(DepositFilter.ANY), EnumSet.noneOf(DepositFilter.class), filter, DepositFilter.TAKEN)
                    : DepositFilter.withState(shared.taken(), shared.keptOut(), filter,
                            DepositFilter.nextState(filter, DepositFilter.stateOf(shared.taken(), shared.keptOut(), filter)));
            for (ContainerMarker marker : menu.containers()) {
                if (marker.locked() || marker.discard()) continue;
                menu.setFiltersLocally(marker.pos(), choice.taken(), choice.keptOut());
                menu.setChosenLocally(marker.pos(), List.of());
            }
            PacketDistributor.sendToServer(new StorageRoomPayloads.SetRoomFilter(menu.frameId(), DepositFilter.packed(choice.taken(), choice.keptOut())));
        } else {
            List<ContainerMarker> unlocked = picked().stream().filter(marker -> !marker.locked()).toList();
            if (unlocked.isEmpty()) return;
            int state = nextState(unlocked, filter);
            List<BlockPos> positions = unlocked.stream().map(ContainerMarker::pos).toList();
            for (BlockPos pos : positions) menu.setFilterStateLocally(pos, filter, state);
            PacketDistributor.sendToServer(new StorageRoomPayloads.SetFilter(menu.frameId(), positions, filter.ordinal(), state));
        }
        screen.buildRoom();
    }

    private int nextState(List<ContainerMarker> unlocked, DepositFilter filter) {
        return DepositFilter.nextState(filter, takers(unlocked, filter) == unlocked.size() ? DepositFilter.TAKEN
                : keepers(unlocked, filter) == unlocked.size() ? DepositFilter.KEPT_OUT : DepositFilter.OFF);
    }

    /** The kinds (taken and kept out) every container the door reaches shares, or null when they differ. */
    @Nullable private DepositFilter.Choice shared() {
        DepositFilter.Choice shared = null;
        for (ContainerMarker marker : reached()) {
            if (!marker.chosen().isEmpty()) return null;
            DepositFilter.Choice mine = new DepositFilter.Choice(EnumSet.copyOf(marker.filters()),
                    marker.keptOut().isEmpty() ? EnumSet.noneOf(DepositFilter.class) : EnumSet.copyOf(marker.keptOut()));
            if (shared == null) shared = mine;
            else if (!shared.equals(mine)) return null;
        }
        return shared;
    }

    /** How many take {@code filter}. For the whole room one with picked items does not count: those decide over its kinds. */
    private int takers(List<ContainerMarker> markers, DepositFilter filter) {
        return (int) markers.stream().filter(marker -> (!wholeRoom() || marker.chosen().isEmpty()) && marker.filters().contains(filter)).count();
    }

    private int keepers(List<ContainerMarker> markers, DepositFilter filter) {
        return (int) markers.stream().filter(marker -> (!wholeRoom() || marker.chosen().isEmpty()) && marker.keptOut().contains(filter)).count();
    }

    // =========================================================================
    // Words
    // =========================================================================

    String name(ContainerMarker marker) {
        List<ContainerMarker> all = menu.containers();
        if (marker.discard()) {
            int bin = 0;
            for (ContainerMarker each : all) {
                if (each.discard()) bin++;
                if (each.pos().equals(marker.pos())) break;
            }
            return Tr.s("screen.dynamicvillages.storage.discard.name", "Discard bin %s", bin);
        }
        int number = 1;
        while (number <= all.size() && !all.get(number - 1).pos().equals(marker.pos())) number++;
        return marker.barrel() ? Tr.s("screen.dynamicvillages.storage.barrel", "Barrel %s", number) : Tr.s("screen.dynamicvillages.storage.chest", "Chest %s", number);
    }

    private static String accepts(ContainerMarker marker) {
        if (!marker.framed().isEmpty()) {
            String first = marker.framed().getFirst().getDescription().getString();
            int more = marker.framed().size() - 1;
            return Tr.s("screen.dynamicvillages.storage.only_framed", "Only: %s (item frame)",
                    more > 0 ? Tr.s("screen.dynamicvillages.storage.and_more", "%1$s +%2$s more", first, more) : first);
        }
        if (!marker.chosen().isEmpty()) return Tr.s("screen.dynamicvillages.storage.only_picked", "Only: %s picked items", marker.chosen().size());
        return Tr.s("screen.dynamicvillages.storage.accepts", "Accepts: %s", DepositFilter.labels(marker.filters(), marker.keptOut()));
    }

    /** What hovering it in the room says. */
    List<Component> words(ContainerMarker marker) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(name(marker))));
        Component count = StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.items", "%s items", marker.items()));
        if (marker.discard()) {
            lines.add(Tr.c("screen.dynamicvillages.storage.discard.hover", "Thrown away at dawn").withStyle(ChatFormatting.RED));
            lines.add(count);
            return lines;
        }
        lines.add(StoreroomScreen.grey(Component.literal(accepts(marker))));
        lines.add(count);
        if (marker.locked()) lines.add(Tr.c("screen.dynamicvillages.storage.locked", "Locked").withStyle(ChatFormatting.GOLD));
        else if (!marker.framed().isEmpty() || !marker.chosen().isEmpty())
            lines.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.golems_leave", "Copper golems leave these items here")));
        if (!wholeRoom() && lines.size() < 4) lines.add(Tr.c("screen.dynamicvillages.storage.shift_click_more", "Shift+click to select more").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    /** The one line over the list, only when something is out of the ordinary; null for none. */
    @Nullable private String notice() {
        List<ContainerMarker> picked = picked();
        if (!wholeRoom() && (picked.isEmpty() || binPicked())) return null;
        if (!mayChange()) return Tr.s("screen.dynamicvillages.storage.claim_look_only", "Look only: %s has not let you change these chests.", menu.rights().ownerName());
        if (wholeRoom()) return null;
        if (allLocked(picked)) return Tr.s("screen.dynamicvillages.storage.locked.desc", "Locked: unlock to change.");
        long own = picked.stream().filter(marker -> !marker.chosen().isEmpty()).count();
        if (framed() || items || own == 0) return null;
        return own == 1 && picked.size() == 1
                ? Tr.s("screen.dynamicvillages.storage.picked_decide_one", "Picked items decide for this container; clear them in Items.")
                : Tr.s("screen.dynamicvillages.storage.picked_decide", "Picked items decide for %s of these; clear them in Items.", own);
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Font font = screen.font();
        List<ContainerMarker> picked = picked(), counted = wholeRoom() ? storage() : picked;
        ContainerMarker one = one();
        Item icon = Items.CHEST;
        String name, detail;
        List<Component> words = new ArrayList<>();
        if (wholeRoom()) {
            DepositFilter.Choice shared = shared();
            icon = Items.OAK_DOOR;
            name = Tr.s("screen.dynamicvillages.storage.whole_room", "Whole room");
            detail = counted.isEmpty() ? Tr.s("screen.dynamicvillages.storage.nothing_to_set", "Nothing to set")
                    : reached().isEmpty() ? Tr.s("screen.dynamicvillages.storage.all_kept", "All frames or locked")
                    : shared == null ? Tr.s("screen.dynamicvillages.storage.mixed_filters", "Mixed filters")
                    : Tr.s("screen.dynamicvillages.storage.all_accept", "All accept %s", DepositFilter.labels(shared.taken(), shared.keptOut()));
            words.add(Component.literal(counted.size() == 1 ? Tr.s("screen.dynamicvillages.storage.one_container", "1 container")
                    : Tr.s("screen.dynamicvillages.storage.containers", "%s containers", counted.size())));
            words.add(StoreroomScreen.grey(Component.literal(detail)));
        } else if (one != null) {
            icon = one.discard() ? ModItems.DISCARD_BIN.get() : one.barrel() ? Items.BARREL : Items.CHEST;
            name = name(one);
            detail = one.discard() ? Tr.s("screen.dynamicvillages.storage.discard.hover", "Thrown away at dawn") : accepts(one);
            words.add(Component.literal(name));
            words.add(StoreroomScreen.grey(Component.literal(detail)));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.at", "At %s", one.pos().toShortString())));
        } else if (!picked.isEmpty()) {
            name = Tr.s("screen.dynamicvillages.storage.containers", "%s containers", picked.size());
            detail = Tr.s("screen.dynamicvillages.storage.changes_apply_all", "Changes apply to all");
            words.add(Component.literal(name));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.shift_click_toggles", "Shift+click toggles")));
        } else {
            name = Tr.s("screen.dynamicvillages.storage.nothing_selected", "Nothing selected");
            String how = Tr.s("screen.dynamicvillages.storage.nothing_selected.desc", "Click a container, or\nthe door for all").replace('\n', ' ');
            graphics.drawString(font, name, x, y, StorageUi.TEXT, false);
            screen.drawNote(graphics, how, x, y + 11, width, StorageUi.MUTED);
            return;
        }
        int used = counted.stream().mapToInt(ContainerMarker::used).sum(), slots = counted.stream().mapToInt(ContainerMarker::slots).sum();
        int count = counted.stream().mapToInt(ContainerMarker::items).sum();
        graphics.renderFakeItem(new ItemStack(icon), x - 1, y + 1);
        graphics.drawString(font, screen.trim(name, width - 21), x + 21, y, binPicked() ? KEPT_OUT : StorageUi.TEXT, false);
        graphics.drawString(font, screen.trim(detail, width - 21), x + 21, y + 11, StorageUi.MUTED, false);
        screen.renderFull(graphics, used, slots, x, y + 27, width);
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.items_in", "%s items", count)));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.slots_used", "%1$s of %2$s slots in use", used, slots)));
        screen.hit(x - 5, y - 5, width + 10, 45, null, words, List.of());
    }

    private int noticeHeight() {
        String notice = notice();
        return notice == null ? 0 : screen.font().split(Component.literal(notice), 180).size() * WorkRoomScreen.LINE + 2;
    }

    int headHeight() {
        if (wholeRoom()) return storage().isEmpty() ? 0 : 12 + noticeHeight();
        if (picked().isEmpty() || binPicked()) return 0;
        return BUTTON_H + 2 + noticeHeight() + (items && !framed() ? 20 : 0);
    }

    int footHeight() { return picker() ? 17 : 0; }

    /** The item shelf of the Items button. */
    private boolean picker() { return items && !wholeRoom() && !picked().isEmpty() && !binPicked() && !framed(); }

    void renderHead(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        if (wholeRoom()) {
            graphics.drawString(font, screen.trim(Tr.s("screen.dynamicvillages.storage.set_every", "Set every container to"), width), x + 1, y + 1, StorageUi.TEXT, false);
            screen.hit(x, y, width, 12, null, Tr.lines("screen.dynamicvillages.storage.set_every.tip",
                    "Sets every chest and barrel here,\nalso those with picked items.\nLocked ones and ones with an\nitem frame keep their own."), List.of());
            y += 12;
        } else {
            List<ContainerMarker> picked = picked();
            boolean all = allLocked(picked), any = picked.stream().anyMatch(ContainerMarker::locked);
            int third = (width - 4) / 3, lockX = x + 2 * (third + 2), lockW = x + width - lockX;
            if (framed()) {
                graphics.drawString(font, screen.trim(Tr.s("screen.dynamicvillages.storage.framed", "Only accepts (item frame)"), lockX - x - 4), x + 1, y + 3, StorageUi.TEXT, false);
            } else {
                mode(graphics, Tr.s("screen.dynamicvillages.storage.tab.kinds", "Kinds"), false, x, y, third, mouseX, mouseY);
                mode(graphics, Tr.s("screen.dynamicvillages.storage.tab.items", "Items"), true, x + third + 2, y, third, mouseX, mouseY);
            }
            String lock = all ? Tr.s("screen.dynamicvillages.storage.locked", "Locked")
                    : any ? Tr.s("screen.dynamicvillages.storage.lock.few", "Some locked") : Tr.s("screen.dynamicvillages.storage.unlocked", "Unlocked");
            StorageUi.toggle(graphics, font, lockX, y, lockW, BUTTON_H, screen.trim(lock, lockW - 4), all, mayChange() && StorageUi.inside(mouseX, mouseY, lockX, y, lockW, BUTTON_H));
            List<Component> words = new ArrayList<>(List.of(Component.literal(lock)));
            if (mayChange()) words.add(StoreroomScreen.grey(all ? Tr.c("screen.dynamicvillages.storage.lock.open", "Click to unlock these settings.")
                    : Tr.c("screen.dynamicvillages.storage.lock.shut", "Click to lock these settings.")));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.lock.golems", "Copper golems carry no goods out of a locked chest.")));
            screen.hit(lockX, y, lockW, BUTTON_H, this::toggleLock, words, List.of());
            y += BUTTON_H + 2;
        }
        String notice = notice();
        if (notice != null) y = screen.drawNote(graphics, notice, x + 1, y + 1, 180, StorageUi.GOLD) + 1;
        if (picker()) StoreroomScreen.place(search, x, y + 1, width);
    }

    private void mode(GuiGraphics graphics, String label, boolean toItems, int x, int y, int width, int mouseX, int mouseY) {
        StorageUi.segment(graphics, screen.font(), x, y, width, BUTTON_H, screen.trim(label, width - 4), items == toItems, StorageUi.inside(mouseX, mouseY, x, y, width, BUTTON_H));
        screen.hit(x, y, width, BUTTON_H, () -> {
            items = toItems;
            screen.scrollTo(0);
        }, List.of(), List.of());
    }

    int renderPage(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        if (binPicked()) return screen.drawNote(graphics, Tr.s("screen.dynamicvillages.storage.discard.about",
                "Everything in this bin is thrown away at dawn. At dawn the village also puts here what is over a limit (set limits on the Items tab), so it waits a whole day before it goes. Villagers never take from it or put anything else in it. Open it to take things back; break it to stop using it."),
                x + 1, y, width - 2, StorageUi.MUTED);
        if (framed()) return renderFramed(graphics, one(), x, y, width);
        if (picker()) return renderPicker(graphics, x, y, width, mouseX, mouseY);
        if (wholeRoom()) return storage().isEmpty() ? y : renderKinds(graphics, reached(), !mayChange(), x, y, width, mouseX, mouseY);
        return picked().isEmpty() ? y : renderKinds(graphics, picked(), allLocked(picked()) || !mayChange(), x, y, width, mouseX, mouseY);
    }

    /** The kinds: green all take it, red all keep it out, a dim line only some do. */
    private int renderKinds(GuiGraphics graphics, List<ContainerMarker> markers, boolean shut, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        int wide = (width - 2) / 2;
        DepositFilter[] filters = DepositFilter.values();
        for (int i = 0; i < filters.length; i++) {
            DepositFilter filter = filters[i];
            int cx = x + i % 2 * (wide + 2), cy = y + i / 2 * STEP;
            int takers = takers(markers, filter), keepers = keepers(markers, filter);
            boolean all = takers > 0 && takers == markers.size(), out = keepers > 0 && keepers == markers.size();
            boolean hover = !shut && StorageUi.inside(mouseX, mouseY, cx, cy, wide, STEP);
            graphics.fill(cx, cy, cx + wide, cy + STEP - 1, StorageUi.PANEL_BORDER);
            graphics.fill(cx + 1, cy + 1, cx + wide - 1, cy + STEP - 2, all ? StorageUi.ROW_SELECTED : out ? KEPT_OUT_FILL : shut ? StorageUi.ROW_DISABLED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
            int line = all ? StorageUi.ACCENT : takers > 0 ? StorageUi.ACCENT & 0xFFFFFF | 0x70000000 : out ? KEPT_OUT : keepers > 0 ? KEPT_OUT & 0xFFFFFF | 0x70000000 : 0;
            if (line != 0) graphics.fill(cx + 1, cy + STEP - 3, cx + wide - 1, cy + STEP - 1, line);
            graphics.pose().pushPose();
            graphics.pose().translate(cx + 3, cy + 1, 0);
            graphics.pose().scale(0.8F, 0.8F, 1);
            graphics.renderFakeItem(new ItemStack(icon(filter)), 0, 0);
            graphics.pose().popPose();
            int right = cx + wide - 4;
            if (wholeRoom() && takers + keepers > 0) {
                String many = Integer.toString(takers > 0 ? takers : keepers);
                right -= font.width(many);
                graphics.drawString(font, many, right, cy + 4, StorageUi.MUTED, false);
                right -= 3;
            }
            graphics.drawString(font, screen.trim(filter.shown(), right - cx - 18), cx + 18, cy + 4, takers + keepers > 0 || hover ? StorageUi.TEXT : StorageUi.MUTED, false);
            screen.hit(cx, cy, wide, STEP, shut ? null : () -> step(filter), kindWords(markers, filter, shut), List.of());
        }
        return y + (filters.length + 1) / 2 * STEP;
    }

    private List<Component> kindWords(List<ContainerMarker> markers, DepositFilter filter, boolean shut) {
        int takers = takers(markers, filter), keepers = keepers(markers, filter);
        List<Component> words = new ArrayList<>(List.of(Component.literal(filter.shown())));
        if (filter == DepositFilter.NONE) words.addAll(greyed(Tr.lines("screen.dynamicvillages.storage.kind.nothing", "Villagers never put anything here,\nbut can still take what is inside.")));
        else if (takers > 0) words.addAll(greyed(markers.size() == 1 ? Tr.lines("screen.dynamicvillages.storage.kind.taken", "Villagers bring it here.")
                : Tr.lines("screen.dynamicvillages.storage.kind.taken_by", "Taken by %1$s of %2$s", takers, markers.size())));
        else if (keepers > 0) words.addAll(greyed(markers.size() == 1 ? Tr.lines("screen.dynamicvillages.storage.kind.out", "Villagers never bring it here.")
                : Tr.lines("screen.dynamicvillages.storage.kind.out_of", "Kept out of %1$s of %2$s", keepers, markers.size())));
        if (filter != DepositFilter.ANY && filter != DepositFilter.NONE && takers > 0)
            words.addAll(greyed(Tr.lines("screen.dynamicvillages.storage.kind.golems", "Copper golems leave it here until\nthe chest is over three quarters full.")));
        if (shut || markers.isEmpty()) return words;
        int next = wholeRoom() ? shared() == null ? DepositFilter.TAKEN : DepositFilter.nextState(filter, DepositFilter.stateOf(shared().taken(), shared().keptOut(), filter))
                : nextState(markers.stream().filter(marker -> !marker.locked()).toList(), filter);
        words.add((next == DepositFilter.TAKEN ? Tr.c("screen.dynamicvillages.storage.kind.click.take", "Click to take it")
                : next == DepositFilter.KEPT_OUT ? Tr.c("screen.dynamicvillages.storage.kind.click.out", "Click to keep it out")
                : Tr.c("screen.dynamicvillages.storage.kind.click.off", "Click to clear it")).withStyle(ChatFormatting.DARK_GRAY));
        return words;
    }

    private static List<Component> greyed(List<Component> lines) {
        return lines.stream().map(line -> StoreroomScreen.grey(line.copy())).toList();
    }

    /** The village's items; the picked ones are all the container takes. */
    private int renderPicker(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<ContainerMarker> picked = picked();
        List<Item> shown = pickerItems(picked);
        boolean shut = allLocked(picked) || !mayChange();
        if (shown.isEmpty()) {
            return screen.drawNote(graphics, query.isBlank() ? Tr.s("screen.dynamicvillages.storage.empty", "Storage is empty")
                    : Tr.s("screen.dynamicvillages.storage.no_item_matches", "No item matches"), x + 1, y + 2, width, StorageUi.MUTED);
        }
        // One less in a row while the scroll bar stands beside them.
        int columns = Math.min(COLUMNS, (width + SHELF_STEP - WorkRoomLook.SLOT) / SHELF_STEP);
        for (int i = 0; i < shown.size(); i++) {
            int cx = x + i % columns * SHELF_STEP, cy = y + i / columns * SHELF_STEP + 1;
            if (!screen.inSight(cy - 1, SHELF_STEP)) continue;
            Item item = shown.get(i);
            long holders = picked.stream().filter(marker -> marker.chosen().contains(item)).count();
            boolean all = holders == picked.size(), hover = StorageUi.inside(mouseX, mouseY, cx, cy, WorkRoomLook.SLOT, WorkRoomLook.SLOT);
            WorkRoomLook.slot(graphics, cx, cy, hover, all ? StorageUi.ACCENT : holders > 0 ? StorageUi.GOLD : 0);
            if (holders > 0) graphics.fill(cx + 1, cy + 1, cx + WorkRoomLook.SLOT - 1, cy + WorkRoomLook.SLOT - 1, StorageUi.ROW_SELECTED);
            graphics.renderFakeItem(new ItemStack(item), cx + 1, cy + 1);
            screen.hit(cx, cy, SHELF_STEP, SHELF_STEP, shut ? null : () -> togglePicked(item), List.of(Component.literal(nameOf(item)), StoreroomScreen.grey(
                    !mayChange() ? Tr.c("screen.dynamicvillages.storage.claim_locked", "%s has not let you pick items here.", menu.rights().ownerName())
                    : shut ? Tr.c("screen.dynamicvillages.storage.locked.desc", "Locked: unlock to change.")
                    : all ? Tr.c("screen.dynamicvillages.storage.picked.remove", "Picked: click to remove")
                    : Tr.c("screen.dynamicvillages.storage.picked.add", "Click to pick: the container then takes only picked items"))), List.of());
        }
        return y + (shown.size() + columns - 1) / columns * SHELF_STEP;
    }

    private String nameOf(Item item) { return names.computeIfAbsent(item, key -> key.getDescription().getString()); }

    /** What the village has or a chest here has picked, by the search; picked ones first, then by name. */
    private List<Item> pickerItems(List<ContainerMarker> picked) {
        Set<Item> all = new LinkedHashSet<>(menu.villageItems()), chosen = new HashSet<>();
        for (ContainerMarker marker : menu.containers()) all.addAll(marker.chosen());
        for (ContainerMarker marker : picked) chosen.addAll(marker.chosen());
        String sought = query.trim().toLowerCase(Locale.ROOT);
        return all.stream().filter(item -> sought.isEmpty() || nameOf(item).toLowerCase(Locale.ROOT).contains(sought)
                        || BuiltInRegistries.ITEM.getKey(item).toString().contains(sought))
                .sorted(Comparator.comparing((Item item) -> !chosen.contains(item)).thenComparing(this::nameOf)).toList();
    }

    void renderFoot(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<ContainerMarker> picked = picked();
        boolean shut = allLocked(picked) || !mayChange();
        int count = picked.stream().mapToInt(marker -> marker.chosen().size()).max().orElse(0), clearX = x + width - 44;
        String summary = !mayChange() ? Tr.s("screen.dynamicvillages.storage.claim_look", "Look only") : shut ? Tr.s("screen.dynamicvillages.storage.locked", "Locked")
                : count == 0 ? Tr.s("screen.dynamicvillages.storage.takes_kinds", "Takes its kinds") : Tr.s("screen.dynamicvillages.storage.picked", "%s picked", count);
        graphics.drawString(screen.font(), screen.trim(summary, width - 50), x + 1, y + 6, shut ? StorageUi.GOLD : StorageUi.MUTED, false);
        boolean live = !shut && count > 0;
        StorageUi.button(graphics, screen.font(), clearX, y + 3, 44, 14, Tr.s("screen.dynamicvillages.storage.clear", "Clear"), StorageUi.inside(mouseX, mouseY, clearX, y + 3, 44, 14), live);
        if (live) screen.hit(clearX, y + 3, 44, 14, this::clearPicked, List.of(), List.of());
    }

    /** A chest with an item frame takes only what is framed. */
    private int renderFramed(GuiGraphics graphics, ContainerMarker marker, int x, int y, int width) {
        for (Item item : marker.framed()) {
            StorageUi.row(graphics, x, y, width, 18, true, false);
            graphics.renderFakeItem(new ItemStack(item), x + 1, y + 1);
            graphics.drawString(screen.font(), screen.trim(nameOf(item), width - 24), x + 20, y + 5, StorageUi.TEXT, false);
            screen.hit(x, y, width, 18, null, List.of(Component.literal(nameOf(item))), List.of());
            y += 20;
        }
        return screen.drawNote(graphics, Tr.s("screen.dynamicvillages.storage.framed.desc", "Set by the item frame on this container. Take the item out of the frame to use a category or picked items again."),
                x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private static Item icon(DepositFilter filter) {
        return switch (filter) {
            case ANY -> Items.HOPPER;
            case FOOD -> Items.BREAD;
            case CROP -> Items.WHEAT;
            case SEEDS -> Items.WHEAT_SEEDS;
            case RAW_MEAT -> Items.BEEF;
            case WOOD -> Items.OAK_LOG;
            case STONE -> Items.COBBLESTONE;
            case ORES -> Items.RAW_IRON;
            case TOOLS -> Items.IRON_PICKAXE;
            case ARMOR -> Items.IRON_CHESTPLATE;
            case ENCHANTS -> Items.ENCHANTED_BOOK;
            case MOB_DROPS -> Items.BONE;
            case BUILDING -> Items.BRICKS;
            case NONE -> Items.BARRIER;
        };
    }
}
