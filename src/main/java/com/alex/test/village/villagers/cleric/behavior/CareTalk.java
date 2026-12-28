package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.TalkActor;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.ThoughtBubbles;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.stats.WellbeingSystem;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A short chat the cleric has with a villager it came to look after: both
 * stop, face each other and take turns with thought bubbles, the way two
 * villagers talk. The villager's own activity is paused for it, not dropped
 * (VillagerBrain#requestCareHold), so it carries on afterwards. Both talk with their hands as in any talk (TalkActor).
 * With the food in the right hand the cleric makes talk_ask (both palms up and out: here, take it) and the villager
 * talk_thanks (that hand goes to the heart and out again); the thing stays drawn, and either listens with his hands down.
 *
 * <pre>
 *   bringing food:  cleric  hello
 *                   villager  no food / hungry
 *                   cleric  food      (holds the food up)
 *                   villager  thanks  (holds it up; the food changes hands here)
 *                   cleric  happy
 *
 *   strength:       cleric  raiders are coming  (FightPotions)
 *                   guard   I keep watch
 *                   cleric  take this   (holds the potion up)
 *                   guard   thanks      (the potion changes hands here)
 *                   cleric  yes
 *
 *   cheering up:    cleric  what's wrong?
 *                   villager  sad
 *                   cleric  love
 *                   villager  relief  (its mood lifts here)
 *                   cleric  happy
 * </pre>
 */
final class CareTalk {

    enum Kind { FEED, CHEER, STRENGTH }

    /** Ticks each bubble is up before the other one answers. */
    private static final int LINE_TICKS = 40;
    /** How long a bubble lingers past its turn, so the two overlap a little. */
    private static final int LINGER_TICKS = 12;
    /** The partner walked or was pushed further than this: the chat is off. */
    private static final double MAX_DIST_SQ = 6.0 * 6.0;

    private final Kind kind;
    private final NpcEntity partner;
    private final VillagerBrain partnerBrain;
    private final ConversationScript script;
    /** The food or the potion being handed over: a copy with the count to give. */
    private final ItemStack gift;
    private final float cheer;
    private int ticks;
    private int lastLine = -1;
    private boolean delivered;
    private boolean broken;
    /** What the cleric and the other do with their bodies; made on the first tick. */
    private TalkActor clerics, partners;
    /** A player is near enough to see it. */
    private boolean seen;
    private static final double SEEN_RANGE = 32.0;

    private CareTalk(Kind kind, NpcEntity partner, VillagerBrain partnerBrain, ConversationScript script,
                     ItemStack gift, float cheer) {
        this.kind = kind;
        this.partner = partner;
        this.partnerBrain = partnerBrain;
        this.script = script;
        this.gift = gift;
        this.cheer = cheer;
    }

    static CareTalk feed(NpcEntity partner, VillagerBrain partnerBrain, ItemStack gift) {
        ThoughtIcon need = partnerBrain.isStarving() ? ThoughtIcon.STATUS_STARVING : ThoughtIcon.STATUS_NO_FOOD;
        return new CareTalk(Kind.FEED, partner, partnerBrain, new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING),
                new ConversationScript.Line(false, need),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_FOOD),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_GRATITUDE),
                new ConversationScript.Line(true, ThoughtIcon.STATUS_HAPPY)), LINE_TICKS), gift, 0f);
    }

    static CareTalk cheer(NpcEntity partner, VillagerBrain partnerBrain, float amount) {
        return new CareTalk(Kind.CHEER, partner, partnerBrain, new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_QUESTION),
                new ConversationScript.Line(false, ThoughtIcon.STATUS_SAD),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_LOVE),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_RELIEF),
                new ConversationScript.Line(true, ThoughtIcon.STATUS_HAPPY)), LINE_TICKS), ItemStack.EMPTY, amount);
    }

    static CareTalk strength(NpcEntity guard, VillagerBrain guardBrain) {
        return new CareTalk(Kind.STRENGTH, guard, guardBrain, new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_WARNING),
                new ConversationScript.Line(false, ThoughtIcon.TOPIC_GUARDING),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_HEALING),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_GRATITUDE),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_AGREE)), LINE_TICKS),
                com.alex.test.village.villagers.cleric.potions.PotionOrders.bottle(com.alex.test.village.villagers.cleric.potions.PotionKind.STRENGTH), 0f);
    }

    Kind kind() { return kind; }

    NpcEntity partner() { return partner; }

    /** Asks the partner to stop for the chat; false when it is busy with something that cannot wait. */
    boolean begin(Activity.Context ctx) {
        ctx.model().stopMoving();
        ctx.npc().setRunning(false);
        // A sad cleric's chat runs slower, like all it does (VillagerBrain skips one work tick in four).
        int lasts = ctx.npc().isSad() ? Math.round(script.durationTicks() / WellbeingSystem.SAD_WORK_PACE) : script.durationTicks();
        return partnerBrain.requestCareHold(ctx.npc(), lasts + 20);
    }

    /** Whether the chat ran to its end and did what it came for. */
    boolean succeeded() {
        return !broken && (kind == Kind.CHEER ? lastLine >= 3 : delivered);
    }

    /** @return true once the chat is over, finished or broken off */
    boolean tick(Activity.Context ctx) {
        NpcEntity cleric = ctx.npc();
        if (!partner.isAlive() || partner.isRemoved() || cleric.distanceToSqr(partner) > MAX_DIST_SQ
                || !partnerBrain.careHoldActive()) {
            broken = true;
            return true;
        }
        if (clerics == null) {
            clerics = new TalkActor(cleric, partner);
            partners = new TalkActor(partner, cleric);
            long square = ctx.level().getGameTime() + TalkActor.turnTicks(cleric, partner);
            clerics.waitUntil(square);
            partners.waitUntil(square);
        }
        cleric.holdStillForAnimation();
        NpcUiInteractionHandler.faceEntity(cleric, partner, true);
        int index = script.indexAt(ticks);
        if (index >= 0 && index != lastLine) {
            lastLine = index;
            present(ctx, index);
        }
        if (seen) {
            clerics.tick();
            partners.tick();
        } else {
            clerics.rest();
            partners.rest();
        }
        return ++ticks >= script.durationTicks();
    }

    private void present(Activity.Context ctx, int index) {
        NpcEntity cleric = ctx.npc();
        ConversationScript.Line line = script.line(index);
        NpcEntity speaker = line.initiator() ? cleric : partner;
        NpcEntity listener = line.initiator() ? partner : cleric;
        listener.clearBubble();
        speaker.showBubble(line.icon(), true, LINE_TICKS + LINGER_TICKS);
        ThoughtBubbles.huh(speaker, ctx.level(), line.icon(), 0.8f);

        long now = ctx.level().getGameTime();
        if (kind == Kind.FEED && line.icon() == ThoughtIcon.TOPIC_FOOD || kind == Kind.STRENGTH && line.icon() == ThoughtIcon.TOPIC_HEALING) {
            cleric.holdDisplayItem(gift, now + LINE_TICKS + LINGER_TICKS);
        } else if (kind != Kind.CHEER && line.icon() == ThoughtIcon.EMOTE_GRATITUDE && !delivered) {
            cleric.clearDisplayItem();
            delivered = kind == Kind.STRENGTH ? FightPotions.handOver(cleric, partner) : handOver(cleric, partner, gift);
            if (delivered) partner.holdDisplayItem(gift, now + LINE_TICKS + LINGER_TICKS);
        } else if (kind == Kind.CHEER && line.icon() == ThoughtIcon.EMOTE_RELIEF) {
            partnerBrain.needs().addWellbeing(cheer);
            partnerBrain.remember(MemoryTopic.CARED_FOR, ctx.level());
        }

        // Last: what is in the hand by now decides the moves (TalkMoves.withThing).
        seen = ctx.level().hasNearbyAlivePlayer(cleric.getX(), cleric.getY(), cleric.getZ(), SEEN_RANGE);
        if (seen) {
            (line.initiator() ? clerics : partners).say(line.icon(), null, nextLineOf(ctx, index, line.initiator()));
            (line.initiator() ? partners : clerics).hear(line.icon(), nextLineOf(ctx, index, !line.initiator()));
        }
    }

    /** Game time until which that side has for its move in line {@code index}. */
    private long nextLineOf(Activity.Context ctx, int index, boolean initiator) {
        return ctx.level().getGameTime() + TalkPart.freeUntil(script, index, initiator, script.durationTicks()) - ticks;
    }

    /**
     * Moves up to the gift's count of food from the cleric's pack to the
     * partner's, any kind of food, the gift's own kind first. All or nothing per
     * stack: a full pack on the other side keeps the food with the cleric.
     */
    static boolean handOver(NpcEntity from, NpcEntity to, ItemStack gift) {
        InventoryManager mine = from.getInventory();
        InventoryManager theirs = to.getInventory();
        int left = gift.getCount();
        boolean any = false;
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
                ItemStack stack = mine.getSlot(i);
                if (stack.isEmpty() || !mine.mayUse(stack)
                        || VillageItemOwnership.villagerFood(stack, from) == null) continue;
                if (pass == 0 && !ItemStack.isSameItemSameComponents(stack, gift)) continue;
                int give = Math.min(left, stack.getCount());
                ItemStack moved = stack.copyWithCount(give);
                if (!theirs.addItem(moved)) continue;
                mine.reduceSlot(i, give);
                left -= give;
                any = true;
            }
        }
        return any;
    }

    /** Puts everything away: bubbles, props, and the partner's pause. */
    void stop(Activity.Context ctx) {
        NpcEntity cleric = ctx.npc();
        partnerBrain.releaseCareHold(cleric);
        if (partners != null) partners.rest();
        cleric.clearBubble();
        cleric.clearDisplayItem();
        if (cleric.getAnimation() != VillagerAnimationState.IDLE) cleric.setAnimation(VillagerAnimationState.IDLE);
    }
}
