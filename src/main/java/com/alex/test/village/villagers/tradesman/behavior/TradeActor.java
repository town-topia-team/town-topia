package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.MerchantTalk;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Puts an acted sales talk ({@link TradeScene}) on the two figures: the Tradesman's clip, the good in his fist and the
 * merchant's answer. It takes the figures and not a villager's brain, so a test scene can use it too. All of it is only
 * shown: the good is a copy that travels as the thing his clips draw ({@link NpcEntity#setCookProp}), never an item in a
 * hand or a pack.
 */
final class TradeActor {

    private final NpcEntity seller;
    private final BiConsumer<MerchantTalk, ItemStack> merchant;
    private final TradeScene scene;
    /** A copy of what he showed last. Taken then: at the deal the pack may hold none any more. */
    private ItemStack good = ItemStack.EMPTY;

    /** {@code merchant}: has him give an answer, with the good that changes hands in it (empty for none). */
    TradeActor(NpcEntity seller, BiConsumer<MerchantTalk, ItemStack> merchant, TradeScene scene) {
        this.seller = seller;
        this.merchant = merchant;
        this.scene = scene;
    }

    /**
     * A line begins.
     *
     * @param fellThrough it was to close a sale, and there was none
     * @param shown       the good he shows in it (empty: it is gone from his pack, his hand stays empty); null if he shows none
     * @return ticks until {@link #next}, 0 for not before the next line
     */
    int act(int line, boolean fellThrough, @Nullable ItemStack shown) {
        if (shown != null) good = shown.copy();
        return show(scene.act(line, fellThrough));
    }

    /** His move is over, or the talk goes on after {@link #breakOff}. Ticks until the next call, as {@link #act}. */
    int next() {
        return show(scene.next());
    }

    /** The talk breaks off: his hand is empty and he stands. The merchant's side is the caller's. */
    void breakOff() {
        scene.breakOff();
        seller.setCookProp(ItemStack.EMPTY);
        seller.setAnimation(VillagerAnimationState.IDLE);
    }

    private int show(TradeScene.Step step) {
        seller.setCookProp(step.good() ? good : ItemStack.EMPTY);
        seller.setAnimation(step.clip() == null ? VillagerAnimationState.TRADE_LISTEN
                : VillagerAnimationState.valueOf(step.clip().toUpperCase(Locale.ROOT)));
        if (step.answer() != null)
            merchant.accept(step.answer(), step.answer().takesGood() ? good : ItemStack.EMPTY);
        return step.ticks();
    }
}
