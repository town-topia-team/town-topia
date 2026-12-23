package com.alex.test.entity.merchant;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * A merchant's side of a talk with a seller: the answer he gives now, kept in two synced numbers of his entity (its
 * {@link TalkWord} and the seller's entity id; both 0 while he says nothing). Shared by the real merchant and the test
 * figures. An answer ends by itself: whoever started it may be gone by then.
 */
public final class MerchantAnswers {

    /** An answer stays this long past its clip: the client gets it a tick late and joins into the clip first. */
    private static final int LINGER_TICKS = MerchantAnimator.TALK_JOIN_TICKS + 2;

    private final LivingEntity self;
    private final EntityDataAccessor<Integer> word, partner;

    // server
    @Nullable private LivingEntity seller;
    private int count;
    private long until;

    /** Client: his {@code tickCount} when the word arrived; 0 for one that came along with him. */
    private int heardAt;

    public MerchantAnswers(LivingEntity self, EntityDataAccessor<Integer> word, EntityDataAccessor<Integer> partner) {
        this.self = self;
        this.word = word;
        this.partner = partner;
    }

    /** Server: he answers {@code seller}; the same answer again plays again. */
    public void say(MerchantTalk talk, LivingEntity seller) {
        this.seller = seller;
        until = self.level().getGameTime() + talk.ticks() + LINGER_TICKS;
        self.getEntityData().set(word, TalkWord.of(++count, talk));
        self.getEntityData().set(partner, seller.getId());
    }

    /** Server: he says nothing (any more). True if he did. */
    public boolean end() {
        if (word() == TalkWord.NONE) return false;
        seller = null;
        self.getEntityData().set(word, TalkWord.NONE);
        self.getEntityData().set(partner, 0);
        return true;
    }

    /** Server, every tick: an answer that is over, or whose seller died or is gone, ends. True if one did. */
    public boolean tick() {
        return word() != TalkWord.NONE
                && (self.level().getGameTime() > until || seller == null || !seller.isAlive()) && end();
    }

    /** Client: his word just changed. */
    public void heard() { heardAt = self.tickCount; }

    public int word() { return self.getEntityData().get(word); }

    /** Client: ticks since his word arrived, negative for one that was there when he came in sight. */
    public int age() { return heardAt == 0 ? -1 : self.tickCount - heardAt; }

    public int partnerId() { return self.getEntityData().get(partner); }
}
