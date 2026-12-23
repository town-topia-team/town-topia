package com.alex.test.village;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Off the tables R2 (12-21, walking plan): which of the map's tiles are table tops ({@link TableTops}), so the route
 * search can price a climb onto one ({@link NavGraph#tableTops}). Worked out again whenever the map's tiles changed
 * ({@link NavGraph#tilesVersion}, not a failed jump), a slice of tiles a tick on the server thread (block reads), and
 * handed to the map whole when done; until then the last answer stands. A pass always runs to its end, even if the tiles
 * change meanwhile (the next pass takes that in), so a busy map never starves it; only a new map object starts over.
 * One per village, ticked from {@link VillageManager}.
 */
final class TableTopMarks {

    /** Tiles looked at per tick: a village map of 80,000 tiles takes 80 ticks (4 s); most are a few map lookups. */
    static final int PER_TICK = 1000;

    /** The map being marked, and the tiles version of it last handed its marks. */
    @Nullable private NavGraph graph;
    private long doneVersion = Long.MIN_VALUE;
    /** A pass under way: the tiles version it began from, its tiles then, how far it is and what it found. */
    private long workVersion = Long.MIN_VALUE;
    @Nullable private List<NavNode> work;
    private int next;
    @Nullable private LongOpenHashSet found;

    void tick(Level level, @Nullable NavGraph g) {
        if (g == null) {
            graph = null;
            work = null;
            found = null;
            return;
        }
        long v = g.tilesVersion();
        if (g != graph) {                         // a new map object: whatever was under way was for the old one
            graph = g;
            doneVersion = Long.MIN_VALUE;
            work = null;
        }
        if (work == null && v != doneVersion) {   // its tiles changed since the last pass (or never marked)
            workVersion = v;
            work = new ArrayList<>(g.allNodes());
            next = 0;
            found = new LongOpenHashSet();
        }
        if (work == null) return;   // up to date
        int end = Math.min(work.size(), next + PER_TICK);
        for (; next < end; next++) {
            NavNode n = work.get(next);
            if (TableTops.isTop(level, g, n.feetPos())) found.add(NavNode.key(n.x, n.feetY, n.z));
        }
        if (next < work.size()) return;
        g.setTableTops(LongSets.unmodifiable(found));
        doneVersion = workVersion;
        work = null;
        found = null;
    }
}
