package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Good;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Line;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Move;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Say;
import com.alex.test.village.villagers.tradesman.behavior.TradeScene.Step;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An acted sales talk from its first tick to its last: who does what when, and where the good is. */
class TradeSceneTest {

    private static final int LINE = 40, QUICK_LINE = 28;

    /** One good with both hellos; the sale is line 5. */
    private static final List<Line> ONE_GOOD = List.of(new Line(false, Say.HELLO, null, 0), new Line(true, Say.HELLO, null, 0),
            new Line(false, Say.SHOW, Good.HARD, 1), new Line(true, Say.ASK, Good.HARD, 1), new Line(false, Say.PRICE, Good.HARD, 1),
            new Line(true, Say.AGREE, Good.HARD, 1), new Line(false, Say.THANKS, null, 0));

    /** The talk's clock as ConverseActivity runs it: a line begins once and is settled first; what is due comes a tick early. */
    private static class Stage {
        final List<Line> lines;
        final List<Move> moves;
        final TradeScene scene;
        final ConversationScript script;
        final Set<Integer> fallThrough;
        final List<Integer> begun = new ArrayList<>(), sold = new ArrayList<>();
        final List<String> story = new ArrayList<>();
        int tick, line = -1;
        long world, due;
        boolean broken, sad, idle;

        Stage(List<Line> lines, List<Move> moves, int lineTicks, List<Integer> asked, Set<Integer> fallThrough) {
            this.lines = lines;
            this.moves = moves;
            this.fallThrough = fallThrough;
            scene = new TradeScene(lines, moves);
            script = new ConversationScript(lines.stream()
                    .map(l -> new ConversationScript.Line(!l.merchant(), ThoughtIcon.EMOTE_TALKING)).toList(),
                    lineTicks, TradeTalkTiming.pauses(lineTicks, TradeMoves.wants(moves), asked), List.of());
        }

        /** One tick; false once the talk is over. */
        boolean run() {
            if (broken) {
                broken = false;
                put(scene.next(), "again");
            }
            int index = script.indexAt(tick);
            if (index >= 0 && index != line) {
                line = index;
                begun.add(index);
                boolean fails = fallThrough.contains(index);
                if (lines.get(index).say() == Say.AGREE && !fails) sold.add(index);
                put(scene.act(index, fails), "line");
            }
            if (due > 0 && world >= due || line >= 0 && idle) {
                idle = false;
                put(scene.next(), "next");
            }
            world += sad && tick % 3 == 2 ? 2 : 1;          // a sad villager's work skips one tick in four, his clips do not
            return ++tick < script.startTick(script.size()) + 1;
        }

        /** A player has his window open: the talk stands still, the world does not, and his body is put to standing. */
        void window(int forTicks) {
            world += forTicks;
            idle = true;
        }

        void breakOff(int forTicks) {
            scene.breakOff();
            broken = true;
            due = 0;
            world += forTicks;
        }

        void put(Step step, String why) {
            due = step.ticks() == 0 ? 0 : world + step.ticks() - 1;
            story.add(tick + " " + (step.clip() == null ? "listens" : step.clip())
                    + (step.answer() == null ? "" : ", merchant " + step.answer()) + (step.good() ? ", good" : ""));
        }
    }

    private static Stage oneGood(Integer... fallThrough) {
        return new Stage(ONE_GOOD, TradeMoves.of(ONE_GOOD, false, null, null, new SplittableRandom(1)), LINE,
                Collections.nCopies(ONE_GOOD.size(), 0), Set.of(fallThrough));
    }

    // =========================================================================
    // One talk, tick by tick
    // =========================================================================

    @Test
    void aWholeTalk() {
        Stage stage = oneGood();
        while (stage.run());
        assertEquals(List.of("0 trade_greet", "53 listens", "54 listens, merchant GREET", "100 trade_present, good",
                "157 listens, good", "158 listens, merchant LOOK, good", "212 trade_price, good", "257 listens, good",
                "258 trade_deal, merchant AGREE, good", "339 listens", "340 trade_thanks, merchant NOD", "393 listens"), stage.story);
        assertEquals(List.of(5), stage.sold);
        assertEquals(395, stage.tick);
    }

    @Test
    void aSaleThatFallsThroughIsRefusedFirstAndHeTakesTheGoodBack() {
        Stage stage = oneGood(5);
        while (stage.run());
        assertEquals(List.of("258 listens, merchant REFUSE, good", "277 trade_nosale, good", "330 listens",
                "340 trade_thanks, merchant NOD", "393 listens"), stage.story.subList(8, stage.story.size()));
        assertEquals(List.of(), stage.sold);
    }

    @Test
    void inAShortDealHeGivesUpAtOnce() {
        List<Line> quick = List.of(new Line(false, Say.SHOW, Good.FOOD, 1), new Line(false, Say.PRICE, Good.FOOD, 1),
                new Line(true, Say.AGREE, Good.FOOD, 1), new Line(false, Say.THANKS, null, 0));
        Stage stage = new Stage(quick, TradeMoves.of(quick, true, null, null, new SplittableRandom(1)), QUICK_LINE,
                Collections.nCopies(4, 0), Set.of(2));
        while (stage.run());
        assertEquals(List.of("0 trade_sniff, good", "57 listens, good", "58 listens, good", "86 trade_nosale, merchant REFUSE, good",
                "136 trade_thanks, merchant NOD", "189 listens"), stage.story);
    }

    // =========================================================================
    // Broken off and taken up again
    // =========================================================================

    /** What he does right after a break at {@code tick}, and what the next line brings. */
    private static List<String> after(int tick, Integer... fallThrough) {
        Stage stage = oneGood(fallThrough);
        while (stage.tick < tick) stage.run();
        stage.breakOff(200);
        int before = stage.story.size();
        while (stage.run());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), stage.begun, "every line once");
        assertEquals(fallThrough.length == 0 ? List.of(5) : List.of(), stage.sold, "settled once or not at all");
        return stage.story.subList(before, before + 2);
    }

    @Test
    void afterABreakHeListensAndPlaysNothingTwice() {
        assertEquals(List.of("10 listens", "54 listens, merchant GREET"), after(10), "in his hello");
        assertEquals(List.of("120 listens, good", "158 listens, merchant LOOK, good"), after(120), "as he shows the good: it is back in his hand");
        assertEquals(List.of("220 listens, good", "258 trade_deal, merchant AGREE, good"), after(220), "before the deal");
        assertEquals(List.of("262 listens", "340 trade_thanks, merchant NOD"), after(262), "in the deal: it is sold, the good is gone");
        assertEquals(List.of("262 listens", "340 trade_thanks, merchant NOD"), after(262, 5), "in a refusal: no late giving up");
    }

    // =========================================================================
    // A sad villager, a player's window
    // =========================================================================

    /** His talk takes a third longer than his clips count on: each move plays once and to its end, then he listens. */
    @Test
    void aSadVillagersMovesAreNeitherCutNorPlayedTwice() {
        Stage stage = oneGood();
        stage.sad = true;
        while (stage.run());
        assertEquals(List.of("0 trade_greet", "40 listens", "54 listens, merchant GREET", "100 trade_present, good",
                "143 listens, good", "158 listens, merchant LOOK, good", "212 trade_price, good", "246 listens, good",
                "258 trade_deal, merchant AGREE, good", "319 listens", "340 trade_thanks, merchant NOD", "380 listens"), stage.story);
        assertEquals(395 * 4 / 3, stage.world, 1);
    }

    @Test
    void afterAPlayersWindowHeListensAndGoesOnWithTheNextLine() {
        Stage stage = oneGood();
        while (stage.tick < 220) stage.run();
        stage.window(1);
        int before = stage.story.size();
        while (stage.run());
        assertEquals(List.of("220 listens, good", "258 trade_deal, merchant AGREE, good"), stage.story.subList(before, before + 2));
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), stage.begun);
        assertEquals(List.of(5), stage.sold);
    }

    // =========================================================================
    // Every talk there can be
    // =========================================================================

    /** Checks each step as it comes, against a plain count of what was shown and what was dealt with. */
    private static final class Checked extends Stage {
        final String what;
        String clip;
        long clipFrom;
        int clipTicks;
        boolean cut, onTable, dealing, listening = true;

        Checked(List<Line> lines, List<Move> moves, int lineTicks, List<Integer> asked, Set<Integer> fallThrough, String what) {
            super(lines, moves, lineTicks, asked, fallThrough);
            this.what = what;
        }

        @Override
        void breakOff(int forTicks) {
            super.breakOff(forTicks);
            if (dealing) onTable = dealing = false;
            cut = true;
        }

        @Override
        void window(int forTicks) {
            super.window(forTicks);
            cut = true;
        }

        @Override
        void put(Step step, String why) {
            super.put(step, why);
            String at = what + ", tick " + tick + ": " + story;
            Say say = lines.get(Math.max(0, line)).say();
            if (why.equals("line")) {
                if (dealing && say != Say.AGREE) onTable = dealing = false;
                if (say == Say.SHOW) onTable = true;
                dealing = say == Say.AGREE;
                boolean fails = fallThrough.contains(line);
                assertEquals(fails ? MerchantTalk.REFUSE : moves.get(line).merchant(), step.answer(), at);
                if (!fails) assertEquals(moves.get(line).seller(), step.clip(), at);
            } else {
                assertNull(step.answer(), "only a line has him answer: " + at);
                if (step.clip() == null && dealing) onTable = dealing = false;
                if (why.equals("again") || !fallThrough.contains(line)) assertNull(step.clip(), at);
            }
            assertEquals(line >= 0 && onTable, step.good(), at);
            assertEquals(step.clip() == null && step.ticks() == 0, due == 0, at);
            if (step.clip() != null) {
                assertTrue(listening || !step.clip().equals(clip), "the same move straight after itself does not begin anew: " + at);
                // The giving up in a short deal is 4 ticks longer than its line, by design.
                long over = clipFrom + clipTicks + TradeTalkTiming.JOIN - ("trade_nosale".equals(clip) ? 4 : 1);
                assertTrue(clip == null || cut || world >= over, "cut short: " + at);
                clip = step.clip();
                clipFrom = world;
                clipTicks = step.ticks() - TradeTalkTiming.JOIN;
                cut = false;
            }
            listening = step.clip() == null;
        }
    }

    @Test
    void everyTalkIsActedFromTheFirstLineToTheLast() {
        for (boolean quick : new boolean[] {false, true}) for (int goods = 1; goods <= 6; goods++) {
            String remembered = null;
            for (int seed = 0; seed < 300; seed++) {
                RandomGenerator random = new SplittableRandom(seed);
                List<Line> lines = TradeMovesTest.randomTalk(random, quick, goods, remembered);
                List<Move> moves = TradeMoves.of(lines, quick, remembered, null, random);
                List<Integer> deals = IntStream.range(0, lines.size()).filter(i -> lines.get(i).say() == Say.AGREE).boxed().toList();
                Set<Integer> fallThrough = new HashSet<>();
                for (int deal : deals) if (random.nextInt(4) == 0) fallThrough.add(deal);
                List<Integer> asked = lines.stream().map(l -> random.nextInt(30)).toList();
                boolean breaks = seed % 2 == 1, windows = seed % 5 == 4;
                Checked stage = new Checked(lines, moves, quick ? QUICK_LINE : LINE, asked, fallThrough,
                        goods + " goods, quick " + quick + ", seed " + seed);
                stage.sad = seed % 4 >= 2;
                do {
                    if (breaks && stage.tick > 0 && random.nextInt(60) == 0) stage.breakOff(random.nextInt(400));
                    else if (windows && stage.tick > 0 && random.nextInt(90) == 0) stage.window(random.nextInt(400));
                } while (stage.run());

                assertEquals(IntStream.range(0, lines.size()).boxed().toList(), stage.begun, "every line once: " + stage.what);
                assertEquals(deals.stream().filter(deal -> !fallThrough.contains(deal)).toList(), stage.sold, stage.what);
                assertFalse(stage.onTable, stage.what);
                assertTrue(stage.listening, "nothing is cut by the end: " + stage.what + stage.story);
                assertNotEquals(0, stage.story.size());
                String last = TradeMoves.lastHaggle(moves);
                if (last != null) remembered = last;
            }
        }
    }

    @Test
    void aMoveForEveryLine() {
        assertThrows(IllegalArgumentException.class, () -> new TradeScene(ONE_GOOD, List.of()));
        assertEquals(new Step(null, 0, null, false), new TradeScene(List.of(), List.of()).next(), "nothing said, nothing shown");
    }
}
