package com.alex.test.client;

import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;

/**
 * One deal between a Tradesman and a merchant, from frame to frame: how far each one's clip is, where their hands are,
 * and whether good and emerald really fly between them ({@link TradeFlight} draws it, {@link DealHand} has the times).
 * Something flies only if both were drawn in every frame since it was last in a hand, their clocks close together; else
 * it changes hands at once. No Minecraft classes, so the JUnit tests can reach it.
 */
class DealFlight {

    /** Seconds the two clocks may be apart for a flight. */
    private static final float APART = 0.1f;
    /** Frames without either of them until a deal is forgotten. */
    private static final int FORGOTTEN = 20;
    /** Blocks the good and the emerald rise over the straight way across. */
    static final float GOOD_RISE = 5 / 16f, EMERALD_RISE = 7 / 16f;
    private static final int NEVER = Integer.MIN_VALUE / 2;

    /** A thing's middle in the world, how it is turned (a quaternion) and how big it is. */
    static final class Spot {
        double x, y, z;
        float turnX, turnY, turnZ, turnW = 1f, size = 1f;

        void set(Spot o) {
            x = o.x;
            y = o.y;
            z = o.z;
            turnX = o.turnX;
            turnY = o.turnY;
            turnZ = o.turnZ;
            turnW = o.turnW;
            size = o.size;
        }
    }

    /** The Tradesman's entity id. */
    final int seller;
    /** As drawn last: the good in his fist, the emerald as it will sit there, and the merchant's open hand. */
    final Spot good = new Spot(), fist = new Spot(), palm = new Spot();
    /** Where good and emerald left the hand they were in. */
    final Spot goodFrom = new Spot(), emeraldFrom = new Spot();

    private MerchantKind kind;
    private MerchantTalk sellers, merchants;
    private float sellerAt, merchantAt;
    /** How far the Tradesman's clock was ahead of the merchant's when both were last drawn. */
    private float ahead;
    private boolean aheadKnown;
    private int sellerFrame = NEVER, merchantFrame = NEVER, closedFrame = NEVER;
    /** The frame in which the merchant was drawn first and nothing was known of the Tradesman's clock: {@link #close} time decides. */
    private int openFrame = NEVER;
    private boolean goodFlies, emeraldFlies;

    DealFlight(int seller) { this.seller = seller; }

    /** The Tradesman is drawn in this frame, {@code seconds} into his side; {@link #good} and {@link #fist} are set. */
    void seller(int frame, MerchantTalk deal, float seconds) {
        sellerFrame = frame;
        sellers = deal;
        sellerAt = seconds;
    }

    /** The merchant is drawn in this frame, {@code seconds} into his; {@link #palm} is set. */
    void merchant(int frame, MerchantKind kind, MerchantTalk deal, float seconds) {
        if (deal != merchants || seconds < merchantAt) aheadKnown = false;      // another deal
        if (!aheadKnown && sellerFrame != frame) openFrame = frame;
        merchantFrame = frame;
        this.kind = kind;
        merchants = deal;
        merchantAt = seconds;
    }

    /** How much of the good the merchant has in his hand, his clip {@code seconds} in: 0 to 1. */
    float goodInPalm(int frame, MerchantKind kind, MerchantTalk deal, float seconds) {
        if (openFrame == frame && DealHand.good(kind, deal, seconds, Float.MAX_VALUE, false) == 1f) return 0f;
        return DealHand.good(kind, deal, seconds, sellersClock(frame, seconds), goodFlies(frame));
    }

    boolean emeraldInPalm(int frame, MerchantKind kind, MerchantTalk deal, float seconds) {
        return openFrame != frame && DealHand.emerald(kind, deal, seconds, sellersClock(frame, seconds), emeraldFlies(frame));
    }

    private float sellersClock(int frame, float merchant) { return sellerFrame == frame ? sellerAt : aheadKnown ? merchant + ahead : merchant; }

    private boolean goodFlies(int frame) { return goodFlies && closedFrame >= frame - 1; }

    private boolean emeraldFlies(int frame) { return emeraldFlies && closedFrame >= frame - 1; }

    /** Both are drawn: how far over the good is in this frame, 0 to 1; below 0: it is in a hand, or away. */
    float goodInAir(int frame) {
        if (openFrame == frame) return DealHand.good(kind, merchants, merchantAt, sellerNow(frame), false) == 1f ? 1f : -1f;
        return goodFlies(frame) && seen(frame) ? DealHand.goodInAir(sellers, sellerNow(frame), merchantNow(frame)) : -1f;
    }

    float emeraldInAir(int frame) {
        if (openFrame == frame) {
            emeraldFrom.set(palm);
            return DealHand.emerald(kind, merchants, merchantAt, sellerNow(frame), false) ? 0f : -1f;
        }
        return emeraldFlies(frame) && seen(frame) ? DealHand.emeraldInAir(sellers, sellerNow(frame), merchantNow(frame)) : -1f;
    }

    private boolean seen(int frame) { return sellerFrame == frame || merchantFrame == frame; }

    /** If one of them is missing in this frame, what is in the air goes on in it by the other's clock. */
    private float sellerNow(int frame) { return sellersClock(frame, merchantAt); }

    private float merchantNow(int frame) { return merchantFrame == frame ? merchantAt : sellerAt - ahead; }

    /** All of this frame is drawn: whether something may fly in the next one. */
    void close(int frame) {
        if (closedFrame < frame - 1) goodFlies = emeraldFlies = false;          // frames without a world in between
        closedFrame = frame;
        boolean both = sellerFrame == frame && merchantFrame == frame && sellers == merchants;
        if (both) {
            ahead = sellerAt - merchantAt;
            aheadKnown = true;
        }
        if (!both || Math.abs(ahead) > APART) {
            goodFlies = emeraldFlies = false;
            return;
        }
        if (DealHand.sellerHasGood(sellers, sellerAt)) {
            goodFrom.set(good);
            goodFlies = true;
        }
        if (merchantAt < DealHand.flick(kind, merchants)) {
            emeraldFrom.set(palm);
            emeraldFlies = true;
        }
    }

    boolean forgotten(int frame) { return frame - Math.max(sellerFrame, merchantFrame) > FORGOTTEN; }

    /** Puts where a thing is, {@code over} (0 to 1) of the way from {@code from} to {@code to}, into {@code into}: x y z. */
    static void between(Spot from, Spot to, float over, float rise, double[] into) {
        into[0] = from.x + (to.x - from.x) * over;
        into[1] = from.y + (to.y - from.y) * over + 4 * rise * over * (1 - over);
        into[2] = from.z + (to.z - from.z) * over;
    }
}
