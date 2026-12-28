package com.alex.test.village.golem;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The life of one golem our people woke, kept by its village in {@link GolemBook}: it outlives the golem, so a golem that
 * fell can come back as itself. While it lives, its friend and flower are the golem's own ({@link VillageGolem}); they
 * are written down here when it falls. Every change is saved.
 */
public final class GolemRecord {

    public enum State { ALIVE, CORE }

    /** Things counted for its life story. */
    public enum Count { FLOWERS, FIGHTS, MENDED }

    private final UUID golem;
    private final long madeDay;
    private final GolemKind kind;
    private final List<String> madeBy;
    private String name;
    private GolemWaker waker;
    private int seams;
    private GolemHelper helper = GolemHelper.NONE;
    /** What was added to it since ({@link GolemUpgrade#bits}). A Colossus that fell is none any more. */
    private int upgrades;
    /** It was a Colossus before it fell: only the ceremony has to be held again. */
    private boolean wasColossus;
    /** ... and it was one at the very moment it last fell: only then it is one again when the fall did not happen after all. */
    private boolean fellAsColossus;
    @Nullable private UUID friend;
    /** The flower's item id, "" for none known. */
    private String flower = "";
    private State state = State.ALIVE;
    /** Taken out of the world without dying (caught in another mod's item); back again, it counts again. */
    private boolean away;
    /** The statue its broken pieces go into, or null while they all lie ready. */
    @Nullable private UUID piecesIn;
    /** Which pieces are used up, a bit for each {@link GolemPart}: each of them once for every fall, whatever happens to it then. */
    private int piecesUsed;
    private final Map<Count, Integer> counts = new EnumMap<>(Count.class);

    /** Set by the book that holds it. */
    private Runnable changed = () -> {};

    /**
     * @param name    "" while nobody named it
     * @param madeBy  the names of those who made and woke it, as they were called then
     * @param madeDay the village day it woke
     * @param kind    what it is made of
     */
    public GolemRecord(UUID golem, String name, GolemWaker waker, List<String> madeBy, long madeDay, GolemKind kind) {
        this.golem = golem;
        this.name = name;
        this.waker = waker;
        this.madeBy = List.copyOf(madeBy);
        this.madeDay = madeDay;
        this.kind = kind;
    }

    public UUID golem() { return golem; }
    public long madeDay() { return madeDay; }
    public GolemKind kind() { return kind; }
    public List<String> madeBy() { return madeBy; }
    public String name() { return name; }
    public GolemWaker waker() { return waker; }
    /** Who lent a hand when it was made. */
    public GolemHelper helper() { return helper; }
    public int upgrades() { return upgrades; }
    public boolean wasColossus() { return wasColossus; }
    /** How often it was put together again. */
    public int seams() { return seams; }
    @Nullable public UUID friend() { return friend; }
    public String flower() { return flower; }
    public State state() { return state; }
    public boolean isAway() { return away; }
    public int count(Count what) { return counts.getOrDefault(what, 0); }

    public void setName(String value) {
        name = value;
        changed.run();
    }

    /** Whose magic woke it this time, and its gold seams. */
    public void setMaking(GolemWaker by, int goldSeams) {
        waker = by;
        seams = goldSeams;
        changed.run();
    }

    public void setHelper(GolemHelper by) {
        helper = by;
        changed.run();
    }

    public void addUpgrade(GolemUpgrade one) {
        upgrades |= one.bit();
        if (one == GolemUpgrade.COLOSSUS) wasColossus = false;
        changed.run();
    }

    /** Whether a new statue could be made with its pieces: nothing of them is used yet. */
    public boolean hasAllPieces() {
        return state == State.CORE && piecesIn == null;
    }

    /** Whether this block of this statue (null: one not begun yet) can be its old one instead of new iron or a pumpkin. */
    public boolean hasPiece(@Nullable UUID statue, GolemPart part) {
        return state == State.CORE && (piecesIn == null || piecesIn.equals(statue)) && (piecesUsed & 1 << part.ordinal()) == 0;
    }

    void usePiece(UUID statue, GolemPart part) {
        piecesIn = statue;
        piecesUsed |= 1 << part.ordinal();
        changed.run();
    }

    /** That block never made it to the disk: the piece is still there. */
    void takeBackPiece(GolemPart part) {
        piecesUsed &= ~(1 << part.ordinal());
        if (piecesUsed == 0) piecesIn = null;
        changed.run();
    }

    /** It is alive after all: the server had stopped before the world knew that it fell. */
    void neverFell() {
        if (state == State.ALIVE) return;
        if (fellAsColossus) addUpgrade(GolemUpgrade.COLOSSUS);
        fellAsColossus = false;
        state = State.ALIVE;
        changed.run();
    }

    /** On its feet again, with one more gold seam. */
    void rise(GolemWaker by) {
        state = State.ALIVE;
        fellAsColossus = false;
        waker = by;
        seams++;
        away = false;
        changed.run();
    }

    /** {@link #rise} did not happen after all. */
    void fallAgain(GolemWaker before) {
        state = State.CORE;
        waker = before;
        seams = Math.max(0, seams - 1);
        changed.run();
    }

    void fell() {
        state = State.CORE;
        piecesIn = null;
        piecesUsed = 0;
        fellAsColossus = (upgrades & GolemUpgrade.COLOSSUS.bit()) != 0;
        if (fellAsColossus) wasColossus = true;
        upgrades &= ~GolemUpgrade.COLOSSUS.bit();
        changed.run();
    }

    public void setLikes(@Nullable UUID villager, String flowerId) {
        friend = villager;
        flower = flowerId;
        changed.run();
    }

    void setAway(boolean value) {
        if (away == value) return;
        away = value;
        changed.run();
    }

    public void add(Count what, int amount) {
        counts.merge(what, amount, Integer::sum);
        changed.run();
    }

    void heldBy(Runnable onChange) {
        changed = onChange;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Golem", golem);
        tag.putString("Name", name);
        tag.putString("Waker", waker.name());
        tag.putInt("Seams", seams);
        if (helper != GolemHelper.NONE) tag.putString("Helper", helper.name());
        if (upgrades != 0) {
            ListTag parts = new ListTag();
            for (GolemUpgrade one : GolemUpgrade.of(upgrades)) parts.add(StringTag.valueOf(one.name()));
            tag.put("Upgrades", parts);
        }
        if (wasColossus) tag.putBoolean("WasColossus", true);
        if (fellAsColossus) tag.putBoolean("FellAsColossus", true);
        if (friend != null) tag.putUUID("Friend", friend);
        if (kind != GolemKind.IRON) tag.putString("Kind", kind.name());
        tag.putString("Flower", flower);
        tag.putLong("MadeDay", madeDay);
        ListTag makers = new ListTag();
        for (String maker : madeBy) makers.add(StringTag.valueOf(maker));
        tag.put("MadeBy", makers);
        tag.putString("State", state.name());
        if (away) tag.putBoolean("Away", true);
        if (piecesIn != null) tag.putUUID("PiecesIn", piecesIn);
        if (piecesUsed != 0) tag.putInt("PiecesUsed", piecesUsed);
        CompoundTag counted = new CompoundTag();
        counts.forEach((what, amount) -> counted.putInt(what.name(), amount));
        tag.put("Counts", counted);
        return tag;
    }

    /** Throws without a golem id; everything else falls back to nothing. */
    static GolemRecord load(CompoundTag tag) {
        List<String> makers = tag.getList("MadeBy", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
        GolemRecord record = new GolemRecord(tag.getUUID("Golem"), tag.getString("Name"),
                GolemWaker.byName(tag.getString("Waker")), makers, tag.getLong("MadeDay"), GolemKind.byName(tag.getString("Kind")));
        record.seams = Math.max(0, tag.getInt("Seams"));
        record.helper = GolemHelper.byName(tag.getString("Helper"));
        for (Tag part : tag.getList("Upgrades", Tag.TAG_STRING)) {
            GolemUpgrade one = GolemUpgrade.byName(part.getAsString());
            if (one != null) record.upgrades |= one.bit();
        }
        record.wasColossus = tag.getBoolean("WasColossus");
        record.fellAsColossus = tag.getBoolean("FellAsColossus");
        if (tag.hasUUID("Friend")) record.friend = tag.getUUID("Friend");
        record.flower = tag.getString("Flower");
        if (State.CORE.name().equals(tag.getString("State"))) record.state = State.CORE;
        record.away = tag.getBoolean("Away");
        if (tag.hasUUID("PiecesIn")) record.piecesIn = tag.getUUID("PiecesIn");
        record.piecesUsed = tag.getInt("PiecesUsed");
        CompoundTag counted = tag.getCompound("Counts");
        for (Count what : Count.values()) if (counted.contains(what.name())) record.counts.put(what, counted.getInt(what.name()));
        return record;
    }
}
