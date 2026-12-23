package com.alex.test.village;

import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.RoadGround;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import javax.annotation.Nullable;

/**
 * The village map's tiles that are road (Cartographer round 10, {@link WalkFeel#roadChoice}): feet cells
 * ({@link NavNode#key}) over road blocks that are still there, and the box they lie in. Never changed once made, so a
 * route search on a worker thread may read it; {@link Marks} hands the map a new one.
 */
public final class RoadTiles {

    public static final RoadTiles NONE = new RoadTiles(new LongOpenHashSet(0), 0, 0, 0, 0);

    /** A road further than this out of the way of a walk is not worth a look, whatever the walk's length. */
    private static final int NEAR = 8;

    private final LongOpenHashSet cells;
    private final int minX, minZ, maxX, maxZ;

    private RoadTiles(LongOpenHashSet cells, int minX, int minZ, int maxX, int maxZ) {
        this.cells = cells;
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
    }

    public boolean isEmpty() { return cells.isEmpty(); }

    public int size() { return cells.size(); }

    public boolean has(int x, int feetY, int z) {
        return !cells.isEmpty() && cells.contains(NavNode.key(x, feetY, z));
    }

    boolean has(NavNode node) { return has(node.x, node.feetY, node.z); }

    /** These roads, or none when they all lie well out of the way between two places: such a walk is planned as ever. */
    RoadTiles between(NavNode a, NavNode b) {
        if (isEmpty()) return NONE;
        int slack = NEAR + (Math.abs(a.x - b.x) + Math.abs(a.z - b.z)) / 8;
        boolean apart = Math.max(a.x, b.x) + slack < minX || Math.min(a.x, b.x) - slack > maxX
                || Math.max(a.z, b.z) + slack < minZ || Math.min(a.z, b.z) - slack > maxZ;
        return apart ? NONE : this;
    }

    /**
     * Keeps a village map's road tiles up to date: worked out again when a road or the map changed, at most every
     * {@link #EVERY} ticks. Asks the map, not the world: its tiles know the block under them. One per village.
     */
    static final class Marks {

        private static final int EVERY = 40;

        @Nullable private NavGraph graph;
        private long tilesVersion = Long.MIN_VALUE;
        private int roadsVersion;
        private int wait;

        void tick(@Nullable NavGraph g, MapRoads roads) {
            if (g == null) {
                graph = null;
                return;
            }
            if (g == graph && g.tilesVersion() == tilesVersion && roads.version() == roadsVersion) return;
            if (g == graph && wait-- > 0) return;
            graph = g;
            tilesVersion = g.tilesVersion();
            roadsVersion = roads.version();
            wait = EVERY;
            g.setRoadTiles(read(g, roads));
        }

        private static RoadTiles read(NavGraph g, MapRoads roads) {
            if (roads.isEmpty()) return NONE;
            LongOpenHashSet cells = new LongOpenHashSet();
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (MapRoads.Road road : roads.all()) {
                for (MapRoads.Tile tile : road.tiles()) {
                    MapRoads.Kind lies = roads.lying(tile);
                    if (lies == null) continue;
                    // The block is the floor, so the feet are in the cell over it, a path's lower top included.
                    NavNode node = g.nodeAt(tile.x, tile.y() + 1, tile.z);
                    if (node == null || node.surfaceBlock != RoadGround.block(lies)) continue;
                    cells.add(NavNode.key(node.x, node.feetY, node.z));
                    minX = Math.min(minX, node.x);
                    maxX = Math.max(maxX, node.x);
                    minZ = Math.min(minZ, node.z);
                    maxZ = Math.max(maxZ, node.z);
                }
            }
            return cells.isEmpty() ? NONE : new RoadTiles(cells, minX, minZ, maxX, maxZ);
        }
    }
}
