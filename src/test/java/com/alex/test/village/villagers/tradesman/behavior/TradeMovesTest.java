package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Good;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Line;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Move;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Say;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeMovesTest {

    private static final int LINE = 40, QUICK_LINE = 28;
    private static final int SEEDS = 1000;

    private static final List<Say> NO_HAGGLE = List.of();
    private static final List<Say> DOUBTS = List.of(Say.DOUBT, Say.IDEA);
    private static final List<Say> REFUSES = List.of(Say.REFUSE, Say.COUNTER, Say.DOUBT, Say.IDEA);
    private static final List<Say> LOOKS_AGAIN = List.of(Say.REFUSE, Say.SHOW, Say.DOUBT, Say.PRIDE);

    private static final Set<String> HAGGLING =
            Set.of("trade_heart", "trade_secret", "trade_walkaway", "trade_proud");

    // =========================================================================
    // The talks the Tradesman really has (TradesmanActivity.startTalk)
    // =========================================================================

    /** One good's lines, haggled over in {@code haggle}'s way. */
    private static List<Line> good(int number, Good good, boolean quick, List<Say> haggle) {
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(false, Say.SHOW, good, number));
        if (!quick) lines.add(new Line(true, Say.ASK, good, number));
        lines.add(new Line(false, Say.PRICE, good, number));
        for (int i = 0; i < haggle.size(); i++) lines.add(new Line(i % 2 == 0, haggle.get(i), good, number));
        lines.add(new Line(true, Say.AGREE, good, number));
        return lines;
    }

    private static Line hello(boolean merchant) {
        return new Line(merchant, Say.HELLO, null, 0);
    }

    private static Line thanks() {
        return new Line(false, Say.THANKS, null, 0);
    }

    /** Both hellos, the goods without a haggle, thanks. */
    private static List<Line> talk(Good... goods) {
        List<Line> lines = new ArrayList<>(List.of(hello(false), hello(true)));
        for (int i = 0; i < goods.length; i++) lines.addAll(good(i + 1, goods[i], false, NO_HAGGLE));
        lines.add(thanks());
        return lines;
    }

    private static List<Move> moves(List<Line> lines, boolean quick, String lastHaggle, long seed) {
        return TradeMoves.of(lines, quick, lastHaggle, null, new SplittableRandom(seed));
    }

    /** Every way he shows line {@code show} of {@code lines}, after {@code lastPraise} in the talk before. */
    private static Set<String> shown(List<Line> lines, int show, boolean quick, String lastPraise) {
        Set<String> seen = new HashSet<>();
        for (int seed = 0; seed < 200; seed++)
            seen.add(TradeMoves.of(lines, quick, null, lastPraise, new SplittableRandom(seed)).get(show).seller());
        return seen;
    }

    private static List<String> sellers(List<Move> moves) {
        return moves.stream().map(Move::seller).toList();
    }

    private static List<MerchantTalk> merchants(List<Move> moves) {
        return moves.stream().map(Move::merchant).toList();
    }

    private static int merchantTicks(Move move) {
        return move.merchant() == null ? 0 : move.merchant().ticks();
    }

    private static List<Integer> wants(List<Move> moves) {
        return TradeMoves.wants(moves);
    }

    private static List<Integer> pauses(int lineTicks, List<Move> moves) {
        return TradeTalkTiming.pauses(lineTicks, wants(moves), Collections.nCopies(moves.size(), 0));
    }

    private static int total(int lineTicks, List<Move> moves) {
        return TradeTalkTiming.total(lineTicks, pauses(lineTicks, moves));
    }

    /** The tick a line starts on, counted as ConversationScript.startTick does. */
    private static int start(int line, int lineTicks, List<Integer> pauses) {
        int at = com.alex.test.compat.J21.first(pauses);
        for (int i = 0; i < line; i++) at += lineTicks + pauses.get(i + 1);
        return at;
    }

    // =========================================================================
    // Whole talks with fixed numbers
    // =========================================================================

    @Test
    void oneGoodWithBothHellos() {
        List<Move> moves = moves(talk(Good.HARD), false, null, 1);
        assertEquals(Arrays.asList("trade_greet", null, "trade_present", null, "trade_price", "trade_deal",
                "trade_thanks"), sellers(moves));
        assertEquals(Arrays.asList(null, MerchantTalk.GREET, null, MerchantTalk.LOOK, null, MerchantTalk.AGREE,
                MerchantTalk.NOD), merchants(moves));
        assertEquals(List.of(54, 46, 58, 54, 46, 82, 54), wants(moves));

        List<Integer> pauses = pauses(LINE, moves);
        assertEquals(List.of(0, 54, 100, 158, 212, 258, 340),
                IntStream.range(0, 7).mapToObj(i -> start(i, LINE, pauses)).toList());
        assertEquals(394, total(LINE, moves));
        assertNull(TradeMoves.lastHaggle(moves), "nothing to remember");
    }

    @Test
    void aSecondGoodIsShorter() {
        List<Move> moves = moves(talk(Good.HARD, Good.HARD), false, null, 1);
        assertEquals(Arrays.asList(null, "trade_price", "trade_deal_short"), sellers(moves).subList(7, 10));
        assertEquals(MerchantTalk.AGREE_SHORT, moves.get(9).merchant());
        assertEquals(List.of(54, 54, 46, 50), wants(moves).subList(6, 10));
        assertEquals(598, total(LINE, moves));
    }

    @Test
    void aQuickTradeNamesNoPrice() {
        List<Line> lines = good(1, Good.HARD, true, NO_HAGGLE);
        lines.add(thanks());
        List<Move> moves = moves(lines, true, null, 1);
        assertEquals(Arrays.asList("trade_knock", null, "trade_deal_short", "trade_thanks"), sellers(moves));
        assertEquals(new Move(null, null, 0, 0), moves.get(1));
        assertEquals(List.of(54, 0, 50, 54), wants(moves));
        assertEquals(List.of(0, 26, 0, 22, 26), pauses(QUICK_LINE, moves));
        assertEquals(186, total(QUICK_LINE, moves));
    }

    @Test
    void quickFoodIsSniffedAtOnce() {
        List<Line> lines = good(1, Good.FOOD, true, NO_HAGGLE);
        assertEquals(Arrays.asList("trade_sniff", null, "trade_deal_short"), sellers(moves(lines, true, null, 1)));
    }

    @Test
    void laterGoodsArePraisedByTheirKind() {
        List<Line> lines = talk(Good.OTHER, Good.HARD, Good.FOOD, Good.OTHER);
        assertEquals(Set.of("trade_present"), shown(lines, 2, false, null), "the first good gets the big show");
        assertEquals(Set.of("trade_knock", "trade_polish"), shown(lines, 6, false, null), "not presented straight after that");
        assertEquals(Set.of("trade_sniff", "trade_present"), shown(lines, 10, false, null));
        assertEquals(Set.of("trade_polish", "trade_present"), shown(lines, 14, false, null));
        assertEquals(Set.of("trade_knock", "trade_polish", "trade_present"),
                shown(talk(Good.HARD, Good.HARD, Good.HARD), 10, false, null));
    }

    @Test
    void neverPraisedAsTheLastGoodOfTheTalkBefore() {
        assertEquals(Set.of("trade_knock", "trade_polish"), shown(talk(Good.HARD), 2, false, "trade_present"));
        assertEquals(Set.of("trade_present"), shown(talk(Good.HARD), 2, false, "trade_knock"));
        List<Line> quick = good(1, Good.HARD, true, NO_HAGGLE);
        assertEquals(Set.of("trade_knock"), shown(quick, 0, true, "trade_polish"), "a quick one begins with what suits it best");
        assertEquals(Set.of("trade_polish", "trade_present"), shown(quick, 0, true, "trade_knock"));
        assertEquals(Set.of("trade_present"), shown(good(1, Good.FOOD, true, NO_HAGGLE), 0, true, "trade_sniff"));
        assertEquals(Set.of("trade_present"), shown(talk(Good.OTHER), 2, false, ""), "nothing remembered");
    }

    @Test
    void theLastPraiseIsRemembered() {
        assertEquals("trade_present", TradeMoves.lastPraise(moves(talk(Good.HARD), false, null, 1)));
        assertNull(TradeMoves.lastPraise(moves(List.of(thanks()), false, null, 1)), "nothing praised: keep the old one");
    }

    @Test
    void anEmptyTalkAndASingleLine() {
        assertEquals(List.of(), moves(List.of(), false, "trade_heart", 1));
        assertNull(TradeMoves.lastHaggle(List.of()));
        assertEquals(List.of(new Move("trade_thanks", MerchantTalk.NOD, 48, 0)), moves(List.of(thanks()), false, null, 1));
        assertEquals(List.of(new Move("trade_thanks", MerchantTalk.NOD, 48, 0)), moves(List.of(thanks()), true, null, 1));
    }

    // =========================================================================
    // Haggling
    // =========================================================================

    /** The seller's moves in the haggle over one good. */
    private static List<String> haggled(Good good, int number, List<Say> haggle, String last, long seed) {
        List<Move> moves = moves(good(number, good, false, haggle), false, last, seed);
        return sellers(moves.subList(3, 3 + haggle.size())).stream().filter(Objects::nonNull).toList();
    }

    /** Ticks a haggle adds to the talk. */
    private static int added(Good good, int number, List<Say> haggle, String last, long seed) {
        return total(LINE, moves(good(number, good, false, haggle), false, last, seed))
                - total(LINE, moves(good(number, good, false, NO_HAGGLE), false, last, seed));
    }

    @Test
    void aDoubtIsAnsweredWithHeartOrSecret() {
        Set<List<String>> seen = new HashSet<>();
        for (int seed = 0; seed < 100; seed++) {
            seen.add(haggled(Good.HARD, 1, DOUBTS, null, seed));
            assertEquals(112, added(Good.HARD, 1, DOUBTS, null, seed));
        }
        assertEquals(Set.of(List.of("trade_heart"), List.of("trade_secret")), seen);
    }

    @Test
    void aRefusalSendsHimOffOrToTheHeartButNeverTwiceToTheHeart() {
        Set<List<String>> seen = new HashSet<>();
        for (int seed = 0; seed < 100; seed++) {
            List<String> his = haggled(Good.HARD, 1, REFUSES, null, seed);
            seen.add(his);
            assertEquals(com.alex.test.compat.J21.first(his).equals("trade_walkaway") ? 232 : 220,
                    added(Good.HARD, 1, REFUSES, null, seed), his.toString());
        }
        assertEquals(Set.of(List.of("trade_walkaway", "trade_heart"), List.of("trade_walkaway", "trade_secret"),
                List.of("trade_heart", "trade_secret")), seen);
    }

    @Test
    void aGoodShownAgainIsPraisedAnotherWay() {
        for (int seed = 0; seed < 100; seed++) {
            assertTrue(Set.of("trade_knock", "trade_polish").contains(com.alex.test.compat.J21.first(haggled(Good.HARD, 1, LOOKS_AGAIN, null, seed))));
            assertEquals(List.of("trade_sniff", "trade_proud"), haggled(Good.FOOD, 1, LOOKS_AGAIN, null, seed));
            assertEquals(List.of("trade_polish", "trade_proud"), haggled(Good.OTHER, 1, LOOKS_AGAIN, null, seed));
        }
        assertEquals(List.of(MerchantTalk.REFUSE, MerchantTalk.DOUBT),
                merchants(moves(good(1, Good.FOOD, false, LOOKS_AGAIN), false, null, 1)).subList(3, 7).stream()
                        .filter(Objects::nonNull).toList(), "he waves it off, and does not lean in a second time");
    }

    @Test
    void theRememberedMoveIsNotPlayedAgain() {
        for (int seed = 0; seed < 100; seed++) {
            assertEquals(List.of("trade_secret"), haggled(Good.HARD, 1, DOUBTS, "trade_heart", seed));
            assertEquals(List.of("trade_heart"), haggled(Good.HARD, 1, DOUBTS, "trade_secret", seed));
            assertEquals("trade_heart", com.alex.test.compat.J21.first(haggled(Good.HARD, 1, REFUSES, "trade_walkaway", seed)));
            assertEquals("trade_walkaway", com.alex.test.compat.J21.first(haggled(Good.HARD, 1, REFUSES, "trade_heart", seed)));
        }
    }

    @Test
    void aMemoryThatIsNoHagglingMoveForbidsNothing() {
        for (String old : new String[] {null, "", "trade_present", "trade_gone_since"}) {
            Set<List<String>> seen = new HashSet<>();
            for (int seed = 0; seed < 100; seed++) seen.add(haggled(Good.HARD, 1, DOUBTS, old, seed));
            assertEquals(2, seen.size(), "both still open after " + old);
            assertEquals(3, TradeMoves.haggles(old, null).size());
        }
    }

    @Test
    void theHaggleThatEndsProudIsLeftOutRightAfterAProudOne() {
        assertEquals(List.of(DOUBTS, REFUSES, LOOKS_AGAIN), TradeMoves.haggles(null, null));
        assertEquals(List.of(DOUBTS, REFUSES, LOOKS_AGAIN), TradeMoves.haggles("trade_heart", null));
        assertEquals(List.of(DOUBTS, REFUSES), TradeMoves.haggles("trade_proud", null));
        // Once a good of this talk was haggled over, that one counts, not the talk before.
        assertEquals(List.of(DOUBTS, REFUSES), TradeMoves.haggles("trade_heart", LOOKS_AGAIN));
        assertEquals(List.of(DOUBTS, REFUSES, LOOKS_AGAIN), TradeMoves.haggles("trade_proud", DOUBTS));
    }

    @Test
    void theLastHaggleIsRemembered() {
        assertEquals("trade_proud", TradeMoves.lastHaggle(
                moves(good(1, Good.HARD, false, LOOKS_AGAIN), false, null, 1)));
        assertEquals("trade_secret", TradeMoves.lastHaggle(
                moves(good(1, Good.HARD, false, DOUBTS), false, "trade_heart", 1)));
    }

    // =========================================================================
    // A sale that falls through
    // =========================================================================

    @Test
    void aFailedSaleFitsTheLineItWasPlannedFor() {
        Move full = TradeMoves.failed(true), brief = TradeMoves.failed(false);
        assertEquals(new Move("trade_nosale", MerchantTalk.REFUSE, 48, 20), full);
        assertEquals(new Move("trade_nosale", MerchantTalk.REFUSE, 48, 0), brief);

        List<Integer> planned = wants(moves(talk(Good.HARD, Good.HARD), false, null, 1));
        int fullLine = planned.get(5), shortLine = planned.get(9);
        assertEquals(74, full.sellerWait() + TradeTalkTiming.wants(full.sellerTicks(), 0));
        assertTrue(74 <= fullLine, "over before the next line");
        assertEquals(shortLine + 4, TradeTalkTiming.wants(brief.sellerTicks(), 0),
                "its last 4 ticks melt into the next move");
        assertTrue(TradeTalkTiming.wants(0, merchantTicks(brief)) <= shortLine, "his refusal is over");
    }

    // =========================================================================
    // Every talk there can be
    // =========================================================================

    private enum Style { QUICK, STANDARD, INSPECTION }

    /** Seeds times 1 to 6 goods times the three styles, one talk after another so the remembered haggle goes along. */
    @Test
    void everyTalkKeepsTheRules() {
        for (Style style : Style.values()) {
            for (int goods = 1; goods <= 6; goods++) {
                String remembered = null, praised = null;
                for (int seed = 0; seed < SEEDS; seed++) {
                    RandomGenerator random = new SplittableRandom(seed);
                    boolean quick = style == Style.QUICK;
                    List<Line> lines = randomTalk(random, quick, goods, remembered);
                    List<Move> moves = TradeMoves.of(lines, quick, remembered, praised, random);
                    String what = style + ", " + goods + " goods, seed " + seed + ", before " + remembered + ": "
                            + sellers(moves);
                    checkMoves(lines, moves, quick, what);
                    checkNoRepeats(lines, moves, remembered, praised, what);
                    checkTimes(lines, moves, style, random, what);
                    String last = TradeMoves.lastHaggle(moves);
                    if (last != null) remembered = last;
                    praised = TradeMoves.lastPraise(moves);
                }
            }
        }
    }

    /** Laid out as TradesmanActivity.startTalk does. */
    static List<Line> randomTalk(RandomGenerator random, boolean quick, int goods, String remembered) {
        List<Line> lines = new ArrayList<>();
        if (random.nextBoolean()) lines.add(hello(false));
        if (random.nextBoolean()) lines.add(hello(true));
        List<Say> haggled = null;
        for (int number = 1; number <= goods; number++) {
            List<Say> haggle = NO_HAGGLE;
            if (!quick && random.nextFloat() < 0.4f) {
                List<List<Say>> open = TradeMoves.haggles(remembered, haggled);
                haggle = haggled = open.get(random.nextInt(open.size()));
            }
            lines.addAll(good(number, Good.values()[random.nextInt(3)], quick, haggle));
        }
        lines.add(thanks());
        return lines;
    }

    private static void checkMoves(List<Line> lines, List<Move> moves, boolean quick, String what) {
        assertEquals(lines.size(), moves.size(), what);
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Move move = moves.get(i);
            assertEquals(move.seller() == null, move.sellerTicks() == 0, what);
            assertEquals(0, move.sellerWait(), what);
            if (line.say() == Say.AGREE) {
                boolean full = line.goodNumber() == 1 && !quick;
                assertEquals(full ? "trade_deal" : "trade_deal_short", move.seller(), what);
                assertEquals(full ? MerchantTalk.AGREE : MerchantTalk.AGREE_SHORT, move.merchant(), what);
                assertEquals(move.sellerTicks(), merchantTicks(move), "they trade in step: " + what);
            } else if (line.say() == Say.THANKS) {
                assertEquals("trade_thanks", move.seller(), what);
                assertEquals(MerchantTalk.NOD, move.merchant(), what);
                assertTrue(merchantTicks(move) <= move.sellerTicks(), "his nod costs no time: " + what);
            } else if (line.merchant()) {
                assertNull(move.seller(), "he listens: " + what);
                assertNotNull(move.merchant(), what);
            } else {
                assertNull(move.merchant(), "the merchant listens: " + what);
                assertEquals(quick && line.say() == Say.PRICE, move.seller() == null, what);
            }
        }
    }

    private static void checkNoRepeats(List<Line> lines, List<Move> moves, String remembered, String praised, String what) {
        String before = null, haggle = remembered, shown = praised;
        for (int i = 0; i < moves.size(); i++) {
            String his = moves.get(i).seller();
            if (his == null) continue;
            assertNotEquals(before, his, "the same move straight after itself: " + what);
            before = his;
            if (HAGGLING.contains(his)) {
                assertNotEquals(haggle, his, "the same haggle twice running: " + what);
                haggle = his;
            }
            if (lines.get(i).say() == Say.SHOW) {
                assertNotEquals(shown, his, "the same praise twice running, after " + praised + ": " + what);
                shown = his;
            }
        }
    }

    /** With today's random pauses, no move is cut by the next line or by the end of the talk. */
    private static void checkTimes(List<Line> lines, List<Move> moves, Style style, RandomGenerator random, String what) {
        List<Integer> asked = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            int pause = 0;
            if (i > 0 && style == Style.QUICK) pause = random.nextInt(7);
            else if (i > 0 && random.nextInt(3) != 0) pause = 4 + random.nextInt(15);
            if (i > 0 && style == Style.INSPECTION && lines.get(i - 1).say() == Say.ASK) pause += 20 + random.nextInt(21);
            asked.add(pause);
        }
        int lineTicks = style == Style.QUICK ? QUICK_LINE : LINE;
        List<Integer> wants = wants(moves);
        List<Integer> pauses = TradeTalkTiming.pauses(lineTicks, wants, asked);
        int total = TradeTalkTiming.total(lineTicks, pauses);
        assertEquals(lines.size() + 1, pauses.size(), what);
        assertEquals(start(lines.size(), lineTicks, pauses), total, what);
        for (int i = 0; i < lines.size(); i++) {
            assertTrue(pauses.get(i) >= asked.get(i), "a pause got shorter: " + what);
            int next = i + 1 < lines.size() ? start(i + 1, lineTicks, pauses) : total;
            assertTrue(start(i, lineTicks, pauses) + wants.get(i) <= next, "line " + i + " is cut: " + what);
        }
    }
}
