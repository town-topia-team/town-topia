package com.alex.test.village.walk;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.walk.WalkMind.Habits;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;

/**
 * What differs from body to body on a walk by {@link Walker}: settings only, no walking.
 *
 * @param habits    how often it plans, when it gives up ({@link WalkMind})
 * @param ways      what it may walk on
 * @param ends      the tile its way ends on
 * @param endEases  whether it slows down on the last blocks (somebody who closes in on a foe does not)
 * @param tiles     0: a way right there or none, however long the search. Else it looks at so many tiles at most and takes the way that gets it nearest
 */
public record WalkRules(Habits habits, Ways ways, Ends ends, boolean endEases, int tiles) {

    /** What a body may walk on. Made on the server thread, kept for half a minute, read by the search on its own thread: it must never change after. */
    public interface Ways {
        RouteRules on(NavGraph graph);

        /** Another number: other rules from now on (it may open doors now). Asked before every way. */
        default int mood() { return 0; }
    }

    /** The tile a way to somewhere ends on; null: none there. Server thread. */
    public interface Ends {
        @Nullable BlockPos of(NavGraph graph, RouteRules rules, BlockPos to, boolean moving);
    }

    /** A goal in a wall or on a chest: the nearest tile this close. */
    public static final int NEAR_THE_GOAL = 3;
    /** Somebody on a roof or in a hole: the nearest tile so far across, up or down. */
    private static final int OFF_THE_TILES = 6, UP_OR_DOWN = 8, HIGH_UP = 32;

    /** The nearest tile it may stand on. */
    public static final Ends NEAREST = (graph, rules, to, moving) -> nearest(graph, rules, to, NEAR_THE_GOAL, NEAR_THE_GOAL);

    /** The same, and for somebody no tile is near of (on a roof, down a hole) the foot of the house. */
    public static final Ends NEAREST_TO_THEM = (graph, rules, to, moving) -> {
        BlockPos end = NEAREST.of(graph, rules, to, moving);
        return end == null && moving ? nearest(graph, rules, to, OFF_THE_TILES, UP_OR_DOWN) : end;
    };

    /** For a body that goes as near as it gets: some tile about there, however high up they stand (a tower top); how near it comes the search says. */
    public static final Ends UNDER_THEM = (graph, rules, to, moving) -> {
        BlockPos end = NEAREST.of(graph, rules, to, moving);
        return end == null ? nearest(graph, rules, to, OFF_THE_TILES, HIGH_UP) : end;
    };

    /** The nearest tile these rules let a body stand on, so far across and up or down at most. */
    @Nullable
    public static BlockPos nearest(NavGraph graph, RouteRules rules, BlockPos to, int across, int up) {
        NavNode node = graph.nearestRoutable(to, across, up, rules::mayEnter);
        return node == null ? null : node.feetPos();
    }

    /** Everything a villager may walk on: doors, gates, ladders. */
    public static final Ways AS_VILLAGERS = graph -> RouteRules.VILLAGER;

    public WalkRules(Habits habits, Ways ways) { this(habits, ways, NEAREST, true, 0); }

    public WalkRules endingAt(Ends other) { return new WalkRules(habits, ways, other, endEases, tiles); }

    public WalkRules hurryingToTheEnd() { return new WalkRules(habits, ways, ends, false, tiles); }

    /** Where there is no way it goes as near as it gets, looking at so many tiles at most. */
    public WalkRules asNearAsItGets(int tiles) { return new WalkRules(habits, ways, ends, endEases, tiles); }
}
