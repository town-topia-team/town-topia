package com.alex.test.village.walk;

import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * One way being looked for on another thread (12-30): begun, waited for, and taken only when nothing was built on it meanwhile. The villagers
 * ({@code VillagerModel}) and everybody else ({@link Walker}) look for their ways with this one; what they do with the answer is theirs.
 *
 * <p>Whatever the search needs of the world is worked out before it is begun: on the other thread it may read the map and nothing else.
 */
public final class WaySearch {

    public enum Answer {
        /** Not done yet, or none begun. */
        NONE_YET,
        /** The search broke ({@link #broke}). That says nothing about whether there is a way. */
        BROKE,
        /** No way leads there. */
        NO_WAY,
        /** Something was built on it meanwhile, or the map is another one. */
        STALE,
        /** {@link #way}. */
        FOUND
    }

    @Nullable private CompletableFuture<AStarPathfinder.Route> search;
    @Nullable private NavGraph graph;
    private long version;
    @Nullable private AStarPathfinder.Route way;
    @Nullable private Throwable broke;

    /** Begins one; one under way is forgotten. */
    public void begin(NavGraph graph, Supplier<AStarPathfinder.Route> looks) {
        forget();
        this.graph = graph;
        version = graph.version();
        search = CompletableFuture.supplyAsync(looks);
    }

    public boolean isLooking() { return search != null; }

    /** The answer, once. After it nothing is being looked for. */
    public Answer take(@Nullable NavGraph now) {
        if (search == null || !search.isDone()) return Answer.NONE_YET;
        // Let go of first: reading a search that broke throws, and still held it would throw again every tick.
        CompletableFuture<AStarPathfinder.Route> done = search;
        NavGraph on = graph;
        search = null;
        graph = null;
        way = null;
        broke = null;
        if (done.isCompletedExceptionally()) {
            broke = done.handle((none, why) -> why).getNow(null);
            return Answer.BROKE;
        }
        AStarPathfinder.Route found = done.getNow(null);
        if (found == null || found.waypoints().isEmpty()) return Answer.NO_WAY;
        if (now != on || on.changedSince(version, found.cells())) return Answer.STALE;
        way = found;
        return Answer.FOUND;
    }

    /** The way found, handed out once: it holds on to the whole map it was found on. */
    @Nullable public AStarPathfinder.Route way() {
        AStarPathfinder.Route found = way;
        way = null;
        return found;
    }
    @Nullable public Throwable broke() { return broke; }

    /** Lets go of it. This does not stop a search under way, only nobody asks for its answer. */
    public void forget() {
        if (search != null) search.cancel(false);
        search = null;
        graph = null;
        way = null;
        broke = null;
    }
}
