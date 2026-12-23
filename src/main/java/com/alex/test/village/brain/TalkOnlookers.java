package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.ThoughtIcon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The people standing or sitting around a talk: up to three who have nothing to do look at whoever speaks, and about
 * every other one laughs along with a joke, is startled by a shock or feels for a sad word. Run by the side of the talk
 * that speaks first, only while a player is near; who watches is looked for once a line. They stay free: whatever comes
 * up for one of them goes first, and nothing is told to their brains.
 */
final class TalkOnlookers {

    private static final int MOST = 3;
    private static final double RANGE = 4.0;
    /** On the same floor. */
    private static final double MOST_HEIGHT = 0.9;
    /** After the moment the talk's own listener reacts, each a little later than that in his own time. */
    private static final int SOONEST = TalkPart.REACT_AFTER_TICKS + 5, LATEST = TalkPart.REACT_AFTER_TICKS + 20;

    private static final int SOON_LEAVING_TICKS = 100;

    private static final class Watcher {
        private final NpcEntity npc;
        private final VillagerBrain brain;
        @Nullable private TalkMoves.Move reaction;
        private long reactAt, reactsUntil;

        private Watcher(NpcEntity npc, VillagerBrain brain) {
            this.npc = npc;
            this.brain = brain;
        }
    }

    private final List<Watcher> watchers = new ArrayList<>(MOST);
    @Nullable private NpcEntity speaker;

    /** A line of the talk between {@code a} and {@code b} begins. */
    void line(ServerLevel level, @Nullable VillageManager village, NpcEntity a, NpcEntity b, NpcEntity speaker, ThoughtIcon icon) {
        if (village == null) return;
        this.speaker = speaker;
        if (watchers.size() < MOST) {
            for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, a.getBoundingBox().inflate(RANGE, 1.0, RANGE))) {
                if (watchers.size() >= MOST) break;
                if (npc == a || npc == b || npc.getNpcId() == null || npc.isPreviewPuppet() || npc.distanceToSqr(a) > RANGE * RANGE
                        || Math.abs(npc.getY() - a.getY()) > MOST_HEIGHT || watches(npc)) continue;
                VillagerModel model = village.getModel(npc.getNpcId());
                if (model == null || model.puppet() != npc) continue;
                Watcher watcher = new Watcher(npc, model.brain());
                if (isFree(watcher) && TalkActor.isResting(npc) && !isLeaving(watcher) && npc.hasLineOfSight(speaker)) watchers.add(watcher);
            }
        }
        TalkMoves.Move reaction = TalkMoves.onlookerReaction(icon);
        if (reaction == null) return;
        long now = level.getGameTime();
        for (Watcher watcher : watchers) {
            RandomSource random = watcher.npc.getRandom();
            // Tavern guests have their tankard in hand, and moments of their own (TavernMoments).
            if (watcher.reaction != null || TavernLife.isGuest(watcher.npc) || !random.nextBoolean()) continue;
            watcher.reaction = reaction;
            watcher.reactAt = now + SOONEST + random.nextInt(LATEST - SOONEST + 1);
        }
    }

    void tick(long now) {
        if (speaker == null || watchers.isEmpty()) return;
        watchers.removeIf(watcher -> {
            NpcEntity npc = watcher.npc;
            if (!isFree(watcher)) {
                letGo(watcher, now);
                return true;
            }
            // Not while he does something of his own (drinks, reads, throws dice): his head goes with that.
            if (TalkActor.isResting(npc) || npc.getAnimation().isTalk()) {
                npc.getLookControl().setLookAt(speaker, 30f, 30f);
                npc.watchTalk();
            }
            if (watcher.reaction != null && now >= watcher.reactAt) {
                if (TalkActor.isResting(npc)) {
                    var manner = TalkActor.manner(npc, false);
                    if (TalkActor.showsThing(npc)) watcher.reaction = TalkMoves.withThing(watcher.reaction);
                    npc.playTalk(watcher.reaction, manner);
                    watcher.reactsUntil = now + watcher.reaction.lasts(manner.pace().speed) + 2;
                }
                watcher.reaction = null;
            }
            return false;
        });
    }

    /** The talk is over, or nobody sees it any more. */
    void end(long now) {
        for (Watcher watcher : watchers) letGo(watcher, now);
        watchers.clear();
        speaker = null;
    }

    /** His reaction eases out. Not if he has a talk of his own by now: that is no longer ours. */
    private static void letGo(Watcher watcher, long now) {
        if (now < watcher.reactsUntil && !(watcher.brain.currentActivity() instanceof ConverseActivity)) watcher.npc.endTalk();
    }

    private boolean watches(NpcEntity npc) {
        for (Watcher watcher : watchers) if (watcher.npc == npc) return true;
        return false;
    }

    /** About to move on from where he spends the evening. */
    private static boolean isLeaving(Watcher watcher) {
        return watcher.brain.currentActivity() instanceof EveningActivity evening
                && watcher.brain.ticksUntilEveningMove(watcher.npc, evening) < SOON_LEAVING_TICKS;
    }

    /** Hanging around with nothing to do, on his feet or on a chair, and staying where he is. */
    private static boolean isFree(Watcher watcher) {
        NpcEntity npc = watcher.npc;
        if (!npc.isAlive() || npc.isRemoved() || npc.isSleeping() || npc.isEating() || watcher.brain.careHoldActive()
                || TavernMoments.inPair(npc)) return false;
        if (!npc.isChairSeated() && npc.getDeltaMovement().horizontalDistanceSqr() > 1.0e-4) return false;
        Activity doing = watcher.brain.currentActivity();
        return doing instanceof EveningActivity evening && evening.isHangingAround()
                || doing instanceof LeisureActivity leisure && leisure.currentSub() instanceof SocializeActivity social
                        && social.isHangingAround();
    }
}
