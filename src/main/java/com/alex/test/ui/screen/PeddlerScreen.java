package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.entity.peddler.PeddlerWares;
import com.alex.test.network.PeddlerPayloads;
import com.alex.test.ui.PeddlerMenu;
import com.alex.test.village.visitors.PeddlerShop;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import com.alex.test.client.gui.LegacyGui;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The Night Peddler's screen (docs/features/visitors/2026-12-19-night-peddler.plan.md R3-R4; redrawn 12-21 as his blanket
 * at night): a dark cloth window, his lantern glowing and flickering in the corner, the wares laid out on a stitched
 * blanket with their prices under them, and a dark note below for the chosen one. Two tabs, "Wares" (what he sells) and
 * "I'll take..." (what he buys). Every rectangle comes from one method, so drawing and clicking agree; the server checks
 * every click.
 */
public final class PeddlerScreen extends SizedContainerScreen<PeddlerMenu> {

    private static final int WIDTH = 300, HEIGHT = 210;
    private static final Identifier CLOTH = Identifier.withDefaultNamespace("textures/block/purple_wool.png");
    private static final int CLOTH_TILE = 32;

    private static final int TEXT = 0xFFEDE6F3, MUTED = 0xFF9C8FAD, DIM = 0xFF6B5E7C, ACCENT = 0xFFB07CE0,
            CANDLE = 0xFFE8C374, BAD = 0xFFE08A8A;
    private static final int OUTER = 0xFF050307, EDGE_LIGHT = 0xFF4A3560, EDGE_DARK = 0xFF120B17;
    private static final int BLANKET_TOP = 0xFF35253F, BLANKET_BOTTOM = 0xFF21162B, STITCH = 0xFF6E5390;
    private static final int SLOT_FILL = 0xFF150E1B, SLOT_HOVER = 0xFF241830, SLOT_CHOSEN = 0xFF2E1F3D,
            SLOT_SHADOW = 0xFF09050C, SLOT_LIGHT = 0xFF4A3A5C;
    private static final int NOTE = 0xFF170F1D, NOTE_EDGE = 0xFF3C2D4C;

    private static final int TAB_Y = 40, TAB_W = 84, TAB_H = 16;
    private static final int PANEL_X = 10, PANEL_Y = 56, PANEL_W = WIDTH - 20, PANEL_H = 84;
    private static final int CARD_W = 44, CARD_H = 56, GAP = 8, SLOT = 24;
    private static final int DETAIL_Y = 146, DETAIL_H = 56;
    private static final int BUTTON_W = 76, BUTTON_H = 20;

    private record R(int x, int y, int w, int h) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private boolean buying = true;
    private int selected;
    /** This frame's tooltip, set while the background is drawn and shown last in {@link #extractRenderState}. */
    private String tip;

    public PeddlerScreen(PeddlerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        inventoryLabelY = 1000;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (menu.peddlerId() < 0) onClose();
    }

    private int count() { return buying ? menu.wareCount() : PeddlerWares.BUYS.size(); }

    private ItemStack icon(int i) { return buying ? menu.lot(i) : PeddlerShop.buyIcon(i); }

    // ---- where things are ----

    private R tabRect(int i) { return new R(leftPos + PANEL_X + 4 + i * (TAB_W + 4), topPos + TAB_Y, TAB_W, TAB_H); }

    private R cardRect(int i, int n) {
        int rowW = n * CARD_W + Math.max(0, n - 1) * GAP;
        return new R(leftPos + PANEL_X + (PANEL_W - rowW) / 2 + i * (CARD_W + GAP),
                topPos + PANEL_Y + (PANEL_H - CARD_H) / 2 + 1, CARD_W, CARD_H);
    }

    private R actionButton() {
        return new R(leftPos + PANEL_X + PANEL_W - 10 - BUTTON_W, topPos + DETAIL_Y + (DETAIL_H - BUTTON_H) / 2,
                BUTTON_W, BUTTON_H);
    }

    // ---- drawing ----

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (tip != null) g.setTooltipForNextFrame(font, font.split(Component.literal(tip), 180), mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        // 26.3 asks for the background before extractRenderState: the tooltip is emptied here, before the cards
        // and the note below set it (emptied there, it would be gone before it is shown).
        tip = null;
        int x = leftPos, y = topPos;
        frame(g, x, y);
        header(g, x, y);

        tab(g, tabRect(0), Tr.s("screen.dynamicvillages.peddler.tab_wares", "Wares"), buying, mouseX, mouseY);
        tab(g, tabRect(1), Tr.s("screen.dynamicvillages.peddler.tab_buys", "I'll take..."), !buying, mouseX, mouseY);

        blanket(g, x + PANEL_X, y + PANEL_Y, PANEL_W, PANEL_H);
        int n = count();
        selected = Math.max(0, Math.min(selected, n - 1));
        if (n == 0) {
            String empty = Tr.s("screen.dynamicvillages.peddler.empty", "Nothing left on his blanket tonight.");
            LegacyGui.text(g, font, empty, x + PANEL_X + (PANEL_W - font.width(empty)) / 2, y + PANEL_Y + PANEL_H / 2 - 4,
                    MUTED, false);
        }
        for (int i = 0; i < n; i++) card(g, i, cardRect(i, n), mouseX, mouseY);

        note(g, x + PANEL_X, y + DETAIL_Y, PANEL_W, DETAIL_H);
        if (n > 0) detail(g, x + PANEL_X, y + DETAIL_Y, mouseX, mouseY);
    }

    /** His dark cloth: purple wool under a deep shade, a black rim and a faint lit lip along the top. */
    private void frame(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, OUTER);
        g.blit(RenderPipelines.GUI_TEXTURED, CLOTH, x, y, 0, 0, WIDTH, HEIGHT, CLOTH_TILE, CLOTH_TILE);
        g.fill(x, y, x + WIDTH, y + HEIGHT, 0xD80D0812);
        g.fill(x, y, x + WIDTH, y + 1, EDGE_LIGHT);
        g.fill(x, y + 1, x + 1, y + HEIGHT, EDGE_LIGHT);
        g.fill(x, y + HEIGHT - 1, x + WIDTH, y + HEIGHT, EDGE_DARK);
        g.fill(x + WIDTH - 1, y, x + WIDTH, y + HEIGHT - 1, EDGE_DARK);
    }

    /** The lantern (its light breathing and flickering), his name, his words and his purse. */
    private void header(GuiGraphicsExtractor g, int x, int y) {
        long now = Util.getMillis();
        double flicker = 0.75 + 0.15 * Math.sin(now / 420.0) + 0.10 * Math.sin(now / 97.0) * Math.sin(now / 263.0);
        int cx = x + 20, cy = y + 19;
        glow(g, cx, cy, 15, (int) (0x18 * flicker));
        glow(g, cx, cy, 10, (int) (0x22 * flicker));
        glow(g, cx, cy, 6, (int) (0x30 * flicker));
        g.fakeItem(new ItemStack(Items.LANTERN), x + 12, y + 11);

        LegacyGui.text(g, font, title.getString(), x + 36, y + 11, TEXT, true);
        LegacyGui.text(g, font, Tr.s("screen.dynamicvillages.peddler.subtitle", "\"No names, no questions. Quick now.\""),
                x + 36, y + 23, MUTED, false);

        String purse = Tr.s("screen.dynamicvillages.peddler.purse", "His purse: %s", menu.purse());
        // on the tab row's empty right end, level with the tabs (12-21: up beside the name it covered his quote)
        int pw = font.width(purse) + 24, px = x + PANEL_X + PANEL_W - pw, py = y + TAB_Y - 2;
        g.fill(px, py, px + pw, py + 16, NOTE_EDGE);
        g.fill(px + 1, py + 1, px + pw - 1, py + 15, NOTE);
        smallEmerald(g, px + 5, py + 4);
        LegacyGui.text(g, font, purse, px + 17, py + 4, CANDLE, false);
    }

    /** A soft round of candle light: one-pixel rows, so the round looks round and the rounds stack into a fade. */
    private static void glow(GuiGraphicsExtractor g, int cx, int cy, int r, int alpha) {
        int colour = Math.max(0, Math.min(255, alpha)) << 24 | 0xF2C46B;
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, colour);
        }
    }

    /** A cloth tag: the chosen one lit and joined to the blanket below it. */
    private void tab(GuiGraphicsExtractor g, R r, String label, boolean active, int mx, int my) {
        int x0 = r.x(), y0 = r.y(), x1 = x0 + r.w(), y1 = y0 + r.h();
        g.fill(x0, y0, x1, y1, active ? STITCH : NOTE_EDGE);
        g.fill(x0 + 1, y0 + 1, x1 - 1, active ? y1 : y1 - 1,
                active ? BLANKET_TOP : r.has(mx, my) ? 0xFF241830 : NOTE);
        LegacyGui.text(g, font, label, x0 + (r.w() - font.width(label)) / 2, y0 + 5,
                active ? TEXT : r.has(mx, my) ? MUTED : DIM, false);
    }

    /** His blanket: lit a little from the lantern above, a dashed stitch round its edge. */
    private static void blanket(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, STITCH);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, BLANKET_TOP, BLANKET_BOTTOM);
        int sx0 = x + 4, sy0 = y + 4, sx1 = x + w - 4, sy1 = y + h - 4;
        for (int i = sx0; i < sx1; i += 4) {
            g.fill(i, sy0, Math.min(i + 2, sx1), sy0 + 1, STITCH);
            g.fill(i, sy1 - 1, Math.min(i + 2, sx1), sy1, STITCH);
        }
        for (int j = sy0; j < sy1; j += 4) {
            g.fill(sx0, j, sx0 + 1, Math.min(j + 2, sy1), STITCH);
            g.fill(sx1 - 1, j, sx1, Math.min(j + 2, sy1), STITCH);
        }
    }

    /** The dark note under the blanket. */
    private static void note(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, NOTE_EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, NOTE);
    }

    /** A slot sunk into the cloth: shadow along the top and left, a faint light along the bottom and right. */
    private static void slot(GuiGraphicsExtractor g, int x, int y, int size, int fill) {
        g.fill(x, y, x + size, y + size, fill);
        g.fill(x, y, x + size, y + 1, SLOT_SHADOW);
        g.fill(x, y, x + 1, y + size, SLOT_SHADOW);
        g.fill(x + 1, y + size - 1, x + size, y + size, SLOT_LIGHT);
        g.fill(x + size - 1, y + 1, x + size, y + size, SLOT_LIGHT);
    }

    private static void ring(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour) {
        g.fill(x0, y0, x1, y0 + 1, colour);
        g.fill(x0, y1 - 1, x1, y1, colour);
        g.fill(x0, y0, x0 + 1, y1, colour);
        g.fill(x1 - 1, y0, x1, y1, colour);
    }

    private void smallEmerald(GuiGraphicsExtractor g, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.5F, 0.5F);
        g.fakeItem(new ItemStack(Items.EMERALD), 0, 0);
        g.pose().popMatrix();
    }

    /** One ware on the blanket: its slot, its price under it, and how many are left (or how many you carry). */
    private void card(GuiGraphicsExtractor g, int i, R r, int mx, int my) {
        boolean hovered = r.has(mx, my), chosen = i == selected;
        boolean gone = buying && menu.left(i) <= 0;
        int sx = r.x() + (CARD_W - SLOT) / 2, sy = r.y() + 2;
        if (chosen) {
            glow(g, sx + SLOT / 2, sy + SLOT / 2, 17, 0x14);
            ring(g, sx - 2, sy - 2, sx + SLOT + 2, sy + SLOT + 2, 0x60B07CE0);
        }
        slot(g, sx, sy, SLOT, chosen ? SLOT_CHOSEN : hovered && !gone ? SLOT_HOVER : SLOT_FILL);
        if (chosen) ring(g, sx - 1, sy - 1, sx + SLOT + 1, sy + SLOT + 1, ACCENT);
        ItemStack it = icon(i);
        g.fakeItem(it, sx + 4, sy + 4);
        g.itemDecorations(font, it, sx + 4, sy + 4);
        // Drawn after the item and its count, so it lies over both.
        if (gone) g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0xB0150E1B);

        int price = buying ? menu.price(i) : PeddlerWares.BUYS.get(i).emeralds();
        String p = Integer.toString(price);
        int pw = 10 + font.width(p), px = r.x() + (CARD_W - pw) / 2, py = sy + SLOT + 5;
        smallEmerald(g, px, py);
        LegacyGui.text(g, font, p, px + 10, py, gone ? DIM : CANDLE, false);

        String under;
        int colour;
        if (buying) {
            under = gone ? Tr.s("screen.dynamicvillages.peddler.gone", "All gone")
                    : Tr.s("screen.dynamicvillages.peddler.left", "%s left", menu.left(i));
            colour = gone ? DIM : MUTED;
        } else {
            PeddlerWares.Buy b = PeddlerWares.BUYS.get(i);
            under = Tr.s("screen.dynamicvillages.peddler.have", "you %s", menu.carried(i));
            colour = menu.carried(i) >= b.count() ? 0xFF8FD69B : DIM;
        }
        LegacyGui.text(g, font, under, r.x() + (CARD_W - font.width(under)) / 2, py + 12, colour, false);

        if (hovered) {
            tip = it.getHoverName().getString();
            if (it.is(com.alex.test.ModItems.FORGED_LETTER.get()))
                tip += "\n" + com.alex.test.village.visitors.ForgedLetterItem.whatItDoes();
            if (!buying && PeddlerWares.TROPHY.equals(PeddlerWares.BUYS.get(i).id()))
                tip = Tr.s("screen.dynamicvillages.peddler.trophy_tip",
                        "Any raid trophy. Selling one costs the village 2 fame: word gets round.");
        }
    }

    /** The chosen ware: its name, what you need, its price and the Buy or Sell button. */
    private void detail(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
        ItemStack it = icon(selected);
        slot(g, x + 10, y + (DETAIL_H - SLOT) / 2, SLOT, SLOT_FILL);
        g.fakeItem(it, x + 14, y + (DETAIL_H - SLOT) / 2 + 4);

        R button = actionButton();
        int price;
        String line, why;
        if (buying) {
            price = menu.price(selected);
            line = menu.left(selected) > 0 ? Tr.s("screen.dynamicvillages.peddler.left", "%s left", menu.left(selected))
                    : Tr.s("screen.dynamicvillages.peddler.gone", "All gone");
            why = menu.left(selected) <= 0 ? line
                    : !minecraft.player.getAbilities().instabuild && emeralds() < price
                    ? Tr.s("screen.dynamicvillages.merchant.no_emeralds", "You don't have enough emeralds.") : "";
        } else {
            PeddlerWares.Buy b = PeddlerWares.BUYS.get(selected);
            price = b.emeralds();
            line = Tr.s("screen.dynamicvillages.peddler.carry", "%1$s for %2$s, you carry %3$s", b.count(), price,
                    menu.carried(selected));
            why = menu.carried(selected) < b.count()
                    ? Tr.s("screen.dynamicvillages.peddler.need", "You need %s of these.", b.count())
                    : menu.purse() < price ? Tr.s("screen.dynamicvillages.peddler.light", "His purse is too light.") : "";
        }

        int tx = x + 44, textW = button.x() - 8 - tx;
        String name = it.getHoverName().getString() + (it.getCount() > 1 ? " x" + it.getCount() : "");
        int ty = y + 15;
        LegacyGui.text(g, font, trim(name, textW), tx, ty, TEXT, false);
        LegacyGui.text(g, font, trim(line, textW), tx, ty + 12, MUTED, false);
        // his answer to the last click: its own line under slot and button, the note's full width
        if (!menu.status().isEmpty())
            LegacyGui.text(g, font, trim(menu.status(), PANEL_W - 20), x + 10, y + DETAIL_H - 12, ACCENT, false);

        String label = buying ? Tr.s("screen.dynamicvillages.peddler.buy", "BUY") : Tr.s("screen.dynamicvillages.peddler.sell", "SELL");
        button(g, button, label, price, why.isEmpty(), mx, my);
        if (button.has(mx, my) && !why.isEmpty()) tip = why;
        if (!buying && PeddlerWares.TROPHY.equals(PeddlerWares.BUYS.get(selected).id())
                && new R(x + 10, y + (DETAIL_H - SLOT) / 2, SLOT, SLOT).has(mx, my))
            tip = Tr.s("screen.dynamicvillages.peddler.trophy_tip",
                    "Any raid trophy. Selling one costs the village 2 fame: word gets round.");
    }

    /** Buy or Sell with its price on it: a violet button lit along the top; dark and quiet when it can't be pressed. */
    private void button(GuiGraphicsExtractor g, R r, String label, int price, boolean enabled, int mx, int my) {
        int x0 = r.x(), y0 = r.y(), x1 = x0 + r.w(), y1 = y0 + r.h();
        String p = Integer.toString(price);
        int w = 10 + font.width(p) + 6 + font.width(label), sx = x0 + (r.w() - w) / 2, ty = y0 + (r.h() - 7) / 2;
        if (!enabled) {
            g.fill(x0, y0, x1, y1, NOTE_EDGE);
            g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xFF1F1527);
            smallEmerald(g, sx, ty);
            LegacyGui.text(g, font, p, sx + 10, ty, DIM, false);
            LegacyGui.text(g, font, label, sx + 16 + font.width(p), ty, DIM, false);
            return;
        }
        g.fill(x0, y0, x1, y1, 0xFF2A173D);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, r.has(mx, my) ? 0xFF7350A0 : 0xFF5E3D88);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0xFF9C74CE);
        g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0xFF3E2659);
        smallEmerald(g, sx, ty);
        LegacyGui.text(g, font, p, sx + 10, ty, CANDLE, true);
        LegacyGui.text(g, font, label, sx + 16 + font.width(p), ty, 0xFFFFFFFF, true);
    }

    private int emeralds() { return minecraft.player.getInventory().countItem(Items.EMERALD); }

    // ---- clicks ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = LegacyGui.button(event);
        if (button == 0) {
            for (int t = 0; t < 2; t++) {
                if (tabRect(t).has(mouseX, mouseY)) {
                    buying = t == 0;
                    selected = 0;
                    return true;
                }
            }
            int n = count();
            for (int i = 0; i < n; i++) {
                if (cardRect(i, n).has(mouseX, mouseY)) {
                    selected = i;
                    return true;
                }
            }
            if (n > 0 && actionButton().has(mouseX, mouseY)) {
                ClientPacketDistributor.sendToServer(new PeddlerPayloads.Act(menu.peddlerId(), !buying, selected));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private String trim(String value, int width) {
        return font.width(value) <= width ? value : font.plainSubstrByWidth(value, width - 6) + "...";
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {}
}
