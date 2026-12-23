package com.alex.test.village.cartography;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A bigger border the owner paid for, and the posts that mark the edge. First the Cartographer marks the edge there is
 * ({@link Stage#MARKING}), then the village grows, then he moves the posts out to the new edge ({@link Stage#MOVING}).
 * Each stage has an end: a post he can't get to in time counts all the same.
 *
 * <p>No Minecraft in it, so it can be tested without the game. {@link BorderPosts} does what needs the world.
 */
public final class BorderOrder {

    /** The corners of the land and the middle of each side. */
    public static final int SPOTS = 8;
    /** How far inside the edge the posts stand, in blocks: villagers can't walk up to the very last one. */
    public static final int INSET = 3;
    /** How long he has for each stage, in ticks: a day and a half. */
    public static final long TIME = 36_000L;

    public enum Stage { NONE, MARKING, MOVING }

    public enum Mark {
        OPEN,
        /** A post stands there. */
        SET,
        /** No way there, or no place for a post. */
        SKIPPED
    }

    /** One place at the edge a post belongs to. */
    public static final class Spot {
        public final int x, z;
        private Mark mark;

        Spot(int x, int z, Mark mark) {
            this.x = x;
            this.z = z;
            this.mark = mark;
        }

        public Mark mark() { return mark; }
    }

    private Stage stage = Stage.NONE;
    /** Chunks each way the village grows to, the emeralds paid and who paid them. */
    private int to, price;
    @Nullable private UUID payer;
    private String payerName = "";
    /** The game time this stage ends at, whatever is done. */
    private long until;
    private List<Spot> spots = List.of();
    /** The foot of every post that stands at the edge there is, and of the ones to be taken down. */
    private final List<Long> posts = new ArrayList<>(), leaving = new ArrayList<>();
    /** The biggest border the village ever had: growing back to it is free. */
    private int reached;
    /** Emeralds to give back, by player, until they are there to take them. */
    private final Map<UUID, Integer> owed = new HashMap<>();
    /** Moves with every change. */
    private int version;

    public Stage stage() { return stage; }
    public int to() { return to; }
    public int price() { return price; }
    public String payerName() { return payerName; }
    @Nullable public UUID payer() { return payer; }
    public long until() { return until; }
    public List<Spot> spots() { return Collections.unmodifiableList(spots); }
    public List<Long> posts() { return Collections.unmodifiableList(posts); }
    public List<Long> leaving() { return Collections.unmodifiableList(leaving); }
    public int reached() { return reached; }
    public Map<UUID, Integer> owed() { return Collections.unmodifiableMap(owed); }
    public int version() { return version; }

    public boolean isEmpty() {
        return stage == Stage.NONE && posts.isEmpty() && leaving.isEmpty() && owed.isEmpty() && reached == 0;
    }

    /** The posts' places at the edge of a square of land, {@code chunks} each way round the Town Hall's chunk; round it in order. */
    static List<Spot> around(int chunkX, int chunkZ, int chunks) {
        int minX = (chunkX - chunks << 4) + INSET, maxX = (chunkX + chunks << 4) + 15 - INSET, midX = (chunkX << 4) + 8;
        int minZ = (chunkZ - chunks << 4) + INSET, maxZ = (chunkZ + chunks << 4) + 15 - INSET, midZ = (chunkZ << 4) + 8;
        int[][] at = {{minX, minZ}, {midX, minZ}, {maxX, minZ}, {maxX, midZ}, {maxX, maxZ}, {midX, maxZ}, {minX, maxZ}, {minX, midZ}};
        List<Spot> spots = new ArrayList<>(SPOTS);
        for (int[] one : at) spots.add(new Spot(one[0], one[1], Mark.OPEN));
        return spots;
    }

    // =========================================================================
    // The order
    // =========================================================================

    /** Paid: he marks the edge there is now, {@code from} chunks each way. */
    void begin(int chunkX, int chunkZ, int from, int size, int paid, UUID who, String name, long now) {
        stage = Stage.MARKING;
        to = size;
        price = paid;
        payer = who;
        payerName = name;
        until = now + TIME;
        spots = around(chunkX, chunkZ, from);
        version++;
    }

    /** The village has grown: the posts go out to the new edge. */
    void grown(int chunkX, int chunkZ, long now) {
        stage = Stage.MOVING;
        until = now + TIME;
        takeDownPosts();
        spots = around(chunkX, chunkZ, to);
        version++;
    }

    /** The order is over: done, called off or refused. The posts stay where they are. */
    void end() {
        stage = Stage.NONE;
        spots = List.of();
        version++;
    }

    /** Whether nothing is left to do in this stage, or its time is up. */
    boolean isOver(long now) {
        if (stage == Stage.NONE) return false;
        // A world clock set back must not hold an order for ever.
        if (now >= until || until - now > TIME) return true;
        for (Spot spot : spots) if (spot.mark == Mark.OPEN) return false;
        return stage != Stage.MOVING || leaving.isEmpty();
    }

    public int count(Mark mark) {
        int count = 0;
        for (Spot spot : spots) if (spot.mark == mark) count++;
        return count;
    }

    public void skip(Spot spot) {
        spot.mark = Mark.SKIPPED;
        version++;
    }

    /** A post stands there now, though it is not knocked in yet: whatever happens to him, it is not forgotten. */
    public void placed(long foot) {
        if (posts.contains(foot)) return;
        posts.add(foot);
        version++;
    }

    /** A post stands for this spot, its foot at {@code foot}. */
    public void set(Spot spot, long foot) {
        spot.mark = Mark.SET;
        if (!posts.contains(foot)) posts.add(foot);
        version++;
    }

    /** All posts that stand are to be taken down. */
    public void takeDownPosts() {
        if (posts.isEmpty()) return;
        leaving.addAll(posts);
        posts.clear();
        version++;
    }

    /** This post is gone, taken down or broken by somebody. */
    public void gone(long foot) {
        if (posts.remove(foot) | leaving.remove(foot)) version++;
    }

    public void reach(int chunks) {
        if (chunks <= reached) return;
        reached = chunks;
        version++;
    }

    // =========================================================================
    // Money back
    // =========================================================================

    void owe(UUID who, int emeralds) {
        owed.merge(who, emeralds, Integer::sum);
        version++;
    }

    void paidBack(UUID who) {
        if (owed.remove(who) != null) version++;
    }

    // =========================================================================
    // Saving
    // =========================================================================

    /** Everything as it was saved. */
    void restore(Stage stage, int to, int price, @Nullable UUID payer, String payerName, long until, List<Spot> spots,
                 List<Long> posts, List<Long> leaving, int reached, Map<UUID, Integer> owed) {
        // An order that names nobody to give the money back to is none.
        this.stage = payer == null || spots.isEmpty() ? Stage.NONE : stage;
        this.to = to;
        this.price = price;
        this.payer = payer;
        this.payerName = payerName;
        this.until = until;
        this.spots = this.stage == Stage.NONE ? List.of() : List.copyOf(spots);
        this.posts.clear();
        this.posts.addAll(posts);
        this.leaving.clear();
        this.leaving.addAll(leaving);
        this.reached = reached;
        this.owed.clear();
        this.owed.putAll(owed);
        version++;
    }
}
