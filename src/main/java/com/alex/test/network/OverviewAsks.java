package com.alex.test.network;

import com.alex.test.village.building.StorageOverview;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How often one player may ask for the storage Overview ({@link StorageRoomPayloads.OverviewRequest}). The screen
 * asks every 40 ticks while the tab shows, and also when it opens and when the tab is picked, so asks closer than
 * {@value #MIN_GAP} ticks are dropped (the screen keeps showing its last counts). The first ask of a newly opened
 * screen is always answered and counted fresh: what the player just moved in a chest shows at once.
 * Used on the server thread only.
 */
public final class OverviewAsks {

    /** Ticks between two answered asks of one player. */
    static final int MIN_GAP = 10;

    public enum Answer { DROP, FRESH, KEPT }

    record Last(int menu, long tick) {}

    private static final Map<UUID, Last> LAST = new HashMap<>();

    private OverviewAsks() {}

    /** What to do with an ask from {@code player} for the screen with container id {@code menu}. */
    public static Answer ask(UUID player, int menu, long now) {
        return decide(LAST, player, menu, now);
    }

    static Answer decide(Map<UUID, Last> last, UUID player, int menu, long now) {
        Last before = last.get(player);
        if (before != null && before.menu() == menu && now - before.tick() >= 0 && now - before.tick() < MIN_GAP) {
            return Answer.DROP;
        }
        last.put(player, new Last(menu, now));
        return before == null || before.menu() != menu ? Answer.FRESH : Answer.KEPT;
    }

    static Map<UUID, Last> newTable() {
        return new HashMap<>();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LAST.clear();
        StorageOverview.clear();
    }
}
