package com.alex.test.village.visitors;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.merchant.MerchantAuction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The emeralds players have bid at a merchant's auction, kept with the world (one store, the overworld's) from the
 * moment they are taken, not only on the merchant. He pays them out as before: back when outbid, his when the lot is
 * sold. Each payout takes the bid out of here first, so nothing is paid twice. An auction he never settled (his chunk
 * never loaded again, his entity lost) is settled here {@link #GRACE} after its end. Whoever is beaten is paid back at
 * once, by a player or by a rival buyer, so the one bid still held is the winning one: its player gets the lot, through
 * {@link MerchantParcels} when they are away. When the lot is not known (an auction from an older version) or more than
 * one bid is held, every bid goes back instead: the lot is not handed out on a guess. An auction missing from here was settled: the merchant, loaded again, closes it without paying anything.
 */
public final class AuctionEscrow extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_auction_escrow";
    /** Ticks after an auction's end (his leave time) before it is settled without him: a Minecraft day. */
    public static final long GRACE = 24000;
    /** Ticks between looks for auctions due. */
    private static final int CHECK_EVERY = 200;

    private final Ledger ledger = new Ledger();
    /**
     * Which emeralds each held bid was paid with, by auction and player, so the same ones go back (a village's own stay
     * that village's). The {@link #ledger} alone says how many are owed; a bid held by an older version has none here.
     */
    private final Map<UUID, Map<UUID, List<ItemStack>>> paidWith = new HashMap<>();

    /** A bid taken out of here: how many emeralds, and which. */
    private record Held(int emeralds, List<ItemStack> paid) {}

    private void notePaid(UUID auction, UUID player, List<ItemStack> paid) {
        if (paid.isEmpty()) return;
        paidWith.computeIfAbsent(auction, k -> new HashMap<>()).computeIfAbsent(player, k -> new ArrayList<>()).addAll(paid);
    }

    private List<ItemStack> paidBy(UUID auction, UUID player) {
        return paidWith.getOrDefault(auction, Map.of()).getOrDefault(player, List.of());
    }

    public static AuctionEscrow get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(AuctionEscrow::new, AuctionEscrow::load, null), DATA_NAME);
    }

    /** A new auction by {@code merchant} of the lot {@code lot} (its id), ending (he leaves) at game time {@code end}. */
    public static void open(MinecraftServer server, UUID auction, UUID merchant, long end, String lot) {
        AuctionEscrow e = get(server);
        e.ledger.open(auction, merchant, end, lot);
        e.setDirty();
    }

    /** Whether {@code auction} is still held here (false: settled, by him or by the timer). */
    public static boolean isOpen(MinecraftServer server, UUID auction) {
        return auction != null && get(server).ledger.isOpen(auction);
    }

    /** His leave time moved: the auction's end with it. */
    public static void setEnd(MinecraftServer server, UUID auction, long end) {
        AuctionEscrow e = get(server);
        if (e.ledger.setEnd(auction, end)) e.setDirty();
    }

    /**
     * {@code amount} emeralds just taken from {@code player} as their bid, {@code paid} the very ones (empty when that is
     * not known); false when the auction is not open.
     */
    public static boolean hold(MinecraftServer server, UUID auction, UUID player, int amount, List<ItemStack> paid) {
        AuctionEscrow e = get(server);
        boolean held = e.ledger.hold(auction, player, amount);
        if (held) {
            e.notePaid(auction, player, paid);
            e.setDirty();
        }
        return held;
    }

    /** Takes {@code player}'s held bid out: paid back, or the merchant's when the lot was sold to them. */
    private static Held take(MinecraftServer server, UUID auction, UUID player) {
        AuctionEscrow e = get(server);
        int n = e.ledger.take(auction, player);
        List<ItemStack> paid = e.paidBy(auction, player);
        if (e.paidWith.containsKey(auction)) e.paidWith.get(auction).remove(player);
        if (n > 0) e.setDirty();
        return new Held(n, paid);
    }

    /**
     * The lot was sold to {@code player} for {@code bid}: takes their held bid as the merchant's. True only when the
     * whole bid was still held; else anything taken goes back and the lot must not be handed out (a duplicate of the
     * merchant already sold it, or the bid was paid back).
     */
    public static boolean takeWinning(MinecraftServer server, UUID auction, UUID player, int bid) {
        Held held = take(server, auction, player);
        if (get(server).ledger.collected(held.emeralds(), bid)) return true;
        MerchantParcels.giveBack(server, player, held.emeralds(), held.paid());
        return false;
    }

    /** Pays {@code player}'s held bid back (now, or as a parcel when away). */
    public static void refund(MinecraftServer server, UUID auction, UUID player) {
        Held held = take(server, auction, player);
        MerchantParcels.giveBack(server, player, held.emeralds(), held.paid());
    }

    /** The auction is over: every bid still held goes back, and it is no longer held here. */
    public static void settle(MinecraftServer server, UUID auction) {
        if (auction == null) return;
        AuctionEscrow e = get(server);
        Map<UUID, Integer> left = e.ledger.settle(auction);
        Map<UUID, List<ItemStack>> paid = e.paidWith.remove(auction);
        if (left == null) return;
        e.setDirty();
        for (var b : left.entrySet()) MerchantParcels.giveBack(server, b.getKey(), b.getValue(), of(paid, b.getKey()));
    }

    /** What {@code player} paid with, of a settled auction's {@code paid} (null: not known for anybody). */
    private static List<ItemStack> of(Map<UUID, List<ItemStack>> paid, UUID player) {
        return paid == null ? List.of() : paid.getOrDefault(player, List.of());
    }

    /** Settles the auctions their merchant never came back to settle. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_EVERY != 0) return;
        AuctionEscrow e = get(server);
        long now = server.overworld().getGameTime();
        for (UUID id : e.ledger.due(now, GRACE)) {
            UUID merchant = e.ledger.merchant(id);
            String lotId = e.ledger.lot(id);
            ItemStack lot = lotItem(server, lotId);
            Map<UUID, Integer> left = e.ledger.settle(id);
            Map<UUID, List<ItemStack>> paid = e.paidWith.remove(id);
            e.setDirty();
            if (left == null) continue;
            UUID winner = lot.isEmpty() ? null : e.ledger.winner(left);
            if (winner != null) {
                int bid = left.get(winner);
                MerchantParcels.give(server, winner, lot);
                ServerPlayer p = server.getPlayerList().getPlayer(winner);
                if (p != null) p.sendSystemMessage(Tr.c("chat.dynamicvillages.merchant.auction.won_late",
                        "The merchant left before he could say it, but you won his auction: %1$s, for your %2$s emeralds.",
                        MerchantGames.lotName(lotId), bid).withStyle(net.minecraft.ChatFormatting.GOLD));
                DynamicVillages.LOGGER.info("Auction {} of merchant {} was never settled: the lot went to {} for {} emeralds",
                        id, merchant, winner, bid);
                continue;
            }
            int total = 0;
            for (var b : left.entrySet()) {
                total += b.getValue();
                MerchantParcels.giveBack(server, b.getKey(), b.getValue(), of(paid, b.getKey()));
                ServerPlayer p = server.getPlayerList().getPlayer(b.getKey());
                if (p != null) p.sendSystemMessage(Tr.c("chat.dynamicvillages.merchant.auction.unsettled",
                        "A merchant's auction was never settled: your bid of %s emeralds is back.", b.getValue())
                        .withStyle(net.minecraft.ChatFormatting.GOLD));
            }
            if (total > 0) DynamicVillages.LOGGER.info("Auction {} of merchant {} was never settled: {} emeralds paid back to {} bidders",
                    id, merchant, total, left.size());
        }
    }

    /** The lot of this id as a real item; empty when it is not known. */
    private static ItemStack lotItem(MinecraftServer server, String id) {
        for (MerchantAuction.Lot lot : MerchantAuction.LOTS)
            if (lot.id().equals(id)) return MerchantGames.lotItem(server.overworld(), lot);
        return ItemStack.EMPTY;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag all = new ListTag();
        for (var a : ledger.auctions.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putUUID("Auction", a.getKey());
            if (a.getValue().merchant != null) one.putUUID("Merchant", a.getValue().merchant);
            one.putLong("End", a.getValue().end);
            if (a.getValue().lot != null) one.putString("Lot", a.getValue().lot);
            ListTag bids = new ListTag();
            for (var b : a.getValue().held.entrySet()) {
                CompoundTag bid = new CompoundTag();
                bid.putUUID("Player", b.getKey());
                bid.putInt("Emeralds", b.getValue());
                ListTag paid = new ListTag();
                for (ItemStack s : paidBy(a.getKey(), b.getKey())) paid.add(s.save(registries));
                if (!paid.isEmpty()) bid.put("PaidWith", paid);
                bids.add(bid);
            }
            one.put("Held", bids);
            all.add(one);
        }
        tag.put("Auctions", all);
        return tag;
    }

    private static AuctionEscrow load(CompoundTag tag, HolderLookup.Provider registries) {
        AuctionEscrow e = new AuctionEscrow();
        for (Tag t : tag.getList("Auctions", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            if (!one.hasUUID("Auction")) continue;
            UUID id = one.getUUID("Auction");
            e.ledger.open(id, one.hasUUID("Merchant") ? one.getUUID("Merchant") : null, one.getLong("End"),
                    one.contains("Lot", Tag.TAG_STRING) ? one.getString("Lot") : null);
            for (Tag b : one.getList("Held", Tag.TAG_COMPOUND)) {
                CompoundTag bid = (CompoundTag) b;
                if (!bid.hasUUID("Player") || !e.ledger.hold(id, bid.getUUID("Player"), bid.getInt("Emeralds"))) continue;
                List<ItemStack> paid = new ArrayList<>();
                for (Tag s : bid.getList("PaidWith", Tag.TAG_COMPOUND)) ItemStack.parse(registries, s).ifPresent(paid::add);
                e.notePaid(id, bid.getUUID("Player"), paid);
            }
        }
        return e;
    }

    /** The bookkeeping, without the server (for the tests). */
    public static final class Ledger {

        private static final class Entry {
            final UUID merchant;
            long end;
            /** The lot's id; null when it is not known. */
            final String lot;
            final Map<UUID, Integer> held = new LinkedHashMap<>();

            Entry(UUID merchant, long end, String lot) {
                this.merchant = merchant;
                this.end = end;
                this.lot = lot;
            }
        }

        private final Map<UUID, Entry> auctions = new LinkedHashMap<>();

        /** An auction whose lot is not known. */
        public void open(UUID auction, UUID merchant, long end) { open(auction, merchant, end, null); }

        public void open(UUID auction, UUID merchant, long end, String lot) {
            auctions.putIfAbsent(auction, new Entry(merchant, end, lot));
        }

        public String lot(UUID auction) {
            Entry e = auctions.get(auction);
            return e == null ? null : e.lot;
        }

        /** Who won, of the bids still held after the end: the only one; null with none, or more than one. */
        public UUID winner(Map<UUID, Integer> held) {
            return held.size() == 1 ? held.keySet().iterator().next() : null;
        }

        public boolean isOpen(UUID auction) { return auctions.containsKey(auction); }

        public UUID merchant(UUID auction) {
            Entry e = auctions.get(auction);
            return e == null ? null : e.merchant;
        }

        public boolean setEnd(UUID auction, long end) {
            Entry e = auctions.get(auction);
            if (e == null || e.end == end) return false;
            e.end = end;
            return true;
        }

        /** Added to anything they already hold, so a bid can never overwrite (and lose) another. */
        public boolean hold(UUID auction, UUID player, int amount) {
            Entry e = auctions.get(auction);
            if (e == null || amount <= 0) return false;
            e.held.merge(player, amount, Integer::sum);
            return true;
        }

        public int held(UUID auction, UUID player) {
            Entry e = auctions.get(auction);
            return e == null ? 0 : e.held.getOrDefault(player, 0);
        }

        public int take(UUID auction, UUID player) {
            Entry e = auctions.get(auction);
            if (e == null) return 0;
            Integer n = e.held.remove(player);
            return n == null ? 0 : n;
        }

        /** Whether a winner's {@code taken} emeralds pay their whole {@code bid}. */
        public boolean collected(int taken, int bid) {
            return bid > 0 && taken == bid;
        }

        /** Removes the auction; what was still held (null when it was not open). */
        public Map<UUID, Integer> settle(UUID auction) {
            Entry e = auctions.remove(auction);
            return e == null ? null : e.held;
        }

        /** Auctions whose end was at least {@code grace} ticks before {@code now}. */
        public List<UUID> due(long now, long grace) {
            List<UUID> out = new ArrayList<>();
            for (var a : auctions.entrySet()) if (now - a.getValue().end >= grace) out.add(a.getKey());
            return out;
        }
    }
}
