package com.alex.test.village.social;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * What a villager does with his body in a talk: one move for each {@link ThoughtIcon} he shows, one reaction for the
 * other, two ways of listening. The clips are in {@code animations/talk.animation.json}, each standing ({@link Move#clip})
 * and on a chair ({@link Move#seatedClip}). When they start is {@link TalkPart}'s business.
 *
 * <p>No Minecraft in here (plain JUnit tests).
 */
public final class TalkMoves {

    /** The gesture track's blend from the pose on screen into a clip, in clip ticks, before the clip's own first frame. */
    public static final int BLEND_TICKS = 6;
    /** The longest a speaker's move may be (2.7 s): he has to be free again soon after the other's line began. */
    public static final int LONGEST_MOVE_TICKS = 54;

    public enum Kind {
        /** Goes with a line of his own. */
        SPEAK,
        /** Goes with the other's line. */
        REACT,
        /** Loops while he does neither. */
        LISTEN,
        /** One side of a move the two make together, standing one block apart ({@link TalkTouch}). */
        PAIR
    }

    /**
     * Every move, named as its {@link VillagerAnimationState}; the clip has the same name in lower case. The number is
     * the clip's length in ticks, without the blend: TalkClipsTest compares it with the file, so a clip made longer or
     * shorter is changed here.
     */
    public enum Move {
        // feelings
        TALK_HELLO(50), TALK_BYE(54), TALK_CHAT_A(48), TALK_CHAT_B(52), TALK_ASK(48), TALK_IDEA(52), TALK_PUZZLED(54),
        TALK_YES(52), TALK_NO(50), TALK_LAUGH(54), TALK_ANGRY(54), TALK_SORRY(54), TALK_THANKS(50), TALK_RELIEF(52),
        TALK_LOVE(54), TALK_SAD(54), TALK_SHOCK(50), TALK_SCARED(53), TALK_GOSSIP(54), TALK_PROUD(54), TALK_CHEER(52),
        TALK_YUCK(53), TALK_TIRED(54),
        // the subject, mimed
        MIME_HUNGRY(54), MIME_EAT(54), MIME_SLEEP(54), MIME_HOUSE(54), MIME_CHOP(54), MIME_DIG(54), MIME_HAMMER(54),
        MIME_EMPTY(54), MIME_SOW(54), MIME_ANIMAL(54), MIME_COINS(54), MIME_BOOK(54), MIME_FIDDLE(54), MIME_SWORD(54),
        MIME_BOW(54), MIME_MAGIC(54), MIME_BANDAGE(54), MIME_MAYOR(54), MIME_BABY(54), MIME_WEATHER(54),
        // listening
        LISTEN_A(100, Kind.LISTEN), LISTEN_B(100, Kind.LISTEN),
        REACT_NOD(18, Kind.REACT), REACT_LAUGH(26, Kind.REACT), REACT_GASP(24, Kind.REACT), REACT_AWW(28, Kind.REACT),
        // the two together; standing only, there is no _sit
        PAIR_SHAKE(48, Kind.PAIR), PAIR_FIVE(32, Kind.PAIR), PAIR_PAT(48, Kind.PAIR), PAIR_PATTED(48, Kind.PAIR),
        PAIR_HUG(52, Kind.PAIR);

        private final int ticks;
        private final Kind kind;

        Move(int ticks) { this(ticks, Kind.SPEAK); }

        Move(int ticks, Kind kind) {
            this.ticks = ticks;
            this.kind = kind;
        }

        /** The clip's length in ticks at normal pace, the blend into it not counted. */
        public int ticks() { return ticks; }
        public Kind kind() { return kind; }
        public String clip() { return name().toLowerCase(Locale.ROOT); }
        /** The same move from the hips up, for a villager on a chair. */
        public String seatedClip() { return clip() + "_sit"; }
        public VillagerAnimationState state() { return VillagerAnimationState.valueOf(name()); }

        /** Ticks from the word go until the clip is over: blend and clip, at {@code pace}. */
        public int lasts(float pace) { return (int) Math.ceil((BLEND_TICKS + ticks) / pace); }
    }

    /** Built on first use, not in {@link Move}: the states ask this class for their lengths. */
    private static final class ByState {
        private static final Map<VillagerAnimationState, Move> MOVES = new EnumMap<>(VillagerAnimationState.class);
        static {
            for (Move move : Move.values()) MOVES.put(move.state(), move);
        }
    }

    /** The move a state plays, or null for a state that is not from a talk. */
    @Nullable
    public static Move of(VillagerAnimationState state) { return ByState.MOVES.get(state); }

    /** What a villager acts out as he shows {@code icon}. A greeting is a wave only where {@link #greeting} says so. */
    public static Move of(ThoughtIcon icon) {
        return switch (icon) {
            case EMOTE_GREETING -> Move.TALK_HELLO;
            case EMOTE_TALKING -> Move.TALK_CHAT_A;
            case EMOTE_QUESTION -> Move.TALK_ASK;
            case EMOTE_IDEA -> Move.TALK_IDEA;
            case EMOTE_CONFUSION, EMOTE_DOUBT, STATUS_STUCK -> Move.TALK_PUZZLED;
            case EMOTE_AGREE, STATUS_SATISFIED -> Move.TALK_YES;
            case EMOTE_DISAGREE -> Move.TALK_NO;
            case EMOTE_LAUGHTER, STATUS_HAPPY -> Move.TALK_LAUGH;
            case EMOTE_ANGER -> Move.TALK_ANGRY;
            case EMOTE_APOLOGY -> Move.TALK_SORRY;
            case EMOTE_GRATITUDE -> Move.TALK_THANKS;
            case EMOTE_RELIEF -> Move.TALK_RELIEF;
            case EMOTE_LOVE, EMOTE_ADMIRATION -> Move.TALK_LOVE;
            case STATUS_SAD, STATUS_LONELY, EMOTE_HEARTBREAK -> Move.TALK_SAD;
            case EMOTE_SURPRISED -> Move.TALK_SHOCK;
            case STATUS_AFRAID, STATUS_FLEEING, EMOTE_WARNING -> Move.TALK_SCARED;
            case EMOTE_GOSSIP -> Move.TALK_GOSSIP;
            case EMOTE_PRIDE -> Move.TALK_PROUD;
            case EMOTE_CELEBRATION -> Move.TALK_CHEER;
            case EMOTE_DISGUST, EMOTE_ENVY -> Move.TALK_YUCK;
            case EMOTE_BOREDOM, STATUS_SLEEPY, STATUS_EXHAUSTED -> Move.TALK_TIRED;
            case STATUS_HUNGRY, STATUS_STARVING, STATUS_NO_FOOD -> Move.MIME_HUNGRY;
            case TOPIC_FOOD, TOPIC_COOKING -> Move.MIME_EAT;
            case TOPIC_BED, STATUS_NO_BED -> Move.MIME_SLEEP;
            case TOPIC_HOME, TOPIC_BUILDING, STATUS_OVERCROWDED -> Move.MIME_HOUSE;
            case TOPIC_WOOD, STATUS_NO_TREES -> Move.MIME_CHOP;
            case TOPIC_MINING -> Move.MIME_DIG;
            case TOPIC_SMITHING, TOPIC_TOOLS, TOPIC_WORK -> Move.MIME_HAMMER;
            case STATUS_NO_TOOLS, STATUS_NO_WORK -> Move.MIME_EMPTY;
            case TOPIC_FARMING, TOPIC_NATURE -> Move.MIME_SOW;
            case TOPIC_LIVESTOCK -> Move.MIME_ANIMAL;
            case TOPIC_TRADING, TOPIC_STORAGE -> Move.MIME_COINS;
            case TOPIC_LEARNING -> Move.MIME_BOOK;
            case TOPIC_MUSIC -> Move.MIME_FIDDLE;
            case TOPIC_GUARDING -> Move.MIME_SWORD;
            case TOPIC_ARCHERY -> Move.MIME_BOW;
            case TOPIC_ENCHANTING -> Move.MIME_MAGIC;
            case TOPIC_HEALING, STATUS_INJURED -> Move.MIME_BANDAGE;
            case TOPIC_MAYOR -> Move.MIME_MAYOR;
            case TOPIC_FAMILY -> Move.MIME_BABY;
            case TOPIC_WEATHER -> Move.MIME_WEATHER;
        };
    }

    /**
     * A greeting by its place in a talk of {@code lines}: the opening pair and the last two lines of a visit, otherwise
     * the first and the last line, and only between two who have not met yet today ({@code strangers}). Anywhere else he
     * just talks on.
     */
    public static Move greeting(int index, int lines, boolean visit, boolean strangers) {
        if (visit ? index <= 1 : strangers && index == 0) return Move.TALK_HELLO;
        if (visit ? index >= lines - 2 : strangers && index == lines - 1) return Move.TALK_BYE;
        return Move.TALK_CHAT_A;
    }

    /** What the one who listens does about {@code icon}. */
    public static Move reaction(ThoughtIcon icon) {
        return switch (icon) {
            case EMOTE_LAUGHTER, STATUS_HAPPY, EMOTE_CELEBRATION, TOPIC_LIVESTOCK, TOPIC_MAYOR -> Move.REACT_LAUGH;
            case EMOTE_SURPRISED, STATUS_AFRAID, STATUS_FLEEING, EMOTE_WARNING, EMOTE_ANGER, STATUS_INJURED, EMOTE_GOSSIP,
                 EMOTE_DISGUST -> Move.REACT_GASP;
            case STATUS_SAD, STATUS_LONELY, EMOTE_HEARTBREAK, EMOTE_LOVE, EMOTE_ADMIRATION, EMOTE_APOLOGY, TOPIC_FAMILY,
                 STATUS_HUNGRY, STATUS_STARVING, STATUS_NO_FOOD, STATUS_NO_BED, STATUS_EXHAUSTED -> Move.REACT_AWW;
            default -> Move.REACT_NOD;
        };
    }

    /** What people standing around do about {@code icon}; null: they only listen. Their share is a joke, a cheer, a shock and a sad word. */
    @Nullable
    public static Move onlookerReaction(ThoughtIcon icon) {
        return switch (of(icon)) {
            case TALK_LAUGH, TALK_CHEER, MIME_ANIMAL, MIME_MAYOR -> Move.REACT_LAUGH;
            case TALK_SHOCK, TALK_SCARED, TALK_ANGRY -> Move.REACT_GASP;
            case TALK_SAD -> Move.REACT_AWW;
            case TALK_IDEA, TALK_PROUD -> Move.REACT_NOD;
            default -> null;
        };
    }

    /** The move nearest in mood, for one who has just made {@code move} and would make it again. */
    public static Move neighbour(Move move) {
        return switch (move) {
            case TALK_CHAT_A, TALK_GOSSIP, TALK_BYE -> Move.TALK_CHAT_B;
            case TALK_ASK, TALK_NO -> Move.TALK_PUZZLED;
            case TALK_PUZZLED -> Move.TALK_ASK;
            case TALK_IDEA, TALK_CHEER -> Move.TALK_PROUD;
            case TALK_PROUD, TALK_LAUGH -> Move.TALK_CHEER;
            case TALK_YES -> Move.TALK_RELIEF;
            case TALK_RELIEF -> Move.TALK_YES;
            case TALK_ANGRY, TALK_YUCK -> Move.TALK_NO;
            case TALK_SORRY, TALK_TIRED -> Move.TALK_SAD;
            case TALK_SAD -> Move.TALK_SORRY;
            case TALK_THANKS -> Move.TALK_LOVE;
            case TALK_LOVE -> Move.TALK_THANKS;
            case TALK_SHOCK -> Move.TALK_SCARED;
            case TALK_SCARED -> Move.TALK_SHOCK;
            case REACT_LAUGH, REACT_GASP, REACT_AWW, REACT_NOD -> Move.REACT_NOD;     // after a nod he only listens
            case PAIR_SHAKE, PAIR_FIVE, PAIR_PAT, PAIR_PATTED, PAIR_HUG -> move;       // never two in a row (TalkTouch)
            default -> Move.TALK_CHAT_A;                      // a subject mimed a moment ago: he talks on about it
        };
    }

    /**
     * What becomes of {@code move} while he holds up a thing for the other to see, in his right hand: only moves that carry
     * it well. Whatever he would mime, the thing itself shows: he holds it out. The one rule for this, for every talk.
     */
    public static Move withThing(Move move) {
        return switch (move) {
            case TALK_ASK, TALK_THANKS, TALK_CHAT_A, TALK_CHAT_B, REACT_NOD, LISTEN_A -> move;
            case REACT_LAUGH, REACT_GASP, REACT_AWW -> Move.REACT_NOD;
            case LISTEN_B -> Move.LISTEN_A;                  // a hand at the chin
            case TALK_YES, TALK_NO, TALK_PUZZLED, TALK_IDEA, TALK_RELIEF, TALK_GOSSIP, TALK_PROUD -> Move.TALK_CHAT_B;
            case TALK_HELLO, TALK_BYE, TALK_LOVE, TALK_LAUGH, TALK_CHEER, TALK_ANGRY, TALK_SORRY, TALK_SAD, TALK_SHOCK,
                 TALK_SCARED, TALK_YUCK, TALK_TIRED -> Move.TALK_CHAT_A;
            default -> Move.TALK_ASK;                        // every mime
        };
    }

    /**
     * What becomes of {@code move} while the two are nearer than {@link TalkRoom#CLOSE}, so also right after a touch: only
     * moves that stay out of somebody one block (16 px) in front of him who listens. Measured from the clips: at most 1 px
     * into him, standing, in plain clothes. Whoever makes a clip lean further out measures it again. The one rule for this,
     * for every talk; what {@link #withThing} allows stays allowed or becomes another of its moves.
     *
     * @return null: nothing, he goes on listening. A nod would put his head into the other one's face.
     */
    @Nullable
    public static Move whenClose(Move move) {
        return switch (move) {
            case TALK_HELLO, TALK_BYE, TALK_CHAT_A, TALK_CHAT_B, TALK_IDEA, TALK_PUZZLED, TALK_YES, TALK_LAUGH, TALK_THANKS,
                 TALK_LOVE, TALK_SHOCK, TALK_SCARED, TALK_PROUD, TALK_YUCK,
                 MIME_SLEEP, MIME_HOUSE, MIME_FIDDLE, MIME_MAYOR, MIME_BABY, MIME_WEATHER -> move;
            case LISTEN_A, REACT_LAUGH, REACT_GASP, REACT_AWW -> move;
            case PAIR_SHAKE, PAIR_FIVE, PAIR_PAT, PAIR_PATTED, PAIR_HUG -> move;       // made for one block
            case REACT_NOD -> null;
            case LISTEN_B -> Move.LISTEN_A;                  // nods lower and longer
            case TALK_CHEER -> Move.TALK_IDEA;
            case TALK_ANGRY -> Move.TALK_YUCK;               // turns away and shoves it off
            case TALK_SORRY -> Move.TALK_THANKS;             // a hand on the heart and a small bow
            case TALK_NO, MIME_EMPTY -> Move.TALK_PUZZLED;   // the shrug
            case TALK_RELIEF, TALK_SAD, TALK_TIRED, MIME_HUNGRY -> Move.TALK_CHAT_B;
            default -> Move.TALK_CHAT_A;                     // a question, gossip and every other mime: he tells it
        };
    }

    /**
     * What becomes of a move of {@link #whenClose} while one of the two sits and the other stands: a hand held out comes to
     * the other one's belly there, and who sits cannot step back. Only moves whose hands reach no further than the other one's
     * belly, one block away, in the standing clip and in the seated one (TalkClipsTest measures it).
     *
     * @return null: none, he tries the short form or goes on listening
     */
    @Nullable
    public static Move whenMixed(Move move) {
        return switch (move) {
            case TALK_BYE, TALK_IDEA, TALK_YES, TALK_SHOCK, TALK_PROUD, TALK_YUCK, MIME_HOUSE, MIME_FIDDLE, MIME_BABY, MIME_WEATHER,
                 REACT_LAUGH, REACT_GASP, LISTEN_A -> move;
            case PAIR_SHAKE, PAIR_FIVE, PAIR_PAT, PAIR_PATTED, PAIR_HUG -> move;       // never seated (TalkTouches.why)
            case LISTEN_B -> Move.LISTEN_A;
            case TALK_HELLO -> Move.TALK_BYE;                // the other wave, up beside his head
            case TALK_CHAT_A, TALK_THANKS, TALK_LOVE -> Move.TALK_YES;
            case TALK_CHAT_B -> Move.TALK_IDEA;
            default -> null;
        };
    }

    /** The same mood in a short move, for a line that leaves no time for the long one. */
    public static Move shortForm(Move move) {
        return switch (move) {
            case TALK_LAUGH, TALK_CHEER, MIME_ANIMAL, MIME_MAYOR -> Move.REACT_LAUGH;
            case TALK_SHOCK, TALK_SCARED, TALK_ANGRY, TALK_YUCK -> Move.REACT_GASP;
            case TALK_SAD, TALK_LOVE, TALK_SORRY, TALK_THANKS, MIME_HUNGRY, MIME_BABY -> Move.REACT_AWW;
            default -> Move.REACT_NOD;
        };
    }

    /**
     * The bones drawn nearer to the rest pose in a small villager's moves: the upper body. The legs do not hang on any of them
     * (TalkClipsTest), so no foot slides; the hips, which are the chest too, only turn less ({@link #sizedPlace}).
     */
    public static boolean sized(String bone) {
        return switch (bone) {
            case "hips", "head", "left_arm", "bone", "right_arm", "bone2" -> true;
            default -> false;
        };
    }

    /** Whether such a bone is moved less as well as turned less. Not the hips: that would part the chest from the legs. */
    public static boolean sizedPlace(String bone) { return !bone.equals("hips"); }

    /** How the voice of a villager's diary shows in a talk. */
    public enum Temper {
        PLAIN, GRUMBLER, JOKER, WORRIER;

        /** The diary character by its name; one without a way of its own in a talk is plain. */
        public static Temper of(String character) {
            for (Temper temper : values()) if (temper.name().equals(character)) return temper;
            return PLAIN;
        }

        /** A grumbler shakes his head at every other thing he has to tell, and at whatever he doubts. */
        public Move says(ThoughtIcon icon, Move move, BooleanSupplier coin) {
            if (this != GRUMBLER) return move;
            return icon == ThoughtIcon.EMOTE_DOUBT || icon == ThoughtIcon.EMOTE_TALKING && coin.getAsBoolean() ? Move.TALK_NO : move;
        }

        /** A joker laughs along with whatever is not sad, a worrier is startled by any talk of danger or trouble. */
        public Move reacts(ThoughtIcon icon, Move reaction, BooleanSupplier coin) {
            if (reaction != Move.REACT_NOD) return reaction;
            if (this == JOKER && !icon.isNegative() && coin.getAsBoolean()) return Move.REACT_LAUGH;
            if (this == WORRIER) {
                boolean danger = switch (icon) {
                    case TOPIC_GUARDING, TOPIC_ARCHERY, TOPIC_MINING, TOPIC_WEATHER, TOPIC_HEALING -> true;
                    default -> icon.isNegative();
                };
                if (danger) return Move.REACT_GASP;
            }
            return reaction;
        }
    }

    private TalkMoves() {}
}
