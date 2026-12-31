package com.alex.test.ui.screen.mayor;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.MayorTradePayloads;
import com.alex.test.town.MayorShop;
import com.alex.test.town.ShopTokenDescriptions;
import com.alex.test.town.TradeOfferEntry;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Shop tab: Buildings | Professions | Traversal on top with the emerald balance at the right end, and
 * two columns of tokens to buy. Traversal has nothing to sell yet. Only this village's emeralds pay
 * ({@link MayorShop#villageEmeralds}). Tokens that come with somebody on the Village Board (village/letters) are not
 * listed, only counted in the strip at the bottom.
 */
final class ShopTab extends MayorPart {

    /** The section buttons, in their order from the left. */
    enum Section { BUILDINGS, PROFESSIONS, TRAVERSAL }

    /** A token's card and the gap under it, at the least. */
    private static final int ROW_STEP = 30;
    /** A shop card's hover text wraps at this width. */
    private static final int SHOP_TOOLTIP_W = 200;
    /** The balance at the right end of the buttons: a sixth of the row or so, but room for four figures. */
    private static final int BALANCE_MIN_W = 54;
    private static final int SHOP_BUY_W = 44;
    private static final int SHOP_BUY_H = 16;

    /** The line under the cards that says how many tokens are still to come. */
    private static final int STRIP_H = 20;
    private static final int NEW_ROW = 0xFF2B3228;

    private Section section = Section.BUILDINGS;
    /**
     * Where each token sits in the list, by item id, from when it was first shown. Buying a token raises its price,
     * which re-sorted the list under the cursor, so a quick second click bought the token that had moved into its
     * place. The order is kept until the Mayor's window is closed (this tab is made fresh each time it opens).
     */
    private final Map<String, Integer> shownOrder = new HashMap<>();
    /** What was new when this window first showed it: marked until the window closes, though the server is told at once. */
    private final Set<String> fresh = new HashSet<>();
    /** The server's list whose new buildings it was already told are seen. */
    private List<TradeOfferEntry> seenIn;

    /** The cards. */
    final CardList list = new CardList(COLUMNS, ROW_STEP) {
        @Override public boolean shown() { return screen.tab() == MayorStatsScreen.Tab.SHOP; }
        @Override Box area() {
            Box all = belowBox(barBox());
            return waiting() == 0 ? all : new Box(all.x(), all.y(), all.w(), all.h() - STRIP_H - blockGap());
        }
        @Override int size() { return offers().size(); }
    };

    ShopTab(MayorStatsScreen screen) {
        super(screen);
    }

    /** The emeralds this player can spend here, at the right end of the buttons. */
    private Box balanceBox() {
        Box bar = barBox();
        int w = Math.max(BALANCE_MIN_W, bar.w() * 5 / 32);
        return new Box(bar.right() - w, bar.y(), w, bar.h());
    }

    /** The section buttons share the rest of the row equally. */
    private Box sectionButton(Section target) {
        Box bar = barBox();
        Box rest = new Box(bar.x(), bar.y(), bar.w() - balanceBox().w() - blockGap(), bar.h());
        return layout().share(rest, target.ordinal(), Section.values().length);
    }

    private static Box buyButton(Box card) {
        return new Box(card.right() - SHOP_BUY_W - 5, card.y() + (card.h() - SHOP_BUY_H) / 2, SHOP_BUY_W, SHOP_BUY_H);
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    private List<TradeOfferEntry> offers() {
        // Nothing the server sells belongs to Traversal yet.
        if (section == Section.TRAVERSAL) return List.of();
        boolean profession = section == Section.PROFESSIONS;
        List<TradeOfferEntry> filtered = new ArrayList<>();
        for (TradeOfferEntry offer : menu.snapshot().offers()) {
            if (offer.profession() != profession || offer.waits()) continue;
            if (offer.fresh()) fresh.add(offer.itemId());
            filtered.add(offer);
        }
        // What is new first. Then the cheapest, by the price shown; equal prices keep the catalogue's order (sort is stable).
        filtered.sort(Comparator.comparing((TradeOfferEntry offer) -> !fresh.contains(offer.itemId())).thenComparingInt(TradeOfferEntry::price));
        // ...as it was when the window opened: a token keeps its place while prices change. One shown for the first
        // time (a Captain row coming back) goes after the others.
        for (TradeOfferEntry offer : filtered) shownOrder.putIfAbsent(offer.itemId(), shownOrder.size());
        filtered.sort(Comparator.comparingInt(offer -> shownOrder.get(offer.itemId())));
        return filtered;
    }

    /** How many tokens of this section still wait for somebody on the Village Board. */
    private int waiting() {
        if (section == Section.TRAVERSAL) return 0;
        boolean profession = section == Section.PROFESSIONS;
        return (int) menu.snapshot().offers().stream().filter(offer -> offer.waits() && offer.profession() == profession).count();
    }

    private Box stripBox() {
        Box all = belowBox(barBox());
        return new Box(all.x(), all.bottom() - STRIP_H, all.w(), STRIP_H);
    }

    private static String takeLabel() { return Tr.s("screen.dynamicvillages.mayor.shop.take_board", "Take it"); }

    /** The free Village Board, right in the strip: without one nobody writes. */
    private Box takeButton() {
        Box strip = stripBox();
        int w = Math.min(font.width(takeLabel()) + 14, strip.w() / 3);
        return new Box(strip.right() - w - 3, strip.y() + 3, w, STRIP_H - 6);
    }

    private int emeralds() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null
                ? 0 : MayorShop.villageEmeralds(minecraft.player.getInventory(), menu.realmId());
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        int held = emeralds();
        String amount = Integer.toString(held);
        Box balance = balanceBox();
        int amountX = balance.x() + (balance.w() - 20 - font.width(amount)) / 2;
        graphics.fill(balance.x(), balance.y(), balance.right(), balance.bottom(), PANEL_BORDER);
        graphics.fill(balance.x() + 1, balance.y() + 1, balance.right() - 1, balance.bottom() - 1, ROW);
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), amountX, balance.y() + (balance.h() - 16) / 2);
        graphics.drawString(font, amount, amountX + 20, balance.y() + (balance.h() - 8) / 2, GOLD, false);

        boolean icons = true;
        for (Section target : Section.values()) icons &= iconsFit(sectionButton(target).w(), sectionLabel(target));
        for (Section target : Section.values()) {
            drawBarButton(graphics, sectionButton(target), icons ? sectionIcon(target) : null, sectionLabel(target),
                    section == target, mouseX, mouseY);
        }

        List<TradeOfferEntry> entries = offers();
        list.drawFrame(graphics);
        if (entries.isEmpty()) {
            Box frame = list.frame();
            drawEmpty(graphics, frame.x(), frame.y(), frame.w(), frame.h(),
                    Tr.s("screen.dynamicvillages.mayor.shop.traversal_empty", "Nothing to buy here yet."));
        }
        for (int i = list.first(); i < list.end(); i++) {
            renderCard(graphics, entries.get(i), list.card(i), held, mouseX, mouseY);
        }
        list.drawBar(graphics);
        if (section == Section.BUILDINGS && entries.stream().anyMatch(TradeOfferEntry::fresh)) {
            // Seen now. The marks on this window's copy stay, so it is only told once for each list the server sends.
            List<TradeOfferEntry> sent = menu.snapshot().offers();
            if (sent != seenIn) PacketDistributor.sendToServer(new MayorTradePayloads.ShopSeen(menu.mayorId(),
                    entries.stream().filter(TradeOfferEntry::fresh).map(TradeOfferEntry::itemId).toList()));
            seenIn = sent;
        }
        int waiting = waiting();
        if (waiting > 0) drawStrip(graphics, waiting, mouseX, mouseY);
        int hoveredCard = list.at(mouseX, mouseY);
        String hoveredDescription = hoveredCard < 0 ? null : description(entries.get(hoveredCard));

        if (hoveredDescription != null) {
            // Wrapped: the building cards say how to build, and one line ran off the screen.
            List<net.minecraft.util.FormattedCharSequence> lines =
                    new ArrayList<>(font.split(Component.literal(hoveredDescription), SHOP_TOOLTIP_W));
            TradeOfferEntry offer = entries.get(hoveredCard);
            if (!offer.asker().isEmpty()) {
                lines.addAll(font.split(Tr.c("screen.dynamicvillages.mayor.shop.asker.tip",
                        "%s asks for this building on the Village Board.", offer.asker()).withStyle(ChatFormatting.GOLD), SHOP_TOOLTIP_W));
            }
            if (menu.remote()) {
                lines.addAll(font.split(Tr.c("screen.dynamicvillages.mayor.shop.by_book",
                        "Visit the Mayor to buy.").withStyle(ChatFormatting.GOLD), SHOP_TOOLTIP_W));
            }
            graphics.renderTooltip(font, lines, mouseX, mouseY);
        } else if (waiting > 0 && inside(mouseX, mouseY, stripBox())) {
            List<Component> lines = new ArrayList<>(List.of(linesOf(section == Section.PROFESSIONS
                    ? Tr.s("screen.dynamicvillages.mayor.shop.more.jobs.tip",
                    "Each of these jobs comes with somebody.\nInvite them on the Village Board.\nTokens you already have still work.")
                    : Tr.s("screen.dynamicvillages.mayor.shop.more.buildings.tip",
                    "Each of these buildings comes with somebody.\nIt is for sale once they write to you or you invite them.\nTokens you already have still work."))));
            if (section == Section.PROFESSIONS && !menu.allSeen()) {
                lines.addAll(List.of(linesOf(Tr.s("screen.dynamicvillages.mayor.shop.more.far",
                        "Some villagers are far away right now.\nThe jobs they do are for sale once you were near them."), ChatFormatting.GRAY)));
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (inside(mouseX, mouseY, balance)) {
            // Only this village's emeralds pay: say which ones, and how many others are ignored.
            List<Component> lines = new ArrayList<>(List.of(join(
                    new Component[] {Tr.c("screen.dynamicvillages.mayor.balance.spendable", "Emeralds you can spend here: %s", held).withStyle(ChatFormatting.GOLD)},
                    linesOf(Tr.s("screen.dynamicvillages.mayor.balance.desc", "The Mayor only takes emeralds\nwith this village's green name and ID.")),
                    linesOf(Tr.s("screen.dynamicvillages.mayor.balance.earn", "Your village earns them by selling\nto the merchant."), ChatFormatting.GRAY))));
            Minecraft minecraft = Minecraft.getInstance();
            int other = minecraft.player == null
                    ? 0 : MayorShop.countCurrency(minecraft.player.getInventory()) - held;
            if (other > 0) {
                lines.add(Tr.c("screen.dynamicvillages.mayor.balance.other", "You carry %s other emeralds.", other).withStyle(ChatFormatting.RED));
                lines.add(Tr.c("screen.dynamicvillages.mayor.the_mayor_will_not_take_those", "The Mayor will not take those.").withStyle(ChatFormatting.RED));
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void drawStrip(GuiGraphics graphics, int waiting, int mouseX, int mouseY) {
        Box strip = stripBox();
        graphics.fill(strip.x(), strip.y(), strip.right(), strip.bottom(), PANEL_BORDER);
        graphics.fill(strip.x() + 1, strip.y() + 1, strip.right() - 1, strip.bottom() - 1, 0xFF1B1E1B);
        graphics.renderFakeItem(new ItemStack(ModItems.VILLAGE_BOARD.get()), strip.x() + 5, strip.y() + 2);
        boolean free = OverviewTab.boardOffered(menu);
        String line = free ? Tr.s("screen.dynamicvillages.mayor.shop.more.free_board", "People bring %s more. Put up the Village Board.", waiting)
                : menu.boardStands() ? Tr.s("screen.dynamicvillages.mayor.shop.more", "The people on the Village Board bring %s more.", waiting)
                : Tr.s("screen.dynamicvillages.mayor.shop.more.no_board", "People bring %s more. They write once a Village Board stands.", waiting);
        int right = free ? takeButton().x() - 6 : strip.right() - 6;
        BoardPaint.text(graphics, line, strip.x() + 26, strip.y() + 6, right - strip.x() - 26, MUTED);
        if (!free) return;
        Box take = takeButton();
        graphics.fill(take.x(), take.y(), take.right(), take.bottom(), ACCENT);
        graphics.fill(take.x() + 1, take.y() + 1, take.right() - 1, take.bottom() - 1, inside(mouseX, mouseY, take) ? 0xFF4E6F53 : 0xFF3B4E3E);
        String label = trim(takeLabel(), take.w() - 4);
        graphics.drawString(font, label, take.x() + (take.w() - font.width(label)) / 2, take.y() + 3, TEXT, false);
    }

    private static String sectionLabel(Section target) {
        return switch (target) {
            case BUILDINGS -> Tr.s("screen.dynamicvillages.mayor.buildings", "Buildings");
            case PROFESSIONS -> Tr.s("screen.dynamicvillages.mayor.professions_tab", "Professions");
            case TRAVERSAL -> Tr.s("screen.dynamicvillages.mayor.shop.traversal", "Traversal");
        };
    }

    private static Item sectionIcon(Section target) {
        return switch (target) {
            case BUILDINGS -> Items.CHEST;
            case PROFESSIONS -> Items.LECTERN;
            case TRAVERSAL -> Items.MINECART;
        };
    }

    private static String description(TradeOfferEntry offer) {
        // The Charter row (realms) is the shop's only Town Hall row: its hint says what it does, and the Town
        // Hall token's own line ("Registers the village's central Town Hall") would mislead.
        if (offer.itemId().equals(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(com.alex.test.ModItems.TOWN_HALL.get()).toString())) {
            return capitalize(offer.hint()) + ".";
        }
        String description = ShopTokenDescriptions.forItem(offer.itemId());
        if (description.isEmpty()) {
            description = offer.profession() ? Tr.s("screen.dynamicvillages.mayor.shop.assigns", "Assigns this profession.") : Tr.s("screen.dynamicvillages.mayor.shop.registers", "Registers this building type.");
        }
        return offer.hint().isEmpty() ? description
                : description + " " + capitalize(offer.hint()) + ".";
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return "";
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    /** How many of this token the player carries, so nobody buys a second one by mistake. */
    private static int carried(TradeOfferEntry offer) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? 0 : minecraft.player.getInventory().countItem(icon(offer.itemId()).getItem());
    }

    private void renderCard(GuiGraphics graphics, TradeOfferEntry offer, Box card, int held, int mouseX, int mouseY) {
        boolean affordable = held >= offer.price(), isNew = fresh.contains(offer.itemId());
        // By book the shop is to look at: you buy from the Mayor in person.
        boolean buyable = affordable && !menu.remote();
        boolean hovered = inside(mouseX, mouseY, card);
        graphics.fill(card.x(), card.y(), card.right(), card.bottom(), hovered ? ROW_HOVER : isNew ? NEW_ROW : ROW);
        if (isNew) graphics.fill(card.x(), card.y(), card.x() + 2, card.bottom(), GOLD);
        if (hovered && buyable) graphics.fill(card.x(), card.y(), card.x() + 2, card.bottom(), ACCENT);
        graphics.renderFakeItem(icon(offer.itemId()), card.x() + 5, card.y() + (card.h() - 16) / 2);

        Box buy = buyButton(card);
        int textY = twoLinesY(card, 11);
        String tag = Tr.s("screen.dynamicvillages.mayor.shop.new", "New");
        int tagW = isNew ? font.width(tag) + 5 : 0;
        String name = trim(offer.displayName(), buy.x() - card.x() - 26 - 5 - (isNew ? tagW + 5 : 0));
        graphics.drawString(font, name, card.x() + 26, textY, TEXT, false);
        if (isNew) {
            int tagX = card.x() + 26 + font.width(name) + 5;
            graphics.fill(tagX, textY - 1, tagX + tagW, textY + 9, GOLD);
            graphics.drawString(font, tag, tagX + 3, textY, 0xFF202020, false);
        }
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), card.x() + 24, textY + 7);
        graphics.drawString(font, Integer.toString(offer.price()), card.x() + 41, textY + 11, affordable ? GOLD : MUTED, false);
        int have = carried(offer);
        if (have > 0 || !offer.asker().isEmpty()) {
            int haveX = card.x() + 41 + font.width(Integer.toString(offer.price())) + 8;
            String beside = have > 0 ? Tr.s("screen.dynamicvillages.mayor.shop.carried", "%s in your bag", have)
                    : Tr.s("screen.dynamicvillages.mayor.shop.asker", "for %s", offer.asker());
            graphics.drawString(font, trim(beside, buy.x() - 5 - haveX), haveX, textY + 11, DIM, false);
        }

        boolean buyHover = buyable && inside(mouseX, mouseY, buy);
        graphics.fill(buy.x(), buy.y(), buy.right(), buy.bottom(), !buyable ? 0xFF242824 : buyHover ? 0xFF4E6F53 : 0xFF3B4E3E);
        String label = trim(Tr.s("screen.dynamicvillages.mayor.buy", "Buy"), buy.w() - 4);
        graphics.drawString(font, label, buy.x() + (buy.w() - font.width(label)) / 2, buy.y() + 4, buyable ? TEXT : MUTED, false);
    }

    // ---------------------------------------------------------------------
    // Clicks
    // ---------------------------------------------------------------------

    boolean mouseClicked(double mouseX, double mouseY) {
        for (Section target : Section.values()) {
            if (inside(mouseX, mouseY, sectionButton(target))) {
                section = target;
                list.toTop();
                return true;
            }
        }
        if (waiting() > 0 && OverviewTab.boardOffered(menu) && inside(mouseX, mouseY, takeButton())) {
            OverviewTab.takeBoard(menu);
            return true;
        }
        return clickCards(mouseX, mouseY);
    }

    /** Buy buttons; the rest of the list swallows the click. */
    private boolean clickCards(double mouseX, double mouseY) {
        if (!inside(mouseX, mouseY, list.frame())) return false;
        int hit = list.at(mouseX, mouseY);
        if (hit >= 0 && inside(mouseX, mouseY, buyButton(list.card(hit)))) {
            TradeOfferEntry offer = offers().get(hit);
            if (menu.remote() || emeralds() < offer.price()) return true;
            PacketDistributor.sendToServer(new MayorTradePayloads.Buy(menu.mayorId(), offer.itemId()));
        }
        return true;
    }
}
