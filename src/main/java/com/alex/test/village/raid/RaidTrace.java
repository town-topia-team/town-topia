package com.alex.test.village.raid;

import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Where raiders came into the village and where villagers fell: written down while a raid runs, shown on the village
 * map once it is over. Only the last raid is kept. Nothing is written down while there is no Cartographer in the game.
 */
final class RaidTrace {

    /** Raiders coming in within this many blocks of each other count as one way in. */
    private static final int APART = 12;
    private static final int MOST_WAYS = 24, MOST_FALLEN = 40;
    /** "In the village" starts this far outside the outermost building doors. */
    private static final int ROUND_THE_DOORS = 8;

    private final List<BlockPos> ways = new ArrayList<>(), fallen = new ArrayList<>();
    /** Raiders already in; not saved, one coming back after a reload is a way in again at worst. */
    private final Set<UUID> in = new HashSet<>();
    private long pastDay = Long.MIN_VALUE;
    private List<BlockPos> pastWays = List.of(), pastFallen = List.of();

    void clear() {
        ways.clear();
        fallen.clear();
        in.clear();
    }

    /** Once a second while raiders are about; true when a new way in was found. */
    boolean watch(ServerLevel level, int[] doors, Iterable<UUID> raiders) {
        boolean found = false;
        for (UUID id : raiders) {
            if (in.contains(id)) continue;
            Entity raider = level.getEntity(id);
            if (raider == null || !raider.isAlive()) continue;
            BlockPos at = raider.blockPosition();
            if (at.getX() < doors[0] - ROUND_THE_DOORS || at.getX() > doors[2] + ROUND_THE_DOORS
                    || at.getZ() < doors[1] - ROUND_THE_DOORS || at.getZ() > doors[3] + ROUND_THE_DOORS) continue;
            in.add(id);
            if (ways.size() < MOST_WAYS && ways.stream().noneMatch(way -> near(way, at))) {
                ways.add(at.immutable());
                found = true;
            }
        }
        return found;
    }

    private static boolean near(BlockPos a, BlockPos b) {
        long dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz < APART * APART;
    }

    void fell(BlockPos at) {
        if (CartographerSwitch.ON && fallen.size() < MOST_FALLEN) fallen.add(at.immutable());
    }

    /** The raid is over: what was written down becomes the last raid's marks. */
    void close(long day) {
        if (!CartographerSwitch.ON) return;
        pastDay = day;
        pastWays = List.copyOf(ways);
        pastFallen = List.copyOf(fallen);
        clear();
    }

    boolean hasPast() { return pastDay != Long.MIN_VALUE; }
    List<BlockPos> pastWays() { return pastWays; }
    List<BlockPos> pastFallen() { return pastFallen; }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        put(tag, "ways", ways);
        put(tag, "fallen", fallen);
        if (hasPast()) {
            tag.putLong("pastDay", pastDay);
            put(tag, "pastWays", pastWays);
            put(tag, "pastFallen", pastFallen);
        }
        return tag;
    }

    void load(CompoundTag tag) {
        clear();
        ways.addAll(get(tag, "ways"));
        fallen.addAll(get(tag, "fallen"));
        pastDay = tag.contains("pastDay") ? tag.getLongOr("pastDay", 0L) : Long.MIN_VALUE;
        pastWays = get(tag, "pastWays");
        pastFallen = get(tag, "pastFallen");
    }

    private static void put(CompoundTag tag, String key, List<BlockPos> spots) {
        if (!spots.isEmpty()) tag.putLongArray(key, spots.stream().mapToLong(BlockPos::asLong).toArray());
    }

    private static List<BlockPos> get(CompoundTag tag, String key) {
        return Arrays.stream(tag.getLongArray(key).orElse(new long[0])).mapToObj(BlockPos::of).toList();
    }
}
