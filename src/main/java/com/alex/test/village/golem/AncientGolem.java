package com.alex.test.village.golem;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The old golem in one village's ground, as far as its Delvers have dug it up. Kept by {@link GolemBook}: its pieces are never items, so nobody
 * can steal, sell or lose one. With the fifth it becomes a {@link GolemRecord} like that of any golem that fell, and is done here.
 */
public final class AncientGolem {

    private int have;
    /** Deep blocks dug since the last piece. */
    private int dug;
    /** The players have heard who can put it together. */
    private boolean told;
    /** Who dug the pieces up, everybody once. */
    private final List<String> finders = new ArrayList<>();

    /** Which pieces are found, a bit for each ({@link AncientFinds#bit}). */
    public int have() {
        return have;
    }

    public boolean isWhole() {
        return AncientFinds.count(have) == GolemKind.IRON.parts.size();
    }

    /** One more deep block; the piece in it, or null. */
    @Nullable
    GolemPart dig(double whether, double which, String who) {
        if (isWhole() || !AncientFinds.turnsUp(++dug, whether)) return null;
        GolemPart part = AncientFinds.which(have, which);
        have |= AncientFinds.bit(part);
        dug = 0;
        if (!who.isEmpty() && !finders.contains(who)) finders.add(who);
        return part;
    }

    /** Blocks dug while nobody was there: they count, but the piece waits until somebody sees it come up. */
    void dugAway(int blocks) {
        dug = Math.min(AncientFinds.SURE_AT, dug + blocks);
    }

    List<String> finders() {
        return finders;
    }

    /** True once. */
    boolean firstTelling() {
        boolean first = !told;
        told = true;
        return first;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Have", have);
        tag.putInt("Dug", dug);
        if (told) tag.putBoolean("Told", true);
        ListTag who = new ListTag();
        for (String finder : finders) who.add(StringTag.valueOf(finder));
        tag.put("Finders", who);
        return tag;
    }

    static AncientGolem load(CompoundTag tag) {
        AncientGolem golem = new AncientGolem();
        golem.have = tag.getInt("Have") & AncientFinds.ALL;
        golem.dug = Math.max(0, tag.getInt("Dug"));
        golem.told = tag.getBoolean("Told");
        for (Tag finder : tag.getList("Finders", Tag.TAG_STRING)) golem.finders.add(finder.getAsString());
        return golem;
    }
}
