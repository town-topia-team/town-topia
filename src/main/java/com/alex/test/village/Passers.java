package com.alex.test.village;

import com.alex.test.village.follow.PlayerPace;
import com.alex.test.village.follow.SideStep;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The people a villager on its way may have to step aside for ({@link SideStep}, 2026-12-26): where they are and how
 * they move. Looked at once a tick for a whole level, and only while somebody walks there. Server thread only.
 *
 * <p>A player's own movement numbers are no use here (the server only ever learns new places from the client), so
 * their pace is what they covered over the last ticks ({@link PlayerPace}).
 */
final class Passers {

    /** Their feet no lower and no higher than this from the villager's: on the same floor, maybe in a jump. */
    private static final double BELOW = 0.9, ABOVE = 1.4;
    /** As far as {@link SideStep} looks, and a little. */
    private static final double NEAR = 7.0;

    private static final class Track {
        final PlayerPace pace = new PlayerPace();
        double x, y, z;
        int id;
    }

    private static final class Watch {
        long tick = Long.MIN_VALUE;
        Map<UUID, Track> tracks = new HashMap<>();
        List<Track> players = List.of();
    }

    private static final Map<ServerLevel, Watch> WATCHES = new WeakHashMap<>();

    private Passers() {}

    /** The players about {@code npc}, on its floor; nobody at all is by far the most common answer. */
    static List<SideStep.Other> playersNear(ServerLevel level, PathfinderMob npc) {
        if (level.players().isEmpty()) return List.of();
        Watch watch = WATCHES.computeIfAbsent(level, l -> new Watch());
        long now = level.getGameTime();
        if (watch.tick != now) look(level, watch, now);
        List<SideStep.Other> near = null;
        for (Track t : watch.players) {
            double dx = t.x - npc.getX(), dz = t.z - npc.getZ(), dy = t.y - npc.getY();
            if (Math.abs(dx) > NEAR || Math.abs(dz) > NEAR || dy < -BELOW || dy > ABOVE) continue;
            if (near == null) near = new ArrayList<>(2);
            near.add(new SideStep.Other(t.id, t.x, t.z, t.pace.vx(), t.pace.vz()));
        }
        return near == null ? List.of() : near;
    }

    private static void look(ServerLevel level, Watch watch, long now) {
        boolean inARow = now == watch.tick + 1;
        watch.tick = now;
        Map<UUID, Track> still = new HashMap<>();
        List<Track> players = new ArrayList<>(level.players().size());
        for (ServerPlayer player : level.players()) {
            // Nor an invisible one: a villager that goes round nobody would give it away.
            if (player.isSpectator() || !player.isAlive() || player.isSleeping() || player.isInvisible()) continue;
            Track t = watch.tracks.get(player.getUUID());
            if (t == null) t = new Track();
            // Nobody walked here for a while: where they were then says nothing of their pace.
            if (!inARow) t.pace.forget();
            t.pace.at(t.x = player.getX(), t.z = player.getZ());
            t.y = player.getY();
            t.id = player.getId();
            still.put(player.getUUID(), t);
            players.add(t);
        }
        watch.tracks = still;
        watch.players = players;
    }
}
