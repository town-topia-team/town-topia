package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.StorageChestPayloads;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.ui.StorageRoomMenu.ContainerMarker;
import com.alex.test.village.building.StorageContainers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A storage room (12-28), as {@link WorkRoomScreen} shows a room: its chests and barrels in 3D on every tab, beside
 * what lies in them ({@link StoreroomItems}) what each may hold ({@link StoreroomChests})
 * and what the villagers make to order ({@link StoreroomOrders}). A click on a chest or the door opens the Chests tab on it.
 */
public final class StoreroomScreen extends WorkRoomScreen<StorageRoomMenu> {
    static final int TAB_ITEMS = 0, TAB_CHESTS = 1, TAB_ORDERS = 2;
    private static final int ASK_TICKS = 40, ASK_AGAIN_TICKS = 10;

    private static final int CHEST = 0xFFB28450, BARREL = 0xFF987049, BIN = 0xFF8A3B36;
    private static final float[] PICKED_TINT = {0.55f, 1f, 0.6f}, PICKED_HOVER_TINT = {0.72f, 1f, 0.76f}, BIN_TINT = {1f, 0.55f, 0.5f};
    /** A chest that does not hold the item picked on the Items tab. */
    private static final float[] DARK_TINT = {0.4f, 0.4f, 0.4f};

    private final StoreroomItems items;
    private final StoreroomChests chests;
    private final StoreroomOrders orders;
    private boolean opened;
    /** Where the strip above the page was drawn last, and the mouse. */
    private int headX, headY, headWidth, mouseX, mouseY;
    private int age, askedAt = Integer.MIN_VALUE / 2;
    /** What the numbers on the chests were last drawn for. */
    private List<Object> numbered = List.of();

    public StoreroomScreen(StorageRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        items = new StoreroomItems(this, menu);
        chests = new StoreroomChests(this, menu);
        orders = new StoreroomOrders(this, menu);
    }

    Font font() { return font; }

    @Override protected void init() {
        super.init();
        addRenderableWidget(items.makeSearch(font));
        addRenderableWidget(items.makeLimit(font));
        addRenderableWidget(chests.makeSearch(font));
        addRenderableWidget(orders.makeSearch(font));
        // "Manage Chest" opens on that chest, the token and the Mayor on what lies here. Not again when only the size changes.
        if (!opened) openTab(menu.initialSelection() != null ? TAB_CHESTS : TAB_ITEMS);
        opened = true;
        ask();
        items.refresh();
        orders.refresh();
    }

    /** Asks the server how full the chests are now. */
    private void ask() {
        askedAt = age;
        Item item = wanted();
        PacketDistributor.sendToServer(new StorageChestPayloads.Ask(menu.frameId(), menu.nextAsk(), item == null ? null : BuiltInRegistries.ITEM.getKey(item)));
    }

    /** The item whose chests are to be shown, or null. */
    @Nullable private Item wanted() { return tab() == TAB_ITEMS ? items.picked() : null; }

    /** Another item was picked: its chests as soon as the server takes the next ask. */
    void askSoon() {
        if (age - askedAt >= ASK_AGAIN_TICKS) ask();
    }

    boolean isBin(BlockPos pos) { return chests.isBin(pos); }

    @Override protected void containerTick() {
        age++;
        Item item = wanted();
        if (age - askedAt >= (item != null && menu.holders(item) == null ? ASK_AGAIN_TICKS : ASK_TICKS)) ask();
        chests.dropMissing();
        items.tick(tab() == TAB_ITEMS);
        orders.tick(tab() == TAB_ORDERS);
        // The numbers on the chests change with the tab and the item picked: at once, not at the next look.
        List<Object> numbers = java.util.Arrays.asList(tab() == TAB_ITEMS, item, item == null ? null : menu.holders(item));
        if (!numbers.equals(numbered)) {
            numbered = numbers;
            buildRoom();
        }
        super.containerTick();
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.STORAGE_ROOM.get(); }
    @Override Item jobToken() { return ModItems.STORAGE_ROOM.get(); }
    @Override String placeName() { return ""; }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>();
        keys.add(new Key(USED, Tr.s("screen.dynamicvillages.storage.key.picked", "Picked")));
        if (menu.containers().stream().anyMatch(ContainerMarker::discard)) keys.add(new Key(BAD, Tr.s("screen.dynamicvillages.storage.key.bin", "Discard bin")));
        return keys;
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.storeWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        // A double chest is drawn whole even if the room only registered one half.
        Set<BlockPos> blocks = new java.util.LinkedHashSet<>();
        for (ContainerMarker marker : menu.containers()) {
            blocks.add(marker.pos());
            BlockPos partner = partner(marker);
            if (partner != null) blocks.add(partner);
        }
        if (menu.table() != null) blocks.add(menu.table());
        if (menu.furnace() != null) blocks.add(menu.furnace());
        return new Model(menu.floor(), blocks.stream().map(pos -> new Place(pos, null)).toList(), Set.of());
    }

    @Nullable private static BlockPos partner(ContainerMarker marker) {
        if (marker.partner() != null) return marker.partner();
        ClientLevel world = Minecraft.getInstance().level;
        return world != null && !marker.barrel() && world.isLoaded(marker.pos()) ? StorageContainers.pairedChestPos(world, marker.pos()) : null;
    }

    @Override Set<BlockPos> used() { return Set.of(); }
    @Override List<Worker> workers() { return List.of(); }
    @Override List<Tip> tips() { return List.of(); }

    /** A chest or barrel with its number on it (on Items only what holds the item picked); both halves of a double chest belong to one. */
    @Override boolean addPlace(RoomSchematicView view, @Nullable ClientLevel world, BlockPos pos, Set<BlockPos> pieces) {
        int number = 0;
        for (ContainerMarker marker : menu.containers()) {
            number++;
            BlockPos partner = partner(marker), chest = marker.pos();
            if (pos.equals(partner) && !pos.equals(chest)) return true;
            if (!pos.equals(chest)) continue;
            BlockPos other = partner == null ? chest : partner;
            // Both halves of a double chest draw from their own block entity.
            boolean drawn = world != null && view.addDraw(world, chest, 0, chest);
            if (drawn && partner != null) view.addDraw(world, partner, 0, chest);
            double inset = marker.barrel() ? 0.03 : 0.0625, height = marker.barrel() ? 0.94 : 0.875;
            double x0 = Math.min(chest.getX(), other.getX()) + inset, x1 = Math.max(chest.getX(), other.getX()) + 1 - inset;
            double z0 = Math.min(chest.getZ(), other.getZ()) + inset, z1 = Math.max(chest.getZ(), other.getZ()) + 1 - inset;
            view.addBox(x0, chest.getY(), z0, x1, chest.getY() + height, z1, marker.discard() ? BIN : marker.barrel() ? BARREL : CHEST,
                    chest, marker.discard() ? "X" : tab() != TAB_ITEMS || holds(chest) > 0 ? Integer.toString(number) : null, 0, !drawn);
            // Only a chest standing on the floor casts one; a stacked chest would shade the lid below.
            if (drawn && !marker.barrel() && !pieces.contains(chest.below())) view.addShadowFootprint(x0, chest.getY(), z0, x1, z1);
            return true;
        }
        return false;
    }

    /** Whether this chest, or the door, is what the open tab is about. */
    private boolean picked(BlockPos target) {
        return tab() == TAB_CHESTS && chests.isPicked(target);
    }

    /** How many of the item picked on the Items tab this chest holds; -1 when that is not asked or not known. */
    private int holds(BlockPos target) {
        Item item = wanted();
        Map<BlockPos, Integer> holders = item == null || chests.marker(target) == null ? null : menu.holders(item);
        return holders == null ? -1 : holders.getOrDefault(target, 0);
    }

    @Override @Nullable float[] tintOf(BlockPos target, boolean hovered) {
        int holds = holds(target);
        if (holds > 0 && !chests.isBin(target)) return hovered ? PICKED_HOVER_TINT : PICKED_TINT;
        if (holds == 0 && !hovered) return DARK_TINT;
        if (picked(target)) return hovered ? PICKED_HOVER_TINT : PICKED_TINT;
        return !hovered && chests.isBin(target) ? BIN_TINT : null;
    }

    @Override @Nullable Integer boxColorOf(BlockPos target, int base, boolean hovered) {
        int holds = holds(target);
        if (picked(target) || holds > 0 && !chests.isBin(target)) return hovered ? RoomSchematicView.lighten(StorageUi.ACCENT) : StorageUi.ACCENT;
        return holds == 0 && !hovered ? 0xFF000000 | (base >> 1 & 0x7F7F7F) : null;
    }

    @Override void clicked(@Nullable BlockPos target, boolean shift) {
        if (target == null || !target.equals(menu.doorPos()) && chests.marker(target) == null) return;
        boolean here = tab() == TAB_CHESTS;
        if (!here) openTab(TAB_CHESTS);
        chests.select(target, here && shift);
    }

    @Override void describe(@Nullable ClientLevel world) {
        for (ContainerMarker marker : menu.containers()) tip(marker.pos(), chests.words(marker));
        if (menu.table() != null) tip(menu.table(), named(world, menu.table(), Items.CRAFTING_TABLE));
        if (menu.furnace() != null) tip(menu.furnace(), named(world, menu.furnace(), Items.FURNACE));
        describeShared(Map.of(), List.of());
    }

    @Override List<Component> doorWords() {
        List<Component> words = new ArrayList<>(Tr.lines("screen.dynamicvillages.room.door", "Door"));
        words.add(grey(Tr.c("screen.dynamicvillages.storage.door.desc", "Click to set every container at once")));
        return words;
    }

    static Component grey(net.minecraft.network.chat.MutableComponent text) {
        return text.withStyle(net.minecraft.ChatFormatting.GRAY);
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.IRON_INGOT, Tr.s("screen.dynamicvillages.storage.tab.items", "Items"), null),
                new Tab(Items.CHEST, Tr.s("screen.dynamicvillages.storage.tab.chests", "Chests"), null),
                new Tab(Items.WRITABLE_BOOK, Tr.s("screen.dynamicvillages.storage.tab.orders", "Orders"), orders.count() > 0 ? (orders.stuck() ? net.minecraft.ChatFormatting.RED : "") + "" + orders.count() : null));
    }

    @Override void tabOpened(int index) {
        setFocused(null);
        if (index == TAB_ITEMS && opened) items.refresh();
        if (index == TAB_ORDERS && opened) orders.refresh();
    }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        if (tab() == TAB_ITEMS) items.renderStatus(graphics, x, y, width, mouseX, mouseY);
        else if (tab() == TAB_ORDERS) orders.renderStatus(graphics, x, y, width);
        else chests.renderStatus(graphics, x, y, width);
    }
    @Override int headHeight(int tab) { return tab == TAB_ITEMS ? items.headHeight() : tab == TAB_ORDERS ? orders.headHeight() : chests.headHeight(); }
    @Override int footHeight(int tab) { return tab == TAB_ITEMS ? items.footHeight() : tab == TAB_ORDERS ? 0 : chests.footHeight(); }
    @Override void renderHead(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        headX = x;
        headY = y;
        headWidth = width;
        if (tab == TAB_ITEMS) items.renderHead(graphics, x, y, width, mouseX, mouseY);
        else if (tab == TAB_ORDERS) orders.renderHead(graphics, x, y, width, mouseX, mouseY);
        else chests.renderHead(graphics, x, y, width, mouseX, mouseY);
    }
    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        if (tab == TAB_ITEMS) items.renderFoot(graphics, x, y, width, mouseX, mouseY);
        else chests.renderFoot(graphics, x, y, width, mouseX, mouseY);
    }
    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return tab == TAB_ITEMS ? items.renderPage(graphics, x, y, width, headY + items.headHeight(), headX + headWidth, mouseX, hoverY)
                : tab == TAB_ORDERS ? orders.renderPage(graphics, x, y, width, mouseX, hoverY)
                : chests.renderPage(graphics, x, y, width, mouseX, hoverY);
    }

    /** How full, in words and as a bar with its place in the card: green, amber from 70%, red from 90%. */
    void renderFull(GuiGraphics graphics, int used, int slots, int x, int y, int width) {
        int share = slots == 0 ? 0 : (int) Math.round(100.0 * used / slots);
        String words = Tr.s("screen.dynamicvillages.storage.percent", "%s%%", share);
        graphics.drawString(font, words, x + width - font.width(words), y - 1, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 1, y, width - 32, slots == 0 ? 0 : used / (double) slots, share >= 90 ? BAD : share >= 70 ? SPOT : StorageUi.ACCENT);
    }

    // =========================================================================
    // Text boxes
    // =========================================================================

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        // The page shows its boxes again while it draws, each at its place.
        for (var child : children()) if (child instanceof EditBox box) box.visible = false;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (getFocused() instanceof EditBox box && !box.visible) setFocused(null);
    }

    static void place(EditBox box, int x, int y, int width) {
        box.setX(x);
        box.setY(y);
        box.setWidth(width);
        box.visible = true;
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Typing in a box must not close the window (E) or trigger other keys.
        if (getFocused() instanceof EditBox box && box.isVisible() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            if (items.isLimit(box) && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) items.applyLimit();
            box.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clicking anywhere else takes the focus off a box.
        if (getFocused() instanceof EditBox box && !box.isMouseOver(mouseX, mouseY)) setFocused(null);
        // An open list of places shuts with any click, also the one that chose from it.
        boolean choosing = items.isChoosing();
        boolean taken = super.mouseClicked(mouseX, mouseY, button);
        if (choosing) items.shutChoice();
        return taken;
    }
}
