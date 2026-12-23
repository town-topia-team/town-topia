package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.MerchantTalk;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Runs the planned moves of an acted sales talk ({@link TradeMoves}): what the Tradesman does as a line begins, what
 * follows once his move is over, and whether the good they talk about is in his fist. Only the looks: a sale is settled
 * before {@link #act} hears of it, and nothing here can settle one.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it. {@link TradeActor} puts it on the two figures.
 */
final class TradeScene {

    /**
     * What happens now.
     *
     * @param clip   the move he begins; null: he stands and listens
     * @param ticks  after so many, {@link #next} says how it goes on; 0: he listens until the next line
     * @param answer the merchant's answer that begins with it; null: none begins, one that is on goes on
     * @param good   the good they talk about is in his fist (his clip takes it out of there in a deal)
     */
    record Step(@Nullable String clip, int ticks, @Nullable MerchantTalk answer, boolean good) {}

    private final List<TradeMoves.Line> lines;
    private final List<TradeMoves.Move> moves;

    private int line = -1;
    /** The move of this line is over, or was broken off: what a deal was about has left his fist. */
    private boolean over;
    /** The move he begins once he has listened a moment (a sale that fell through); null for none. */
    @Nullable private TradeMoves.Move waiting;

    /** {@code moves}: what {@link TradeMoves#of} picked for {@code lines}. */
    TradeScene(List<TradeMoves.Line> lines, List<TradeMoves.Move> moves) {
        if (lines.size() != moves.size()) throw new IllegalArgumentException(lines.size() + " lines, " + moves.size() + " moves");
        this.lines = List.copyOf(lines);
        this.moves = List.copyOf(moves);
    }

    /** Line {@code index} begins. {@code fellThrough}: it was to close a sale, and there was none. */
    Step act(int index, boolean fellThrough) {
        line = index;
        over = false;
        waiting = null;
        TradeMoves.Move move = moves.get(index);
        if (fellThrough) move = TradeMoves.failed(move.merchant() == MerchantTalk.AGREE);
        if (move.sellerWait() == 0) return begin(move, move.merchant());
        waiting = move;
        return new Step(null, move.sellerWait(), move.merchant(), good());
    }

    /** His move is over, or the talk goes on after a break: what he does until the next line. */
    Step next() {
        if (waiting != null) {
            TradeMoves.Move move = waiting;
            waiting = null;
            return begin(move, null);
        }
        over = true;
        return new Step(null, 0, null, good());
    }

    /** The talk breaks off, for now or for good. What was on is not taken up again: {@link #next} has him listen. */
    void breakOff() {
        waiting = null;
        over = true;
    }

    private Step begin(TradeMoves.Move move, @Nullable MerchantTalk answer) {
        return new Step(move.seller(), move.seller() == null ? 0 : move.sellerTicks() + TradeTalkTiming.JOIN, answer, good());
    }

    /** He holds what he showed last until the deal about it is over. */
    private boolean good() {
        for (int i = line; i >= 0; i--) {
            TradeMoves.Say say = lines.get(i).say();
            if (say == TradeMoves.Say.SHOW) return true;
            if (say == TradeMoves.Say.AGREE && (i < line || over)) return false;
        }
        return false;
    }
}
