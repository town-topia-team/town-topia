package com.alex.test.entity.merchant;

/**
 * A merchant who runs a stall, as his props (goods display, sign) and his renderers see him, on either side: his kind
 * and his stall step as synced to the client. The test figures now; the real visiting merchant from project 2 R3/R4
 * (docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md).
 */
public interface StallMerchant {

    MerchantKind kind();

    /** His stall step as synced (on the client: as the client has it). */
    StallRoutine.Phase phase();

    /** Whether his sign shows on the wall this frame (client; {@link StallSignClock}). */
    boolean signOnWallNow();

    /**
     * The item at each of his rug spots, one id per spot, "" for an empty (sold-out) spot: the real merchant's wares
     * (project 2 R8), the test figures' sample stock.
     */
    default java.util.List<String> wareIds() { return MerchantStock.sample(kind()); }

    /** His rug spots with price and stock left; none for the test figures (their stock is not for sale). */
    default java.util.List<MerchantWares.Spot> wareSpots() { return java.util.List.of(); }

    /** His goods are out on their display (trading, strolling, closing). */
    default boolean goodsOut() {
        StallRoutine.Phase p = phase();
        return p.ordinal() >= StallRoutine.Phase.TRADING.ordinal() && p.ordinal() <= StallRoutine.Phase.CLOSING.ordinal();
    }
}
