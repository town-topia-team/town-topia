package com.alex.test.village.villagers.builder.project;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

/**
 * Which cells of an order the Builder filled himself, and who paid for each (round 19 of the 12-28 plan): only these are
 * taken down again, and what comes back goes to whoever paid. Of a door or bed only the half that costs the item is noted.
 * One bit a cell, and one more for those the village did not pay: an order can have two million cells.
 */
public final class PlacedCells {
    /** Who paid for a block: the village, nobody (Free Building), or the player who gave it. */
    public record Payer(boolean free, @Nullable UUID giver) {
        public static final Payer VILLAGE = new Payer(false, null), NOBODY = new Payer(true, null);

        public static Payer of(@Nullable UUID giver) {
            return giver == null ? VILLAGE : new Payer(false, giver);
        }
    }

    /** The cells somebody else than the village paid for. */
    private record Share(Payer payer, BitSet cells) {}

    private final BitSet cells = new BitSet();
    private final List<Share> shares = new ArrayList<>();
    /** False for an order he had begun before this was noted: nobody can tell which blocks are his. */
    private boolean known = true;

    public boolean known() {
        return known;
    }

    void unknown() {
        known = false;
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    public int size() {
        return cells.cardinality();
    }

    public boolean has(int cell) {
        return cells.get(cell);
    }

    /** He filled this cell; what was noted of it before counts no more. */
    public void add(int cell, Payer payer) {
        remove(cell);
        cells.set(cell);
        if (payer.equals(Payer.VILLAGE)) return;
        for (Share share : shares) {
            if (!share.payer().equals(payer)) continue;
            share.cells().set(cell);
            return;
        }
        Share share = new Share(payer, new BitSet());
        share.cells().set(cell);
        shares.add(share);
    }

    /** His block is out again. */
    public void remove(int cell) {
        cells.clear(cell);
        for (Share share : shares) share.cells().clear(cell);
    }

    public Payer payer(int cell) {
        for (Share share : shares) if (share.cells().get(cell)) return share.payer();
        return Payer.VILLAGE;
    }

    /** Some of the blocks were this player's, taken out since or not. */
    public boolean paidBy(@Nullable UUID giver) {
        if (giver == null) return false;
        for (Share share : shares) if (giver.equals(share.payer().giver())) return true;
        return false;
    }

    /** Takes over all that {@code from} knows. */
    void copy(PlacedCells from) {
        cells.clear();
        cells.or(from.cells);
        shares.clear();
        for (Share share : from.shares) shares.add(new Share(share.payer(), (BitSet) share.cells().clone()));
        known = from.known;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("cells", cells.toLongArray());
        ListTag list = new ListTag();
        for (Share share : shares) {
            CompoundTag one = new CompoundTag();
            // No name: nobody paid.
            if (share.payer().giver() != null) one.putUUID("giver", share.payer().giver());
            one.putLongArray("cells", share.cells().toLongArray());
            list.add(one);
        }
        tag.put("shares", list);
        return tag;
    }

    void load(CompoundTag tag) {
        cells.clear();
        cells.or(BitSet.valueOf(tag.getLongArray("cells")));
        shares.clear();
        for (Tag each : tag.getList("shares", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            Payer payer = one.hasUUID("giver") ? Payer.of(one.getUUID("giver")) : Payer.NOBODY;
            shares.add(new Share(payer, BitSet.valueOf(one.getLongArray("cells"))));
        }
        known = true;
    }
}
