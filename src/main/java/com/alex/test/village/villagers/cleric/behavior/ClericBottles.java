package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.cleric.ClericBalance;
import net.minecraft.nbt.CompoundTag;

/**
 * The bottles on a cleric's belt, saved with it: herb bottles, which it can
 * always make, and healing potions, which heal two hearts more ({@link Brewing}).
 * Potions are for fights and for somebody under half his health, herb bottles
 * for the rest; when one kind is gone the other does.
 */
public final class ClericBottles {

    private static final String TAG_HERBS = "ClericBottles", TAG_POTIONS = "ClericPotions";

    private ClericBottles() {}

    /** Bottles of both kinds. */
    public static int left(NpcEntity cleric, int level) {
        return herbs(cleric, level) + potions(cleric);
    }

    /** Herb bottles; a cleric never counted before starts with a full belt of them. */
    public static int herbs(NpcEntity cleric, int level) {
        CompoundTag data = cleric.getBrainData();
        return data.contains(TAG_HERBS) ? data.getInt(TAG_HERBS) : ClericBalance.bottles(level);
    }

    public static int potions(NpcEntity cleric) {
        return cleric.getBrainData().getInt(TAG_POTIONS);
    }

    /** Whether the next bottle is a potion: when one is called for and there is one, or nothing else is left. */
    static boolean isPotionNext(NpcEntity cleric, int level, boolean calledFor) {
        return potions(cleric) > 0 && (calledFor || herbs(cleric, level) <= 0);
    }

    /** Takes one off the belt, of this kind if it has one; false when it is empty. */
    static boolean take(NpcEntity cleric, int level, boolean potion) {
        int herbs = herbs(cleric, level), potions = potions(cleric);
        if (herbs + potions <= 0) return false;
        CompoundTag data = cleric.getBrainData();
        if (potion && potions > 0 || herbs <= 0) data.putInt(TAG_POTIONS, potions - 1);
        else data.putInt(TAG_HERBS, herbs - 1);
        return true;
    }

    /** New ones on the belt. With no room left, potions take the place of herb bottles. */
    static void add(NpcEntity cleric, int level, int count, boolean potion) {
        int most = ClericBalance.bottles(level), herbs = herbs(cleric, level), potions = potions(cleric);
        if (potion) {
            potions = Math.min(most, potions + count);
            herbs = Math.min(herbs, most - potions);
        } else {
            herbs = Math.min(most - potions, herbs + count);
        }
        CompoundTag data = cleric.getBrainData();
        data.putInt(TAG_HERBS, Math.max(0, herbs));
        data.putInt(TAG_POTIONS, potions);
    }
}
