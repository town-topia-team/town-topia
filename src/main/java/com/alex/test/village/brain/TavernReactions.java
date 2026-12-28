package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.alex.test.village.brain.TavernLifeBalance.*;

/**
 * 12-21 plan R3 (a tavern that feels alive): guests near a laugh, a story, an arm wrestling slam or a dice win join in a
 * moment later. A cue is only a wish: {@link TavernLife} plays it on its own tick, and only if the guest is still doing
 * nothing else then ({@link TavernLife#mayStart}, not in a toast, bout or game); else it is dropped. A reaction never sets
 * off another one. At most {@link TavernLifeBalance#REACT_MAX} onlookers per event. Server thread only; nothing is saved.
 */
final class TavernReactions {
    private TavernReactions() {}

    /** What to do, when, and to whom it is meant; {@code doing} null = a nod. */
    record Cue(@Nullable VillagerAnimationState doing, long at, java.util.UUID to) {}

    private static final Map<UUID, Cue> CUES = new HashMap<>();

    /** A guest's own laugh: one free guest close by laughs along, 1 time in {@link TavernLifeBalance#LAUGH_SPREAD_ONE_IN}. */
    static void laughed(ServerLevel level, NpcEntity from, long now) {
        if (level.getRandom().nextInt(LAUGH_SPREAD_ONE_IN) != 0) return;
        for (NpcEntity n : onlookers(level, from, LAUGH_COMPANY_RADIUS, 1))
            cue(n, from, VillagerAnimationState.TAVERN_LAUGH, now, 6, 16);
    }

    /** A story begins: the others close by look at the teller, and the teller at the nearest of them. */
    static void storyBegins(ServerLevel level, NpcEntity teller) {
        NpcEntity nearest = null;
        for (NpcEntity n : onlookers(level, teller, STORY_REACT_RADIUS, REACT_MAX)) {
            n.looksTo(teller, STORY_LOOK_TICKS);
            if (teller.headReaches(n.getX(), n.getZ())
                    && (nearest == null || n.distanceToSqr(teller) < nearest.distanceToSqr(teller))) nearest = n;
        }
        if (nearest != null) teller.looksTo(nearest, STORY_LOOK_TICKS);
    }

    /** A story nearly told: the others close by (the same table) laugh or nod at its end. */
    static void storyEnds(ServerLevel level, NpcEntity teller, long now) {
        for (NpcEntity n : onlookers(level, teller, STORY_REACT_RADIUS, REACT_MAX))
            cue(n, teller, n.getRandom().nextInt(STORY_LAUGH_ONE_IN) == 0 ? VillagerAnimationState.TAVERN_LAUGH : null, now, 2, 14);
    }

    /** The slam of an arm wrestle: those watching clap or raise their tankard to the winner. */
    static void slam(ServerLevel level, NpcEntity winner, long now) {
        for (NpcEntity n : onlookers(level, winner, WATCH_RADIUS, REACT_MAX))
            cue(n, winner, n.getRandom().nextBoolean() ? VillagerAnimationState.TAVERN_CLAP : VillagerAnimationState.TAVERN_RAISE, now, 2, 10);
    }

    /** A dice round won: those close by who did not play raise their tankard to the winner. */
    static void diceWin(ServerLevel level, NpcEntity winner, long now) {
        for (NpcEntity n : onlookers(level, winner, DICE_WATCH_RADIUS, REACT_MAX))
            cue(n, winner, VillagerAnimationState.TAVERN_RAISE, now, 4, 14);
    }

    /** {@link TavernLife}: the cue due for this guest now (taken away), or null; one too old is dropped. */
    @Nullable
    static Cue due(NpcEntity npc, long now) {
        Cue c = CUES.get(npc.getUUID());
        if (c == null || now < c.at()) return null;
        CUES.remove(npc.getUUID());
        return now - c.at() > CUE_STALE_TICKS ? null : c;
    }

    /** Server stopping: nothing of this world is kept for the next one. */
    static void clear() {
        CUES.clear();
    }

    private static void cue(NpcEntity n, NpcEntity to, @Nullable VillagerAnimationState doing, long now, int minDelay, int maxDelay) {
        CUES.put(n.getUUID(), new Cue(doing, now + minDelay + n.getRandom().nextInt(maxDelay - minDelay + 1), to.getUUID()));
    }

    /** Free tavern guests (tankard in hand, doing nothing, not cued yet) within {@code radius} of {@code from}, at most {@code max}, shuffled. */
    private static List<NpcEntity> onlookers(ServerLevel level, NpcEntity from, double radius, int max) {
        List<NpcEntity> out = new ArrayList<>(level.getEntitiesOfClass(NpcEntity.class, from.getBoundingBox().inflate(radius),
                n -> n != from && n.isAlive() && n.distanceToSqr(from) <= radius * radius && TavernLife.isGuest(n)
                        && TavernLife.mayStart(n) && !TavernMoments.inPair(n) && !CUES.containsKey(n.getUUID())));
        Collections.shuffle(out, new java.util.Random(level.getRandom().nextLong()));
        return out.size() > max ? out.subList(0, max) : out;
    }
}
