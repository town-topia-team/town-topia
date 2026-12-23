package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Good;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Line;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Move;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Say;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The scene of {@code /villager tradesman scene} has everything in it a sale can show. */
class ShowTalkTest {

    private static final Set<String> ALL = Set.of("trade_greet", "trade_present", "trade_knock", "trade_sniff", "trade_polish",
            "trade_price", "trade_heart", "trade_secret", "trade_walkaway", "trade_proud", "trade_deal", "trade_deal_short", "trade_thanks");

    @Test
    void everyMoveOfASaleIsInIt() {
        List<Line> lines = ShowTalk.lines(Good.HARD, Good.FOOD, Good.HARD);
        for (int seed = 0; seed < 500; seed++) {
            Set<String> seen = ShowTalk.moves(lines, new SplittableRandom(seed)).stream().map(Move::seller)
                    .filter(clip -> clip != null).collect(Collectors.toCollection(TreeSet::new));
            assertEquals(new TreeSet<>(ALL), seen, "seed " + seed);
        }
    }

    @Test
    void withOneGoodForAllHeStillHagglesInEveryWay() {
        for (Good good : Good.values()) {
            List<Line> lines = ShowTalk.lines(good, good, good);
            Set<String> seen = ShowTalk.moves(lines, new SplittableRandom(7)).stream().map(Move::seller).collect(Collectors.toSet());
            assertTrue(seen.containsAll(Set.of("trade_heart", "trade_secret", "trade_walkaway", "trade_proud")), good + " " + seen);
        }
    }

    @Test
    void itIsLaidOutLikeARealTalk() {
        List<Line> lines = ShowTalk.lines(Good.HARD, Good.FOOD, Good.OTHER);
        assertEquals(List.of(Say.HELLO, Say.HELLO), lines.subList(0, 2).stream().map(Line::say).toList());
        assertEquals(Say.THANKS, lines.get(lines.size() - 1).say());
        assertEquals(3, lines.stream().filter(line -> line.say() == Say.AGREE).count());
        assertEquals(1, lines.stream().filter(ShowTalk::fallsThrough).count(), "one sale comes to nothing");
        for (Line line : lines) if (line.say() != Say.HELLO) assertEquals(line.say().merchants(), line.merchant(), line + "");
        List<Integer> pauses = TradeTalkTiming.pauses(40, TradeMoves.wants(ShowTalk.moves(lines, new SplittableRandom(1))),
                java.util.Collections.nCopies(lines.size(), 0));
        int ticks = TradeTalkTiming.total(40, pauses);
        assertTrue(ticks > 20 * 50 && ticks < 20 * 90, ticks + " ticks: long enough to show it all, short enough to watch");
    }
}
