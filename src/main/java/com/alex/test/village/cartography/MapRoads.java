package com.alex.test.village.cartography;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The roads of a village, block by block: what each block is to become, how far the work is, and what lay there
 * before, so a road can be taken up again. A block belongs to one road at most. Whether a laid block still is a road
 * block is asked of the world, never remembered here. Minecraft-free (JUnit runs without the game).
 */
public final class MapRoads {

    public static final int MOST = 40;
    /** Blocks of all roads together. */
    public static final int MOST_TILES = 12_000;
    /** A drawn road's length. */
    public static final int SHORTEST = 4, LONGEST = 300;
    public static final int NARROW = 2, WIDE = 3;
    /** Blocks one click on an existing path takes over at most. */
    public static final int MOST_TAKEN = 3_000;

    /** What a road is made of. New kinds go last: the place in this list is what is sent and saved by name. */
    public enum Kind {
        PATH, GRAVEL, COBBLESTONE, STONE_BRICKS;

        /** Made with a shovel from the ground itself; the others need a block each. */
        public boolean dug() { return this == PATH; }

        @Nullable
        public static Kind byName(String name) {
            for (Kind kind : values()) if (kind.name().equals(name)) return kind;
            return null;
        }
    }

    public enum State {
        /** Still to be laid. */
        OPEN,
        /** Laid by the Cartographer, or found there already. */
        LAID,
        /** Can't be laid as things are: water, a room, a tree. Looked at again another day. */
        LEFT
    }

    /** One block of a road. */
    public static final class Tile {
        public final int x, z;
        private int y;
        private State state;
        /** The block that was there before, empty when the road block itself was. */
        private String before;
        /** The road block of an older road that lies here until this one is laid, or taken up instead; null for none. */
        @Nullable private Kind lies;
        /** Somebody had put {@link #before} there. */
        private boolean placed;
        /** The day he first found no way to it while its road is on the way out. */
        private long noWaySince = Long.MIN_VALUE;

        public Tile(int x, int z) { this(x, z, 0, State.OPEN, ""); }

        Tile(int x, int z, int y, State state, String before) {
            this.x = x;
            this.z = z;
            this.y = y;
            this.state = state;
            this.before = before;
        }

        /** The height of the road block; means nothing before it is laid. */
        public int y() { return y; }
        public State state() { return state; }
        public String before() { return before; }
        @Nullable public Kind lies() { return lies; }
        public boolean placed() { return placed; }

        /** As it was saved. */
        Tile with(@Nullable Kind lies, boolean placed) {
            this.lies = lies;
            this.placed = placed;
            return this;
        }
    }

    public static final class Road {
        private final int id;
        private final Kind kind;
        private final int wide;
        /** Was there before the map: rubbing it out only forgets it. */
        private final boolean found;
        /** Rubbed out: the Cartographer takes it up again. */
        private boolean leaving;
        /** In walking order. */
        private final List<Tile> tiles;
        /** Nothing could be done on it a moment ago: left alone until this game time. Not saved. */
        private long restsUntil;

        Road(int id, Kind kind, int wide, boolean found, boolean leaving, List<Tile> tiles) {
            this.id = id;
            this.kind = kind;
            this.wide = wide;
            this.found = found;
            this.leaving = leaving;
            this.tiles = tiles;
        }

        public int id() { return id; }
        public Kind kind() { return kind; }
        public int wide() { return wide; }
        public boolean found() { return found; }
        public boolean leaving() { return leaving; }
        public boolean rests(long now) { return now < restsUntil; }
        public void restUntil(long time) { restsUntil = time; }
        public List<Tile> tiles() { return Collections.unmodifiableList(tiles); }

        public int count(State state) {
            int count = 0;
            for (Tile tile : tiles) if (tile.state == state) count++;
            return count;
        }
    }

    private final List<Road> roads = new ArrayList<>();
    /** Every block of every road by place, and the road it is in. */
    private final Map<Long, Tile> tiles = new HashMap<>();
    private final Map<Long, Road> owners = new HashMap<>();
    /** The day blocks that could not be laid were last given another chance. */
    private long lookedAgain = Long.MIN_VALUE;
    /** Moves with every change to a road or a block of one. */
    private int version;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    public List<Road> all() { return Collections.unmodifiableList(roads); }
    public boolean isEmpty() { return roads.isEmpty(); }
    public int version() { return version; }
    public int size() { return tiles.size(); }

    @Nullable
    public Road byId(int id) {
        for (Road road : roads) if (road.id == id) return road;
        return null;
    }

    /** The road with a block at this place, laid or not, or null. */
    @Nullable public Road at(int x, int z) { return owners.get(key(x, z)); }

    @Nullable public Tile tile(int x, int z) { return tiles.get(key(x, z)); }

    /** What the road block laid exactly here is made of, or null. The world says whether it is still there. */
    @Nullable
    public Kind laidAt(int x, int y, int z) {
        if (tiles.isEmpty()) return null;
        Tile tile = tiles.get(key(x, z));
        return tile == null || tile.y != y ? null : lying(tile);
    }

    /** The road block that lies at this place now: its road's own, or an older one's that is still to be replaced; null for none. */
    @Nullable
    public Kind lying(Tile tile) {
        if (tile.lies != null) return tile.lies;
        Road road = tile.state == State.LAID ? owners.get(key(tile.x, tile.z)) : null;
        return road == null ? null : road.kind;
    }

    /** The first free number, so a road rubbed out makes room for the next one. */
    private int freeId() {
        int id = 1;
        while (byId(id) != null) id++;
        return id;
    }

    /** Whether a road of this many blocks still fits. */
    public boolean hasRoom(int blocks) {
        return roads.size() < MOST && tiles.size() + blocks <= MOST_TILES;
    }

    /**
     * A new road over these places (x, z, x, z, ...). Where another road lies already, those blocks go over to this
     * one and are laid anew. Null when the map is full.
     */
    @Nullable
    public Road add(Kind kind, int wide, int[] places) {
        if (!hasRoom(places.length / 2)) return null;
        List<Tile> fresh = new ArrayList<>(places.length / 2);
        for (int i = 0; i + 1 < places.length; i += 2) fresh.add(new Tile(places[i], places[i + 1]));
        return put(new Road(freeId(), kind, wide, false, false, fresh));
    }

    /** A path that is there already becomes a road as it is (x, y, z, x, y, z, ...); blocks of other roads stay theirs. */
    @Nullable
    public Road take(Kind kind, int[] blocks) {
        List<Tile> found = new ArrayList<>(blocks.length / 3);
        for (int i = 0; i + 2 < blocks.length; i += 3) {
            if (at(blocks[i], blocks[i + 2]) == null) found.add(new Tile(blocks[i], blocks[i + 2], blocks[i + 1], State.LAID, ""));
        }
        if (found.isEmpty() || !hasRoom(found.size())) return null;
        return put(new Road(freeId(), kind, 0, true, false, found));
    }

    private Road put(Road road) {
        for (int i = 0; i < road.tiles.size(); i++) {
            Tile tile = road.tiles.get(i);
            long key = key(tile.x, tile.z);
            Tile old = tiles.get(key);
            Road owner = owners.get(key);
            if (old != null) {
                // Laid before: the new road remembers the ground under both, where it was, and what lies there meanwhile.
                Kind lies = lying(old);
                if (lies != null && tile.state == State.OPEN) {
                    tile.before = old.before.isEmpty() && lies != road.kind ? blockName(lies) : old.before;
                    tile.placed = old.placed;
                    tile.y = old.y;
                    tile.lies = lies;
                }
                owner.tiles.remove(old);
            }
            tiles.put(key, tile);
            owners.put(key, road);
        }
        roads.add(road);
        roads.removeIf(one -> one.tiles.isEmpty());
        version++;
        return road;
    }

    /** The block a road of this kind is laid with. */
    public static String blockName(Kind kind) {
        return switch (kind) {
            case PATH -> "minecraft:dirt_path";
            case GRAVEL -> "minecraft:gravel";
            case COBBLESTONE -> "minecraft:cobblestone";
            case STONE_BRICKS -> "minecraft:stone_bricks";
        };
    }

    /** The kind of road laid with this block, or null. */
    @Nullable
    static Kind kindOfBlock(String block) {
        for (Kind kind : Kind.values()) if (blockName(kind).equals(block)) return kind;
        return null;
    }

    /**
     * Rubs a road out. One that was there before the map, or that nobody laid yet, is gone at once; the blocks the
     * Cartographer laid are first taken up again. False when there is no such road or it is on its way out already.
     */
    public boolean erase(int id) {
        Road road = byId(id);
        if (road == null || road.leaving) return false;
        for (Tile tile : List.copyOf(road.tiles)) {
            Kind lies = lying(tile);
            // Not laid yet, found, or laid over a road block that was there already: nothing to put back.
            if (road.found || lies == null || tile.before.isEmpty() || tile.before.equals(blockName(lies))) drop(road, tile);
            // An older road's block still lies there: that one is taken up.
            else tile.state = State.LAID;
        }
        road.leaving = true;
        version++;
        return true;
    }

    // =========================================================================
    // The Cartographer's work
    // =========================================================================

    /** The block at this height is a road block now; {@code before} is what it took the place of, empty for nothing. */
    public void laid(Tile tile, int y, String before) {
        // Laid once more after it was broken: what was there first is still what goes back.
        if (tile.before.isEmpty()) tile.before = before;
        tile.y = y;
        tile.lies = null;
        tile.state = State.LAID;
        version++;
    }

    /** As {@link #laid(Tile, int, String)}; {@code placed} says somebody had put that ground there. */
    public void laid(Tile tile, int y, String before, boolean placed) {
        if (tile.before.isEmpty()) tile.placed = placed;
        laid(tile, y, before);
    }

    /** He finds no way to a block of a road on its way out: after a day of that it stays as it is. */
    public void noWay(Tile tile, long day) {
        if (tile.noWaySince == Long.MIN_VALUE) tile.noWaySince = day;
        else if (day > tile.noWaySince) forget(tile);
    }

    /** The village got smaller: what lies outside these chunks is nobody's road any more. */
    public void keepWithin(int minX, int minZ, int maxX, int maxZ) {
        for (Tile tile : List.copyOf(tiles.values())) {
            if (tile.x >> 4 < minX || tile.x >> 4 > maxX || tile.z >> 4 < minZ || tile.z >> 4 > maxZ) forget(tile);
        }
    }

    /** Can't be laid now. */
    public void left(Tile tile) {
        if (tile.state == State.LEFT) return;
        tile.state = State.LEFT;
        version++;
    }

    /** This block is no longer part of its road: somebody put something else there, or it was taken up again. */
    public void forget(Tile tile) {
        Road road = owners.get(key(tile.x, tile.z));
        if (road == null || tiles.get(key(tile.x, tile.z)) != tile) return;
        drop(road, tile);
        version++;
    }

    private void drop(Road road, Tile tile) {
        road.tiles.remove(tile);
        tiles.remove(key(tile.x, tile.z));
        owners.remove(key(tile.x, tile.z));
        if (road.tiles.isEmpty()) roads.remove(road);
    }

    /** On a new day the blocks that could not be laid get another chance: the tree may be gone. */
    public void newDay(long day) {
        if (day == lookedAgain) return;
        lookedAgain = day;
        for (Tile tile : tiles.values()) {
            if (tile.state != State.LEFT) continue;
            tile.state = State.OPEN;
            version++;
        }
    }

    // =========================================================================
    // Saving
    // =========================================================================

    /** Puts saved roads back; a block two of them claim stays with the first. */
    public void restore(List<Road> saved) {
        roads.clear();
        tiles.clear();
        owners.clear();
        for (Road road : saved) {
            if (byId(road.id) != null) continue;
            road.tiles.removeIf(tile -> tiles.containsKey(key(tile.x, tile.z)));
            if (road.tiles.isEmpty()) continue;
            for (Tile tile : road.tiles) {
                tiles.put(key(tile.x, tile.z), tile);
                owners.put(key(tile.x, tile.z), road);
            }
            roads.add(road);
        }
        version++;
    }
}
