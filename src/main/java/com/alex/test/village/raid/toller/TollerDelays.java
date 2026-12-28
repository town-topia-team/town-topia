package com.alex.test.village.raid.toller;

import com.alex.test.network.TollerPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How long a word to a player and their answer take, asked once a second of everybody who can see a Toller. Minecraft's own
 * number is no good here: it starts at 0 and needs minutes to come near the truth. Server thread only.
 */
@EventBusSubscriber
public final class TollerDelays {

    private static final int KEPT = 7;
    private static final Map<UUID, Line> LINES = new HashMap<>();
    private static int lastAsked;

    private static final class Line {
        final double[] answers = new double[KEPT];
        int count, next, asked;
        long askedAt;
    }

    private TollerDelays() {}

    static void measure(Toller toller) {
        int number = ++lastAsked;
        long now = System.nanoTime();
        for (ServerPlayer player : toller.level().getServer().getPlayerList().getPlayers()) {
            if (player.level() != toller.level() || player.distanceToSqr(toller) > 64 * 64) continue;
            Line line = LINES.computeIfAbsent(player.getUUID(), id -> new Line());
            line.asked = number;
            line.askedAt = now;
            PacketDistributor.sendToPlayer(player, new TollerPayloads.Ask(number));
        }
    }

    public static void answered(ServerPlayer player, int number) {
        Line line = LINES.get(player.getUUID());
        if (line == null || line.asked != number || line.askedAt == 0) return;
        line.answers[line.next] = (System.nanoTime() - line.askedAt) / 1.0e6;
        line.askedAt = 0;
        line.next = (line.next + 1) % KEPT;
        line.count = Math.min(KEPT, line.count + 1);
    }

    /** Milliseconds there and back: the middle one of the last answers. */
    static double of(ServerPlayer player) {
        Line line = LINES.get(player.getUUID());
        return line == null || line.count == 0 ? player.connection.latency() : TollerMath.middle(line.answers, line.count);
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** They left, or their line was changed by hand: nothing known. */
    public static void forget(UUID player) {
        LINES.remove(player);
    }

}
