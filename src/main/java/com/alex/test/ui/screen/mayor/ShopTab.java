package com.alex.test.ui.screen.mayor;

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
import java.util.List;
import java.util.Map;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Shop tab: Buildings | Professions | Traversal on top with the emerald balance at the right end, and
 * two columns of tokens to buy. Traversal has nothing to sell yet. Only this village's emeralds pay
 * ({@link MayorShop#villageEmeralds}).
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

    /** "Sure?" on a waiting job waits this long for the second click. */
    private static final long SURE_MS = 5000L;
    /** The waiting job whose Open button was clicked once. */
    private String sure = "";
    private long sureUntil;

    private Section section = Section.BUILDINGS;
    /**
     * Where each token sits in the list, by item id, from when it was first shown. Buying a token raises its price,
     * which re-sorted the list under the cursor, so a quick second click bought the token that had moved into its
     * place. The order is kept until the Mayor's window is closed (this tab is made fresh each time it opens).
     */
    private final Map<String, Integer> shownOrder = new HashMap<>();


    /** The cards. */
    final CardList list = new CardList(COLUMNS, ROW_STEP) {
        @Override public boolean shown() { return screen.tab() == MayorStatsScreen.Tab.SHOP; }
        @Override Box area() { return belowBox(barBox()); }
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
            if (offer.profession() == profession) filtered.add(offer);
        }
        // What is for sale first, then the jobs that still wait. Cheapest first, by the price shown; equal prices keep the catalogue's order (sort is stable).
        filtered.sort(Comparator.comparing(TradeOfferEntry::waits).thenComparingInt(ShopTab::asked));
        // ...as it was when the window opened: a token keeps its place while prices change. One shown for the first
        // time (a Captain row coming back) goes after the others.
        for (TradeOfferEntry offer : filtered) shownOrder.putIfAbsent(offer.itemId(), shownOrder.size());
        filtered.sort(Comparator.comparingInt(offer -> shownOrder.get(offer.itemId())));
        return filtered;
    }

    /** What its button costs: the token, or opening the job. */
    private static int asked(TradeOfferEntry offer) {
        return offer.waits() ? offer.opensFor() : offer.price();
    }

    private boolean asksSure(TradeOfferEntry offer) {
        return sure.equals(offer.itemId()) && net.minecraft.Util.getMillis() < sureUntil;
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
        int hoveredCard = list.at(mouseX, mouseY);
        String hoveredDescription = hoveredCard < 0 ? null : description(entries.get(hoveredCard));

        if (hoveredDescription != null) {
            // Wrapped: the building cards say how to build, and one line ran off the screen.
            List<net.minecraft.util.FormattedCharSequence> lines =
                    new ArrayList<>(font.split(Component.literal(hoveredDescription), SHOP_TOOLTIP_W));
            TradeOfferEntry offer = entries.get(hoveredCard);
            if (offer.waits()) {
                lines.addAll(font.split(Tr.c("screen.dynamicvillages.mayor.shop.waits.tip",
                        "Nobody here knows this job yet. Invite somebody on the Village Board, or pay the Mayor %s emeralds once and the token is for sale right away.",
                        offer.opensFor()).withStyle(ChatFormatting.GOLD), SHOP_TOOLTIP_W));
            }
            if (menu.byBook()) {
                lines.addAll(font.split(Tr.c("screen.dynamicvillages.mayor.shop.by_book",
                        "Visit the Mayor to buy.").withStyle(ChatFormatting.GOLD), SHOP_TOOLTIP_W));
            }
            graphics.renderTooltip(font, lines, mouseX, mouseY);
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
        boolean affordable = held >= asked(offer);
        // By book the shop is to look at: you buy from the Mayor in person.
        boolean buyable = affordable && !menu.byBook();
        boolean hovered = inside(mouseX, mouseY, card);
        graphics.fill(card.x(), card.y(), card.right(), card.bottom(), hovered ? ROW_HOVER : ROW);
        if (hovered && buyable) graphics.fill(card.x(), card.y(), card.x() + 2, card.bottom(), ACCENT);
        graphics.renderFakeItem(icon(offer.itemId()), card.x() + 5, card.y() + (card.h() - 16) / 2);

        Box buy = buyButton(card);
        int textY = twoLinesY(card, 11);
        graphics.drawString(font, trim(offer.displayName(), buy.x() - card.x() - 26 - 5), card.x() + 26, textY,
                offer.waits() ? MUTED : TEXT, false);
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), card.x() + 24, textY + 7);
        graphics.drawString(font, Integer.toString(asked(offer)), card.x() + 41, textY + 11, affordable ? GOLD : MUTED, false);
        int have = carried(offer);
        if (have > 0 || offer.waits()) {
            int haveX = card.x() + 41 + font.width(Integer.toString(asked(offer))) + 8;
            String beside = have > 0 ? Tr.s("screen.dynamicvillages.mayor.shop.carried", "%s in your bag", have)
                    : Tr.s("screen.dynamicvillages.mayor.shop.waits", "to open it");
            graphics.drawString(font, trim(beside, buy.x() - 5 - haveX), haveX, textY + 11, DIM, false);
        }

        boolean buyHover = buyable && inside(mouseX, mouseY, buy);
        graphics.fill(buy.x(), buy.y(), buy.right(), buy.bottom(), !buyable ? 0xFF242824 : buyHover ? 0xFF4E6F53 : 0xFF3B4E3E);
        boolean asking = offer.waits() && asksSure(offer);
        if (asking) graphics.renderOutline(buy.x(), buy.y(), buy.w(), buy.h(), GOLD);
        String label = asking ? Tr.s("screen.dynamicvillages.mayor.shop.sure", "Sure?")
                : offer.waits() ? Tr.s("screen.dynamicvillages.mayor.shop.open", "Open")
                : Tr.s("screen.dynamicvillages.mayor.buy", "Buy");
        label = trim(label, buy.w() - 4);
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
        return clickCards(mouseX, mouseY);
    }

    /** Buy buttons; the rest of the list swallows the click. */
    private boolean clickCards(double mouseX, double mouseY) {
        if (!inside(mouseX, mouseY, list.frame())) return false;
        int hit = list.at(mouseX, mouseY);
        if (hit >= 0 && inside(mouseX, mouseY, buyButton(list.card(hit)))) {
            TradeOfferEntry offer = offers().get(hit);
            if (menu.byBook() || emeralds() < asked(offer)) return true;
            if (offer.waits() && !asksSure(offer)) {
                sure = offer.itemId();
                sureUntil = net.minecraft.Util.getMillis() + SURE_MS;
            } else {
                sure = "";
                PacketDistributor.sendToServer(new MayorTradePayloads.Buy(menu.mayorId(), offer.itemId(), offer.waits()));
            }
        }
        return true;
    }
}
