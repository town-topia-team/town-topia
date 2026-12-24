package com.alex.test.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * Lets Minecraft's data fixer upgrade entity chunks that hold our mobs (1.21.11 port).
 *
 * <p>The fixer only knows vanilla entity ids. Since 26.x, a single unknown id in an entity chunk
 * fails the typed upgrade of the WHOLE chunk, and the chunk is loaded as it was saved. Seen on a
 * 1.21.1 world: villagers lost their attributes ({@code minecraft:generic.*} never became
 * {@code minecraft:*}), and every item frame sharing a chunk with a villager came back without its
 * {@code block_pos}. Ranch animals, armor stands and anything else in those chunks would miss
 * every fix from 1.21.1 to 26.3 too.
 *
 * <p>So for the upgrade only, each of our entities wears a vanilla id with no fixes of its own:
 * {@code minecraft:giant} for a living one (it gets the living and mob fixes our mobs need:
 * attribute ids, {@code HandItems}/{@code ArmorItems} to {@code equipment}, names), and
 * {@code minecraft:marker} for anything else (seats, orbs). The real id waits in {@link #KEY}
 * and is put back after. Passengers (a villager on a chair seat) are handled the same way.
 */
public final class LegacyEntityFix {
    /** Where the real id waits while the fixer runs. */
    public static final String KEY = "towntopia:dfu_real_id";

    private static final String[] OUR_NAMESPACES = {"towntopia:", "dynamicvillages:", "villagermod:"};

    private LegacyEntityFix() {}

    /** Gives our entities in an entity chunk a vanilla id; true if any was changed. */
    public static boolean disguise(CompoundTag chunk) {
        return chunk.get("Entities") instanceof ListTag entities && disguiseAll(entities);
    }

    /** Puts our real ids back after the fixer ran. */
    public static void restore(CompoundTag chunk) {
        if (chunk.get("Entities") instanceof ListTag entities) restoreAll(entities);
    }

    private static boolean disguiseAll(ListTag entities) {
        boolean changed = false;
        for (Tag tag : entities) {
            if (!(tag instanceof CompoundTag entity)) continue;
            String id = entity.getStringOr("id", "");
            if (isOurs(id)) {
                entity.putString(KEY, id);
                // Every living entity saves its health; seats, orbs and bolts do not.
                entity.putString("id", entity.contains("Health") ? "minecraft:giant" : "minecraft:marker");
                changed = true;
            }
            if (entity.get("Passengers") instanceof ListTag riders) changed |= disguiseAll(riders);
        }
        return changed;
    }

    private static void restoreAll(ListTag entities) {
        for (Tag tag : entities) {
            if (!(tag instanceof CompoundTag entity)) continue;
            if (entity.get(KEY) instanceof Tag real) {
                entity.put("id", real.copy());
                entity.remove(KEY);
            }
            if (entity.get("Passengers") instanceof ListTag riders) restoreAll(riders);
        }
    }

    static boolean isOurs(String id) {
        for (String ns : OUR_NAMESPACES) if (id.startsWith(ns)) return true;
        return false;
    }
}
