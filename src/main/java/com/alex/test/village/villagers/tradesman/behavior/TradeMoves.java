package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.merchant.MerchantTalk;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * Which move the Tradesman and the merchant play on each line of a sales talk (docs/features/tradesman/
 * 2026-12-21-tradesman-animations.plan.md). Only the looks: the talk, its prices and the moment a sale closes are
 * decided before. {@link TradeTalkTiming} makes room for the moves.
 *
 * <p>The first good gets the big show and the full deal. Later goods, and all of a quick trade, get a praise that
 * suits the good and the short deal, so a long haul does not drag. He never praises two goods running with the same
 * move, nor haggles twice running with the same one, not even from one talk to the next.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class TradeMoves {

    /**
     * What a line says. SHOW, PRICE, COUNTER, IDEA, PRIDE and THANKS are the Tradesman's, both say HELLO, the rest
     * is the merchant's.
     */
    public enum Say {
        HELLO, SHOW, ASK, PRICE, DOUBT, REFUSE, COUNTER, IDEA, PRIDE, AGREE, THANKS;

        /** Whether the merchant says it. Not for HELLO, which both do. */
        boolean merchants() { return this == ASK || this == DOUBT || this == REFUSE || this == AGREE; }
    }

    /** How a good can be praised. HARD: logs, planks, stone, metal, to knock on. FOOD: food and crops, to sniff at. */
    public enum Good { HARD, FOOD, OTHER }

    /**
     * One line of the talk.
     *
     * @param good       the good it is about; null for a hello and the thanks
     * @param goodNumber 1 for the first good of the talk, 2 for the next; 0 for a hello and the thanks
     */
    public record Line(boolean merchant, Say say, @Nullable Good good, int goodNumber) {}

    /**
     * What the two play on one line.
     *
     * @param seller     his clip by name, a {@link VillagerAnimationState#isTrade} state in lower case; null: he only listens
     * @param merchant   the merchant's answer, which knows its own length; null: he only listens
     * @param sellerWait ticks into the line before the seller's clip starts; only ever more than 0 in {@link #failed}
     */
    public record Move(@Nullable String seller, @Nullable MerchantTalk merchant, int sellerTicks, int sellerWait) {}

    private static final Move LISTEN = new Move(null, null, 0, 0);
    private static final Move GREET = seller(VillagerAnimationState.TRADE_GREET);
    private static final Move PRESENT = seller(VillagerAnimationState.TRADE_PRESENT);
    private static final Move KNOCK = seller(VillagerAnimationState.TRADE_KNOCK);
    private static final Move SNIFF = seller(VillagerAnimationState.TRADE_SNIFF);
    private static final Move POLISH = seller(VillagerAnimationState.TRADE_POLISH);
    private static final Move NAME_PRICE = seller(VillagerAnimationState.TRADE_PRICE);
    private static final Move HEART = seller(VillagerAnimationState.TRADE_HEART);
    private static final Move SECRET = seller(VillagerAnimationState.TRADE_SECRET);
    private static final Move WALKAWAY = seller(VillagerAnimationState.TRADE_WALKAWAY);
    private static final Move PROUD = seller(VillagerAnimationState.TRADE_PROUD);
    private static final Move DEAL = both(VillagerAnimationState.TRADE_DEAL, MerchantTalk.AGREE, 0);
    private static final Move DEAL_SHORT = both(VillagerAnimationState.TRADE_DEAL_SHORT, MerchantTalk.AGREE_SHORT, 0);
    private static final Move THANK = both(VillagerAnimationState.TRADE_THANKS, MerchantTalk.NOD, 0);

    /** The moves he haggles with. */
    private static final List<Move> HAGGLING = List.of(HEART, SECRET, WALKAWAY, PROUD);
    /** The moves he shows a good with. */
    private static final List<Move> PRAISING = List.of(PRESENT, KNOCK, SNIFF, POLISH);

    private static final List<List<Say>> HAGGLES = List.of(
            List.of(Say.DOUBT, Say.IDEA),
            List.of(Say.REFUSE, Say.COUNTER, Say.DOUBT, Say.IDEA),
            List.of(Say.REFUSE, Say.SHOW, Say.DOUBT, Say.PRIDE));

    /** Ticks he listens to the refusal before he gives up, in a line planned for the full deal: that one has the time. */
    private static final int SEES_THE_REFUSAL = 20;

    private TradeMoves() {}

    private static Move seller(VillagerAnimationState clip) {
        return both(clip, null, 0);
    }

    private static Move merchant(MerchantTalk talk) {
        return new Move(null, talk, 0, 0);
    }

    /** His clip is as long as {@link VillagerAnimationState#cycleTicks} says, so its length stands in one place. */
    private static Move both(VillagerAnimationState clip, @Nullable MerchantTalk talk, int sellerWait) {
        return new Move(clip.name().toLowerCase(Locale.ROOT), talk, VillagerAnimationState.cycleTicks(clip), sellerWait);
    }

    /**
     * The ways a price can be haggled over, one to be picked: what is said between the price and the deal, the
     * merchant first, then in turns. A PRIDE line has only the proud move, so its way is left out right after one.
     *
     * @param lastHaggle his last haggling move in the talks before ({@link #lastHaggle}), null for none
     * @param before     the way picked for an earlier good of this talk, null for none
     */
    public static List<List<Say>> haggles(@Nullable String lastHaggle, @Nullable List<Say> before) {
        boolean proudLast = before == null ? PROUD.seller().equals(lastHaggle) : before.contains(Say.PRIDE);
        return proudLast ? HAGGLES.stream().filter(way -> !way.contains(Say.PRIDE)).toList() : HAGGLES;
    }

    /**
     * One move for each line.
     *
     * @param quick      a quick trade: its lines are too short for the big moves
     * @param lastHaggle his last haggling move in the talks before, null for none
     * @param lastPraise his last praising move in the talks before ({@link #lastPraise}), null for none
     */
    public static List<Move> of(List<Line> lines, boolean quick, @Nullable String lastHaggle, @Nullable String lastPraise,
                                RandomGenerator random) {
        List<Move> moves = new ArrayList<>();
        String haggled = lastHaggle, praised = lastPraise;
        boolean firstShown = false;
        for (Line line : lines) {
            boolean big = line.goodNumber() == 1 && !quick;
            Move move = switch (line.say()) {
                case HELLO -> line.merchant() ? merchant(MerchantTalk.GREET) : GREET;
                case SHOW -> firstShown ? praise(line.good(), null, praised, random)
                        : praise(line.good(), quick ? praises(line.good()).get(0) : PRESENT, praised, random);
                case ASK -> merchant(MerchantTalk.LOOK);
                case PRICE -> quick ? LISTEN : NAME_PRICE;
                case DOUBT -> merchant(MerchantTalk.DOUBT);
                case REFUSE -> merchant(MerchantTalk.REFUSE);
                case COUNTER -> either(WALKAWAY, HEART, haggled, random);
                case IDEA -> either(HEART, SECRET, haggled, random);
                case PRIDE -> PROUD;
                case AGREE -> big ? DEAL : DEAL_SHORT;
                case THANKS -> THANK;
            };
            if (HAGGLING.contains(move)) haggled = move.seller();
            if (line.say() == Say.SHOW) {
                praised = move.seller();
                firstShown = true;
            }
            moves.add(move);
        }
        return moves;
    }

    /** The praises that suit a good, the one made for it first. */
    private static List<Move> praises(Good good) {
        return switch (good) {
            case HARD -> List.of(KNOCK, POLISH, PRESENT);
            case FOOD -> List.of(SNIFF, PRESENT);
            case OTHER -> List.of(POLISH, PRESENT);
        };
    }

    /** {@code best}, or any that suits the good (null: no matter which), but never {@code last}. */
    private static Move praise(Good good, @Nullable Move best, @Nullable String last, RandomGenerator random) {
        if (best != null && !best.seller().equals(last)) return best;
        List<Move> open = praises(good).stream().filter(way -> !way.seller().equals(last)).toList();
        return open.get(random.nextInt(open.size()));
    }

    /** The names of the praises that suit {@code good}. */
    static List<String> praiseNames(Good good) { return praises(good).stream().map(Move::seller).toList(); }

    private static Move either(Move one, Move other, @Nullable String last, RandomGenerator random) {
        if (one.seller().equals(last)) return other;
        if (other.seller().equals(last)) return one;
        return random.nextBoolean() ? one : other;
    }

    /** What each line needs from its start until both are done with their moves, for {@link TradeTalkTiming#pauses}. */
    public static List<Integer> wants(List<Move> moves) {
        return moves.stream().map(move -> TradeTalkTiming.wants(move.sellerTicks(),
                move.merchant() == null ? 0 : move.merchant().ticks())).toList();
    }

    /** His last haggling move in a talk, to remember for the next; null if there was none (then keep the old one). */
    @Nullable
    public static String lastHaggle(List<Move> moves) { return last(moves, HAGGLING); }

    /** The same for his last praising move. */
    @Nullable
    public static String lastPraise(List<Move> moves) { return last(moves, PRAISING); }

    @Nullable
    private static String last(List<Move> moves, List<Move> of) {
        String last = null;
        for (Move move : moves) {
            if (of.contains(move)) last = move.seller();
        }
        return last;
    }

    /**
     * What plays instead of the deal when the sale falls through. That shows only once its line has begun, so this
     * has to fit the time planned for the deal; in a short one the last 4 ticks go to the next move.
     */
    public static Move failed(boolean fullDealLine) {
        return both(VillagerAnimationState.TRADE_NOSALE, MerchantTalk.REFUSE, fullDealLine ? SEES_THE_REFUSAL : 0);
    }
}
