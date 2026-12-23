package com.alex.test.village.raid;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.nav.WalkInFlood;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * Raiders reach the village (12-21): the walk-in map of one kind of raider, made by a
 * {@link WalkInFlood} over the village map from its doors outward. It knows for every tile that leads
 * in how many tiles the walk is and which door it ends at. Raids come from its {@link #spots}
 * ({@code raidwayin}); riders and big bodies follow it in ({@link #ahead}, {@code raidlegsin}).
 *
 * <p>Two kinds: raiders that open doors and gates (illagers), and those that open nothing (the dead,
 * riders, ravagers, the Warlord). Nobody climbs ladders or opens a ranch gate ({@link RouteRules}).
 *
 * <p>Immutable once made. {@link #ask} reads the village on the server thread, {@link #work} may run
 * on a worker, the questions are asked on the server thread again (tiles may have changed since: they
 * are looked up by place, not kept).
 */
final class WayIn {

    /**
     * Ground a raid may come from: its walk and whether that is a fair one, whether it lies outside the
     * built-up part, and whether the map ends here.
     */
    record Place(BlockPos feet, int walk, boolean fair, boolean outside, boolean mapEdge) {}

    /**
     * Both kinds' maps: the raiders that open doors, and those that open nothing. Null: no door they can get near.
     * {@code rim}: the outermost ground all round, when nobody at all walks on from it to the map's border.
     */
    record Both(@Nullable WayIn opens, @Nullable WayIn shut, List<Rim> rim) {

        /**
         * Whether that is a wall without a gate (dry ground as high goes on right behind it, mostly) and no shore or
         * cliff. The village map cannot tell: it ends there. {@code ground}: the height a body stands at on the open
         * ground at x, z; {@link #NO_GROUND} for water and where the world is not loaded.
         */
        boolean walledIn(IntBinaryOperator ground) {
            int goesOn = 0;
            for (Rim at : rim) {
                for (int d = WALL_FROM; d <= WALL_TO; d++) {
                    int y = ground.applyAsInt((int) Math.round(at.feet.getX() + at.dx * d), (int) Math.round(at.feet.getZ() + at.dz * d));
                    if (y == NO_GROUND || Math.abs(y - at.feet.getY()) > 1) continue;
                    goesOn++;
                    break;
                }
            }
            return 2 * goesOn > rim.size();
        }

        /** The same maps with no place for a raid to come from. */
        Both closed() {
            return new Both(opens == null ? null : opens.with(List.of()), shut == null ? null : shut.with(List.of()), List.of());
        }
    }

    /** The outermost tile towards one side, and which way out is. */
    record Rim(BlockPos feet, double dx, double dz) {}

    static final int NO_GROUND = Integer.MIN_VALUE;
    private static final int RIM_SIDES = 24;
    /** Ground that reaches the map's border towards this many of them leads out; a mine tunnel does towards one or two. */
    private static final int BORDER_SIDES = 4;
    /** This far under the raiders' lowest ground: a mine or a cave down a ladder, no way out. */
    private static final int CELLAR = 16;
    /** Behind a wall: this many blocks on from the last tile inside it. */
    private static final int WALL_FROM = 2;
    private static final int WALL_TO = 5;

    /** No raid from nearer than this many tiles' walk to a door. */
    static final int WALK_LEAST = 16;
    /** Kept off the map's own border (a camp is 7 blocks wide), and how near it counts as its edge. */
    private static final int BORDER_CLEAR = 8;
    private static final int BORDER_BAND = 24;
    /** Outside the built-up part: this far beyond the outermost doors. */
    private static final int OUT_CLEAR = 8;
    /** One place kept per square of this many blocks (a power of two: 4). */
    private static final int THIN_SHIFT = 2;
    /** Tiles this near a shut-off door count as standing at it. */
    private static final int DOOR_XZ = 2;
    private static final int DOOR_Y = 2;
    private static final int ON_MAP_XZ = 1;
    private static final int ON_MAP_Y = 2;
    /** Off the reached ground: the way on starts at the nearest reached tile this close. */
    private static final int BACK_XZ = 10;
    private static final int BACK_Y = 6;
    /** Looking for the main part of the village reads at most this many times the map. */
    private static final int WORK_MOST = 4;

    private final NavGraph graph;
    private final Long2IntOpenHashMap index;
    private final int[] steps;
    private final int[] door;
    private final List<BlockPos> doors;
    /** The building doors of the part of the village the way in leads to, each with the tile to stand on at it. */
    private final Map<BlockPos, BlockPos> doorTiles;
    private final List<Place> places;

    private WayIn(NavGraph graph, Long2IntOpenHashMap index, int[] steps, int[] door, List<BlockPos> doors,
                  Map<BlockPos, BlockPos> doorTiles, List<Place> places) {
        this.graph = graph;
        this.index = index;
        this.steps = steps;
        this.door = door;
        this.doors = doors;
        this.doorTiles = doorTiles;
        this.places = places;
    }

    /**
     * The two maps, on a worker. No raid starts on ground shut in with the houses:
     * <ul>
     *   <li>a wall with a gate in it: what opens nothing walks only inside it, so there is no place for that kind,
     *   and what the others have inside it is none either;</li>
     *   <li>a village closed to every raider (its only ways out are ladders, iron doors or ranch gates, which
     *   {@code anyone} passes): no place at all. An island or a valley is not that: nobody walks out of it. Nor
     *   out of a wall with no gate at all: {@link Both#walledIn} tells those apart.</li>
     * </ul>
     *
     * @param anyone the village's own people, who pass everything
     */
    static Both work(Ask opens, Ask shut, Ask anyone) {
        Flood withDoors = opens.flood(Integer.MIN_VALUE);
        Flood without = shut.flood(Integer.MIN_VALUE);
        if (withDoors == null) return new Both(null, without == null ? null : without.way, List.of());
        // Down a ladder into a mine or a cave is not out of the village.
        if (closedIn(withDoors, withDoors.border() ? null : anyone.flood(withDoors.lowest() - CELLAR))) {
            return new Both(withDoors.way, without == null ? null : without.way, List.of());
        }
        boolean walled = closedIn(without, withDoors);
        return new Both(withDoors.way.with(withDoors.places(without, walled)),
                without == null ? null : walled ? without.way : without.way.with(without.places(null, false)),
                withDoors.border() ? List.of() : withDoors.rim);
    }

    /**
     * {@code narrow} walks only a yard of what {@code wide} does: not to the map's border where that does, or less
     * than half the open ground, or ground only {@code wide} has goes on right behind most of its edge.
     */
    private static boolean closedIn(@Nullable Flood narrow, @Nullable Flood wide) {
        if (narrow == null || wide == null || narrow.border()) return false;
        if (wide.border() && 2 * narrow.borderSides < wide.borderSides) return true;
        Box houses = Box.round(wide.way.doorTiles.keySet());
        if (2 * narrow.outside(houses) < wide.outside(houses)) return true;
        int behind = 0;
        for (Rim at : narrow.rim) if (goesOnBehind(at, narrow, wide)) behind++;
        return 2 * behind > narrow.rim.size();
    }

    private static boolean goesOnBehind(Rim at, Flood narrow, Flood wide) {
        for (int d = WALL_FROM; d <= WALL_TO; d++) {
            int x = (int) Math.round(at.feet.getX() + at.dx * d), z = (int) Math.round(at.feet.getZ() + at.dz * d);
            for (int y = at.feet.getY() - 1; y <= at.feet.getY() + 1; y++) {
                NavNode tile = wide.way.graph.nodeAt(x, y, z);
                if (tile != null && wide.way.distance(tile) >= 0 && narrow.way.distance(tile) < 0) return true;
            }
        }
        return false;
    }

    private WayIn with(List<Place> places) {
        return new WayIn(graph, index, steps, door, doors, doorTiles, places);
    }

    /** The built-up part: the box round the doors and a little more. */
    private record Box(int minX, int maxX, int minZ, int maxZ) {
        static Box round(Set<BlockPos> doors) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos at : doors) {
                minX = Math.min(minX, at.getX() - OUT_CLEAR);
                maxX = Math.max(maxX, at.getX() + OUT_CLEAR);
                minZ = Math.min(minZ, at.getZ() - OUT_CLEAR);
                maxZ = Math.max(maxZ, at.getZ() + OUT_CLEAR);
            }
            return new Box(minX, maxX, minZ, maxZ);
        }

        boolean outside(NavNode tile) {
            return tile.x < minX || tile.x > maxX || tile.z < minZ || tile.z > maxZ;
        }
    }

    /**
     * One kind's walk-in map with no places picked yet, its tiles in order; {@code rim}: the outermost towards each
     * side, {@code borderSides} of them at the map's border. Tiles under {@code floor} are not looked at for those.
     */
    private record Flood(List<NavNode> tiles, WayIn way, int floor, List<Rim> rim, int borderSides) {

        static Flood of(List<NavNode> tiles, WayIn way, int floor) {
            Box houses = Box.round(way.doorTiles.keySet());
            double midX = (houses.minX + houses.maxX) / 2.0, midZ = (houses.minZ + houses.maxZ) / 2.0;
            NavNode[] outermost = new NavNode[RIM_SIDES];
            double[] far = new double[RIM_SIDES];
            boolean[] border = new boolean[RIM_SIDES];
            for (NavNode tile : tiles) {
                if (tile.feetY < floor) continue;
                double dx = tile.x - midX, dz = tile.z - midZ, off = Math.hypot(dx, dz);
                int side = Math.floorMod((int) Math.floor(Math.atan2(dz, dx) / (2 * Math.PI) * RIM_SIDES), RIM_SIDES);
                border[side] |= toBorder(way.graph, tile) < BORDER_CLEAR;
                if (off <= far[side]) continue;
                far[side] = off;
                outermost[side] = tile;
            }
            List<Rim> rim = new ArrayList<>();
            int borderSides = 0;
            for (int side = 0; side < RIM_SIDES; side++) {
                if (border[side]) borderSides++;
                NavNode tile = outermost[side];
                if (tile != null) rim.add(new Rim(tile.feetPos(), (tile.x - midX) / far[side], (tile.z - midZ) / far[side]));
            }
            return new Flood(tiles, way, floor, List.copyOf(rim), borderSides);
        }

        /** It reaches the map's border, and not by one mine tunnel that ends there. */
        boolean border() {
            return borderSides >= BORDER_SIDES;
        }

        int lowest() {
            int y = Integer.MAX_VALUE;
            for (NavNode tile : tiles) y = Math.min(y, tile.feetY);
            return y;
        }

        int outside(Box houses) {
            int n = 0;
            for (NavNode tile : tiles) if (tile.feetY >= floor && houses.outside(tile)) n++;
            return n;
        }

        /**
         * The ground outside the wall: what only this map has, joined to the map's border (or, where nobody gets
         * there, to its outermost ground) without a gate between. Not a field with a gate, or the strip between two walls.
         */
        private Set<NavNode> beyondTheWall(Flood within) {
            Set<NavNode> open = Collections.newSetFromMap(new IdentityHashMap<>());
            List<NavNode> queue = new ArrayList<>();
            for (NavNode tile : tiles) {
                if (toBorder(way.graph, tile) < BORDER_CLEAR && onlyHere(tile, within) && open.add(tile)) queue.add(tile);
            }
            if (queue.isEmpty()) {
                for (Rim at : rim) {
                    NavNode tile = way.graph.nodeAt(at.feet.getX(), at.feet.getY(), at.feet.getZ());
                    if (tile != null && onlyHere(tile, within) && open.add(tile)) queue.add(tile);
                }
            }
            for (int i = 0; i < queue.size(); i++) {
                for (NavNode tile : queue.get(i).neighbours()) {
                    if (way.distance(tile) >= 0 && onlyHere(tile, within) && open.add(tile)) queue.add(tile);
                }
            }
            return open;
        }

        private static boolean onlyHere(NavNode tile, Flood within) {
            return !tile.portal && !tile.climb && within.way.distance(tile) < 0;
        }

        /**
         * The ground a raid may come from, thinned to one place every few blocks. {@code without}: the map of the
         * raiders that open nothing, when this is the other one. Ground only one of the two maps has lies behind a
         * gate: with the village {@code walled}, that is what is outside the wall, else a yard or a field.
         */
        List<Place> places(@Nullable Flood without, boolean walled) {
            Set<NavNode> beyond = walled ? beyondTheWall(without) : null;
            NavGraph graph = way.graph;
            Set<BlockPos> main = way.doorTiles.keySet();
            Box houses = Box.round(main);
            List<Place> out = new ArrayList<>();
            LongOpenHashSet taken = new LongOpenHashSet();
            for (int i = 0; i < way.steps.length; i++) {
                if (way.steps[i] < WALK_LEAST) continue;
                NavNode tile = tiles.get(i);
                if (tile.portal || tile.climb || tile.openTrapdoor) continue;
                int gap = toBorder(graph, tile);
                if (gap < BORDER_CLEAR) continue;
                boolean outside = houses.outside(tile);
                if (beyond != null ? !outside || !beyond.contains(tile)
                        : without != null && without.way.distance(tile) < 0) continue;
                if (!taken.add(BlockPos.asLong(tile.x >> THIN_SHIFT, tile.feetY >> THIN_SHIFT, tile.z >> THIN_SHIFT))) continue;
                int dx = 0, dz = 0, nearest = Integer.MAX_VALUE;
                for (BlockPos to : main) {
                    int ax = Math.abs(to.getX() - tile.x), az = Math.abs(to.getZ() - tile.z);
                    if (ax + az < nearest) {
                        nearest = ax + az;
                        dx = ax;
                        dz = az;
                    }
                }
                out.add(new Place(tile.feetPos(), way.steps[i], RaidSpotRules.fairWalk(way.steps[i], dx, dz), outside,
                        gap <= BORDER_BAND));
            }
            return out;
        }
    }

    /** Blocks from a tile to the nearest border of the village map. */
    private static int toBorder(NavGraph graph, NavNode tile) {
        return Math.min(Math.min(tile.x - graph.getBoundsMinX(), graph.getBoundsMaxX() - tile.x),
                Math.min(tile.z - graph.getBoundsMinZ(), graph.getBoundsMaxZ() - tile.z));
    }

    /** What the flood needs of the village, read on the server thread. */
    record Ask(NavGraph graph, RouteRules rules, List<BlockPos> doors, List<List<NavNode>> doorTiles) {

        /** The walk-in map, its places still to be picked; null when no door has a tile. {@code floor}: see {@link Flood}. */
        @Nullable
        private Flood flood(int floor) {
            WalkInFlood<NavNode> flood = WalkInFlood.of(doorTiles, new WalkInFlood.Ground<>() {
                @Override
                public NavNode[] beside(NavNode tile) {
                    return tile.neighbours();
                }

                @Override
                public boolean canWalk(NavNode from, NavNode to) {
                    return from.isRoutable() && passes(rules, from) && from.canStepTo(to) && !from.hasFailedStepTo(to);
                }
            }, WORK_MOST * graph.size());
            if (flood == null) return null;
            List<NavNode> tiles = flood.tiles();
            Long2IntOpenHashMap index = new Long2IntOpenHashMap(tiles.size());
            index.defaultReturnValue(-1);
            int[] steps = new int[tiles.size()];
            int[] door = new int[tiles.size()];
            for (int i = 0; i < steps.length; i++) {
                NavNode tile = tiles.get(i);
                index.put(NavNode.key(tile.x, tile.feetY, tile.z), i);
                steps[i] = flood.steps(i);
                door[i] = flood.door(i);
            }
            Map<BlockPos, BlockPos> at = new HashMap<>();
            for (int d = 0; d < doors.size(); d++) {
                NavNode tile = flood.doorTile(d);
                if (tile != null) at.putIfAbsent(doors.get(d), tile.feetPos());
            }
            return Flood.of(tiles, new WayIn(graph, index, steps, door, doors, at, List.of()), floor);
        }
    }

    /** The village's own people pass everything, iron doors too; their rules say so in {@code allowsEverything} only. */
    private static boolean passes(RouteRules rules, NavNode tile) {
        return rules.allowsEverything() || rules.mayEnter(tile);
    }

    /** Reads the doors of {@code village} and the tiles bodies with these rules stand on to be at them. Server thread. */
    static Ask ask(VillageManager village, NavGraph graph, RouteRules rules) {
        List<BlockPos> doors = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            BlockPos at = building.getDoorPos();
            if (at != null) doors.add(at.immutable());
        }
        BlockPos centre = RaidCamp.builtCentre(village);
        if (centre != null) doors.sort(Comparator.comparingDouble(at -> at.distSqr(centre)));
        List<List<NavNode>> tiles = new ArrayList<>(doors.size());
        for (BlockPos at : doors) {
            NavNode own = graph.nearestRoutable(at, 0, 1);
            if (own != null && passes(rules, own)) {
                tiles.add(List.of(own));
                continue;
            }
            // Shut to this raider (or no tile of its own): the ground on both sides. The flood finds out
            // which side is the street: the nearest tile alone was the room behind the door half the time.
            List<NavNode> beside = new ArrayList<>();
            graph.forEachNodeInBox(at, DOOR_XZ, DOOR_Y, node -> {
                if (node.isRoutable() && passes(rules, node)) beside.add(node);
            });
            beside.sort(Comparator.comparingDouble(node -> node.feetPos().distSqr(at)));
            tiles.add(beside);
        }
        return new Ask(graph, rules, doors, tiles);
    }

    NavGraph graph() { return graph; }

    /** Tiles that lead in. */
    int size() { return steps.length; }

    /** Ground a raid may come from; empty for a village nobody can walk to (or with no open ground round it). */
    List<Place> places() { return places; }

    /** Tiles to walk from {@code tile} to a door; -1 when it does not lead in. */
    int distance(NavNode tile) {
        int i = index.get(NavNode.key(tile.x, tile.feetY, tile.z));
        return i < 0 ? -1 : steps[i];
    }

    /** {@link #distance(NavNode)} for a body with its feet at {@code feet}. */
    int distance(BlockPos feet) {
        NavNode tile = tileUnder(feet);
        return tile == null ? -1 : distance(tile);
    }

    /** The building door the walk in from {@code feet} ends at; null off the ground that leads in. */
    @Nullable
    BlockPos doorFrom(BlockPos feet) {
        NavNode tile = tileUnder(feet);
        if (tile == null) return null;
        return doors.get(door[index.get(NavNode.key(tile.x, tile.feetY, tile.z))]);
    }

    /** This building door belongs to the part of the village the way in leads to. */
    boolean leadsTo(BlockPos buildingDoor) {
        return doorTiles.containsKey(buildingDoor);
    }

    /**
     * Where this kind of raider stands to be at a building door: on it, or on the street side of one it
     * cannot open. Null for a door outside the part the way in leads to.
     */
    @Nullable
    BlockPos tileAt(BlockPos buildingDoor) {
        return doorTiles.get(buildingDoor);
    }

    /** Blocks from {@code feet} to the nearest door the way in leads to, as the crow flies. */
    double straightToDoor(BlockPos feet) {
        double best = Double.MAX_VALUE;
        for (BlockPos at : doorTiles.keySet()) best = Math.min(best, at.distSqr(feet));
        return Math.sqrt(best);
    }

    /**
     * The ground round {@code spot} raiders can be put on: tiles that lead in, a step or two clear of it, joined to
     * it over open ground. Never the yard behind the wall the spot is beside, or through its gate. Empty when the
     * spot itself does not lead in.
     */
    List<BlockPos> groundNear(BlockPos spot, int xz, int y) {
        List<BlockPos> ground = new ArrayList<>();
        NavNode from = tileUnder(spot);
        if (from == null) return ground;
        Set<NavNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<NavNode> queue = new ArrayList<>();
        seen.add(from);
        queue.add(from);
        for (int i = 0; i < queue.size(); i++) {
            NavNode at = queue.get(i);
            if (Math.abs(at.x - spot.getX()) + Math.abs(at.z - spot.getZ()) >= 2) ground.add(at.feetPos());
            for (NavNode tile : at.neighbours()) {
                if (Math.abs(tile.x - spot.getX()) > xz || Math.abs(tile.z - spot.getZ()) > xz
                        || Math.abs(tile.feetY - spot.getY()) > y) continue;
                if (tile.portal || tile.climb || tile.openTrapdoor || !tile.isRoutable() || distance(tile) < 0) continue;
                if (at.canStepTo(tile) && seen.add(tile)) queue.add(tile);
            }
        }
        return ground;
    }

    /**
     * The way in from {@code feet}: the tile it starts at (the nearest one that leads in, a few blocks off at
     * most) and up to {@code most} tiles on, each one nearer the door. Empty when there is none near.
     */
    List<NavNode> ahead(BlockPos feet, int most) {
        List<NavNode> way = new ArrayList<>();
        NavNode at = tileUnder(feet);
        if (at == null) at = graph.nearestRoutable(feet, BACK_XZ, BACK_Y, node -> distance(node) >= 0);
        while (at != null) {
            way.add(at);
            int left = distance(at);
            if (left <= 0 || way.size() > most) break;
            NavNode next = null;
            for (NavNode beside : at.neighbours()) {
                int d = distance(beside);
                if (d < 0 || d >= left || !beside.isRoutable() || !at.canStepTo(beside) || at.hasFailedStepTo(beside)) continue;
                left = d;
                next = beside;
            }
            at = next;
        }
        return way;
    }

    @Nullable
    private NavNode tileUnder(BlockPos feet) {
        return graph.nearestRoutable(feet, ON_MAP_XZ, ON_MAP_Y, node -> distance(node) >= 0);
    }
}
