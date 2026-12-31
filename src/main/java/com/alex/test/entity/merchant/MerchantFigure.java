package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallLayout;
import net.minecraft.world.item.ItemStack;

/**
 * A creature drawn as one of the three merchants, with his clips ({@link MerchantAnimator}) and model
 * ({@code client/MerchantGeoModel}): the test figures and, since project 2 R3, the real visiting merchant.
 */
public interface MerchantFigure extends StallMerchant {

    /** His layout at the stall (both sides), or null when he has none. */
    StallLayout layout();

    /** His layout's variant (the Mid's smallest: hang or lean), or null. */
    String variant();

    /** He trades sitting (the Mini on his box). */
    default boolean seated() {
        StallLayout l = layout();
        return kind().riseTicks() > 0 && l != null && l != com.alex.test.entity.merchant.stall.StallLayouts.FALLBACK;
    }

    /**
     * A clip that wins over his standing and walking (a night at the camp: sitting down, asleep, in bed, warming his
     * hands), or null. Read on the client each frame; the real merchant's comes from his synced villager state.
     */
    default String restClip() { return null; }

    /** His answer to a seller, synced ({@link MerchantAnswers}); {@link TalkWord#NONE} while he says nothing. */
    default int talkWord() { return TalkWord.NONE; }

    /** Client: ticks since that answer arrived, negative for one that was there when he came in sight. */
    default int talkAge() { return -1; }

    /** The entity id of the seller he answers, 0 for none. */
    default int talkPartnerId() { return 0; }

    /** The good that changes hands in this answer, only to be shown; empty for none. */
    default ItemStack talkGood() { return ItemStack.EMPTY; }

    /** Client: for the head's look blend, when acting (a beat, an answer, unpack, pack-up) last began or ended. */
    ActingClock actingClock();

    /** Client-side record of when he last started or stopped acting, and of his head's look. */
    final class ActingClock {
        /** Where his head is turned; ticked by the merchant, drawn by {@code client/MerchantGeoModel}. */
        public final MerchantGaze gaze = new MerchantGaze();
        public boolean acting;
        public int since = -1;
    }
}
