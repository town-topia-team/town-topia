package com.alex.test.entity.merchant;

/**
 * Who has the good and the emerald at each second of a Tradesman's deal ({@link MerchantTalk#AGREE},
 * {@link MerchantTalk#AGREE_SHORT}): he, the merchant (the good until it is in his pocket, then the emerald), or the air
 * between them. By the seconds of both clips as they are drawn, so it stays right when the server or the connection is
 * slow. Where nothing can fly (the client's {@code DealFlight} says so) a thing changes hands at once. The times are the
 * ones the clips were made to (docs/features/tradesman/2026-12-21-tradesman-animations.plan.md). No Minecraft classes, so
 * the JUnit tests can reach it.
 */
public final class DealHand {

    /** The good leaves the Tradesman's fist; the merchant's hand closes on it; the emerald is in the Tradesman's fist. */
    static final float RELEASE = 1.00f, RELEASE_SHORT = 0.50f, CATCH = 1.35f, CATCH_SHORT = 0.85f, SNATCH = 2.25f, SNATCH_SHORT = 1.45f;

    /** The good goes into the pocket from {@code pocket} to {@code gone}; the emerald is there from {@code emerald} to {@code flick}. */
    record Times(float pocket, float gone, float emerald, float flick) {}

    /** All three flick it at the same moment. */
    private static final float FLICK = 1.90f, FLICK_SHORT = 1.10f;

    private DealHand() {}

    static Times times(MerchantKind kind, MerchantTalk talk) {
        boolean full = talk == MerchantTalk.AGREE;
        return switch (kind) {
            case MINI -> full ? new Times(1.60f, 1.70f, 1.70f, FLICK) : new Times(0.89f, 0.99f, 0.99f, FLICK_SHORT);
            case MID -> full ? new Times(1.65f, 1.80f, 1.80f, FLICK) : new Times(0.95f, 1.00f, 1.02f, FLICK_SHORT);
            case LARGE -> full ? new Times(1.65f, 1.78f, 1.80f, FLICK) : new Times(0.90f, 1.02f, 1.02f, FLICK_SHORT);
        };
    }

    /**
     * How much of the good is to be seen in the merchant's hand: 1 all of it, 0 none.
     *
     * @param seconds how far his clip is
     * @param seller  how far the Tradesman's is
     * @param flies   the good is drawn in the air between them; else he has it as soon as the Tradesman does not
     */
    public static float good(MerchantKind kind, MerchantTalk talk, float seconds, float seller, boolean flies) {
        if (!talk.takesGood() || (flies ? seconds < caught(talk) : sellerHasGood(talk, seller))) return 0f;
        Times t = times(kind, talk);
        if (seconds >= t.gone) return 0f;
        return seconds <= t.pocket ? 1f : (t.gone - seconds) / (t.gone - t.pocket);
    }

    /** Whether the merchant has the emerald in his hand; as {@link #good}. */
    public static boolean emerald(MerchantKind kind, MerchantTalk talk, float seconds, float seller, boolean flies) {
        if (!talk.takesGood()) return false;
        Times t = times(kind, talk);
        return seconds >= t.emerald && (flies ? seconds < t.flick : !sellerHasEmerald(talk, seller));
    }

    /** The Tradesman still has the good, {@code seller} seconds into his side of {@code deal}. */
    public static boolean sellerHasGood(MerchantTalk deal, float seller) {
        return seller < (deal == MerchantTalk.AGREE ? RELEASE : RELEASE_SHORT);
    }

    /** He has the emerald (and puts it away by his own clip). */
    public static boolean sellerHasEmerald(MerchantTalk deal, float seller) { return seller >= snatched(deal); }

    /** Seconds into the Tradesman's side when the emerald is in his fist. */
    public static float snatched(MerchantTalk deal) { return deal == MerchantTalk.AGREE ? SNATCH : SNATCH_SHORT; }

    private static float caught(MerchantTalk deal) { return deal == MerchantTalk.AGREE ? CATCH : CATCH_SHORT; }

    /** Seconds into the merchant's clip when he flicks the emerald over. */
    public static float flick(MerchantKind kind, MerchantTalk deal) { return times(kind, deal).flick; }

    /** How far over the good is, 0 as it leaves the fist to 1 in the merchant's hand; below 0: not in the air. */
    public static float goodInAir(MerchantTalk deal, float seller, float merchant) {
        return over(seller - (deal == MerchantTalk.AGREE ? RELEASE : RELEASE_SHORT), caught(deal) - merchant);
    }

    /** How far over the emerald is, 0 as he flicks it to 1 in the Tradesman's fist; below 0: not in the air. */
    public static float emeraldInAir(MerchantTalk deal, float seller, float merchant) {
        return over(merchant - (deal == MerchantTalk.AGREE ? FLICK : FLICK_SHORT), snatched(deal) - seller);
    }

    /** It leaves by the thrower's clock and lands by the catcher's: together they are the time it has. */
    private static float over(float since, float left) { return since < 0f || left <= 0f ? -1f : since / (since + left); }
}
