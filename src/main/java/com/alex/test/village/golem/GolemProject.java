package com.alex.test.village.golem;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * An upgrade the village is working on, one at a time ({@link GolemBook#project}).
 *
 * @param sittings how many days' work is done and paid
 * @param lastDay  the village day of the last one, or -1
 */
public record GolemProject(UUID golem, GolemUpgrade upgrade, int sittings, long lastDay) {

    public GolemProject workedOn(long day) {
        return new GolemProject(golem, upgrade, sittings + 1, day);
    }

    public boolean isDone() {
        return sittings >= upgrade.steps();
    }

    /** A Colossus whose parts are all on: what is left is the magic that makes it grow. */
    public boolean isCeremony() {
        return upgrade == GolemUpgrade.COLOSSUS && sittings == upgrade.sittings();
    }

    /** How far the part is in thirds, for the picture of it: 1 while the first day's work goes on. */
    public int stage() {
        return stage(sittings);
    }

    /** ... and as it was when this day began. */
    public int stageBefore() {
        return sittings == 0 ? 0 : stage(sittings - 1);
    }

    private int stage(int worked) {
        return Math.min(3, 1 + worked * 3 / upgrade.sittings());
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Golem", golem);
        tag.putString("Upgrade", upgrade.name());
        tag.putInt("Sittings", sittings);
        tag.putLong("LastDay", lastDay);
        return tag;
    }

    /** Throws for an upgrade this version does not know. */
    static GolemProject load(CompoundTag tag) {
        GolemUpgrade upgrade = GolemUpgrade.byName(tag.getString("Upgrade"));
        if (upgrade == null) throw new IllegalArgumentException("no such upgrade");
        return new GolemProject(tag.getUUID("Golem"), upgrade, Math.max(0, tag.getInt("Sittings")), tag.getLong("LastDay"));
    }
}
