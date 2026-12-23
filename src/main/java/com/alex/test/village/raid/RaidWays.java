package com.alex.test.village.raid;

import com.alex.test.village.NavGraph;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;

/**
 * Raiders reach the village (12-21): one village's two walk-in maps ({@link WayIn}: raiders that open
 * doors, and those that open nothing), worked out on a worker thread when a raid needs them, again when
 * the village map changed, and forgotten when no raid asks any more. Server thread only.
 */
final class RaidWays {

    enum State {
        /** Up to date: {@link #of} answers for the village as it is. */
        READY,
        /** Being worked out (a second or two): ask again next check. */
        WAIT,
        /** There is none (no village map yet, no doors, or the work failed): do without. */
        NONE
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Before a choice (a camp, a horn) the maps are at most this old if the village changed since: 30 s. */
    private static final long FRESH_TICKS = 600L;
    /** During a fight they are made again this often if it changed: 1 min. */
    private static final long FIGHT_TICKS = 1200L;
    /** Not ready in 20 s, or failed: done without for a minute. */
    private static final long WAIT_TICKS = 400L;
    private static final long FAILED_TICKS = 1200L;
    /** Nobody asked for this long: forgotten (a few megabytes in a big village). */
    private static final long UNUSED_TICKS = 2400L;

    private record Made(NavGraph graph, long tiles, long at, WayIn.Both maps) {
        boolean none() {
            return maps.opens() == null && maps.shut() == null;
        }
    }

    private final VillageManager village;
    @Nullable private Made made;
    @Nullable private CompletableFuture<Made> pending;
    private long askedAt;
    private long failedUntil = Long.MIN_VALUE;
    private long usedAt;

    RaidWays(VillageManager village) {
        this.village = village;
    }

    /**
     * Whether {@link #of} can be asked to choose by now; starts the work when it must. {@code wait}: a test
     * command that wants its raid in this very tick waits for the worker.
     */
    State fresh(ServerLevel level, boolean wait) {
        long now = level.getGameTime();
        usedAt = now;
        NavGraph graph = village.getGraph();
        if (graph == null || graph.isEmpty()) return State.NONE;
        collect(level, now);
        if (current(graph, now, FRESH_TICKS)) return made.none() ? State.NONE : State.READY;
        if (now < failedUntil) return State.NONE;
        if (pending == null) start(graph, now);
        if (wait) {
            try {
                pending.join();
            } catch (RuntimeException e) {
                // Told and noted by collect.
            }
            collect(level, now);
            return current(graph, now, FRESH_TICKS) && !made.none() ? State.READY : State.NONE;
        }
        return State.WAIT;
    }

    /** During a fight: the maps follow the village (a wall built, a wall broken) about a minute behind. */
    void keepUp(ServerLevel level) {
        long now = level.getGameTime();
        usedAt = now;
        NavGraph graph = village.getGraph();
        if (graph == null || graph.isEmpty()) return;
        collect(level, now);
        if (!current(graph, now, FIGHT_TICKS) && pending == null && now >= failedUntil) start(graph, now);
    }

    /** The last walk-in map worked out for raiders of that kind; null when there is none for this village map. */
    @Nullable
    WayIn of(boolean opensDoors) {
        if (made == null || made.graph != village.getGraph()) return null;
        return opensDoors ? made.maps.opens() : made.maps.shut();
    }

    /** Once a second: lets the maps go when no raid has asked for a while. */
    void forgetUnused(long now) {
        if (made == null && pending == null) return;
        if (now < usedAt || now - usedAt >= UNUSED_TICKS) {
            made = null;
            if (pending != null) pending.cancel(false);
            pending = null;
        }
    }

    private boolean current(NavGraph graph, long now, long oldest) {
        return made != null && made.graph == graph && now >= made.at
                && (made.tiles == graph.tilesVersion() || now - made.at < oldest);
    }

    private void start(NavGraph graph, long now) {
        WayIn.Ask shut = WayIn.ask(village, graph, RouteRules.raider(village, graph, false));
        WayIn.Ask opens = WayIn.ask(village, graph, RouteRules.raider(village, graph, true));
        WayIn.Ask anyone = WayIn.ask(village, graph, RouteRules.VILLAGER);
        long tiles = graph.tilesVersion();
        askedAt = now;
        pending = CompletableFuture.supplyAsync(() -> {
            long started = System.nanoTime();
            WayIn.Both both = WayIn.work(opens, shut, anyone);
            WayIn withDoors = both.opens(), noDoors = both.shut();
            LOGGER.info("[RaidWay] walk-in map of {} tiles: raiders that open doors walk in from {} ({} places), the rest from {} ({} places), in {} ms",
                    graph.size(), withDoors == null ? 0 : withDoors.size(), withDoors == null ? 0 : withDoors.places().size(),
                    noDoors == null ? 0 : noDoors.size(), noDoors == null ? 0 : noDoors.places().size(),
                    (System.nanoTime() - started) / 1_000_000L);
            return new Made(graph, tiles, now, both);
        });
    }

    /** Takes the worker's answer once it is there, or gives up on it. */
    private void collect(ServerLevel level, long now) {
        if (pending == null) return;
        if (!pending.isDone()) {
            if (now < askedAt || now - askedAt >= WAIT_TICKS) {
                pending.cancel(false);
                pending = null;
                failedUntil = now + FAILED_TICKS;
                LOGGER.warn("[RaidWay] the walk-in map took over {} s: this raid does without it", WAIT_TICKS / 20);
            }
            return;
        }
        try {
            made = pending.join();
            if (made.maps.walledIn((x, z) -> groundAt(level, x, z))) {
                LOGGER.info("[RaidWay] a wall without a gate all round the village: no way in, raids come as they used to");
                made = new Made(made.graph, made.tiles, made.at, made.maps.closed());
            }
        } catch (RuntimeException e) {
            failedUntil = now + FAILED_TICKS;
            LOGGER.warn("[RaidWay] the walk-in map failed: this raid does without it", e);
        }
        pending = null;
    }

    /** The height a body stands at on the open ground at x, z; none on water, or where the world is not loaded. */
    private static int groundAt(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return WayIn.NO_GROUND;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() ? y : WayIn.NO_GROUND;
    }
}
