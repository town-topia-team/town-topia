package com.alex.test.village.cartography;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The Cartographer's trip into the world: what somebody asked it to look for, who is away and until when, and every
 * place found so far. One trip at a time. Times are village time ({@code VillageDays.villageTime}), so a night slept
 * through is a night gone by. No Minecraft types, so unit tests can use it.
 */
public final class MapTrip {

    public static final long DAY = 24_000L;
    /** He walks back in between these times of day, never in the dark. */
    public static final int BACK_FROM = 500, BACK_TO = 10_500;
    /** He comes into sight at the edge only when he is on time; later than this he is simply home again. */
    public static final long LATE = 1_200L;
    public static final long NOT_YET = -1L;

    /** What a trip can look for. Saved by name: never rename one. */
    public enum Goal {
        VILLAGE, OUTPOST, PORTAL, SHIPWRECK, DESERT_TEMPLE, JUNGLE_TEMPLE,
        /** Flat, free land far enough away for a second town. */
        TOWN_SPOT;

        @Nullable
        public static Goal byName(String name) {
            for (Goal goal : values()) if (goal.name().equals(name)) return goal;
            return null;
        }
    }

    public enum Stage {
        HOME,
        /** Asked for: he packs and goes as soon as he can. */
        ORDERED,
        AWAY
    }

    /** A place found: marked for good. {@code mapTaken}: the map he drew of the way there was handed out. */
    public record Find(int id, Goal goal, int x, int z, long day, String finder, boolean mapTaken) {}

    /** The trip before this one, for the window: a find's id, or 0 when he came back with nothing. */
    public record Last(Goal goal, int find, long day) {}

    private final List<Find> finds = new ArrayList<>();
    private Stage stage = Stage.HOME;
    @Nullable private Goal goal;
    @Nullable private UUID orderedBy;
    @Nullable private UUID who, body;
    private String whoName = "";
    private long leftAt, dueAt;
    /** Where he went out of sight, and where his body waits; block positions as one number. */
    private long edge, waits;
    /** Everything in reach was looked at, and what came of it. */
    private boolean searched, found;
    private int foundX, foundZ;
    @Nullable private Last last;
    /** The villager who stands at the edge, ready to go; and since when his body is up again, not shown yet. Not saved. */
    @Nullable private UUID ready;
    private long arrivedAt = NOT_YET;
    /** Something he packs was gone from storage: he tries again then. Not saved. */
    private long restsUntil;
    /** Moves with every change, so an open window knows when to be told. */
    private int version;

    public Stage stage() { return stage; }
    @Nullable public Goal goal() { return goal; }
    @Nullable public UUID orderedBy() { return orderedBy; }
    @Nullable public UUID who() { return who; }
    /** The body's own id in the world; not the villager's. */
    @Nullable public UUID body() { return body; }
    public String whoName() { return whoName; }
    public long leftAt() { return leftAt; }
    public long dueAt() { return dueAt; }
    public long edge() { return edge; }
    public long waits() { return waits; }
    public boolean searched() { return searched; }
    public boolean found() { return found; }
    public int foundX() { return foundX; }
    public int foundZ() { return foundZ; }
    @Nullable public Last last() { return last; }
    public List<Find> finds() { return Collections.unmodifiableList(finds); }
    public int version() { return version; }

    public boolean isEmpty() { return stage == Stage.HOME && finds.isEmpty() && last == null; }
    public boolean isAway(UUID villager) { return stage == Stage.AWAY && villager.equals(who); }

    /** Packed and at the edge of the village: the village sends him off when his own turn is over. */
    public void readyToLeave(@Nullable UUID villager) { ready = villager; }
    @Nullable public UUID ready() { return ready; }
    /** His body stands where he comes back, still unseen; {@link #NOT_YET} for no. */
    public void arrived(long gameTime) { arrivedAt = gameTime; }
    public long arrivedAt() { return arrivedAt; }
    public void restUntil(long gameTime) { restsUntil = gameTime; }
    public long restsUntil() { return restsUntil; }
    /** The body waits somewhere else now, or came back into the world as another one. */
    public void waitsAt(long spot) { waits = spot; }
    public void bodyIs(UUID id) { body = id; }

    // =========================================================================
    // One trip
    // =========================================================================

    public void order(Goal goal, UUID player) {
        this.goal = goal;
        orderedBy = player;
        restsUntil = 0;
        stage = Stage.ORDERED;
        version++;
    }

    /** Before he left: he stays home. */
    public void callOff() {
        if (stage == Stage.ORDERED) end();
    }

    public void leave(UUID who, UUID body, String name, long edge, long waits, long now, long due) {
        this.who = who;
        this.body = body;
        whoName = name;
        this.edge = edge;
        this.waits = waits;
        leftAt = now;
        dueAt = due;
        searched = found = false;
        ready = null;
        arrivedAt = NOT_YET;
        stage = Stage.AWAY;
        version++;
    }

    /** Time the village rested because nobody of it was in the game: he is gone that much longer. */
    public void rested(long ticks) {
        if (stage != Stage.AWAY || ticks <= 0) return;
        leftAt += ticks;
        dueAt += ticks;
        version++;
    }

    /** The search is over; {@code at} is {x, z}, or null when there was nothing to find. */
    public void searched(@Nullable int[] at) {
        searched = true;
        found = at != null;
        foundX = at == null ? 0 : at[0];
        foundZ = at == null ? 0 : at[1];
        version++;
    }

    /** He is home: what he found is marked on the world page. Null when he found nothing. */
    @Nullable
    public Find comeBack(long day) {
        if (stage != Stage.AWAY || goal == null) return null;
        Find find = searched && found ? new Find(nextId(), goal, foundX, foundZ, day, whoName, false) : null;
        if (find != null) finds.add(find);
        last = new Last(goal, find == null ? 0 : find.id(), day);
        end();
        return find;
    }

    /** He is not of this village any more: the trip ends with him. False when it was not his. */
    public boolean forget(UUID villager) {
        if (!isAway(villager)) return false;
        end();
        return true;
    }

    private void end() {
        stage = Stage.HOME;
        goal = null;
        orderedBy = who = body = ready = null;
        arrivedAt = NOT_YET;
        whoName = "";
        leftAt = dueAt = edge = waits = 0;
        searched = found = false;
        version++;
    }

    /** The map of a find was handed out; false when there is no such find. */
    public boolean mapTaken(int id) {
        for (int i = 0; i < finds.size(); i++) {
            Find find = finds.get(i);
            if (find.id() != id) continue;
            if (!find.mapTaken()) {
                finds.set(i, new Find(find.id(), find.goal(), find.x(), find.z(), find.day(), find.finder(), true));
                version++;
            }
            return true;
        }
        return false;
    }

    @Nullable
    public Find find(int id) {
        for (Find find : finds) if (find.id() == id) return find;
        return null;
    }

    /** Whether a place of this kind is marked within so many blocks. */
    public boolean knows(Goal goal, int x, int z, int near) {
        for (Find find : finds) {
            if (find.goal() == goal && Math.abs(find.x() - x) <= near && Math.abs(find.z() - z) <= near) return true;
        }
        return false;
    }

    private int nextId() {
        int most = 0;
        for (Find find : finds) most = Math.max(most, find.id());
        return most + 1;
    }

    // =========================================================================
    // Time
    // =========================================================================

    /** Some days later, at a time of day somebody may be up to see him walk in. */
    public static long dueAt(long now, int days, int timeOfDay) {
        return (Math.floorDiv(now, DAY) + days) * DAY + timeOfDay;
    }

    /**
     * Whether he comes home now: his days are over and it is light. A clock that stands still in the night holds him
     * back for a day at most.
     */
    public boolean isBack(long now) {
        if (stage != Stage.AWAY || now < dueAt) return false;
        long time = Math.floorMod(now, DAY);
        return time >= BACK_FROM && time <= BACK_TO || now - dueAt >= DAY;
    }

    // =========================================================================
    // Saving
    // =========================================================================

    public void restore(Stage stage, @Nullable Goal goal, @Nullable UUID orderedBy, @Nullable UUID who, @Nullable UUID body,
                        String whoName, long leftAt, long dueAt, long edge, long waits, boolean searched, @Nullable int[] at,
                        List<Find> finds, @Nullable Last last) {
        end();
        this.finds.clear();
        this.finds.addAll(finds);
        this.last = last;
        boolean whole = goal != null && (stage == Stage.ORDERED || stage == Stage.AWAY && who != null && body != null);
        if (!whole) return;
        this.stage = stage;
        this.goal = goal;
        this.orderedBy = orderedBy;
        if (stage == Stage.ORDERED) return;
        this.who = who;
        this.body = body;
        this.whoName = whoName;
        this.leftAt = leftAt;
        this.dueAt = dueAt;
        this.edge = edge;
        this.waits = waits;
        if (searched) searched(at);
    }
}
