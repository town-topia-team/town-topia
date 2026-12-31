package com.alex.test.village.visitors;

import com.alex.test.Tr;
import com.alex.test.entity.merchant.MerchantAuction;
import com.alex.test.entity.merchant.MerchantClipLengths;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.network.MerchantGamePayloads;
import com.alex.test.ui.MerchantMenu;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Large Merchant's games, one per merchant, saved on him: the coin flip
 * (docs/features/visitors/2026-12-19-merchant-coin-flip-pets.plan.md A) and the auction
 * (docs/features/visitors/2026-12-19-merchant-auction.plan.md). The server decides every flip and checks every bid;
 * players' bid emeralds are held in {@link AuctionEscrow} (with the world, not only on him) and paid back the moment
 * they are outbid ({@link MerchantParcels} when away).
 */
public final class MerchantGames {

    /** A flip: bet 1 emerald, win 2 back. */
    public static final int BET = 1, WIN_BACK = 2;
    /** Flips a visit, all players together (5 until 12-21; user: "it should be one each visit"). */
    public static final int FLIPS_A_VISIT = 1;
    /** Ticks from the flick to the coin on the back of his hand (his clip's catch). */
    public static final int COIN_LANDS = 36;
    /** Players this near (blocks) hear his auction calls. */
    static final double HEAR = 64;
    /** Players this near (blocks, about the whole village) hear that an auction has started. */
    static final double ANNOUNCE = 128;

    private int flipsUsed;
    /** A coin in the air: who called, whether they win, ticks to landing (0: none). */
    private UUID coinPlayer;
    private boolean coinWin;
    private int coinTicks;
    /** The last coin result per player, for their screen: status (2 won, 3 lost) and text. */
    private final Map<UUID, Integer> coinShown = new HashMap<>();

    private MerchantAuction auction;
    private boolean auctionRolled;
    /**
     * This auction in {@link AuctionEscrow}, which holds each player's top bid (players in creative pay nothing, are
     * owed nothing); null when none is held there. Gone from there while his auction is open: it was settled without
     * him (the winner has the lot, or every bid was paid back), so he hands out and pays nothing.
     */
    private UUID auctionId;
    /** Bids saved on him by an older version: moved to {@link AuctionEscrow} on his next tick. */
    private final Map<UUID, Integer> legacyHeld = new HashMap<>();
    /** Players whose top bid was made in creative: nothing was taken, so nothing is collected if they win. */
    private final Set<UUID> freeBids = new HashSet<>();
    /** Calls made: 1 "Going once", 2 "Going twice". */
    private int calls;
    /** Something changed for open screens. */
    private boolean dirty;

    public int flipsLeft() { return Math.max(0, FLIPS_A_VISIT - flipsUsed); }
    public MerchantAuction auction() { return auction; }

    // ---------------------------------------------------------------- the coin flip

    /** A player calls heads (or tails) from his screen. */
    public void flip(ServerPlayer player, VisitorEntity m, boolean heads) {
        String refused = null;
        if (m.kind() != MerchantKind.LARGE) refused = "He doesn't gamble.";
        else if (coinTicks > 0) refused = "The coin is still in the air!";
        else if (flipsLeft() <= 0) refused = "\"That's enough luck for one visit, friend.\"";
        else if (!m.canPay(WIN_BACK - BET)) refused = "He has no emeralds left to wager.";
        else if (!player.getAbilities().instabuild && player.getInventory().countItem(Items.EMERALD) < BET)
            refused = "You need an emerald to bet.";
        if (refused != null) {
            send(player, m, 0, refused, true);
            return;
        }
        if (!player.getAbilities().instabuild) takeEmeralds(player, BET);
        // the bet goes in his purse and the win is set aside now (whatever the coin shows, so the purse gives
        // nothing away): a sale in the 2 seconds the coin flies can never spend the player's winnings
        if (m.purse() >= 0) m.setPurse(m.purse() + BET);
        m.spend(WIN_BACK);
        flipsUsed++;
        dirty = true;
        coinPlayer = player.getUUID();
        boolean landsHeads = m.getRandom().nextBoolean();
        coinWin = landsHeads == heads;
        coinTicks = COIN_LANDS;
        coinShown.remove(player.getUUID());
        String clip = coinWin ? MerchantKind.COIN_LOSE : MerchantKind.COIN_WIN;       // his clip: he loses when you win
        if (m.phase() == StallRoutine.Phase.TRADING && MerchantClipLengths.ticks(MerchantKind.LARGE, clip, -1) > 0) {
            m.playTradeBeat(clip);
            m.stallVisit().holdBeatsFor(MerchantClipLengths.ticks(MerchantKind.LARGE, clip, COIN_LANDS));  // no beat cuts it
            coinTicks = Math.min(COIN_LANDS, MerchantClipLengths.ticks(MerchantKind.LARGE, clip, COIN_LANDS));
        }
        send(player, m, 1, "", false);
    }

    private void landCoin(ServerLevel level, VisitorEntity m) {
        UUID who = coinPlayer;
        coinPlayer = null;
        if (who == null) return;
        dirty = true;
        if (coinWin) MerchantParcels.giveEmeralds(level.getServer(), who, WIN_BACK);   // set aside at the flip
        else if (m.purse() >= 0) m.setPurse(m.purse() + WIN_BACK);                      // he keeps what he set aside
        coinShown.put(who, coinWin ? 2 : 3);
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(who);
        if (p != null) {
            send(p, m, coinWin ? 2 : 3, "", false);
            p.displayClientMessage(coinWin
                    ? Tr.c("chat.dynamicvillages.merchant.coin.won", "You won the flip: 2 emeralds!")
                    : Tr.c("chat.dynamicvillages.merchant.coin.lost", "You lost the flip. He pockets your emerald."), true);
        }
    }

    // ---------------------------------------------------------------- the auction

    /** A player bids {@code amount} emeralds in total. */
    public void bid(ServerPlayer player, VisitorEntity m, int amount) {
        ServerLevel level = player.serverLevel();
        reconcile(level, m);
        String refused = null;
        boolean free = player.getAbilities().instabuild;
        if (auction == null) refused = "He has nothing up for auction.";
        else if (auction.closed() || auction.toClose(level.getGameTime()) <= 0
                || !AuctionEscrow.isOpen(level.getServer(), auctionId)) refused = "Bidding has closed.";
        else if (amount < 1 || amount > MerchantAuction.MAX_BID)                 // a made-up packet: never trust it
            refused = "A bid must be 1 to " + MerchantAuction.MAX_BID + " emeralds.";
        else if (!free && player.getInventory().countItem(Items.EMERALD) < amount) refused = "You don't have that many emeralds.";
        if (refused == null) {
            var out = auction.bid(player.getGameProfile().getName(), player.getUUID().toString(), amount);
            if (!out.taken()) refused = switch (out.reason()) {
                case "already_top" -> "You already hold the top bid.";
                case "too_low" -> "The bid must be at least " + auction.minNext() + ".";
                case "out_of_range" -> "A bid must be 1 to " + MerchantAuction.MAX_BID + " emeralds.";
                default -> "Bidding has closed.";
            };
            else {
                if (!free) {
                    List<ItemStack> paid = takeEmeralds(player, amount);
                    AuctionEscrow.hold(level.getServer(), auctionId, player.getUUID(), amount, paid);
                    freeBids.remove(player.getUUID());
                } else {
                    freeBids.add(player.getUUID());
                }
                payBack(level, out.beaten());
                dirty = true;
                tell(level, m, Tr.c("chat.dynamicvillages.merchant.auction.bid", "%1$s bids %2$s emeralds on the %3$s.",
                        player.getGameProfile().getName(), amount, lotName(auction)));
            }
        }
        send(player, m, 0, refused == null ? "" : refused, false);   // shown under the bid button
    }

    /** The bid {@code beaten} was outbid: its player gets their held emeralds back at once (or as a parcel). */
    private void payBack(ServerLevel level, MerchantAuction.Bid beaten) {
        if (beaten == null || !beaten.byPlayer()) return;
        UUID who;
        try {
            who = UUID.fromString(beaten.player());
        } catch (IllegalArgumentException e) {
            return;
        }
        AuctionEscrow.refund(level.getServer(), auctionId, who);
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(who);
        if (p != null && auction != null)
            p.displayClientMessage(Tr.c("chat.dynamicvillages.merchant.auction.outbid", "Outbid on the %1$s: now %2$s.",
                    lotName(auction), auction.top() == null ? 0 : auction.top().amount()), false);
    }

    /** He arrived at his stall: the Large holds an auction one visit in three. */
    private void maybeStart(ServerLevel level, VisitorEntity m) {
        auctionRolled = true;
        long end = m.getDepartureAtGameTime();
        if (m.kind() != MerchantKind.LARGE || end <= level.getGameTime() + 2400) return;
        if (m.getRandom().nextInt(MerchantAuction.ONE_IN) != 0) return;
        start(level, m, null);
    }

    /** Starts an auction now ({@code lot} null: at random); false when he is not a Large Merchant or will not stay. */
    public boolean start(ServerLevel level, VisitorEntity m, MerchantAuction.Lot lot) {
        long end = m.getDepartureAtGameTime();
        if (m.kind() != MerchantKind.LARGE || end <= level.getGameTime() + MerchantAuction.CLOSE_BEFORE * 2) return false;
        reconcile(level, m);
        if (auction != null && !auction.closed()) end(level, m);
        AuctionEscrow.settle(level.getServer(), auctionId);     // an earlier one's leftovers, if any
        auction = MerchantAuction.start(m.getRandom()::nextInt, lot, level.getGameTime(), end, rivalNames(level, m));
        auctionId = UUID.randomUUID();
        AuctionEscrow.open(level.getServer(), auctionId, m.getUUID(), auction.end(), auction.lot().id());
        freeBids.clear();
        calls = 0;
        dirty = true;
        tell(level, m, Tr.c("chat.dynamicvillages.merchant.auction.start",
                "The Large Merchant is auctioning %s! Bids at his stall until he leaves.", lotName(auction))
                .withStyle(net.minecraft.ChatFormatting.GOLD), ANNOUNCE);
        return true;
    }

    /** The other villages' Mayors bid too. */
    private static List<String> rivalNames(ServerLevel level, VisitorEntity m) {
        List<String> out = new ArrayList<>();
        for (var n : VillageManagerRegistry.get(level.getServer()).villageNames()) {
            if (n.villageId().equals(m.getVillageId())) continue;
            String name = !n.name().isEmpty() ? n.name() : n.generatedName();
            if (!name.isEmpty()) out.add("the Mayor of " + name);
        }
        return out;
    }

    /** "Sold!": the top bid wins; its player gets the lot (a parcel if away). */
    public void end(ServerLevel level, VisitorEntity m) { end(level, m, true); }

    private void end(ServerLevel level, VisitorEntity m, boolean beat) {
        reconcile(level, m);
        if (auction == null || auction.closed()) return;
        MerchantAuction.Bid won = auction.close();
        dirty = true;
        try {
            sold(level, m, won, beat);
        } finally {
            // any other bid still held goes back in the same step: nothing is left for the timer to pay again
            AuctionEscrow.settle(level.getServer(), auctionId);
            auctionId = null;
            freeBids.clear();
        }
    }

    private void sold(ServerLevel level, VisitorEntity m, MerchantAuction.Bid won, boolean beat) {
        if (beat && m.phase() == StallRoutine.Phase.TRADING
                && MerchantClipLengths.ticks(MerchantKind.LARGE, MerchantKind.AUCTION_SOLD, -1) > 0)
            playCall(m, MerchantKind.AUCTION_SOLD);
        if (won == null) {
            tell(level, m, Tr.c("chat.dynamicvillages.merchant.auction.no_bids",
                    "No bids on the %s. He packs it away.", lotName(auction)));
            return;
        }
        UUID who = won.byPlayer() ? UUID.fromString(won.player()) : null;
        // The lot goes only for the whole bid, collected now (his now). Not held any more (a duplicate of him sold it
        // already): no sale here, and anything part-collected goes back.
        if (who != null && !freeBids.contains(who)
                && !AuctionEscrow.takeWinning(level.getServer(), auctionId, who, won.amount())) {
            com.alex.test.DynamicVillages.LOGGER.warn("Auction {} of merchant {}: the winning bid of {} was not held; "
                    + "the lot is not handed out", auctionId, m.getUUID(), won.player());
            return;
        }
        tell(level, m, Tr.c("chat.dynamicvillages.merchant.auction.sold", "Sold! The %1$s goes to %2$s for %3$s emeralds.",
                lotName(auction), won.name(), won.amount()).withStyle(net.minecraft.ChatFormatting.GOLD));
        if (who != null) {
            if (m.purse() >= 0) m.setPurse(m.purse() + won.amount());
            MerchantParcels.give(level.getServer(), who, lotItem(level, auction.lot()));
        }
    }

    /**
     * Gone for good with bids held. Removed at or after bidding closed (his visit finished while nobody was near, so
     * the auction never got its "Sold!"): it ends properly first, the top bidder gets the lot. Removed before that
     * (killed, sent away by a command, a duplicate): nobody wins, everyone gets their bid back.
     */
    public void refundAll(ServerLevel level, VisitorEntity m) {
        reconcile(level, m);
        followDeparture(m);
        if (auction != null && !auction.closed() && auction.toClose(level.getGameTime()) <= 0) end(level, m, false);
        AuctionEscrow.settle(level.getServer(), auctionId);
        auctionId = null;
        if (coinPlayer != null && coinWin) MerchantParcels.giveEmeralds(level.getServer(), coinPlayer, WIN_BACK);
        coinPlayer = null;
        if (auction != null) auction.close();
    }

    /** Setting off home: the auction ends if it has not. */
    public void onSetOff(ServerLevel level, VisitorEntity m) { end(level, m); }

    /** Every server tick. */
    public void tick(ServerLevel level, VisitorEntity m) {
        if (m.tickCount % 20 == 0 || !legacyHeld.isEmpty() || (auctionId == null && auction != null && !auction.closed()))
            reconcile(level, m);
        if (coinTicks > 0 && --coinTicks == 0) landCoin(level, m);
        if (!auctionRolled && m.hasArrivedForTrading()) maybeStart(level, m);
        if (auction != null && !auction.closed()) {
            long now = level.getGameTime();
            followDeparture(m);
            long left = auction.toClose(now);
            if (left <= 0) end(level, m);
            else {
                if (m.tickCount % 20 == 0) {
                    MerchantAuction.Bid before = auction.top();
                    MerchantAuction.Bid b = auction.rivalTurn(m.getRandom()::nextInt, now);
                    if (b != null) {
                        payBack(level, before);
                        dirty = true;
                    }
                }
                if (calls < 1 && left <= MerchantAuction.LAST_HOUR) call(level, m, 1);
                else if (calls < 2 && left <= MerchantAuction.LAST_HOUR / 2) call(level, m, 2);
            }
        }
        if (m.tickCount % 20 == 0) m.setAuctionBoard(board());
        if (dirty && m.tickCount % 10 == 0) {
            dirty = false;
            for (ServerPlayer p : level.players())
                if (p.containerMenu instanceof MerchantMenu menu && menu.merchantId() == m.getId()) send(p, m, 0, "", false);
        }
    }

    /**
     * His leave time moved (sleep makes it earlier, a storm later): the auction ends with it, so the calls, the "Sold!"
     * and the times on the screen and board stay right. Moved later past a call: that call comes again at its time.
     */
    private void followDeparture(VisitorEntity m) {
        if (auction == null || auction.closed()) return;
        long departure = m.getDepartureAtGameTime();
        if (departure <= 0 || departure == auction.end()) return;
        auction.setEnd(departure);
        if (auctionId != null && m.level().getServer() != null)
            AuctionEscrow.setEnd(m.level().getServer(), auctionId, auction.end());
        dirty = true;
        long left = auction.toClose(m.level().getGameTime());
        if (left > MerchantAuction.LAST_HOUR) calls = 0;
        else if (left > MerchantAuction.LAST_HOUR / 2) calls = Math.min(calls, 1);
    }

    /**
     * Brings his auction in line with {@link AuctionEscrow}. An open auction no longer held there was settled without
     * him (the winner has the lot, or every bid was paid back): it closes with no sale and nothing paid. An open auction
     * with none there (saved by an older version) gets one, with the bids saved on him; bids saved on him with no open auction go back.
     */
    private void reconcile(ServerLevel level, VisitorEntity m) {
        var server = level.getServer();
        if (auctionId != null && !AuctionEscrow.isOpen(server, auctionId)) {
            auctionId = null;
            if (auction != null && !auction.closed()) {
                auction.close();
                dirty = true;
            }
        }
        boolean open = auction != null && !auction.closed();
        if (open && auctionId == null) {
            auctionId = UUID.randomUUID();
            AuctionEscrow.open(server, auctionId, m.getUUID(), auction.end(), auction.lot().id());
        }
        if (!legacyHeld.isEmpty()) {
            for (var e : legacyHeld.entrySet()) {
                if (open) AuctionEscrow.hold(server, auctionId, e.getKey(), e.getValue(), List.of());
                else MerchantParcels.giveEmeralds(server, e.getKey(), e.getValue());
            }
            legacyHeld.clear();
        }
    }

    private void call(ServerLevel level, VisitorEntity m, int n) {
        calls = n;
        MerchantAuction.Bid top = auction.top();
        Component line = top == null
                ? Tr.c("chat.dynamicvillages.merchant.auction.call_none", "\"The %s! Do I hear %s? Anyone?\"",
                        lotName(auction), auction.minNext())
                : n == 1 ? Tr.c("chat.dynamicvillages.merchant.auction.once", "\"Going once! The %1$s, at %2$s emeralds to %3$s!\"",
                        lotName(auction), top.amount(), top.name())
                : Tr.c("chat.dynamicvillages.merchant.auction.twice", "\"Going twice! %1$s emeralds, %2$s! Last chance!\"",
                        top.amount(), top.name());
        tell(level, m, line);
        if (m.phase() == StallRoutine.Phase.TRADING
                && MerchantClipLengths.ticks(MerchantKind.LARGE, MerchantKind.AUCTION_CALL, -1) > 0)
            playCall(m, MerchantKind.AUCTION_CALL);
    }

    /** An auctioneer's clip, to its end: a beat, a tidy, a seller's hello or his packing up would cut it. */
    private static void playCall(VisitorEntity m, String clip) {
        m.playTradeBeat(clip);
        m.stallVisit().holdBeatsFor(MerchantClipLengths.ticks(MerchantKind.LARGE, clip, 0));
    }

    // ---------------------------------------------------------------- helpers

    /** The lot as a real item: a Mending book is made here. */
    public static ItemStack lotItem(ServerLevel level, MerchantAuction.Lot lot) {
        if (MerchantAuction.MENDING_BOOK.equals(lot.id())) {
            var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolder(net.minecraft.world.item.enchantment.Enchantments.MENDING);
            if (holder.isPresent())
                return net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
                        new net.minecraft.world.item.enchantment.EnchantmentInstance(holder.get(), 1));
            return new ItemStack(Items.ENCHANTED_BOOK);
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lot.id()));
        return new ItemStack(item);
    }

    /** The lot's name as the players see it. */
    static Component lotName(MerchantAuction a) { return lotName(a.lot().id()); }

    /**
     * A lot's name for chat, the screen and the notice board. Lots whose plain item name says too little ("Music Disc",
     * "Smithing Template") get their own, like the Mending book.
     */
    public static Component lotName(String id) {
        if (MerchantAuction.MENDING_BOOK.equals(id)) return Tr.c("item.dynamicvillages.mending_book", "Mending book");
        if ("minecraft:music_disc_pigstep".equals(id))
            return Tr.c("item.dynamicvillages.auction_lot.pigstep", "Pigstep music disc");
        if ("minecraft:netherite_upgrade_smithing_template".equals(id))
            return Tr.c("item.dynamicvillages.auction_lot.netherite_upgrade", "Netherite upgrade template");
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Component.literal(id) : BuiltInRegistries.ITEM.get(rl).getDescription();
    }

    /** The lot as a picture for the screen and the board, with its own name on it (hover too). */
    public static ItemStack lotDisplayStack(String id) {
        ItemStack stack;
        if (MerchantAuction.MENDING_BOOK.equals(id)) stack = new ItemStack(Items.ENCHANTED_BOOK);
        else {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) return ItemStack.EMPTY;
            stack = new ItemStack(BuiltInRegistries.ITEM.get(rl));
        }
        if (!stack.isEmpty()) stack.set(net.minecraft.core.component.DataComponents.ITEM_NAME, lotName(id));
        return stack;
    }

    /** Takes {@code owed} emeralds, the first ones found; copies of the very ones taken, to give back if it comes to that. */
    private static List<ItemStack> takeEmeralds(ServerPlayer player, int owed) {
        List<ItemStack> taken = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && owed > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.EMERALD)) continue;
            int take = Math.min(owed, s.getCount());
            taken.add(s.split(take));
            owed -= take;
        }
        // a full resend: his menu has no slots, so its broadcastChanges sends nothing and the
        // client would keep showing the old emerald count (as MerchantTransactions does)
        player.inventoryMenu.sendAllDataToRemote();
        return taken;
    }

    private static void tell(ServerLevel level, VisitorEntity m, Component line) { tell(level, m, line, HEAR); }

    private static void tell(ServerLevel level, VisitorEntity m, Component line, double range) {
        for (var p : level.players()) if (p.distanceToSqr(m) <= range * range) p.sendSystemMessage(line);
    }

    /** The games' state to one player's open screen. */
    public void send(ServerPlayer player, VisitorEntity m, int coinStatus, String text, boolean refusal) {
        int status = coinStatus;
        if (status == 0) status = coinTicks > 0 && player.getUUID().equals(coinPlayer) ? 1
                : coinShown.getOrDefault(player.getUUID(), 0);
        if (refusal) status = 4;
        PacketDistributor.sendToPlayer(player, new MerchantGamePayloads.State(m.getId(), flipsLeft(), status, text,
                m.purse(), auction == null ? "" : auction.view(player.serverLevel().getGameTime())));
    }

    /** The notice board's line, "lot|top|closes|leader" (closes: game time bidding ends; "" none or closed). */
    private String board() {
        if (auction == null || auction.closed()) return "";
        MerchantAuction.Bid top = auction.top();
        return auction.lot().id() + "|" + (top == null ? 0 : top.amount()) + "|" + auction.closesAt() + "|" + (top == null ? "" : top.name());
    }

    /** The auction view for a screen opening now ("" none). */
    public String view(long now) { return auction == null ? "" : auction.view(now); }

    // ---------------------------------------------------------------- saving

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("Flips", flipsUsed);
        if (coinPlayer != null) {
            t.putUUID("CoinPlayer", coinPlayer);
            t.putBoolean("CoinWin", coinWin);
            t.putInt("CoinTicks", coinTicks);
        }
        if (auction != null) t.putString("Auction", auction.save());
        t.putBoolean("AuctionRolled", auctionRolled);
        t.putInt("Calls", calls);
        if (auctionId != null) t.putUUID("AuctionId", auctionId);
        if (!freeBids.isEmpty()) {
            net.minecraft.nbt.ListTag free = new net.minecraft.nbt.ListTag();
            for (UUID id : freeBids) free.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
            t.put("FreeBids", free);
        }
        if (!legacyHeld.isEmpty()) {                     // not moved yet (he has not ticked since): kept until he does
            CompoundTag h = new CompoundTag();
            for (var e : legacyHeld.entrySet()) h.putInt(e.getKey().toString(), e.getValue());
            t.put("Held", h);
        }
        return t;
    }

    public void load(CompoundTag t) {
        flipsUsed = t.getInt("Flips");
        coinPlayer = t.hasUUID("CoinPlayer") ? t.getUUID("CoinPlayer") : null;
        coinWin = t.getBoolean("CoinWin");
        coinTicks = coinPlayer == null ? 0 : Math.max(1, t.getInt("CoinTicks"));
        auction = MerchantAuction.load(t.getString("Auction"));
        auctionRolled = t.getBoolean("AuctionRolled");
        calls = t.getInt("Calls");
        auctionId = t.hasUUID("AuctionId") ? t.getUUID("AuctionId") : null;
        freeBids.clear();
        for (net.minecraft.nbt.Tag id : t.getList("FreeBids", net.minecraft.nbt.Tag.TAG_STRING)) {
            try {
                freeBids.add(UUID.fromString(id.getAsString()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        legacyHeld.clear();
        CompoundTag h = t.getCompound("Held");
        for (String k : h.getAllKeys()) {
            try {
                if (h.getInt(k) > 0) legacyHeld.merge(UUID.fromString(k), h.getInt(k), Integer::sum);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    /** For {@code /villager merchant auction info}. */
    public String describe(long now) {
        if (auction == null) return "No auction.";
        StringBuilder sb = new StringBuilder("Lot " + auction.lot().id() + ", next bid " + auction.minNext() + ", "
                + auction.toClose(now) / 20 + " s to close, " + auction.left(now) / 20 + " s until he leaves" + (auction.closed() ? " (closed)" : "") + ". Rivals:");
        for (var r : auction.rivals()) sb.append(' ').append(r.name()).append(" (").append(r.limit()).append(')');
        sb.append(". Bids:");
        for (var b : auction.bids()) sb.append(' ').append(b.name()).append(' ').append(b.amount());
        return sb.toString();
    }
}
