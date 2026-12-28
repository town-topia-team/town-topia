package com.alex.test.village.raid.toller;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Each player's last ten blows on the bell, for {@code /vtest toller score}. Not saved. */
final class TollerScore {

    private static final int KEPT = 10;
    private static final Map<UUID, Deque<Blow>> BLOWS = new HashMap<>();

    /** {@code missedBy} ticks (below 0 early), the player's {@code delay} in ms, and how far their own word was off ours. */
    record Blow(TollClock.Verdict verdict, double missedBy, double delay, double off) {}

    /** The last rings that came by each player, as lines ready to be read. */
    private static final Map<UUID, Deque<String>> JUMPS = new HashMap<>();

    static void jumped(ServerPlayer player, boolean over, double feet, double delay) {
        Deque<String> jumps = JUMPS.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        jumps.addLast(String.format(Locale.ROOT, "\nWave: %s, feet %.2f blocks up  (line %.0f ms)", over ? "jumped it" : "caught", feet, delay));
        if (jumps.size() > KEPT) jumps.removeFirst();
    }

    private TollerScore() {}

    static void add(ServerPlayer player, Blow blow) {
        Deque<Blow> blows = BLOWS.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        blows.addLast(blow);
        if (blows.size() > KEPT) blows.removeFirst();
    }

    static void clear(UUID player) {
        BLOWS.remove(player);
        JUMPS.remove(player);
    }

    static String tell(UUID player) {
        Deque<Blow> blows = BLOWS.get(player);
        String jumps = String.join("", JUMPS.getOrDefault(player, new ArrayDeque<>()));
        if (blows == null || blows.isEmpty()) return "No blows on the bell yet." + jumps;
        StringBuilder text = new StringBuilder();
        int good = 0, number = 0;
        for (Blow blow : blows) {
            boolean in = blow.missedBy() == 0;
            if (in) good++;
            String what = switch (blow.verdict()) {
                case EARLY -> "too early by " + seconds(-blow.missedBy());
                case PERFECT -> "PERFECT";
                case IN -> "in";
                case LATE -> in ? "in, but the word came too late" : "too late by " + seconds(blow.missedBy());
            };
            text.append(String.format(Locale.ROOT, "\n%d. %s  (line %.0f ms, own game off by %.1f ticks)", ++number, what, blow.delay(), blow.off()));
        }
        return good + " of " + blows.size() + " in the opening:" + text + jumps;
    }

    private static String seconds(double ticks) {
        return String.format(Locale.ROOT, "%.2f s", ticks / 20);
    }
}
