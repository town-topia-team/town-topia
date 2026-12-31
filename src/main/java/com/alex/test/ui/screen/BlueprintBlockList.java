package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.ui.screen.BuildOrderClient.Need;
import com.alex.test.village.villagers.builder.blueprint.BlockSwap;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * Every block a building takes, before it is ordered: what storage has, what the Builder can make and what is missing.
 * What is missing comes first. Shown in the big view of the desk's Build and Themes tabs, side by side where there is room.
 * On wood and colored blocks "Use another" opens the other woods or colors in the rows' place ({@link BlockSwap}).
 */
final class BlueprintBlockList {
    private static final int ROW_H = 24, GAP = 2, HEAD_H = 26, CELL_W = 190, BAR_W = 4;
    /** "Use another" on a row; one choice with its name, or its picture alone where they don't all fit; Back. */
    private static final int ANOTHER_H = 11, CHOICE_W = 84, CHOICE_H = 20, HEAD_BUTTON_H = 14;
    /** The least room for the words beside that button. */
    private static final int BESIDE_W = 70;

    /** Told what the building is to be built in from now on. */
    private final Consumer<BlockSwap> onPick;
    /** The woods and colors the building is built in; null: nothing to pick. */
    @Nullable private BlockSwap swap;
    /** The others of this wood or color show instead of the rows ("wood/oak"); null while the rows show. */
    @Nullable private String choosing;
    /** The file the rows are of; another one starts at the top. */
    @Nullable private Object file;
    /** What was read of it: anew after another wood was picked. */
    @Nullable private Object building;
    @Nullable private BuildOrderClient.Stock stock;
    private List<Need> rows = List.of();
    private boolean free, others;
    /** Another wood or color was just picked and the building is still being read in it: nothing more to pick until then. */
    private boolean changing;
    /** Blocks of water and lava in the building that he does not pour. */
    private int dry;
    private Font font;
    private int left, top, right, bottom;
    private int scroll;
    /** Where the bar is held while it is dragged, as mouse height over the thumb's top; -1 when it isn't. */
    private double held = -1;

    BlueprintBlockList(Consumer<BlockSwap> onPick) {
        this.onPick = onPick;
    }

    /**
     * @param swap   the woods and colors it is built in
     * @param stock  what the village has for it; null while the answer is on its way
     * @param freeBy who has Free Building on, or empty: then none of it is used
     * @param others other orders take their blocks out of storage first
     * @param changing the building is still being read in what was picked last
     */
    void render(GuiGraphics graphics, Font font, Object file, Object building, @Nullable BlockSwap swap, boolean changing,
                @Nullable BlueprintMaterials.Result materials, @Nullable BuildOrderClient.Stock stock, String freeBy,
                boolean others, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        this.font = font;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.others = others;
        free = !freeBy.isEmpty();
        dry = materials == null ? 0 : materials.dry();
        fill(file, building, materials, stock);
        this.swap = swap;
        this.changing = changing;
        if (choosing != null && (changing || swap == null || !swap.has(choosing))) choosing = null;
        if (choosing != null) {
            renderChoices(graphics, mouseX, mouseY);
            return;
        }
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.takes_none", "It takes no blocks."), (left + right) / 2, (top + bottom) / 2 - 4, MUTED);
            return;
        }
        int total = 0;
        for (Need row : rows) total += row.needed();
        String needs = Tr.s("screen.dynamicvillages.builder_desk.needs", "Needs %s blocks", BuilderWords.n(total));
        String kinds = rows.size() == 1 ? Tr.s("screen.dynamicvillages.builder_desk.needs_one_kind", "Needs %s blocks, 1 kind", BuilderWords.n(total))
                : Tr.s("screen.dynamicvillages.builder_desk.needs_kinds", "Needs %s blocks, %s kinds", BuilderWords.n(total), rows.size());
        graphics.drawString(font, StorageUi.trim(font, font.width(kinds) <= right - left ? kinds : needs, right - left), left,
                top + 2, TEXT, false);
        if (free) {
            drawLine(graphics, List.of(Tr.s("screen.dynamicvillages.builder_desk.free_list", "Free building is on (%s): it uses none.", freeBy)), new int[] {MUTED}, left, top + 13,
                    right - left);
        } else if (stock == null) {
            drawLine(graphics, List.of(Tr.s("screen.dynamicvillages.builder_desk.checking_storage", "Checking storage...")), new int[] {MUTED}, left, top + 13, right - left);
        } else {
            drawParts(graphics, stock.have(), stock.makes(), total, left, top + 13, right - left);
        }

        scroll = Mth.clamp(scroll, 0, maxScroll());
        graphics.enableScissor(left, listTop(), right, bottom);
        for (int i = 0; i < rows.size(); i++) {
            int x = cellX(i), y = cellY(i);
            if (y + ROW_H <= listTop() || y >= bottom) continue;
            Need row = rows.get(i);
            StorageUi.row(graphics, x, y, cellW(), ROW_H, false, i == rowAt(mouseX, mouseY));
            graphics.renderFakeItem(new ItemStack(row.item()), x + 4, y + 4);
            String count = BuilderWords.n(row.needed());
            int textX = x + 24, textW = cellW() - 24 - 5;
            boolean parts = this.stock != null && !free, another = setOf(row) != null;
            int nameY = parts || another ? y + 3 : y + 8;
            graphics.drawString(font, StorageUi.trim(font, row.name(), textW - font.width(count) - 6), textX, nameY, TEXT, false);
            graphics.drawString(font, count, textX + textW - font.width(count), nameY, TEXT, false);
            if (another) {
                StorageUi.button(graphics, font, anotherX(i), anotherY(i), anotherW(), ANOTHER_H,
                        small() ? "" : StorageUi.trim(font, anotherLabel(), anotherW() - 6), i == anotherAt(mouseX, mouseY), !changing);
                if (small()) drawArrows(graphics, anotherX(i) + 3, anotherY(i) + 2, changing ? MUTED : TEXT);
            }
            if (parts) drawParts(graphics, row.stored(), row.makes(), row.needed(), textX, y + 13, another ? anotherX(i) - 4 - textX : textW);
        }
        graphics.disableScissor();
        if (maxScroll() > 0) StorageUi.scrollbar(graphics, right - BAR_W, listTop(), height(), scroll, maxScroll(), height());
    }

    /** The other woods or colors, each with its picture; what it is now is marked. */
    private void renderChoices(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean undo = swap.changed(choosing);
        int textW = (undo ? undoX() : backX()) - 4 - left;
        graphics.drawString(font, StorageUi.trim(font, choiceTitle(), textW), left, top + 2, TEXT, false);
        graphics.drawString(font, StorageUi.trim(font, BlockSwap.isWood(choosing)
                ? Tr.s("screen.dynamicvillages.builder_desk.another_wood_line", "All of this wood changes with it.")
                : Tr.s("screen.dynamicvillages.builder_desk.another_color_line", "All of these change with it."), textW), left, top + 13, MUTED, false);
        if (undo) {
            StorageUi.button(graphics, font, undoX(), top, undoW(), HEAD_BUTTON_H, undoLabel(), overUndo(mouseX, mouseY), true);
        }
        StorageUi.button(graphics, font, backX(), top, backW(), HEAD_BUTTON_H, backLabel(), overBack(mouseX, mouseY), true);
        List<String> choices = BlockSwap.choices(choosing);
        for (int i = 0; i < choices.size(); i++) {
            int x = choiceX(i), y = choiceY(i);
            boolean now = choices.get(i).equals(BlockSwap.of(choosing));
            StorageUi.row(graphics, x, y, choiceW(), CHOICE_H, now, i == choiceAt(mouseX, mouseY));
            graphics.renderFakeItem(new ItemStack(BlockSwap.picture(choosing, choices.get(i))), x + 2, y + 2);
            if (!named()) continue;
            graphics.drawString(font, StorageUi.trim(font, BlockSwap.name(choosing, choices.get(i)), choiceW() - 24), x + 21, y + 6, TEXT, false);
        }
    }

    /** New rows when the building or the answer about it changed, what is missing first. */
    private void fill(Object file, Object building, @Nullable BlueprintMaterials.Result materials, @Nullable BuildOrderClient.Stock stock) {
        if (building == this.building && stock == this.stock) return;
        if (!Objects.equals(file, this.file)) {
            scroll = 0;
            held = -1;
            choosing = null;
        }
        this.file = file;
        this.building = building;
        this.stock = stock;
        List<Need> all = new ArrayList<>();
        if (stock != null) {
            all.addAll(stock.needs());
            all.sort(Comparator.comparingInt((Need need) -> need.missing()).thenComparingInt(Need::makes)
                    .thenComparingInt(Need::needed).reversed());
        } else if (materials != null) {
            materials.lines().forEach(line -> all.add(new Need(line.getKey(), line.getValue(), 0, 0)));
        }
        rows = List.copyOf(all);
    }

    /** "Storage 64 · makes 100 · 76 missing", or one word for it when storage has everything. */
    private void drawParts(GuiGraphics graphics, int stored, int makes, int needed, int x, int y, int width) {
        if (stored >= needed) {
            drawLine(graphics, List.of(Tr.s("screen.dynamicvillages.builder_desk.in_storage", "In storage")), new int[] {ACCENT}, x, y, width);
            return;
        }
        List<String> parts = new ArrayList<>();
        int[] colors = new int[3];
        if (stored > 0) {
            colors[parts.size()] = MUTED;
            parts.add(Tr.s("screen.dynamicvillages.builder_desk.part_storage", "Storage %s", BuilderWords.n(stored)));
        }
        if (makes > 0) {
            colors[parts.size()] = ACCENT;
            parts.add(parts.isEmpty() ? Tr.s("screen.dynamicvillages.builder_desk.part_makes_first", "Makes %s", BuilderWords.n(makes)) : Tr.s("screen.dynamicvillages.builder_desk.part_makes", "makes %s", BuilderWords.n(makes)));
        }
        int missing = needed - stored - makes;
        if (missing > 0) {
            colors[parts.size()] = GOLD;
            parts.add(missing == needed ? Tr.s("screen.dynamicvillages.builder_desk.part_all_missing", "All missing") : Tr.s("screen.dynamicvillages.builder_desk.part_missing", "%s missing", BuilderWords.n(missing)));
        }
        drawLine(graphics, parts, colors, x, y, width);
    }

    /** The parts with a dot between two. Where they don't all fit the first ones go: what is missing stands last. */
    private void drawLine(GuiGraphics graphics, List<String> parts, int[] colors, int x, int y, int width) {
        int end = x + width, from = 0;
        while (from < parts.size() - 1 && font.width(String.join(" · ", parts.subList(from, parts.size()))) > width) from++;
        for (int i = from; i < parts.size() && x < end; i++) {
            if (i > from) {
                graphics.drawString(font, " · ", x, y, MUTED, false);
                x += font.width(" · ");
            }
            String shown = StorageUi.trim(font, parts.get(i), end - x);
            graphics.drawString(font, shown, x, y, colors[i], false);
            x += font.width(shown);
        }
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private int listTop() { return top + HEAD_H; }
    private int height() { return Math.max(1, bottom - listTop()); }
    private int columns() { return Math.max(1, (right - left + GAP) / (CELL_W + GAP)); }
    private int lines() { return (rows.size() + columns() - 1) / columns(); }
    private int maxScroll() { return Math.max(0, lines() * (ROW_H + GAP) - GAP - height()); }
    private int cellW() { return (right - left - (maxScroll() > 0 ? BAR_W + 3 : 0) + GAP) / columns() - GAP; }
    private int cellX(int index) { return left + index % columns() * (cellW() + GAP); }
    private int cellY(int index) { return listTop() + index / columns() * (ROW_H + GAP) - scroll; }

    // "Use another": at the end of a row's second line.
    private static String anotherLabel() { return Tr.s("screen.dynamicvillages.builder_desk.use_another", "Use another"); }
    private int wordsW() { return Math.min(cellW() / 2, font.width(anotherLabel()) + 6); }
    /** Beside the words too little of what is in storage could be read: two arrows then. */
    private boolean small() { return stock != null && !free && cellW() - 32 - wordsW() < BESIDE_W; }
    private int anotherW() { return small() ? 15 : wordsW(); }

    /** One to the right, one to the left under it: 9 x 7. */
    private static void drawArrows(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x, y + 1, x + 8, y + 2, color);
        graphics.fill(x + 6, y, x + 7, y + 3, color);
        graphics.fill(x + 1, y + 5, x + 9, y + 6, color);
        graphics.fill(x + 2, y + 4, x + 3, y + 7, color);
    }
    private int anotherX(int index) { return cellX(index) + cellW() - 4 - anotherW(); }
    private int anotherY(int index) { return cellY(index) + 11; }

    // The choices: as many side by side as fit, over the whole list; only their pictures when the names take too much room.
    private boolean named() {
        int beside = Math.max(1, (right - left + GAP) / (CHOICE_W + GAP));
        return choiceRows(beside) * (CHOICE_H + GAP) - GAP <= height();
    }
    private int choiceRows(int beside) { return (BlockSwap.choices(choosing).size() + beside - 1) / beside; }
    private int choiceColumns() { return Math.max(1, (right - left + GAP) / ((named() ? CHOICE_W : CHOICE_H) + GAP)); }
    private int choiceW() { return named() ? (right - left + GAP) / choiceColumns() - GAP : CHOICE_H; }
    private int choiceX(int index) { return left + index % choiceColumns() * (choiceW() + GAP); }
    private int choiceY(int index) { return listTop() + index / choiceColumns() * (CHOICE_H + GAP); }

    private static String backLabel() { return Tr.s("screen.dynamicvillages.builder_desk.another_back", "Back"); }
    private static String undoLabel() { return Tr.s("screen.dynamicvillages.builder_desk.another_undo", "As it was"); }
    private int backW() { return font.width(backLabel()) + 10; }
    private int backX() { return right - backW(); }
    private int undoW() { return font.width(undoLabel()) + 10; }
    private int undoX() { return backX() - 3 - undoW(); }

    private String choiceTitle() {
        String now = BlockSwap.name(choosing, BlockSwap.of(choosing));
        return BlockSwap.isWood(choosing) ? Tr.s("screen.dynamicvillages.builder_desk.another_wood", "Another wood for %s", now)
                : Tr.s("screen.dynamicvillages.builder_desk.another_color", "Another color for %s",
                new ItemStack(BlockSwap.picture(choosing, BlockSwap.of(choosing))).getHoverName().getString());
    }

    private boolean overBack(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, backX(), top, backW(), HEAD_BUTTON_H);
    }

    private boolean overUndo(double mouseX, double mouseY) {
        return swap.changed(choosing) && inside(mouseX, mouseY, undoX(), top, undoW(), HEAD_BUTTON_H);
    }

    private int choiceAt(double mouseX, double mouseY) {
        for (int i = 0; i < BlockSwap.choices(choosing).size(); i++) {
            if (inside(mouseX, mouseY, choiceX(i), choiceY(i), choiceW(), CHOICE_H)) return i;
        }
        return -1;
    }

    /** The wood or color of this row's block, when another one can be picked for it. */
    @Nullable
    private String setOf(Need row) {
        String set = swap == null ? null : BlockSwap.set(row.item());
        return set != null && swap.has(set) ? set : null;
    }

    private int anotherAt(double mouseX, double mouseY) {
        int i = rowAt(mouseX, mouseY);
        return i >= 0 && setOf(rows.get(i)) != null && inside(mouseX, mouseY, anotherX(i), anotherY(i), anotherW(), ANOTHER_H) ? i : -1;
    }

    private boolean over(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, left, listTop(), right - left, height());
    }

    private int rowAt(double mouseX, double mouseY) {
        if (!over(mouseX, mouseY)) return -1;
        for (int i = 0; i < rows.size(); i++) {
            if (inside(mouseX, mouseY, cellX(i), cellY(i), cellW(), ROW_H)) return i;
        }
        return -1;
    }

    // =========================================================================
    // Input
    // =========================================================================

    /** The row under the mouse, or the lines over the list, in whole sentences; null beside them. */
    @Nullable
    List<Component> tooltip(double mouseX, double mouseY) {
        if (choosing != null) return choiceTooltip(mouseX, mouseY);
        int another = anotherAt(mouseX, mouseY);
        if (another >= 0) {
            return BuilderWords.tip(anotherLabel(), BlockSwap.isWood(setOf(rows.get(another)))
                    ? Tr.s("screen.dynamicvillages.builder_desk.another_wood_tip", "Builds it of another wood. Planks, logs,\nstairs, doors and fences change together.")
                    : Tr.s("screen.dynamicvillages.builder_desk.another_color_tip", "Builds it in another color."));
        }
        int index = rowAt(mouseX, mouseY);
        List<Component> out = new ArrayList<>();
        if (index >= 0) {
            Need row = rows.get(index);
            out.add(Component.literal(row.name()));
            tell(out, row.needed(), row.stored(), row.makes());
            if (stock != null && stock.below() > 0 && row.item() == stock.foundation()) {
                out.add(2, line(Tr.s("screen.dynamicvillages.builder_desk.of_them_under", "%s of them go under it, down to the ground.", BuilderWords.n(stock.below())),
                        ChatFormatting.GRAY));
            }
        } else if (!rows.isEmpty() && inside(mouseX, mouseY, left, top, right - left, HEAD_H - 2)) {
            out.add(Component.literal(rows.size() == 1 ? Tr.s("screen.dynamicvillages.builder_desk.one_kind", "One kind of block") : Tr.s("screen.dynamicvillages.builder_desk.kinds", "%s kinds of blocks", rows.size())));
            int needed = 0, stored = 0, makes = 0;
            for (Need row : rows) {
                needed += row.needed();
                stored += Math.min(row.needed(), row.stored());
                makes += row.makes();
            }
            tell(out, needed, stored, makes);
            if (others && !free) out.add(line(Tr.s("screen.dynamicvillages.builder_desk.list_orders_first", "Orders before it take their blocks first."), ChatFormatting.GRAY));
            if (dry > 0) {
                out.add(line(Tr.s("screen.dynamicvillages.builder_desk.you_pour", "%s more of water or lava: you pour those.", BuilderWords.n(dry)), ChatFormatting.GRAY));
            }
        }
        return out.isEmpty() ? null : out;
    }

    @Nullable
    private List<Component> choiceTooltip(double mouseX, double mouseY) {
        if (overUndo(mouseX, mouseY)) {
            return BuilderWords.tip(undoLabel(), Tr.s("screen.dynamicvillages.builder_desk.another_undo_tip", "Back to what the building came with."));
        }
        int index = choiceAt(mouseX, mouseY);
        if (index < 0) return null;
        List<Component> out = new ArrayList<>();
        out.add(Component.literal(BlockSwap.name(choosing, BlockSwap.choices(choosing).get(index))));
        return out;
    }

    private void tell(List<Component> out, int needed, int stored, int makes) {
        out.add(line(Tr.s("screen.dynamicvillages.builder_desk.building_takes", "This building takes %s.", BuilderWords.n(needed)), ChatFormatting.GRAY));
        if (free || stock == null) return;
        out.add(line(stored >= needed ? Tr.s("screen.dynamicvillages.builder_desk.list_all", "Storage has them all.") : stored == 0 ? Tr.s("screen.dynamicvillages.builder_desk.list_none", "Storage has none.")
                : others ? Tr.s("screen.dynamicvillages.builder_desk.list_spare", "Storage has %s to spare.", BuilderWords.n(stored)) : Tr.s("screen.dynamicvillages.builder_desk.list_has", "Storage has %s.", BuilderWords.n(stored)),
                ChatFormatting.GRAY));
        if (makes > 0) {
            out.add(line(Tr.s("screen.dynamicvillages.builder_desk.list_makes", "The Builder can make %s from what is there.", BuilderWords.n(makes)), ChatFormatting.GREEN));
        }
        int missing = needed - stored - makes;
        if (missing > 0) {
            out.add(line(Tr.s("screen.dynamicvillages.builder_desk.list_missing", "%s missing: bring them to the Builder.", BuilderWords.n(missing)),
                    ChatFormatting.GOLD));
        }
    }

    private static Component line(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(color);
    }

    private int thumbH() {
        return Math.min(height(), Math.max(18, height() * height() / Math.max(1, height() + maxScroll())));
    }

    private int thumbY() {
        return listTop() + (height() - thumbH()) * scroll / Math.max(1, maxScroll());
    }

    /** Back to the rows; false when they show already. */
    boolean leaveChoices() {
        if (choosing == null) return false;
        choosing = null;
        return true;
    }

    private void pick(@Nullable String to) {
        if (changing) return;
        onPick.accept(swap.with(choosing, to));
        choosing = null;
    }

    /** A press on the bar takes hold of it; one beside the thumb brings the thumb there first. */
    boolean mouseClicked(double mouseX, double mouseY) {
        if (choosing != null) {
            int choice = choiceAt(mouseX, mouseY);
            if (choice >= 0) pick(BlockSwap.choices(choosing).get(choice));
            else if (overUndo(mouseX, mouseY)) pick(null);
            else if (overBack(mouseX, mouseY)) choosing = null;
            else return false;
            return true;
        }
        int another = anotherAt(mouseX, mouseY);
        if (another >= 0) {
            if (!changing) choosing = setOf(rows.get(another));
            return true;
        }
        if (maxScroll() <= 0 || !inside(mouseX, mouseY, right - BAR_W - 2, listTop(), BAR_W + 4, height())) return false;
        held = mouseY >= thumbY() && mouseY < thumbY() + thumbH() ? mouseY - thumbY() : thumbH() / 2.0;
        return mouseDragged(mouseY);
    }

    boolean mouseDragged(double mouseY) {
        if (held < 0) return false;
        double room = Math.max(1, height() - thumbH());
        scroll = (int) Math.round(Mth.clamp((mouseY - held - listTop()) / room, 0, 1) * maxScroll());
        return true;
    }

    boolean mouseReleased() {
        boolean was = held >= 0;
        held = -1;
        return was;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (choosing != null || !over(mouseX, mouseY)) return false;
        scroll = Mth.clamp(scroll - (int) Math.round(scrollY * (ROW_H + GAP)), 0, maxScroll());
        return true;
    }
}
