package com.alex.test.village.villagers.farmer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;

/** Game-independent farm geometry used by FarmerManager and plain JUnit tests. */
public final class FarmerPlanning {

    public record Point(int x, int y, int z) {}

    /** One valid planted crop observed in the 4x4 sample around a target. */
    public record CropSample(String cropId, int offsetX, int offsetZ) {}

    private FarmerPlanning() {}

    public static UUID stableFarmId(UUID villageId, long anchorKey) {
        String key = villageId + ":farm:" + anchorKey;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The id for one field while all fields are drawn anew. {@code prior} is the id of the known field it overlaps
     * most (null: a new field), {@code taken} the ids already given out in this redraw, {@code known} those of the
     * fields so far. When a field is cut in two, the second half gets an id nobody has: its lowest corner is often
     * the one the whole field was named after, and two halves with one id meant one of them was forgotten.
     */
    static UUID chooseFarmId(UUID prior, UUID villageId, long anchorKey, Set<UUID> taken, Set<UUID> known) {
        if (prior != null && !taken.contains(prior)) return prior;
        UUID id = stableFarmId(villageId, anchorKey);
        for (int piece = 2; taken.contains(id) || known.contains(id); piece++) {
            String key = villageId + ":farm:" + anchorKey + ":" + piece;
            id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        }
        return id;
    }

    /**
     * Whether a plot still knows what grew on it: while it is farmland, and while it lies there as bare dirt or grass
     * (a harvest turns the soil to dirt more often than not). Dug out, built on or made a path, it is forgotten.
     */
    static boolean keepsItsCrop(boolean farmland, boolean onceFarmland, boolean bareSoil) {
        return farmland || onceFarmland && bareSoil;
    }

    /**
     * The crop an empty plot is meant for: what grew there before, else what its neighbours say, else
     * {@code previous}, the last answer (null for none). The neighbours are only asked when needed.
     */
    static <C> C cropForPlot(C remembered, Supplier<C> neighbours, C previous) {
        if (remembered != null) return remembered;
        C voted = neighbours.get();
        return voted != null ? voted : previous;
    }

    public static boolean withinVanillaHydration(Point soil, Point water) {
        return Math.abs(soil.x() - water.x()) <= 4
                && Math.abs(soil.z() - water.z()) <= 4
                && water.y() >= soil.y() && water.y() <= soil.y() + 1;
    }

    /**
     * One or two bare farmland blocks are too easy to create accidentally and
     * used to let a cane patch bootstrap itself forever. A planted crop or a
     * small recognisable tilled patch is required before expansion begins.
     */
    public static boolean isRecognizableCropField(
            boolean hasPlantedCropAnchor, int farmlandAnchors) {
        return hasPlantedCropAnchor || farmlandAnchors >= 3;
    }

    public static boolean canExpandHydratedField(
            boolean hasPlantedCropAnchor, int farmlandAnchors, int usableSoilTiles) {
        return usableSoilTiles >= 6
                && isRecognizableCropField(hasPlantedCropAnchor, farmlandAnchors);
    }

    /**
     * Resolves a deterministic weighted majority from a 4x4 local sample.
     * Nearer crops carry more weight. A previous choice wins an exact tie;
     * otherwise the stable crop id order does. No samples means there is no
     * established crop and the caller may use its normal fallback policy.
     */
    public static Optional<String> weightedCropChoice(
            Collection<CropSample> samples, String previousCropId) {
        Map<String, Integer> weights = new HashMap<>();
        for (CropSample sample : samples) {
            if (sample == null || sample.cropId() == null) continue;
            if (sample.offsetX() < -2 || sample.offsetX() > 1
                    || sample.offsetZ() < -2 || sample.offsetZ() > 1) continue;
            weights.merge(sample.cropId(), voteWeight(sample.offsetX(), sample.offsetZ()), Integer::sum);
        }
        if (weights.isEmpty()) return Optional.empty();

        int bestWeight = weights.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (previousCropId != null && weights.getOrDefault(previousCropId, 0) == bestWeight) {
            return Optional.of(previousCropId);
        }
        return weights.entrySet().stream()
                .filter(entry -> entry.getValue() == bestWeight)
                .map(Map.Entry::getKey)
                .sorted()
                .findFirst();
    }

    /** What a plant this far from an empty tile counts in the vote: more when nearer, nothing outside the 4x4. */
    static int voteWeight(int offsetX, int offsetZ) {
        if (offsetX < -2 || offsetX > 1 || offsetZ < -2 || offsetZ > 1) return 0;
        return Math.max(1, 5 - Math.abs(offsetX) - Math.abs(offsetZ));
    }

    /**
     * {@link #weightedCropChoice} for crops given as numbers in the order of their ids: the winner's number, or -1
     * without any vote. {@code previous} (-1 for none) wins a tie, then the lowest number.
     */
    static int strongest(int[] weights, int previous) {
        int best = -1;
        for (int crop = 0; crop < weights.length; crop++) {
            if (weights[crop] > (best < 0 ? 0 : weights[best])) best = crop;
        }
        return best >= 0 && previous >= 0 && weights[previous] == weights[best] ? previous : best;
    }

    /**
     * Groups nearby planting tiles, bridging the single water/air column in a
     * normal irrigated row and allowing a one-level terrace step. A wider
     * horizontal gap starts a new site.
     */
    public static List<Set<Point>> connectedComponents(Collection<Point> positions) {
        return groups(positions, 2, 1);
    }

    /**
     * Tiles at most {@code side} blocks off sideways and {@code height} up or down belong together. The groups and
     * their tiles come in the order the hash map gives them: which field comes first settles ties elsewhere.
     */
    private static List<Set<Point>> groups(Collection<Point> positions, int side, int height) {
        Set<Point> tiles = new HashSet<>();
        for (Point position : positions) tiles.add(position); // grown one by one: another size is another order
        FieldBox left = FieldBox.around(tiles);
        List<Set<Point>> components = new ArrayList<>();
        ArrayDeque<Point> queue = new ArrayDeque<>();
        for (Point first : tiles) {
            if (!left.remove(first.x(), first.y(), first.z())) continue;
            Set<Point> component = new LinkedHashSet<>();
            queue.add(first);
            while (!queue.isEmpty()) {
                Point current = queue.removeFirst();
                component.add(current);
                for (int x = current.x() - side; x <= current.x() + side; x++) {
                    for (int y = current.y() - height; y <= current.y() + height; y++) {
                        for (int z = current.z() - side; z <= current.z() + side; z++) {
                            if (left.remove(x, y, z)) queue.addLast(new Point(x, y, z));
                        }
                    }
                }
            }
            components.add(component);
        }
        return components;
    }

    /**
     * Splits farmland into physically touching plots using strict, one-tile
     * adjacency - unlike {@link #connectedComponents}, which deliberately
     * bridges small gaps so one hydrated site is discovered as a whole. Two
     * rows separated by so much as a path or an irrigation channel come back
     * as different plots here, even when both still sit inside the same
     * farm site, so crop inference never blends one plot's crop into another.
     */
    public static List<Set<Point>> tightlyConnectedComponents(Collection<Point> positions) {
        return groups(positions, 1, 0);
    }

    /** The same plots as {@link #tightlyConnectedComponents}, as a number from 1 up on each tile. */
    static FieldNumbers numberPlots(FieldBox farmland) {
        FieldNumbers plots = farmland.numbers();
        FieldBox left = farmland.emptyCopy();
        farmland.forEach(left::add);
        ArrayDeque<Point> queue = new ArrayDeque<>();
        int[] plot = {0};
        farmland.forEach((firstX, firstY, firstZ) -> {
            if (!left.remove(firstX, firstY, firstZ)) return;
            plot[0]++;
            queue.add(new Point(firstX, firstY, firstZ));
            while (!queue.isEmpty()) {
                Point current = queue.removeFirst();
                plots.put(current.x(), current.y(), current.z(), plot[0]);
                for (int x = current.x() - 1; x <= current.x() + 1; x++) {
                    for (int z = current.z() - 1; z <= current.z() + 1; z++) {
                        if (left.remove(x, current.y(), z)) queue.addLast(new Point(x, current.y(), z));
                    }
                }
            }
        });
        return plots;
    }

    /**
     * Finds the components that each water source can hydrate. The returned
     * set at each component index contains indices into {@code waterSources},
     * in ascending order.
     *
     * <p>A tile is hydrated by water up to 4 blocks away horizontally, at the
     * tile's own height or one block below it (vanilla: water at the farmland's
     * Y or Y+1). A village beside an ocean has 100k+ water sources, nearly all
     * far from any field: only water in the chunks a component reaches is
     * looked at, and each such block asks the component's {@link TileGrid} once.
     */
    public static List<Set<Integer>> waterComponentIndices(
            List<Set<Point>> components, List<Point> waterSources) {
        List<TileGrid> grids = new ArrayList<>(components.size());
        Map<Long, List<Integer>> waterByChunk = new HashMap<>();
        for (Set<Point> component : components) {
            TileGrid grid = new TileGrid(component);
            if (grid.tooLarge()) return waterComponentIndicesByTile(components, waterSources);
            grids.add(grid);
            for (long chunk : grid.reachedChunks()) waterByChunk.put(chunk, new ArrayList<>());
        }

        // Scanned water comes chunk after chunk, so the last chunk is usually the right one.
        long lastChunk = 0L;
        List<Integer> inLastChunk = null;
        for (int waterIndex = 0; waterIndex < waterSources.size(); waterIndex++) {
            Point water = waterSources.get(waterIndex);
            long chunk = columnKey(water.x() >> 4, water.z() >> 4);
            if (waterIndex == 0 || chunk != lastChunk) {
                lastChunk = chunk;
                inLastChunk = waterByChunk.get(chunk);
            }
            if (inLastChunk != null) inLastChunk.add(waterIndex);
        }

        List<Set<Integer>> result = new ArrayList<>(components.size());
        for (TileGrid grid : grids) {
            Set<Integer> hydrating = new TreeSet<>();
            for (long chunk : grid.reachedChunks()) {
                for (int waterIndex : waterByChunk.get(chunk)) {
                    if (grid.isHydratedBy(waterSources.get(waterIndex))) hydrating.add(waterIndex);
                }
            }
            result.add(hydrating);
        }
        return result;
    }

    /** One component's tiles as a grid of bits over their bounding box. */
    private static final class TileGrid {
        private static final int REACH = 4;
        /** Half a megabyte of bits. A box beyond this is a few tiles far apart, not a field. */
        private static final long MAX_CELLS = 4_000_000L;

        private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        private final boolean empty;
        private final long cells;
        private final BitSet tiles = new BitSet();

        TileGrid(Set<Point> component) {
            for (Point tile : component) {
                minX = Math.min(minX, tile.x());
                minY = Math.min(minY, tile.y());
                minZ = Math.min(minZ, tile.z());
                maxX = Math.max(maxX, tile.x());
                maxY = Math.max(maxY, tile.y());
                maxZ = Math.max(maxZ, tile.z());
            }
            empty = component.isEmpty();
            cells = empty ? 0L : (maxX - minX + 1L) * (maxY - minY + 1L) * (maxZ - minZ + 1L);
            if (tooLarge()) return;
            for (Point tile : component) tiles.set(rowStart(tile.y(), tile.z()) + tile.x() - minX);
        }

        boolean tooLarge() {
            return cells > MAX_CELLS;
        }

        /** {@link #columnKey} of every chunk with room for water that reaches a tile. */
        List<Long> reachedChunks() {
            List<Long> chunks = new ArrayList<>();
            if (empty) return chunks;
            for (int x = (minX - REACH) >> 4; x <= (maxX + REACH) >> 4; x++) {
                for (int z = (minZ - REACH) >> 4; z <= (maxZ + REACH) >> 4; z++) chunks.add(columnKey(x, z));
            }
            return chunks;
        }

        boolean isHydratedBy(Point water) {
            int fromX = Math.max(water.x() - REACH, minX) - minX;
            int toX = Math.min(water.x() + REACH, maxX) - minX;
            if (fromX > toX) return false;
            for (int y = Math.max(water.y(), minY); y <= Math.min(water.y() + 1, maxY); y++) {
                for (int z = Math.max(water.z() - REACH, minZ); z <= Math.min(water.z() + REACH, maxZ); z++) {
                    int row = rowStart(y, z);
                    // Not nextSetBit: in a wide field with few tiles it runs on through the empty rows.
                    for (int x = fromX; x <= toX; x++) {
                        if (tiles.get(row + x)) return true;
                    }
                }
            }
            return false;
        }

        private int rowStart(int y, int z) {
            return ((y - minY) * (maxZ - minZ + 1) + z - minZ) * (maxX - minX + 1);
        }
    }

    /**
     * {@link #waterComponentIndices} the plain way: every tile asks all 162
     * spots that could hydrate it. Kept for components too spread out for a
     * {@link TileGrid}, and as the answer the quick way is tested against.
     */
    static List<Set<Integer>> waterComponentIndicesByTile(
            List<Set<Point>> components, List<Point> waterSources) {
        Map<Point, Integer> waterAt = new HashMap<>(Math.max(16, waterSources.size() * 2));
        Map<Integer, List<Integer>> duplicateWater = new HashMap<>();
        for (int waterIndex = 0; waterIndex < waterSources.size(); waterIndex++) {
            Integer first = waterAt.putIfAbsent(waterSources.get(waterIndex), waterIndex);
            if (first != null) duplicateWater.computeIfAbsent(first, ignored -> new ArrayList<>()).add(waterIndex);
        }

        List<Set<Integer>> result = new ArrayList<>(components.size());
        for (Set<Point> component : components) {
            Set<Integer> hydrating = new TreeSet<>();
            if (!waterAt.isEmpty()) {
                for (Point tile : component) {
                    for (int dx = -4; dx <= 4; dx++) {
                        for (int dz = -4; dz <= 4; dz++) {
                            addWater(waterAt, duplicateWater, hydrating,
                                    new Point(tile.x() + dx, tile.y(), tile.z() + dz));
                            addWater(waterAt, duplicateWater, hydrating,
                                    new Point(tile.x() + dx, tile.y() - 1, tile.z() + dz));
                        }
                    }
                }
            }
            result.add(hydrating);
        }
        return result;
    }

    private static void addWater(Map<Point, Integer> waterAt, Map<Integer, List<Integer>> duplicateWater,
                                 Set<Integer> hydrating, Point point) {
        Integer waterIndex = waterAt.get(point);
        if (waterIndex == null) return;
        hydrating.add(waterIndex);
        List<Integer> duplicates = duplicateWater.get(waterIndex);
        if (duplicates != null) hydrating.addAll(duplicates);
    }

    /**
     * Finds components within the existing horizontal two-block fruit rule.
     * Y is deliberately ignored so terraces retain the old behavior.
     */
    public static List<Set<Integer>> fruitComponentIndices(
            List<Set<Point>> components, List<Point> fruits) {
        Map<Long, Set<Integer>> componentsByColumn = new HashMap<>();
        List<Set<Integer>> result = emptyAssociationSets(components.size());
        for (int componentIndex = 0; componentIndex < components.size(); componentIndex++) {
            for (Point point : components.get(componentIndex)) {
                componentsByColumn.computeIfAbsent(columnKey(point.x(), point.z()), ignored -> new LinkedHashSet<>())
                        .add(componentIndex);
            }
        }

        for (int fruitIndex = 0; fruitIndex < fruits.size(); fruitIndex++) {
            Point fruit = fruits.get(fruitIndex);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    Set<Integer> componentIndices = componentsByColumn.get(
                            columnKey(fruit.x() + dx, fruit.z() + dz));
                    if (componentIndices == null) continue;
                    for (int componentIndex : componentIndices) result.get(componentIndex).add(fruitIndex);
                }
            }
        }
        return result;
    }

    /**
     * Flood-fills outward from every water source through {@code walkable}
     * tiles only, so a dirt block that is not connected to any water by an
     * unbroken chain of valid tiles is never reported reachable. Any tile
     * absent from {@code walkable} - regardless of what it actually is -
     * blocks the route through that spot, but a detour through other
     * walkable tiles around it still counts.
     *
     * <p>Straight steps only (a step up or down is fine), as for the cane
     * water's footprint: two blocks touching at a corner close it. A border
     * with a missing corner block let the field grow out through the gap.
     */
    public static Set<Point> reachableFromWater(Set<Point> walkable, Set<Point> waterSources) {
        Set<Point> reached = new LinkedHashSet<>();
        reachableFromWater(FieldBox.around(walkable), waterSources)
                .forEach((x, y, z) -> reached.add(new Point(x, y, z)));
        return reached;
    }

    /** {@link #reachableFromWater(Set, Set)} on boxes of spots. A route starts right beside a water, or over it. */
    static FieldBox reachableFromWater(FieldBox walkable, Collection<Point> waterSources) {
        FieldBox reached = walkable.emptyCopy();
        ArrayDeque<Point> queue = new ArrayDeque<>();
        for (Point water : waterSources) {
            for (int[] step : AT_AND_BESIDE) {
                // The soil level with the water, one lower or one higher; a tile is the block over its soil.
                step(walkable, reached, queue, water.x() + step[0], water.y() + 1, water.z() + step[1]);
            }
        }
        while (!queue.isEmpty()) {
            Point current = queue.removeFirst();
            for (int[] step : AT_AND_BESIDE) {
                if (step[0] == 0 && step[1] == 0) continue;
                step(walkable, reached, queue, current.x() + step[0], current.y(), current.z() + step[1]);
            }
        }
        return reached;
    }

    private static final int[][] AT_AND_BESIDE = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Goes to the walkable tiles of this column at the same height, one lower or one higher. */
    private static void step(FieldBox walkable, FieldBox reached, ArrayDeque<Point> queue, int x, int height, int z) {
        for (int y = height - 1; y <= height + 1; y++) {
            if (walkable.has(x, y, z) && reached.add(x, y, z)) queue.addLast(new Point(x, y, z));
        }
    }

    private static List<Set<Integer>> emptyAssociationSets(int componentCount) {
        List<Set<Integer>> result = new ArrayList<>(componentCount);
        for (int index = 0; index < componentCount; index++) result.add(new LinkedHashSet<>());
        return result;
    }

    private static long columnKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
