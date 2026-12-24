package com.alex.test.ui.screen;

import net.minecraft.client.input.MouseButtonEvent;

import com.alex.test.client.gui.LegacyGui;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.alex.test.Tr;
import com.alex.test.network.MerchantTradePayloads;
import com.alex.test.ui.MerchantMenu;
import com.alex.test.village.visitors.MerchantCatalog;
import com.alex.test.village.visitors.MerchantOffer;
import com.alex.test.village.visitors.MerchantPricing;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The merchant's window, drawn as his market stall (12-21 redesign, docs/features/visitors/2026-12-21-merchant-hand-eyes-walk-screen.md):
 * a striped awning, a wooden frame, parchment panels, vanilla-style item slots and buttons. Three tabs: what he buys
 * (paged slots, one quantity choice, Sell), his own wares (Buy), and the Large's coin flip and auction (a pixel coin that
 * spins while it is in the air and lands on the side that came up).
 *
 * <p>Every place that is drawn and clicked comes from one rectangle method ({@code sellButton()}, {@code tabRect(i)} ...),
 * so drawing and clicking cannot drift apart. The hover text of a frame is kept in {@link #tip} and drawn last in
 * {@link #extractRenderState}, above the items.
 */
public final class MerchantScreen extends SizedContainerScreen<MerchantMenu> {

    // ---------------------------------------------------------------- sizes (GUI pixels from the window's top-left)

    private static final int WIDTH = 352, HEIGHT = 262;
    /** The awning's stripes; its scalloped edge hangs 5 px lower, over the wood. */
    private static final int AWNING_H = 14, STRIPE_W = 12;
    private static final int TAB_Y = 50, TAB_H = 15, TAB_W = 78;
    private static final int PANEL_X = 10, PANEL_Y = 64, PANEL_W = 332, PANEL_H = 126;
    private static final int DETAIL_Y = 194, DETAIL_H = 60;
    private static final int PAGE_SIZE = 24, GRID_COLUMNS = 8;
    /** One ware: a 22 px slot with its price under it. */
    private static final int CARD_W = 36, CARD_H = 38, CARD_GAP_X = 5, CARD_GAP_Y = 3, SLOT = 22;
    /** The games tab: coin on the left, auction on the right. */
    private static final int COIN_W = 150, AUC_X = PANEL_X + COIN_W + 8, AUC_W = PANEL_W - COIN_W - 8;
    private static final int TIP_W = 180;
    /** Coin pips under the buttons, one a flip. */
    private static final int FLIPS = com.alex.test.village.visitors.MerchantGames.FLIPS_A_VISIT;

    // ---------------------------------------------------------------- colours

    private static final int OUTLINE = 0xFF1B120B;
    private static final int AWNING_RED = 0xFFB8322E, AWNING_CREAM = 0xFFF1E4C3, AWNING_EDGE = 0xFF5A1A17;
    private static final int PARCHMENT = 0xFFE8D9B5, PARCHMENT_LIGHT = 0xFFF6EBD0, PARCHMENT_SHADE = 0xFFC4AE84;
    private static final int PARCHMENT_TAB = 0xFFBFA77C, BROWN_EDGE = 0xFF5A3D22;
    private static final int INK = 0xFF3B2A1A, INK_MUTED = 0xFF7A6248;
    private static final int TITLE_GOLD = 0xFFFFD86B, WOOD_TEXT = 0xFFE9DAB4;
    private static final int GOOD = 0xFF2E7D32, BAD = 0xFFA8322E, LOT_GOLD = 0xFF8A5A00;
    private static final int SELECT_GOLD = 0xFFF2C14E, RARE_GOLD = 0xFFE8B030;
    /** A slot pressed into the paper (12-21 cleanup: one material, no grey vanilla slots on paper). */
    private static final int SLOT_FILL = 0xFFD6C398, SLOT_HOVER = 0xFFE2D2AC, SLOT_CHOSEN = 0xFFF6EBD0, SLOT_SHADOW = 0xFFAE9567;
    /** Paper buttons: fill, hover, greyed, and their text. */
    private static final int BTN = 0xFFDCC9A0, BTN_HOVER = 0xFFEADBB8, BTN_OFF = 0xFFCDBB94, BTN_SHADE = 0xFFB59E74, INK_OFF = 0xFFA08A68;

    private static final Identifier PLANKS = Identifier.withDefaultNamespace("textures/block/spruce_planks.png");
    private static final int PLANK_TILE = 32;

    // ---------------------------------------------------------------- the coin's pixel art (16 x 16, both faces)

    private static final int COIN_RIM = 0xFF7A5410, COIN_FACE = 0xFFF2C14E, COIN_LIGHT = 0xFFFFE89A,
            COIN_SHADE = 0xFFC8952A, COIN_MARK = 0xFF9A6A12;
    private static final int GEM = 0xFF2FA84F, GEM_DARK = 0xFF17703A, GEM_LIGHT = 0xFFB8F5C8;
    /** Heads: a crown with two emerald stones. */
    private static final String[] CROWN = {
            "........",
            "k..kk..k",
            "kk.kk.kk",
            "kkkkkkkk",
            "kekkkkek",
            "kkkkkkkk",
            "........",
            "........"};
    /** Tails: an emerald. */
    private static final String[] EMERALD = {
            "........",
            "..EEEE..",
            ".EwweeE.",
            "EweeeeeE",
            "EeeeeeeE",
            ".EeeeeE.",
            "..EEEE..",
            "........"};
    private static final int[] HEADS_PIXELS = coinPixels(CROWN), TAILS_PIXELS = coinPixels(EMERALD);

    private record R(int x, int y, int w, int h) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private int page;
    private int selected;
    private boolean halfStack;
    private int lastAttempt = -1;
    /** Showing his own wares (project 2 R7) instead of what he buys. */
    private boolean saleMode;
    private int saleSelected;
    private boolean buyTried;
    /** The Large's coin flip and auction tab. */
    private boolean gamesMode;
    /** The bid being made up on the auction tab (0: start from the least next bid). */
    private int bidAmount;
    /** This frame's hover text, drawn last. */
    private String tip;

    /** The side the player called (1 heads, 0 tails, -1 not this window), to show the side that came up. */
    private int lastCall = -1;
    /** The coin status last seen, and when it went up or came down (ms), for the spin and the landing. */
    private int seenCoin = -1;
    private long airSince, landedAt;

    public MerchantScreen(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        inventoryLabelY = 1000;
        seenCoin = menu.coinStatus();          // a result from before this window opened: shown still, not animated
    }

    private int pageCount() {
        return Math.max(1, (menu.offers().size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    // ================================================================ places (drawn and clicked from the same numbers)

    private R tabRect(int i) { return new R(leftPos + PANEL_X + 4 + i * (TAB_W + 3), topPos + TAB_Y, TAB_W, TAB_H); }
    private R pagePrev() { return new R(leftPos + PANEL_X + PANEL_W - 64, topPos + TAB_Y, 14, 13); }
    private R pageNext() { return new R(leftPos + PANEL_X + PANEL_W - 14, topPos + TAB_Y, 14, 13); }
    private R grid() { return new R(leftPos + PANEL_X, topPos + PANEL_Y, PANEL_W, PANEL_H); }
    /** Sell, Buy and Bid: bottom right of the detail panel. */
    private R actionButton() { return new R(leftPos + PANEL_X + PANEL_W - 98, topPos + DETAIL_Y + 34, 88, 20); }
    private R quantityToggle() { return new R(leftPos + PANEL_X + 10, topPos + DETAIL_Y + 34, 80, 20); }
    private R payoutArea() { return new R(leftPos + PANEL_X + 120, topPos + DETAIL_Y + 34, 110, 20); }
    private R headsButton() { return new R(leftPos + PANEL_X + 10, topPos + PANEL_Y + 84, 64, 20); }
    private R tailsButton() { return new R(leftPos + PANEL_X + COIN_W - 74, topPos + PANEL_Y + 84, 64, 20); }
    private R flipPips() { return new R(leftPos + PANEL_X + (COIN_W - FLIPS * 11) / 2, topPos + PANEL_Y + 109, FLIPS * 11, 10); }
    private R bidStep(int i) { return new R(leftPos + PANEL_X + 92 + i * 38, topPos + DETAIL_Y + 21, 35, 16); }
    private R carriedChip() { return new R(leftPos + WIDTH - 62, topPos + 22, 52, 18); }

    private R tile(int local, int visible) {
        int rows = (visible + GRID_COLUMNS - 1) / GRID_COLUMNS;
        int smallerRow = visible / rows;
        int largerRows = visible % rows;
        int rowTop = PANEL_Y + (PANEL_H - rows * CARD_H - (rows - 1) * CARD_GAP_Y) / 2;
        int first = 0;
        for (int row = 0; row < rows; row++) {
            int count = smallerRow + (row < largerRows ? 1 : 0);
            if (local < first + count) {
                int width = count * CARD_W + (count - 1) * CARD_GAP_X;
                return new R(leftPos + PANEL_X + (PANEL_W - width) / 2 + (local - first) * (CARD_W + CARD_GAP_X),
                        topPos + rowTop + row * (CARD_H + CARD_GAP_Y), CARD_W, CARD_H);
            }
            first += count;
        }
        throw new IllegalArgumentException("Offer outside visible page");
    }

    // ================================================================ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The stall (extractBackground) is drawn before this each frame and leaves its hover text in tip: tip is cleared there.
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (tip != null) graphics.setTooltipForNextFrame(font, font.split(Component.literal(tip), TIP_W), mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        tip = null;
        page = Math.min(page, pageCount() - 1);
        if (!menu.offers().isEmpty()) selected = Math.min(selected, menu.offers().size() - 1);
        noteCoin();

        stall(graphics);
        header(graphics, mouseX, mouseY);

        boolean buys = !saleMode && !gamesMode;
        parchment(graphics, leftPos + PANEL_X, topPos + PANEL_Y, PANEL_W, PANEL_H);
        parchment(graphics, leftPos + PANEL_X, topPos + DETAIL_Y, PANEL_W, DETAIL_H);
        tab(graphics, 0, Tr.s("screen.dynamicvillages.merchant.tab_buys", "He buys"), new ItemStack(Items.EMERALD), buys, mouseX, mouseY);
        tab(graphics, 1, Tr.s("screen.dynamicvillages.merchant.tab_sells", "For sale"), new ItemStack(Items.CHEST), saleMode && !gamesMode, mouseX, mouseY);
        if (menu.hasGames()) tab(graphics, 2, gamesTabLabel(), new ItemStack(Items.GOLD_NUGGET), gamesMode, mouseX, mouseY);

        if (gamesMode) renderGames(graphics, mouseX, mouseY);
        else if (saleMode) renderSale(graphics, mouseX, mouseY);
        else renderBuys(graphics, mouseX, mouseY);
    }

    /** The wooden stall, its awning and the shade under it. */
    private void stall(GuiGraphicsExtractor graphics) {
        int x = leftPos, y = topPos;
        int top = y + AWNING_H - 2;
        graphics.fill(x + 3, top + 3, x + WIDTH + 3, y + HEIGHT + 3, 0x55000000);          // drop shadow
        graphics.fill(x - 1, top - 1, x + WIDTH + 1, y + HEIGHT + 1, OUTLINE);
        graphics.blit(RenderPipelines.GUI_TEXTURED, PLANKS, x, top, 0, 0, WIDTH, y + HEIGHT - top, PLANK_TILE, PLANK_TILE);
        graphics.fill(x, top, x + WIDTH, y + HEIGHT, 0x50000000);
        graphics.fill(x, top, x + WIDTH, top + 1, 0x40FFFFFF);
        graphics.fill(x, top, x + 1, y + HEIGHT, 0x40FFFFFF);
        graphics.fill(x, y + HEIGHT - 1, x + WIDTH, y + HEIGHT, 0x50000000);
        graphics.fill(x + WIDTH - 1, top, x + WIDTH, y + HEIGHT, 0x50000000);
        graphics.fill(x, y + AWNING_H, x + WIDTH, y + AWNING_H + 6, 0x50000000);           // the awning's shade

        int left = x - 4, right = x + WIDTH + 4;
        graphics.fill(left - 1, y - 1, right + 1, y + AWNING_H, AWNING_EDGE);
        for (int sx = left, i = 0; sx < right; sx += STRIPE_W, i++) {
            int colour = i % 2 == 0 ? AWNING_RED : AWNING_CREAM;
            int ex = Math.min(right, sx + STRIPE_W);
            graphics.fill(sx, y, ex, y + AWNING_H, colour);
            graphics.fill(sx, y, ex, y + 2, 0x30000000);                                     // the roll at the top
            graphics.fill(ex - 1, y + 2, ex, y + AWNING_H, 0x18000000);                     // a soft fold per stripe
            for (int row = 0; row < 5; row++) {                                              // the scalloped edge
                int in = row < 2 ? 0 : row - 1;
                if (sx + in >= ex - in) break;
                graphics.fill(sx + in, y + AWNING_H + row, ex - in, y + AWNING_H + row + 1, row == 4 ? AWNING_EDGE : colour);
                graphics.fill(sx + in, y + AWNING_H + row, sx + in + 1, y + AWNING_H + row + 1, AWNING_EDGE);
                graphics.fill(ex - in - 1, y + AWNING_H + row, ex - in, y + AWNING_H + row + 1, AWNING_EDGE);
            }
        }
    }

    /** His name, his purse, and the emeralds the player carries (plus change he owes them). */
    private void header(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        graphics.fakeItem(new ItemStack(Items.EMERALD), x + 12, y + 24);
        LegacyGui.text(graphics, font, trim(title.getString(), 190), x + 34, y + 23, TITLE_GOLD, true);
        String purse = menu.purse() == 0
                ? Tr.s("screen.dynamicvillages.merchant.out_of_emeralds", "Merchant is out of emeralds")
                : menu.purse() > 0 ? Tr.s("screen.dynamicvillages.merchant.purse", "He has %s emeralds to spend", menu.purse()) : "";
        if (!purse.isEmpty())
            LegacyGui.text(graphics, font, trim(purse, 190), x + 34, y + 35, menu.purse() == 0 ? 0xFFFF8A80 : WOOD_TEXT, true);

        R chip = carriedChip();
        pill(graphics, chip);
        graphics.fakeItem(new ItemStack(Items.EMERALD), chip.x() + 2, chip.y() + 1);
        LegacyGui.text(graphics, font, Integer.toString(emeralds()), chip.x() + 21, chip.y() + 5, 0xFFFFFFFF, true);
        if (chip.has(mouseX, mouseY)) tip = Tr.s("screen.dynamicvillages.merchant.carry_tip", "Emeralds you carry.");
        if (menu.change() > 0 && menu.purse() != 0) {
            String saved = Tr.s("screen.dynamicvillages.merchant.saved_change", "Saved change: %s",
                    MerchantPricing.formatChange(menu.change()));
            int w = font.width(saved) + 10;
            R pill = new R(chip.x() - w - 4, chip.y(), w, chip.h());
            pill(graphics, pill);
            LegacyGui.text(graphics, font, saved, pill.x() + 5, pill.y() + 5, 0xFFA5E8A0, true);
            if (pill.has(mouseX, mouseY))
                tip = Tr.s("screen.dynamicvillages.merchant.saved_change_tip",
                        "Part of an emerald the merchants owe you here. It's added to your next sale.");
        }
    }

    /** A ledger tab on top of the panel; the open one runs into the paper below it. */
    private void tab(GuiGraphicsExtractor graphics, int i, String label, ItemStack icon, boolean active, int mouseX, int mouseY) {
        R r = tabRect(i);
        boolean hovered = r.has(mouseX, mouseY);
        int bottom = active ? r.y() + r.h() + 1 : r.y() + r.h();
        graphics.fill(r.x(), r.y(), r.x() + r.w(), bottom, BROWN_EDGE);
        graphics.fill(r.x() + 1, r.y() + 1, r.x() + r.w() - 1, bottom, active ? PARCHMENT : hovered ? 0xFFD3BE94 : PARCHMENT_TAB);
        if (active) graphics.fill(r.x() + 1, r.y() + 1, r.x() + r.w() - 1, r.y() + 2, PARCHMENT_LIGHT);
        int textW = font.width(label);
        int startX = r.x() + (r.w() - textW - 11) / 2;
        smallItem(graphics, icon, startX, r.y() + 4, 0.5F);
        LegacyGui.text(graphics, font, label, startX + 11, r.y() + 4, active ? INK : INK_MUTED, false);
    }

    // ---------------------------------------------------------------- what he buys

    private void renderBuys(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = leftPos;
        if (pageCount() > 1) {
            String pageLabel = (page + 1) + " / " + pageCount();
            smallButton(graphics, pagePrev(), "<", page > 0, mouseX, mouseY);
            LegacyGui.text(graphics, font, pageLabel, pagePrev().x() + 32 - font.width(pageLabel) / 2, topPos + TAB_Y + 3, WOOD_TEXT, true);
            smallButton(graphics, pageNext(), ">", page + 1 < pageCount(), mouseX, mouseY);
        }
        int first = page * PAGE_SIZE;
        int last = Math.min(first + PAGE_SIZE, menu.offers().size());
        if (first == last) {
            centred(graphics, Tr.s("screen.dynamicvillages.merchant.no_goods", "No goods to trade today."),
                    topPos + PANEL_Y + PANEL_H / 2 - 4, INK_MUTED);
        }
        for (int index = first; index < last; index++) {
            R r = tile(index - first, last - first);
            MerchantOffer offer = menu.offers().get(index);
            ItemStack item = new ItemStack(MerchantCatalog.item(offer));
            int price = menu.priceCents(index);
            int base = offer.fullPrice() * 100;
            boolean wanted = menu.wanted(offer);              // asked for last visit: half again (plan part D)
            boolean hovered = r.has(mouseX, mouseY);
            card(graphics, r, item, selected == index, hovered, false, wanted ? SELECT_GOLD : 0);
            cardPrice(graphics, r, MerchantPricing.format(price), price < base ? BAD : price > base ? GOOD : INK);
            if (hovered) tip = Tr.s("screen.dynamicvillages.merchant.offer", "%1$s - %2$s (%3$s in storage)",
                    offer.profession(), item.getHoverName().getString(), menu.count(index))
                    + (wanted ? Tr.s("screen.dynamicvillages.merchant.offer_wanted", ", wanted: half again this visit") : "");
        }

        int dy = topPos + DETAIL_Y;
        if (menu.offers().isEmpty()) {
            LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.no_requests", "The merchant has no requests today."),
                    x + PANEL_X + 10, dy + 26, INK_MUTED, false);
            return;
        }
        MerchantOffer offer = menu.offers().get(selected);
        ItemStack item = new ItemStack(MerchantCatalog.item(offer));
        // Today's price in cents; the offer itself carries the base it moved from.
        int price = menu.priceCents(selected);
        int base = offer.fullPrice() * 100;
        int priceColour = price < base ? BAD : price > base ? GOOD : INK;
        boolean half = halfStack;
        int quantity = half ? item.getMaxStackSize() / 2 : item.getMaxStackSize();
        // Whole emeralds this sale pays right now, and the change it leaves saved.
        int worth = half ? MerchantPricing.lotCents(price) : price;
        int payout = menu.payout(worth);
        int saves = menu.changeAfter(worth);
        String reason = tradeReason(selected, item, quantity, payout);

        detailItem(graphics, item, dy);
        LegacyGui.text(graphics, font, trim((menu.wanted(offer) ? "\u2605 " : "") + item.getHoverName().getString(), 170),
                x + PANEL_X + 40, dy + 9, INK, false);
        LegacyGui.text(graphics, font, trim(offer.profession(), 170), x + PANEL_X + 40, dy + 20, INK_MUTED, false);
        String have = Tr.s("screen.dynamicvillages.merchant.you_have", "You have %s", owned(item));
        LegacyGui.text(graphics, font, have, x + PANEL_X + PANEL_W - 10 - font.width(have), dy + 9,
                owned(item) >= quantity ? INK_MUTED : BAD, false);

        R toggle = quantityToggle();
        segmented(graphics, toggle, Integer.toString(item.getMaxStackSize() / 2), Integer.toString(item.getMaxStackSize()),
                half, mouseX, mouseY);
        R pay = payoutArea();
        LegacyGui.text(graphics, font, "\u2192", pay.x() - 22, pay.y() + 6, INK_MUTED, false);
        graphics.fakeItem(new ItemStack(Items.EMERALD), pay.x(), pay.y() + 2);
        String payoutLabel = Integer.toString(payout);
        LegacyGui.text(graphics, font, payoutLabel, pay.x() + 19, pay.y() + 6, priceColour, false);
        if (saves > 0)
            LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.saved_suffix", "+ %s saved",
                    MerchantPricing.formatChange(saves)), pay.x() + 23 + font.width(payoutLabel), pay.y() + 6, INK_MUTED, false);
        if (pay.has(mouseX, mouseY)) {
            tip = price < base ? Tr.s("screen.dynamicvillages.merchant.price_down",
                            "Price is down because you sold a lot of this lately.")
                    : price > base ? Tr.s("screen.dynamicvillages.merchant.price_up",
                            "Price is up because the merchant wants variety.")
                    : base == 100 ? Tr.s("screen.dynamicvillages.merchant.price_one",
                            "Pays %s emerald for a full stack.", MerchantPricing.format(base))
                    : Tr.s("screen.dynamicvillages.merchant.price", "Pays %s emeralds for a full stack.",
                            MerchantPricing.format(base));
            if (saves > 0)
                tip += " " + Tr.s("screen.dynamicvillages.merchant.change_saved_tip",
                        "The %s emerald is saved for you and added to your next sale here.",
                        MerchantPricing.formatChange(saves));
        }
        R sell = actionButton();
        primaryButton(graphics, sell, Tr.s("screen.dynamicvillages.merchant.sell", "SELL GOODS"), reason.isEmpty(), mouseX, mouseY);
        if (toggle.has(mouseX, mouseY))
            tip = Tr.s("screen.dynamicvillages.merchant.choose_amount", "Choose %1$s or %2$s items",
                    item.getMaxStackSize() / 2, item.getMaxStackSize());
        if (sell.has(mouseX, mouseY))
            tip = !reason.isEmpty() ? reason
                    : lastAttempt == selected && !menu.status().isEmpty() ? menu.status()
                    : saves > 0
                    ? (payout == 1
                            ? Tr.s("screen.dynamicvillages.merchant.sell_for_one_save",
                                    "Sell %1$s for 1 emerald and save %2$s", quantity, MerchantPricing.formatChange(saves))
                            : Tr.s("screen.dynamicvillages.merchant.sell_for_save",
                                    "Sell %1$s for %2$s emeralds and save %3$s", quantity, payout,
                                    MerchantPricing.formatChange(saves)))
                    : payout == 1
                    ? Tr.s("screen.dynamicvillages.merchant.sell_for_one", "Sell %s for 1 emerald", quantity)
                    : Tr.s("screen.dynamicvillages.merchant.sell_for", "Sell %1$s for %2$s emeralds", quantity, payout);
    }

    // ---------------------------------------------------------------- his own wares (project 2 R7)

    private void renderSale(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = leftPos, dy = topPos + DETAIL_Y;
        int count = menu.wareCount();
        if (count == 0) {
            centred(graphics, Tr.s("screen.dynamicvillages.merchant.nothing_for_sale", "He has nothing for sale."),
                    topPos + PANEL_Y + PANEL_H / 2 - 4, INK_MUTED);
            return;
        }
        saleSelected = Math.min(saleSelected, count - 1);
        for (int i = 0; i < count; i++) {
            R r = tile(i, count);
            boolean hovered = r.has(mouseX, mouseY);
            boolean soldOut = menu.wareLeft(i) <= 0;
            boolean rare = menu.wareRare(i);
            ItemStack lot = menu.wareLot(i);
            card(graphics, r, lot, saleSelected == i, hovered, soldOut, rare && !soldOut ? RARE_GOLD : 0);
            if (soldOut) cardPrice(graphics, r, null, BAD);
            else cardPrice(graphics, r, Integer.toString(menu.warePrice(i)), INK);
            if (hovered) tip = soldOut
                    ? Tr.s("screen.dynamicvillages.merchant.sold_out_tip", "%s: sold out.", lot.getHoverName().getString())
                    : Tr.s("screen.dynamicvillages.merchant.ware_tip", "%1$s: %2$s left", lot.getHoverName().getString(),
                            menu.wareLeft(i))
                    + (rare ? " " + Tr.s("screen.dynamicvillages.merchant.rare_tip", "Rare find: he only has this today.") : "");
        }
        ItemStack lot = menu.wareLot(saleSelected);
        int price = menu.warePrice(saleSelected);
        int left = menu.wareLeft(saleSelected);
        detailItem(graphics, lot, dy);
        String name = lot.getHoverName().getString() + (lot.getCount() > 1 ? " x" + lot.getCount() : "");
        LegacyGui.text(graphics, font, trim(name, 200), x + PANEL_X + 40, dy + 9, INK, false);
        if (menu.wareRare(saleSelected))
            LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.rare_label", "\u2605 Rare find today"),
                    x + PANEL_X + 40, dy + 20, LOT_GOLD, false);
        String leftLabel = left > 0 ? Tr.s("screen.dynamicvillages.merchant.left", "%s left", left)
                : Tr.s("screen.dynamicvillages.merchant.sold_out", "Sold out");
        LegacyGui.text(graphics, font, leftLabel, x + PANEL_X + PANEL_W - 10 - font.width(leftLabel), dy + 9,
                left > 0 ? INK_MUTED : BAD, false);
        R pay = payoutArea();
        graphics.fakeItem(new ItemStack(Items.EMERALD), pay.x(), pay.y() + 2);
        LegacyGui.text(graphics, font, Integer.toString(price), pay.x() + 19, pay.y() + 6,
                !minecraft.player.getAbilities().instabuild && emeralds() < price ? BAD : INK, false);
        String reason = buyReason(saleSelected);
        R buy = actionButton();
        primaryButton(graphics, buy, Tr.s("screen.dynamicvillages.merchant.buy", "BUY"), reason.isEmpty(), mouseX, mouseY);
        if (buy.has(mouseX, mouseY))
            tip = !reason.isEmpty() ? reason
                    : buyTried && !menu.buyStatus().isEmpty() ? menu.buyStatus()
                    : price == 1 ? Tr.s("screen.dynamicvillages.merchant.buy_for_one", "Buy %s for 1 emerald", name)
                    : Tr.s("screen.dynamicvillages.merchant.buy_for", "Buy %1$s for %2$s emeralds", name, price);
        if (buyTried && !menu.buyStatus().isEmpty())
            LegacyGui.text(graphics, font, trim(menu.buyStatus(), 100), x + PANEL_X + 10, dy + 40,
                    menu.buySuccess() ? GOOD : BAD, false);
    }

    // ---------------------------------------------------------------- the Large's coin flip and auction

    private String gamesTabLabel() {
        return menu.auction() != null ? Tr.s("screen.dynamicvillages.merchant.tab_auction", "Auction")
                : Tr.s("screen.dynamicvillages.merchant.tab_coin", "Coin flip");
    }

    /** Notes when the coin goes up and comes down, for the spin and the landing. */
    private void noteCoin() {
        int now = menu.coinStatus();
        if (now == seenCoin) return;
        if (now == 1) airSince = Util.getMillis();
        if (now == 2 || now == 3) landedAt = Util.getMillis();
        seenCoin = now;
    }

    private void renderGames(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int px = leftPos + PANEL_X, py = topPos + PANEL_Y;
        // ---- the coin, on the left
        LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.coin.title", "Coin flip"), px + 8, py + 6, INK, false);
        LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.merchant.coin.rule", "Bet 1, call it, win 2."), COIN_W - 16),
                px + 8, py + 17, INK_MUTED, false);
        graphics.fill(px + COIN_W, py + 6, px + COIN_W + 1, py + PANEL_H - 6, PARCHMENT_SHADE);      // the fold between

        int status = menu.coinStatus();
        float cx = px + COIN_W / 2F, cy = py + 48;
        long now = Util.getMillis();
        if (status == 1) {
            float t = (now - airSince) / 1000F;
            float lift = Math.abs(Mth.sin(t * 4.2F)) * 12F;
            float spin = Mth.cos(t * 15F);
            shadow(graphics, cx, cy + 19, 1F - lift / 20F);
            drawCoin(graphics, cx, cy - lift, spin, 1F, spin >= 0, false);
        } else {
            boolean won = status == 2;
            boolean heads = status == 2 || status == 3 ? (lastCall < 0 ? won : (won == (lastCall == 1))) : true;
            float k = status == 2 || status == 3 ? Math.min(1F, (now - landedAt) / 260F) : 1F;
            float pop = 1F + 0.22F * (1F - k) * (1F - k);
            if (status == 2 || status == 3)
                drawDisc(graphics, cx, cy, 1.45F, (won ? 0x5541C85A : 0x55D04A3C));
            shadow(graphics, cx, cy + 19, 1F);
            drawCoin(graphics, cx, cy, 1F, pop, heads, false);
        }
        String said = switch (status) {
            case 1 -> Tr.s("screen.dynamicvillages.merchant.coin.air", "The coin spins in the air...");
            case 2 -> Tr.s("screen.dynamicvillages.merchant.coin.won", "You won! 2 emeralds.");
            case 3 -> Tr.s("screen.dynamicvillages.merchant.coin.lost", "You lost. He grins.");
            case 4 -> menu.coinText();
            default -> "";
        };
        if (!said.isEmpty()) {
            said = trim(said, COIN_W - 10);
            LegacyGui.text(graphics, font, said, (int) cx - font.width(said) / 2, py + 72,
                    status == 2 ? GOOD : status >= 3 ? BAD : INK, false);
        }
        String coinWhy = coinReason();
        R heads = headsButton(), tails = tailsButton();
        coinButton(graphics, heads, Tr.s("screen.dynamicvillages.merchant.coin.heads", "Heads"), true, coinWhy.isEmpty(), mouseX, mouseY);
        coinButton(graphics, tails, Tr.s("screen.dynamicvillages.merchant.coin.tails", "Tails"), false, coinWhy.isEmpty(), mouseX, mouseY);
        if (!coinWhy.isEmpty() && (heads.has(mouseX, mouseY) || tails.has(mouseX, mouseY))) tip = coinWhy;
        R pips = flipPips();
        for (int i = 0; i < FLIPS; i++)
            drawCoin(graphics, pips.x() + 5 + i * 11, pips.y() + 5, 1F, 0.3F, true, i >= menu.flipsLeft());
        if (pips.has(mouseX, mouseY))
            tip = Tr.s("screen.dynamicvillages.merchant.coin.left", "Flips left this visit: %s", menu.flipsLeft());

        // ---- the auction, on the right; its bid controls in the detail panel
        int ax = leftPos + AUC_X, dy = topPos + DETAIL_Y;
        var auc = menu.auction();
        if (auc == null) {
            String none = Tr.s("screen.dynamicvillages.merchant.auction.none", "No auction this visit.");
            LegacyGui.text(graphics, font, none, ax + (AUC_W - font.width(none)) / 2, py + PANEL_H / 2 - 4, INK_MUTED, false);
            // wrapped, centred in the panel (12-21: one trimmed line ran past it at large GUI scales)
            var lines = font.split(Component.literal(Tr.s("screen.dynamicvillages.merchant.coin.hint",
                    "Call heads or tails. If the coin lands your way, he pays you 2 emeralds.")), PANEL_W - 24);
            int ly = dy + (DETAIL_H - lines.size() * 11 + 2) / 2;
            for (var line : lines) {
                LegacyGui.text(graphics, font, line, px + (PANEL_W - font.width(line)) / 2, ly, INK_MUTED, false);
                ly += 11;
            }
            return;
        }
        LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.tab_auction", "Auction"), ax + 6, py + 6, INK, false);
        ItemStack lot = lotStack(auc.lotId());
        R lotSlot = new R(ax + 6, py + 18, 36, 36);
        graphics.fill(lotSlot.x() - 1, lotSlot.y() - 1, lotSlot.x() + lotSlot.w() + 1, lotSlot.y() + lotSlot.h() + 1, RARE_GOLD);
        slot(graphics, lotSlot, SLOT_FILL);
        // PORT-CHECK: the lot is the game's 16 px item picture drawn twice as big here; look whether it is still sharp.
        smallItem(graphics, lot, lotSlot.x() + 2, lotSlot.y() + 2, 2F);
        if (lotSlot.has(mouseX, mouseY))
            tip = String.join("\n", getTooltipFromItem(minecraft, lot).stream().map(Component::getString).toList());
        int textX = ax + 48, textW = AUC_W - 54;
        LegacyGui.text(graphics, font, trim(lot.getHoverName().getString(), textW), textX, py + 19, LOT_GOLD, false);
        var top = auc.top();
        boolean mine = top != null && top.player().equals(minecraft.player.getUUID().toString());
        String topLine = top == null ? Tr.s("screen.dynamicvillages.merchant.auction.no_bids", "No bids yet. Opens at %s.", auc.minNext())
                : mine ? Tr.s("screen.dynamicvillages.merchant.auction.yours", "You hold the top bid: %s", top.amount())
                : Tr.s("screen.dynamicvillages.merchant.auction.top", "Top: %1$s by %2$s", top.amount(), top.name());
        LegacyGui.text(graphics, font, trim(topLine, textW), textX, py + 31, mine ? GOOD : INK, false);
        // auc.left(): ticks until bidding closes; the same words as the notice board
        String time = auc.closed() ? closedText(auc) : com.alex.test.client.MerchantAuctionBoard.timeText(auc.left());
        boolean late = auc.closed() || auc.left() < com.alex.test.entity.merchant.MerchantAuction.LAST_HOUR;
        LegacyGui.text(graphics, font, trim(time, textW), textX, py + 43, late ? BAD : INK_MUTED, false);
        if (auc.lastBids().size() > 1) {
            graphics.fill(ax + 6, py + 60, ax + AUC_W - 6, py + 61, PARCHMENT_SHADE);
            LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.auction.earlier", "Earlier bids"), ax + 6, py + 65, INK_MUTED, false);
            int line = 0;
            for (int i = auc.lastBids().size() - 2; i >= 0 && line < 4; i--, line++) {      // earlier bids, newest first
                var b = auc.lastBids().get(i);
                int ly = py + 77 + line * 11;
                smallItem(graphics, new ItemStack(Items.EMERALD), ax + 6, ly, 0.5F);
                LegacyGui.text(graphics, font, trim(b.amount() + "  " + b.name(), AUC_W - 24), ax + 17, ly, INK_MUTED, false);
            }
        }

        if (bidAmount < auc.minNext()) bidAmount = auc.minNext();
        int lx = leftPos + PANEL_X + 10;
        LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.merchant.auction.your_bid", "Your bid"), lx, dy + 8, INK_MUTED, false);
        R box = new R(lx - 2, dy + 19, 80, 20);
        sunken(graphics, box);
        graphics.fakeItem(new ItemStack(Items.EMERALD), box.x() + 2, box.y() + 2);
        LegacyGui.text(graphics, font, Integer.toString(bidAmount), box.x() + 22, box.y() + 6, INK, false);
        String[] steps = {"+1", "+5", "+10%", Tr.s("screen.dynamicvillages.merchant.auction.lowest", "Lowest")};
        for (int i = 0; i < steps.length; i++) smallButton(graphics, bidStep(i), steps[i], !auc.closed(), mouseX, mouseY);
        String why = bidReason(auc);
        R bid = actionButton();
        primaryButton(graphics, bid, Tr.s("screen.dynamicvillages.merchant.auction.bid", "BID"), why.isEmpty(), mouseX, mouseY);
        if (bid.has(mouseX, mouseY))
            tip = !why.isEmpty() ? why : Tr.s("screen.dynamicvillages.merchant.auction.bid_tip",
                    "Bid %s emeralds. They are held, and handed straight back if someone bids more.", bidAmount);
        String said2 = menu.coinStatus() == 4 ? "" : menu.coinText();
        if (!said2.isEmpty()) LegacyGui.text(graphics, font, trim(said2, 220), lx, dy + 46, BAD, false);
    }

    /** The coin, {@code spin} its width (1 face on, 0 edge on), {@code scale} 1 = 32 px; {@code faded}: a used flip. */
    private void drawCoin(GuiGraphicsExtractor graphics, float cx, float cy, float spin, float scale, boolean heads, boolean faded) {
        float width = Math.max(0.12F, Math.abs(spin));
        int[] pixels = heads ? HEADS_PIXELS : TAILS_PIXELS;
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().scale(2F * scale * width, 2F * scale);
        for (int i = 0; i < 256; i++) {
            int c = pixels[i];
            if (c == 0) continue;
            if (faded) c = 0x50000000 | (c & 0x00FFFFFF);
            int px = i % 16 - 8, py = i / 16 - 8;
            graphics.fill(px, py, px + 1, py + 1, c);
        }
        graphics.pose().popMatrix();
    }

    /** A soft round glow behind the landed coin. */
    private void drawDisc(GuiGraphicsExtractor graphics, float cx, float cy, float scale, int colour) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().scale(2F * scale, 2F * scale);
        for (int i = 0; i < 256; i++) {
            if (HEADS_PIXELS[i] == 0) continue;
            int px = i % 16 - 8, py = i / 16 - 8;
            graphics.fill(px, py, px + 1, py + 1, colour);
        }
        graphics.pose().popMatrix();
    }

    /** The coin's shadow on the counter, smaller as it rises. */
    private static void shadow(GuiGraphicsExtractor graphics, float cx, float y, float size) {
        int half = Math.round(12 * Mth.clamp(size, 0.35F, 1F));
        graphics.fill((int) cx - half, (int) y, (int) cx + half, (int) y + 2, 0x40000000);
        graphics.fill((int) cx - half + 3, (int) y + 2, (int) cx + half - 3, (int) y + 3, 0x25000000);
    }

    /** Builds a coin face: a gold disc, a raised rim lit at the top left, the 8 x 8 mark in the middle. */
    private static int[] coinPixels(String[] mark) {
        int[] out = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float dx = x - 7.5F, dy = y - 7.5F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                int c;
                if (d > 7.9F) c = 0;
                else if (d > 6.9F) c = COIN_RIM;
                else if (d > 5.9F) c = dx + dy < -2 ? COIN_LIGHT : dx + dy > 2 ? COIN_SHADE : COIN_FACE;
                else c = COIN_FACE;
                if (x >= 4 && x < 12 && y >= 4 && y < 12) {
                    c = switch (mark[y - 4].charAt(x - 4)) {
                        case 'k' -> COIN_MARK;
                        case 'e' -> GEM;
                        case 'E' -> GEM_DARK;
                        case 'w' -> GEM_LIGHT;
                        default -> c;
                    };
                }
                out[y * 16 + x] = c;
            }
        }
        return out;
    }

    private static ItemStack lotStack(String id) {
        return com.alex.test.village.visitors.MerchantGames.lotDisplayStack(id);   // the lot's own name (Pigstep...)
    }

    /** A closed auction: sold, or nobody bid. */
    private static String closedText(com.alex.test.entity.merchant.MerchantAuction.View auc) {
        return auc.top() == null ? Tr.s("screen.dynamicvillages.merchant.auction.closed_none", "No bids. He packed it away.")
                : Tr.s("screen.dynamicvillages.merchant.auction.closed", "Sold. Bidding is over.");
    }

    private String coinReason() {
        if (menu.coinStatus() == 1) return Tr.s("screen.dynamicvillages.merchant.coin.wait", "The coin is still in the air!");
        if (menu.flipsLeft() <= 0) return Tr.s("screen.dynamicvillages.merchant.coin.none_left", "He won't flip again this visit.");
        if (menu.purse() == 0) return Tr.s("screen.dynamicvillages.merchant.coin.broke", "He has no emeralds left to wager.");
        if (!minecraft.player.getAbilities().instabuild && emeralds() < 1)
            return Tr.s("screen.dynamicvillages.merchant.coin.need", "You need an emerald to bet.");
        return "";
    }

    private String bidReason(com.alex.test.entity.merchant.MerchantAuction.View auc) {
        if (auc.closed()) return closedText(auc);
        var top = auc.top();
        if (top != null && top.player().equals(minecraft.player.getUUID().toString()))
            return Tr.s("screen.dynamicvillages.merchant.auction.already", "You already hold the top bid.");
        if (!minecraft.player.getAbilities().instabuild && emeralds() < bidAmount)
            return Tr.s("screen.dynamicvillages.merchant.no_emeralds", "You don't have enough emeralds.");
        return "";
    }

    // ---------------------------------------------------------------- drawing pieces

    /** Warm paper with a dark brown edge, lit at the top left. */
    private static void parchment(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, BROWN_EDGE);
        graphics.fill(x, y, x + w, y + h, PARCHMENT);
        graphics.fill(x, y, x + w, y + 1, PARCHMENT_LIGHT);
        graphics.fill(x, y, x + 1, y + h, PARCHMENT_LIGHT);
        graphics.fill(x, y + h - 1, x + w, y + h, PARCHMENT_SHADE);
        graphics.fill(x + w - 1, y, x + w, y + h, PARCHMENT_SHADE);
    }

    /** A dark see-through pill on the wood. */
    private static void pill(GuiGraphicsExtractor graphics, R r) {
        graphics.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), 0x70000000);
        graphics.fill(r.x(), r.y(), r.x() + r.w(), r.y() + 1, 0x30FFFFFF);
    }

    /** A box set into the paper. */
    private static void sunken(GuiGraphicsExtractor graphics, R r) {
        graphics.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), PARCHMENT_LIGHT);
        graphics.fill(r.x(), r.y(), r.x() + r.w() - 1, r.y() + r.h() - 1, PARCHMENT_SHADE);
        graphics.fill(r.x() + 1, r.y() + 1, r.x() + r.w() - 1, r.y() + r.h() - 1, 0xFFDCCBA4);
    }

    /** A slot pressed into the paper: a soft shadow along the top and left, lit along the bottom and right. */
    private static void slot(GuiGraphicsExtractor graphics, R r, int fill) {
        graphics.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), fill);
        graphics.fill(r.x(), r.y(), r.x() + r.w(), r.y() + 1, SLOT_SHADOW);
        graphics.fill(r.x(), r.y(), r.x() + 1, r.y() + r.h(), SLOT_SHADOW);
        graphics.fill(r.x() + 1, r.y() + r.h() - 1, r.x() + r.w(), r.y() + r.h(), PARCHMENT_LIGHT);
        graphics.fill(r.x() + r.w() - 1, r.y() + 1, r.x() + r.w(), r.y() + r.h(), PARCHMENT_LIGHT);
    }

    /** A 1 px ring round a box. */
    private static void ring(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int colour) {
        graphics.fill(x0, y0, x1, y0 + 1, colour);
        graphics.fill(x0, y1 - 1, x1, y1, colour);
        graphics.fill(x0, y0, x0 + 1, y1, colour);
        graphics.fill(x1 - 1, y0, x1, y1, colour);
    }

    /** One ware: its slot (dark ring and light paper when chosen, {@code corner} star colour or 0), faded when sold out. */
    private void card(GuiGraphicsExtractor graphics, R r, ItemStack item, boolean chosen, boolean hovered, boolean dim, int corner) {
        R s = new R(r.x() + (CARD_W - SLOT) / 2, r.y() + 1, SLOT, SLOT);
        slot(graphics, s, chosen ? SLOT_CHOSEN : hovered && !dim ? SLOT_HOVER : SLOT_FILL);
        if (chosen) ring(graphics, s.x() - 1, s.y() - 1, s.x() + SLOT + 1, s.y() + SLOT + 1, INK);
        else if (corner != 0) ring(graphics, s.x() - 1, s.y() - 1, s.x() + SLOT + 1, s.y() + SLOT + 1, corner);
        graphics.fakeItem(item, s.x() + 3, s.y() + 3);
        graphics.itemDecorations(font, item, s.x() + 3, s.y() + 3);
        // Drawn after the item, so both go over it.
        if (dim) graphics.fill(s.x() + 1, s.y() + 1, s.x() + SLOT - 1, s.y() + SLOT - 1, 0xB0E8D9B5);
        if (corner != 0 && !dim) LegacyGui.text(graphics, font, "\u2605", s.x() + SLOT - 5, s.y() - 3, corner, true);
    }

    /** Under a ware's slot: a small emerald and its price, or "Sold out" when {@code text} is null. */
    private void cardPrice(GuiGraphicsExtractor graphics, R r, String text, int colour) {
        int y = r.y() + SLOT + 5;
        if (text == null) {
            String sold = trim(Tr.s("screen.dynamicvillages.merchant.sold_out", "Sold out"), CARD_W + 4);
            LegacyGui.text(graphics, font, sold, r.x() + (CARD_W - font.width(sold)) / 2, y, colour, false);
            return;
        }
        int w = 9 + font.width(text);
        int sx = r.x() + (CARD_W - w) / 2;
        smallItem(graphics, new ItemStack(Items.EMERALD), sx, y, 0.5F);
        LegacyGui.text(graphics, font, text, sx + 9, y, colour, false);
    }

    /** The chosen ware in the detail panel, in its own slot. */
    private void detailItem(GuiGraphicsExtractor graphics, ItemStack item, int dy) {
        R s = new R(leftPos + PANEL_X + 10, dy + 8, SLOT, SLOT);
        slot(graphics, s, SLOT_FILL);
        graphics.fakeItem(item, s.x() + 3, s.y() + 3);
        graphics.itemDecorations(font, item, s.x() + 3, s.y() + 3);
    }

    /** Two halves in one sunken box: the chosen half raised. */
    private void segmented(GuiGraphicsExtractor graphics, R r, String left, String right, boolean leftChosen, int mouseX, int mouseY) {
        sunken(graphics, r);
        int mid = r.x() + r.w() / 2;
        R on = leftChosen ? new R(r.x() + 1, r.y() + 1, mid - r.x() - 1, r.h() - 2) : new R(mid, r.y() + 1, r.x() + r.w() - 1 - mid, r.h() - 2);
        graphics.fill(on.x(), on.y(), on.x() + on.w(), on.y() + on.h(), BROWN_EDGE);
        graphics.fill(on.x() + 1, on.y() + 1, on.x() + on.w() - 1, on.y() + on.h() - 1, PARCHMENT_LIGHT);
        if (r.has(mouseX, mouseY)) {
            boolean overLeft = mouseX < mid;
            if (overLeft != leftChosen)
                graphics.fill(overLeft ? r.x() + 1 : mid, r.y() + 1, overLeft ? mid : r.x() + r.w() - 1, r.y() + r.h() - 1, 0x30FFFFFF);
        }
        LegacyGui.text(graphics, font, left, r.x() + r.w() / 4 - font.width(left) / 2, r.y() + 5, leftChosen ? INK : INK_MUTED, false);
        LegacyGui.text(graphics, font, right, r.x() + 3 * r.w() / 4 - font.width(right) / 2, r.y() + 5, leftChosen ? INK_MUTED : INK, false);
    }

    /** A paper button: a brown edge, lit along the top, shaded along the bottom; greyed when it can't be pressed. */
    private void paperButton(GuiGraphicsExtractor graphics, R r, boolean enabled, int mouseX, int mouseY) {
        int x0 = r.x(), y0 = r.y(), x1 = r.x() + r.w(), y1 = r.y() + r.h();
        graphics.fill(x0, y0, x1, y1, enabled ? BROWN_EDGE : PARCHMENT_SHADE);
        graphics.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, !enabled ? BTN_OFF : r.has(mouseX, mouseY) ? BTN_HOVER : BTN);
        if (!enabled) return;
        graphics.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, PARCHMENT_LIGHT);
        graphics.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, BTN_SHADE);
    }

    private void smallButton(GuiGraphicsExtractor graphics, R r, String label, boolean enabled, int mouseX, int mouseY) {
        paperButton(graphics, r, enabled, mouseX, mouseY);
        LegacyGui.text(graphics, font, label, r.x() + (r.w() - font.width(label) + 1) / 2, r.y() + (r.h() - 7) / 2,
                enabled ? INK : INK_OFF, false);
    }

    /** Heads or Tails: a paper button with the coin's face beside the word. */
    private void coinButton(GuiGraphicsExtractor graphics, R r, String label, boolean heads, boolean enabled, int mouseX, int mouseY) {
        paperButton(graphics, r, enabled, mouseX, mouseY);
        int w = 11 + font.width(label);
        int sx = r.x() + (r.w() - w) / 2;
        drawCoin(graphics, sx + 4, r.y() + r.h() / 2F, 1F, 0.28F, heads, !enabled);
        LegacyGui.text(graphics, font, label, sx + 11, r.y() + (r.h() - 7) / 2, enabled ? INK : INK_OFF, false);
    }

    /** Sell, Buy, Bid: the one green button on the screen; a greyed paper button when it can't be pressed. */
    private void primaryButton(GuiGraphicsExtractor graphics, R r, String label, boolean enabled, int mouseX, int mouseY) {
        if (!enabled) {
            smallButton(graphics, r, label, false, mouseX, mouseY);
            return;
        }
        boolean hovered = r.has(mouseX, mouseY);
        int x0 = r.x(), y0 = r.y(), x1 = r.x() + r.w(), y1 = r.y() + r.h();
        graphics.fill(x0, y0, x1, y1, 0xFF1E4D27);
        graphics.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, hovered ? 0xFF46A055 : 0xFF3A8A47);
        graphics.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0xFF6DB878);
        graphics.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0xFF2C6B37);
        LegacyGui.text(graphics, font, label, r.x() + (r.w() - font.width(label) + 1) / 2, r.y() + (r.h() - 7) / 2, 0xFFFFFFFF, true);
    }

    private void centred(GuiGraphicsExtractor graphics, String text, int y, int colour) {
        LegacyGui.text(graphics, font, text, leftPos + PANEL_X + (PANEL_W - font.width(text)) / 2, y, colour, false);
    }

    private void smallItem(GuiGraphicsExtractor graphics, ItemStack item, int x, int y, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.fakeItem(item, 0, 0);
        graphics.pose().popMatrix();
    }

    // ================================================================ clicks

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = LegacyGui.button(event);
        if (button != 0) return super.mouseClicked(event, doubleClick);
        if (tabRect(0).has(mouseX, mouseY)) {
            saleMode = false;
            gamesMode = false;
            return true;
        }
        if (tabRect(1).has(mouseX, mouseY)) {
            saleMode = true;
            gamesMode = false;
            return true;
        }
        if (menu.hasGames() && tabRect(2).has(mouseX, mouseY)) {
            gamesMode = true;
            return true;
        }
        if (gamesMode) return gamesClicked(mouseX, mouseY) || super.mouseClicked(event, doubleClick);
        if (saleMode) return saleClicked(mouseX, mouseY) || super.mouseClicked(event, doubleClick);
        if (pageCount() > 1 && pagePrev().has(mouseX, mouseY)) {
            changePage(-1);
            return true;
        }
        if (pageCount() > 1 && pageNext().has(mouseX, mouseY)) {
            changePage(1);
            return true;
        }
        int first = page * PAGE_SIZE;
        int last = Math.min(first + PAGE_SIZE, menu.offers().size());
        for (int index = first; index < last; index++) {
            if (tile(index - first, last - first).has(mouseX, mouseY)) {
                selected = index;
                lastAttempt = -1;
                return true;
            }
        }
        if (!menu.offers().isEmpty() && quantityToggle().has(mouseX, mouseY)) {
            R t = quantityToggle();
            halfStack = mouseX < t.x() + t.w() / 2;
            lastAttempt = -1;
            return true;
        }
        if (!menu.offers().isEmpty() && actionButton().has(mouseX, mouseY)) {
            MerchantOffer offer = menu.offers().get(selected);
            ItemStack item = new ItemStack(MerchantCatalog.item(offer));
            boolean half = halfStack;
            int quantity = half ? item.getMaxStackSize() / 2 : item.getMaxStackSize();
            int payout = menu.payout(half ? MerchantPricing.lotCents(menu.priceCents(selected)) : menu.priceCents(selected));
            if (tradeReason(selected, item, quantity, payout).isEmpty()) {
                lastAttempt = selected;
                ClientPacketDistributor.sendToServer(new MerchantTradePayloads.Sell(menu.merchantId(), selected, half));
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean gamesClicked(double mouseX, double mouseY) {
        boolean heads = headsButton().has(mouseX, mouseY);
        if (heads || tailsButton().has(mouseX, mouseY)) {
            if (coinReason().isEmpty()) {
                lastCall = heads ? 1 : 0;
                ClientPacketDistributor.sendToServer(new com.alex.test.network.MerchantGamePayloads.Act(
                        menu.merchantId(), com.alex.test.network.MerchantGamePayloads.COIN, lastCall));
            }
            return true;
        }
        var auc = menu.auction();
        if (auc == null || auc.closed()) return false;
        for (int i = 0; i < 4; i++) {
            if (!bidStep(i).has(mouseX, mouseY)) continue;
            bidAmount = switch (i) {
                case 0 -> bidAmount + 1;
                case 1 -> bidAmount + 5;
                case 2 -> bidAmount + Math.max(1, (bidAmount + 9) / 10);
                default -> auc.minNext();
            };
            bidAmount = Math.min(bidAmount, 9999);
            return true;
        }
        if (actionButton().has(mouseX, mouseY)) {
            if (bidReason(auc).isEmpty()) ClientPacketDistributor.sendToServer(new com.alex.test.network.MerchantGamePayloads.Act(
                    menu.merchantId(), com.alex.test.network.MerchantGamePayloads.BID, bidAmount));
            return true;
        }
        return false;
    }

    private boolean saleClicked(double mouseX, double mouseY) {
        int count = menu.wareCount();
        for (int i = 0; i < count; i++) {
            if (tile(i, count).has(mouseX, mouseY)) {
                saleSelected = i;
                buyTried = false;
                return true;
            }
        }
        if (count > 0 && actionButton().has(mouseX, mouseY)) {
            if (buyReason(saleSelected).isEmpty()) {
                buyTried = true;
                ClientPacketDistributor.sendToServer(new MerchantTradePayloads.Buy(menu.merchantId(), saleSelected));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!saleMode && !gamesMode && grid().has(mouseX, mouseY)) {
            if (scrollY > 0) changePage(-1);
            if (scrollY < 0) changePage(1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void changePage(int delta) {
        int next = Math.max(0, Math.min(pageCount() - 1, page + delta));
        if (next == page) return;
        page = next;
        selected = Math.min(menu.offers().size() - 1, page * PAGE_SIZE);
        lastAttempt = -1;
    }

    // ================================================================ rules (the server checks again)

    /** Why ware {@code i} cannot be bought now, or "". */
    private String buyReason(int i) {
        if (menu.wareLeft(i) <= 0) return Tr.s("screen.dynamicvillages.merchant.sold_out_reason", "He has sold all of these.");
        if (!minecraft.player.getAbilities().instabuild && emeralds() < menu.warePrice(i))
            return Tr.s("screen.dynamicvillages.merchant.no_emeralds", "You don't have enough emeralds.");
        return "";
    }

    private String tradeReason(int index, ItemStack wanted, int quantity, int payout) {
        if (owned(wanted) < quantity) return Tr.s("screen.dynamicvillages.merchant.not_enough_goods",
                "Not enough goods with this village's ID.");
        if (menu.purse() == 0 || (menu.purse() > 0 && payout > menu.purse()))
            return menu.purse() == 0 ? Tr.s("screen.dynamicvillages.merchant.purse_empty",
                    "The merchant is out of emeralds for today.")
                    : Tr.s("screen.dynamicvillages.merchant.purse_short",
                    "The merchant doesn't have enough emeralds left for this.");
        return "";
    }

    private int emeralds() {
        return minecraft.player.getInventory().countItem(Items.EMERALD);
    }

    private int owned(ItemStack wanted) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = minecraft.player.getInventory().getItem(i);
            if (stack.is(wanted.getItem())
                    && menu.owner().equals(com.alex.test.village.tokens.VillageTokenBinding.read(stack)))
                total += stack.getCount();
        }
        return total;
    }

    private String trim(String value, int width) {
        return font.width(value) <= width ? value : font.plainSubstrByWidth(value, width - 6) + "...";
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {}
}
