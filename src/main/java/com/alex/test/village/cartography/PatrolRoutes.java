package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The guard patrols drawn on a village's map and who walks them. Minecraft-free (JUnit runs without the game).
 */
public final class PatrolRoutes {

    /** Each patrol has its own number and colour on the map. */
    public static final int MOST = 8;
    /** Blocks between two stops, about. */
    public static final int STOP_GAP = 11;
    public static final int SHORTEST = 16;
    public static final int LONGEST = 1600;
    /** A line that comes back this close to its start is a round. */
    private static final int CLOSES_WITHIN = 10;
    private static final int SHORTEST_LOOP = 40;

    /** One patrol: the line, and the stops on it. A round is walked round and round, a line there and back. */
    public static final class Route {
        private final int id;
        private final MapLine line;
        private final boolean loop;
        private final int[] stops;

        public Route(int id, MapLine line) {
            this.id = id;
            this.line = line;
            this.loop = closes(line);
            this.stops = line.along(STOP_GAP, loop);
        }

        public int id() { return id; }
        public MapLine line() { return line; }
        public boolean loop() { return loop; }
        public int length() { return (int) Math.round(line.length(loop)); }
        public int stops() { return stops.length / 2; }
        public int stopX(int stop) { return stops[stop * 2]; }
        public int stopZ(int stop) { return stops[stop * 2 + 1]; }

        /** Steps until a guard is back where he began: a line's stops come by twice, its two ends once. */
        public int cycle() { return loop ? stops() : Math.max(1, stops() * 2 - 2); }

        /** The stop at a step of the way round. */
        public int stopAt(int step) {
            int at = Math.floorMod(step, cycle());
            return at < stops() ? at : cycle() - at;
        }
    }

    private final List<Route> routes = new ArrayList<>();
    private final Map<UUID, Integer> walkers = new HashMap<>();

    public static boolean closes(MapLine line) {
        int last = line.size() - 1;
        return line.length(false) >= SHORTEST_LOOP
                && Math.hypot(line.x(last) - line.x(0), line.z(last) - line.z(0)) <= CLOSES_WITHIN;
    }

    public List<Route> all() { return Collections.unmodifiableList(routes); }
    public boolean isEmpty() { return routes.isEmpty() && walkers.isEmpty(); }

    public Route get(int id) {
        for (Route route : routes) if (route.id == id) return route;
        return null;
    }

    /** The new patrol under the smallest free number, or null when there are {@link #MOST} already. */
    public Route add(MapLine line) {
        for (int id = 1; id <= MOST; id++) {
            if (get(id) != null) continue;
            Route route = new Route(id, line);
            routes.add(route);
            routes.sort(Comparator.comparingInt(Route::id));
            return route;
        }
        return null;
    }

    /** Takes a patrol off the map; its guards go back to what they did before. */
    public boolean remove(int id) {
        walkers.values().removeIf(walked -> walked == id);
        return routes.removeIf(route -> route.id == id);
    }

    /** The patrol this guard walks, or null. */
    public Route routeOf(UUID guard) {
        Integer id = walkers.get(guard);
        return id == null ? null : get(id);
    }

    /** Gives a guard a patrol; false when there is none of that number. */
    public boolean assign(UUID guard, int id) {
        if (get(id) == null) return false;
        walkers.put(guard, id);
        return true;
    }

    public boolean release(UUID guard) { return walkers.remove(guard) != null; }

    /** Everybody given to a patrol, always in the same order: the first two are a pair, the next two, and so on. */
    public List<UUID> walkersOf(int id) {
        List<UUID> found = new ArrayList<>();
        walkers.forEach((guard, walked) -> { if (walked == id) found.add(guard); });
        found.sort(Comparator.comparing(UUID::toString));
        return found;
    }

    public Map<UUID, Integer> walkers() { return Collections.unmodifiableMap(walkers); }

    /** What was saved; a second patrol of one number and guards of a patrol that is gone are left out. */
    public void restore(List<Route> saved, Map<UUID, Integer> given) {
        routes.clear();
        walkers.clear();
        for (Route route : saved) if (route.id >= 1 && route.id <= MOST && get(route.id) == null) routes.add(route);
        routes.sort(Comparator.comparingInt(Route::id));
        given.forEach(this::assign);
    }
}
