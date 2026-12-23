package com.alex.test.entity.merchant;

import javax.annotation.Nullable;

/**
 * A merchant's answer to a seller ({@link MerchantTalk}) as it travels to the clients: one synced number, his "word",
 * that also counts up, so the same answer twice in a row is two words. It is synced and not a triggered clip, so it
 * comes with the seller's own state in one go and a player who walks up late is not shown an old answer. Here too:
 * which clip a word becomes, by where he is in his stall routine. No Minecraft here, so it is unit-tested.
 */
public final class TalkWord {

    /** He says nothing. */
    public static final int NONE = 0;
    /**
     * A word is begun only this many ticks after it reached the client: later he would lag behind the seller. As many
     * as a client catches up on before its next frame after a hiccup, so that one does not swallow his answer.
     */
    public static final int FRESH_TICKS = 10;
    /** The Mini's answers on his feet: he has each clip twice, he trades sitting on his box. */
    public static final String STANDING = "_stand";

    private static final int TALK_BITS = 4;
    private static final int COUNT_MASK = (1 << 31 - TALK_BITS) - 1;

    private TalkWord() {}

    /** The word for {@code talk} said as his {@code count}-th; never {@link #NONE}. */
    public static int of(int count, MerchantTalk talk) {
        return (count & COUNT_MASK) << TALK_BITS | talk.ordinal() + 1;
    }

    /** What a word says; null for none (or one this version does not know). */
    @Nullable
    public static MerchantTalk talk(int word) {
        int i = (word & (1 << TALK_BITS) - 1) - 1;
        return i < 0 || i >= MerchantTalk.values().length ? null : MerchantTalk.values()[i];
    }

    /**
     * The clip his client shows for {@code word}, or null: he goes on with what he does.
     *
     * @param laidOut his goods lie out in a real layout: there the Mini trades sitting (not without room for a stall)
     * @param sat     he has sat down on his box (the Mini): while he still sits down his answer is let go
     * @param moving  he is on his way: his legs belong to the walk
     * @param playing this very word is on now: it goes on whatever its age
     * @param age     ticks since the word reached this client; negative for one that was there when he came in sight
     */
    @Nullable
    public static String clip(int word, MerchantKind kind, StallRoutine.Phase phase, boolean laidOut, boolean sat,
                              boolean moving, boolean playing, int age) {
        MerchantTalk talk = talk(word);
        if (talk == null || moving || !playing && (age < 0 || age > FRESH_TICKS)) return null;
        boolean sits = kind.riseTicks() > 0;
        return switch (phase) {
            case TRADING -> !sits ? talk.clip() : !laidOut ? talk.clip() + STANDING : sat ? talk.clip() : null;
            // on his feet with free hands; a seller holds him still wherever he meets him
            case NONE, TO_SIGN, WALK_IN, WANDER, RETURN, CLOSING, TO_SIGN_DOWN, WALK_OFF ->
                    sits ? talk.clip() + STANDING : talk.clip();
            case SIGN_UP, UNPACK, RISE, PACK_UP, SIGN_DOWN -> null;      // hands full, or his own clip has the body
        };
    }
}
