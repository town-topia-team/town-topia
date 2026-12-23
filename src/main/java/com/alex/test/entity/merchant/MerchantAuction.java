package com.alex.test.entity.merchant;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The Large Merchant's auction (docs/features/visitors/2026-12-19-merchant-auction.plan.md R1-R2): one legendary lot over
 * his whole visit, rival buyers from other towns with hidden limits, bids in emeralds. No Minecraft here, so it is unit
 * tested; holding and paying back the players' emeralds is {@code village/visitors/MerchantGames}.
 */
public final class MerchantAuction {

    /** A lot: the item (or a placeholder), its opening bid, and what rivals think it is worth. */
    public record Lot(String id, int opening, int worth) {}

    /** A Mending enchanted book (made by the shop). */
    public static final String MENDING_BOOK = "#mending_book";

    public static final List<Lot> LOTS = List.of(
            new Lot("minecraft:elytra", 20, 45),
            new Lot("minecraft:trident", 12, 28),
            new Lot("minecraft:enchanted_golden_apple", 15, 30),
            new Lot("minecraft:netherite_upgrade_smithing_template", 10, 22),
            new Lot("minecraft:conduit", 15, 35),                    // 1.21: a heavy core
            new Lot("minecraft:sniffer_egg", 6, 14),
            new Lot(MENDING_BOOK, 8, 18),
            new Lot("minecraft:music_disc_pigstep", 6, 12));

    /** One Large Merchant visit in this many holds an auction. */
    public static final int ONE_IN = 3;

    /** Rival buyers' names (other towns'), when the world gives none. */
    static final List<String> RIVAL_NAMES = List.of("Lady Ashwood of Eastbrook", "the Millers' Guild",
            "Old Barnaby of Fenwick", "Captain Rook of Saltmere", "the Widow Hartley", "Sir Percival Stout",
            "the Brothers Quill", "Madame Lark of Highcombe", "a quiet collector from the north");

    /** A rival's hidden limit: the lot's worth times 60 to 130 percent. */
    static final int LIMIT_MIN_PCT = 60, LIMIT_SPREAD_PCT = 71;
    /** Per check (once a second), the chance a rival bids: 1 in this many, then in the last third of the visit. */
    static final int EARLY_ONE_IN = 60, LATE_ONE_IN = 15;
    /** The last hour of his visit (1000 ticks): the calls "Going once / twice". */
    public static final long LAST_HOUR = 1000;
    /** Bidding closes this many ticks before he leaves (his "Sold!" while still at his counter). */
    public static final long CLOSE_BEFORE = 80;
    /** The most a bid may be (larger would overflow the steps and his purse). */
    public static final int MAX_BID = 9999;

    /** A rival buyer and the most they will pay. */
    public record Rival(String name, int limit) {}

    /** A bid: who (name), the player's id ("" for a rival), the total bid in emeralds. */
    public record Bid(String name, String player, int amount) {
        public boolean byPlayer() { return !player.isEmpty(); }
    }

    private final Lot lot;
    private final List<Rival> rivals;
    private final List<Bid> bids = new ArrayList<>();
    private final long start;
    /** His departure; follows it when it moves (sleep, storms). Bidding closes {@link #CLOSE_BEFORE} before. */
    private long end;
    private boolean closed;

    private MerchantAuction(Lot lot, List<Rival> rivals, long start, long end) {
        this.lot = lot;
        this.rivals = rivals;
        this.start = start;
        this.end = end;
    }

    /**
     * A new auction from game time {@code now} to {@code end} (his departure). {@code lot} null: one at random. Rivals: 2 to
     * 4, named from {@code names} first (other villages' Mayors), then the stock names.
     */
    public static MerchantAuction start(IntUnaryOperator random, Lot lot, long now, long end, List<String> names) {
        if (lot == null) lot = LOTS.get(random.applyAsInt(LOTS.size()));
        List<String> pool = new ArrayList<>(names);
        List<String> stock = new ArrayList<>(RIVAL_NAMES);
        int count = 2 + random.applyAsInt(3);
        List<Rival> rivals = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            List<String> from = !pool.isEmpty() ? pool : stock;
            String name = from.remove(random.applyAsInt(from.size()));
            int pct = LIMIT_MIN_PCT + random.applyAsInt(LIMIT_SPREAD_PCT);
            rivals.add(new Rival(name, Math.max(lot.opening(), lot.worth() * pct / 100)));
        }
        return new MerchantAuction(lot, rivals, now, Math.max(end, now + 1));
    }

    public Lot lot() { return lot; }
    public List<Rival> rivals() { return List.copyOf(rivals); }
    public List<Bid> bids() { return List.copyOf(bids); }
    public long end() { return end; }
    /** His departure moved: the auction now ends then (never before it started). */
    public void setEnd(long end) { this.end = Math.max(end, start + 1); }
    /** When bidding closes: {@link #CLOSE_BEFORE} before he leaves. */
    public long closesAt() { return end - CLOSE_BEFORE; }
    public boolean closed() { return closed; }

    /** The top bid, or null before the first. */
    public Bid top() { return bids.isEmpty() ? null : bids.get(bids.size() - 1); }

    /** The smallest step up from a top bid: 1 emerald up to 20, then a tenth (rounded up). */
    public static int step(int top) { return top < 20 ? 1 : (top + 9) / 10; }

    /** The least the next bid may be. */
    public int minNext() {
        Bid t = top();
        return t == null ? lot.opening() : t.amount() + step(t.amount());
    }

    /** A bid's outcome: refused ({@code reason} set), or taken with the bid it beat (null: none, or a rival's). */
    public record Outcome(String reason, Bid beaten) {
        public boolean taken() { return reason == null; }
    }

    /** A player bids {@code amount} in total. */
    public Outcome bid(String name, String player, int amount) {
        if (closed) return new Outcome("closed", null);
        Bid t = top();
        if (t != null && t.player().equals(player)) return new Outcome("already_top", null);
        if (amount < 1 || amount > MAX_BID) return new Outcome("out_of_range", null);
        if (amount < minNext()) return new Outcome("too_low", null);
        bids.add(new Bid(name, player, amount));
        return new Outcome(null, t);
    }

    /**
     * Once a second while open: now and then a rival bids (more often in the last third), never above their limit nor
     * against themselves. Returns that bid (the caller pays back a player it beat), or null.
     */
    public Bid rivalTurn(IntUnaryOperator random, long now) {
        if (closed || now >= end) return null;
        boolean late = (now - start) * 3 >= (end - start) * 2;
        if (random.applyAsInt(late ? LATE_ONE_IN : EARLY_ONE_IN) != 0) return null;
        Bid t = top();
        int next = minNext();
        List<Rival> able = new ArrayList<>();
        for (Rival r : rivals) if (r.limit() >= next && (t == null || !t.name().equals(r.name()) || t.byPlayer())) able.add(r);
        if (able.isEmpty()) return null;
        Rival r = able.get(random.applyAsInt(able.size()));
        int amount = next;
        if (random.applyAsInt(3) == 0) amount = Math.min(r.limit(), next + step(next));   // now and then a jump
        Bid b = new Bid(r.name(), "", amount);
        bids.add(b);
        return b;
    }

    /** Ends it: the winning bid, or null when nobody bid. */
    public Bid close() {
        closed = true;
        return top();
    }

    /** Ticks left until he leaves (0 when past). */
    public long left(long now) { return Math.max(0, end - now); }

    /** Ticks left until bidding closes (0 when past). */
    public long toClose(long now) { return Math.max(0, closesAt() - now); }

    // ---------------------------------------------------------------- saving and the screen's view

    private static String clean(String s) { return s.replace("|", "/").replace(";", ",").replace("~", "-"); }

    /** Saved form; {@link #load} reads it back. */
    public String save() {
        StringBuilder sb = new StringBuilder();
        sb.append(clean(lot.id())).append('|').append(lot.opening()).append('|').append(lot.worth()).append('|')
                .append(start).append('|').append(end).append('|').append(closed ? 1 : 0).append('|');
        for (int i = 0; i < rivals.size(); i++)
            sb.append(i > 0 ? "~" : "").append(clean(rivals.get(i).name())).append(';').append(rivals.get(i).limit());
        sb.append('|');
        for (int i = 0; i < bids.size(); i++)
            sb.append(i > 0 ? "~" : "").append(clean(bids.get(i).name())).append(';').append(bids.get(i).player())
                    .append(';').append(bids.get(i).amount());
        return sb.toString();
    }

    /** Reads {@link #save}; null when it cannot. */
    public static MerchantAuction load(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            String[] p = s.split("\\|", -1);
            Lot lot = new Lot(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            List<Rival> rivals = new ArrayList<>();
            if (!p[6].isEmpty()) for (String r : p[6].split("~")) {
                String[] q = r.split(";", -1);
                rivals.add(new Rival(q[0], Integer.parseInt(q[1])));
            }
            MerchantAuction a = new MerchantAuction(lot, rivals, Long.parseLong(p[3]), Long.parseLong(p[4]));
            a.closed = "1".equals(p[5]);
            if (!p[7].isEmpty()) for (String b : p[7].split("~")) {
                String[] q = b.split(";", -1);
                a.bids.add(new Bid(q[0], q[1], Integer.parseInt(q[2])));
            }
            return a;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** What a screen shows (no rival limits): see {@link View}. */
    public String view(long now) {
        StringBuilder sb = new StringBuilder();
        sb.append(clean(lot.id())).append('|').append(minNext()).append('|').append(toClose(now)).append('|')
                .append(closed ? 1 : 0).append('|');
        int from = Math.max(0, bids.size() - 6);
        for (int i = from; i < bids.size(); i++)
            sb.append(i > from ? "~" : "").append(clean(bids.get(i).name())).append(';').append(bids.get(i).player())
                    .append(';').append(bids.get(i).amount());
        return sb.toString();
    }

    /** The screen's view: the lot, the least next bid, ticks until bidding closes, closed, the last bids (oldest first). */
    public record View(String lotId, int minNext, long left, boolean closed, List<Bid> lastBids) {
        public Bid top() { return lastBids.isEmpty() ? null : lastBids.get(lastBids.size() - 1); }

        /** Null for "" (no auction) or text it cannot read. */
        public static View parse(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                String[] p = s.split("\\|", -1);
                List<Bid> bids = new ArrayList<>();
                if (!p[4].isEmpty()) for (String b : p[4].split("~")) {
                    String[] q = b.split(";", -1);
                    bids.add(new Bid(q[0], q[1], Integer.parseInt(q[2])));
                }
                return new View(p[0], Integer.parseInt(p[1]), Long.parseLong(p[2]), "1".equals(p[3]), bids);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }
}
