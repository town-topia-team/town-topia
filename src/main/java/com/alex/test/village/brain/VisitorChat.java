package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.ThoughtIcon;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;

/**
 * What a visitor and a villager do with their bodies while they chat in the evening (visitors.TravelerTalk says what they
 * talk about and shows the bubbles): the moves of every other talk ({@link TalkActor}). The visitor is the script's
 * initiator. A merchant's model has none of these clips: he gets no {@link TalkActor}, only turns.
 *
 * <p>The villager has no activity for this. If he has nothing to do he is held as for a cleric's chat
 * ({@link VillagerBrain#requestCareHold}): what he was at is paused and goes on afterwards. One who works, walks or has
 * something else in hand is left alone and only looks up; he is asked again with every line.
 */
public final class VisitorChat {

    private static final double SEEN_RANGE = 32.0;

    private final NpcEntity visitor, partner;
    private final VillagerBrain brain;
    private final ConversationScript script;
    /** From the first line to where the last move ends, with its bubble. */
    private final int lasts;
    /** Null: a merchant. */
    @Nullable private final TalkActor visitors;
    private final TalkActor partners;
    /** The villager is held and takes part. */
    private boolean joined;
    private boolean seen;

    /** @param linger how long a bubble stays past its line */
    public VisitorChat(NpcEntity visitor, NpcEntity partner, VillagerBrain brain, ConversationScript script, int linger) {
        this.visitor = visitor;
        this.partner = partner;
        this.brain = brain;
        this.script = script;
        this.lasts = script.startTick(script.size()) + linger;
        this.visitors = visitor instanceof VisitorEntity ? null : new TalkActor(visitor, partner);
        this.partners = new TalkActor(partner, visitor);
    }

    /** Line {@code index} begins. After its bubble and the thing held up in it: that decides the moves. */
    public void line(ServerLevel level, int index) {
        long now = level.getGameTime();
        boolean joins = !joined && mayJoin() && brain.requestCareHold(visitor, lasts - script.startTick(index));
        if (joins) joined = true;
        if (index == 0 || joins) {
            long square = now + (joined ? TalkActor.turnTicks(visitor, partner) : 0);
            if (visitors != null && index == 0) visitors.waitUntil(square);
            partners.waitUntil(square);
        }
        seen = level.hasNearbyAlivePlayer(visitor.getX(), visitor.getY(), visitor.getZ(), SEEN_RANGE);
        if (!seen) return;
        if (visitors != null) act(visitors, index, true, now);
        if (joined) act(partners, index, false, now);
    }

    private void act(TalkActor actor, int index, boolean initiator, long now) {
        ThoughtIcon icon = script.line(index).icon();
        long until = now + TalkPart.freeUntil(script, index, initiator, lasts) - script.startTick(index);
        if (script.line(index).initiator() != initiator) actor.hear(icon, until);
        else actor.say(icon, icon == ThoughtIcon.EMOTE_GREETING ? TalkMoves.greeting(index, script.size(), false, true) : null, until);
    }

    /** Every tick of the chat, after {@link #line}. */
    public void tick(long now) {
        TalkActor.faceEachOther(visitor, partner);
        // A cleric who tends him has him now: he looks at that one.
        if (!brain.careHoldActive() || brain.isHeldBy(visitor)) partner.getLookControl().setLookAt(visitor, 30f, 30f);
        if (visitors != null) {
            if (seen) visitors.tick();
            else visitors.rest();
        }
        if (!joined) return;
        // He has to go (bedtime, the bell), a cleric took him over, or a player had the visitor's window open for longer than he waits.
        if (!brain.isHeldBy(visitor)) {
            joined = false;
            partners.rest();
            return;
        }
        TavernLife.renewInChat(partner, now);
        if (seen) partners.tick();
        else partners.rest();
    }

    /** The last line is over: the move that goes with it ends by itself, listening stops; the hold runs out with it. */
    public void finish() {
        if (visitors != null) visitors.finish();
        if (joined) partners.finish();
    }

    /** Broken off. */
    public void breakOff() {
        if (visitors != null) visitors.rest();
        if (!joined) return;
        joined = false;
        partners.rest();
        brain.releaseCareHold(visitor);
    }

    /**
     * In a talk with somebody else, tended by a cleric, or at his meal: no visitor talks to him now. His own clips tell of the
     * talks that are no activity of their own (a sale, a cleric's).
     */
    public static boolean isTaken(NpcEntity npc, VillagerBrain brain) {
        return inOtherTalk(brain) || isAtMeal(npc, brain) || brain.careHoldActive() || npc.getAnimation().isTalk() || npc.getAnimation().isTrade();
    }

    /** He eats, or is on his way to it. */
    public static boolean isAtMeal(NpcEntity npc, VillagerBrain brain) {
        return npc.isEating() || brain.currentActivity() instanceof EatActivity;
    }

    /** Somebody drew him into a talk of his own. */
    public static boolean inOtherTalk(VillagerBrain brain) { return brain.currentActivity() instanceof ConverseActivity; }

    /** Standing or sitting there with nothing to do, or between two jobs; a guard on duty is not kept from his post. */
    private boolean mayJoin() {
        if (!brain.isFreeToChat() || TavernMoments.inPair(partner) || !TalkActor.isResting(partner)) return false;
        if (!partner.isChairSeated() && partner.getDeltaMovement().horizontalDistanceSqr() > 1.0e-4) return false;
        Activity doing = brain.currentActivity();
        return !(doing instanceof LibraryActivity)
                && !(doing instanceof WorkActivity work && (brain.isDefender() || !work.allowsRoutineInterruption()));
    }
}
