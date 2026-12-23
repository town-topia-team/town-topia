package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Good;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Line;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Move;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Say;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * The talk {@link TradeShow} puts on: three goods, one after the other, with every way a price can be haggled over, all
 * four moves he haggles with, every praise that suits the goods, the full deal, the short one, and a sale that falls
 * through. Written out here, where a real talk draws lots, so one look shows it all. No Minecraft classes, so the JUnit
 * tests can reach it.
 */
final class ShowTalk {

    private static final Set<String> HAGGLING = Set.of("trade_heart", "trade_secret", "trade_walkaway", "trade_proud");

    private ShowTalk() {}

    static List<Line> lines(Good first, Good second, Good third) {
        List<Line> lines = new ArrayList<>(List.of(new Line(false, Say.HELLO, null, 0), new Line(true, Say.HELLO, null, 0)));
        about(lines, first, 1, Say.SHOW, Say.ASK, Say.PRICE, Say.REFUSE, Say.SHOW, Say.DOUBT, Say.PRIDE, Say.AGREE);
        about(lines, second, 2, Say.SHOW, Say.ASK, Say.PRICE, Say.REFUSE, Say.COUNTER, Say.DOUBT, Say.IDEA, Say.AGREE);
        about(lines, third, 3, Say.SHOW, Say.ASK, Say.PRICE, Say.DOUBT, Say.IDEA, Say.AGREE);
        lines.add(new Line(false, Say.THANKS, null, 0));
        return lines;
    }

    private static void about(List<Line> lines, Good good, int number, Say... says) {
        for (Say say : says) lines.add(new Line(say.merchants(), say, good, number));
    }

    /** The sale of the last good falls through. */
    static boolean fallsThrough(Line line) { return line.say() == Say.AGREE && line.goodNumber() == 3; }

    /** Picked as in a real talk, until all four moves he haggles with and every praise that suits the goods are in it. */
    static List<Move> moves(List<Line> lines, RandomGenerator random) {
        Set<String> wanted = new HashSet<>(HAGGLING);
        for (Line line : lines) if (line.good() != null) wanted.addAll(TradeMoves.praiseNames(line.good()));
        List<Move> moves = TradeMoves.of(lines, false, null, null, random);
        for (int i = 0; i < 1000 && !hasAll(moves, wanted); i++) moves = TradeMoves.of(lines, false, null, null, random);
        return moves;
    }

    private static boolean hasAll(List<Move> moves, Set<String> wanted) {
        return moves.stream().map(Move::seller).collect(Collectors.toSet()).containsAll(wanted);
    }
}
