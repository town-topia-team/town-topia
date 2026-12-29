package com.alex.test.village.raid.toller;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The villagers he took along. This list alone says who is away; their bodies wait unseen below the world, as on a
 * Cartographer's trip. A body that waits though it is not in here comes up by itself, one in here that is up goes down
 * again, so nobody can be lost or doubled by a crash between two saves. No Minecraft in here, so it is tested.
 */
public final class HeldList {

    /** Somebody he holds. {@code marches}: up in the village right now, in his raid. */
    public static final class Held {
        public final UUID who;
        private final String name;
        private UUID body;
        private long waits;
        private boolean marches;
        private String job = "-";

        private Held(UUID who, UUID body, String name, long waits, boolean marches) {
            this.who = who;
            this.body = body;
            this.name = name == null ? "" : name;
            this.waits = waits;
            this.marches = marches;
        }

        public UUID body() { return body; }
        public String name() { return name; }
        /** The block its body waits under. */
        public long waits() { return waits; }
        public boolean marches() { return marches; }
        /** Its trade, one word; "-": not known. */
        public String job() { return job; }

        public void worksAs(String job) {
            this.job = job;
        }

        public void waitsAt(UUID body, long block) {
            this.body = body;
            this.waits = block;
        }
    }

    /** By the villager's own id, longest held first. */
    private final Map<UUID, Held> held = new LinkedHashMap<>();

    /** He takes it along. Twice is once. */
    public Held take(UUID who, UUID body, String name, long waits) {
        Held one = held.get(who);
        if (one == null) held.put(who, one = new Held(who, body, name, waits, false));
        one.waitsAt(body, waits);
        one.marches = false;
        return one;
    }

    public Held get(UUID who) {
        return held.get(who);
    }

    /** Its body has to wait below the world. */
    public boolean isAway(UUID who) {
        Held one = who == null ? null : held.get(who);
        return one != null && !one.marches;
    }

    public boolean holds(UUID who) {
        return who != null && held.containsKey(who);
    }

    public int size() {
        return held.size();
    }

    public Collection<Held> all() {
        return List.copyOf(held.values());
    }

    /** Who walks in the raid that begins: the ones he has held longest. They come up as their land is there. */
    public List<Held> next() {
        int up = 0;
        for (Held one : held.values()) if (one.marches) up++;
        List<Held> next = new ArrayList<>();
        for (Held one : held.values()) if (!one.marches && up + next.size() < CurseRules.MARCH_MOST) next.add(one);
        return next;
    }

    /** Its body stands in the village again, for this raid. */
    public void marches(UUID who) {
        Held one = held.get(who);
        if (one != null) one.marches = true;
    }

    /** Back in the village for good: won back, cured, dead, or the village let everybody go. */
    public boolean free(UUID who) {
        return who != null && held.remove(who) != null;
    }

    /** The raid is won: whoever walked in it stays. Gives back who that was. */
    public List<Held> won() {
        List<Held> home = new ArrayList<>();
        for (Held one : all()) if (one.marches) {
            held.remove(one.who);
            home.add(one);
        }
        return home;
    }

    /** One line each for the save. */
    public List<String> save() {
        List<String> lines = new ArrayList<>();
        for (Held one : held.values()) lines.add(one.who + " " + one.body + " " + one.waits + " " + (one.marches ? 1 : 0) + " " + one.job + " " + one.name);
        return lines;
    }

    /** A line that cannot be read is left out: that villager comes up by itself. */
    public static HeldList load(Collection<String> lines) {
        HeldList list = new HeldList();
        for (String line : lines) {
            String[] part = line.split(" ", 6);
            if (part.length < 5) continue;
            try {
                UUID who = UUID.fromString(part[0]);
                Held one = new Held(who, UUID.fromString(part[1]), part.length > 5 ? part[5] : "", Long.parseLong(part[2]), part[3].equals("1"));
                one.job = part[4];
                list.held.put(who, one);
            } catch (IllegalArgumentException broken) {
                // left out
            }
        }
        return list;
    }
}
