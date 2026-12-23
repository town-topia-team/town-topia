package com.alex.test.village.villagers.enchanter;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The enchanter's trance. A player who comes near while it writes a book, in the same room and with a clear view of it,
 * is noticed: the head snaps round. Closer still, the book takes it, until the player steps back again. Each client
 * decides this for its own player, so a friend further off sees a calm enchanter. The server decides the darkness by the
 * same rule ({@link Hold}).
 */
public final class EnchanterTrance {
    /** A player this close to a writing enchanter is noticed; the gap to the way out stops flicker at the edge. */
    public static final double NOTICE_IN = 6.0, NOTICE_OUT = 7.5;
    /** This close the book takes it; it lets go again out here. */
    public static final double TAKE_IN = 3.5, TAKE_OUT = 6.0;

    /** What {@link Hold} answers. */
    public static final int FREE = 0, NOTICED = 1, TAKEN = 2;

    /** Its first look at you, blend in and all, about as long as the client shows it (EnchanterTranceClient). */
    private static final int LOOK_TICKS = 37;

    /** Out of sight this long lets go; shorter, so a pillar walked past does not. */
    private static final int UNSEEN_LIMIT = 20;

    /**
     * What this client shows, kept on {@code NpcEntity} (not synced): its ordinary moves; the head snapping round; its
     * ordinary moves again, noticed; the book taking it; hanging from it; a shudder; dropped; the book slamming shut.
     */
    public enum Phase {
        NORMAL, OMEN, WATCHED, TAKEN, HOLLOW, TWITCH, DROPPED, SLAM;

        /** The book has it, and it is not itself. */
        public boolean possessed() {
            return this == TAKEN || this == HOLLOW || this == TWITCH;
        }
    }

    private EnchanterTrance() {}

    /**
     * How far one player has drawn one enchanter into its trance. The one rule for the client (the moves, the music) and
     * the server (the darkness), each with its own copy.
     */
    public static final class Hold {
        private int stage = FREE;
        private int unseen;
        /** Ticks since it noticed this player. */
        private int known;

        /** Checks again, {@code ticks} after the last time: {@link #FREE}, {@link #NOTICED} or {@link #TAKEN}. */
        public int update(NpcEntity enchanter, Player player, int ticks) {
            stage = next(enchanter, player, ticks);
            known = stage == FREE ? 0 : known + ticks;
            return stage;
        }

        /** Whether its look at the player is over by now: until then the book does not take it, however close they stand. */
        public boolean lookedAt() {
            return known >= LOOK_TICKS;
        }

        private int next(NpcEntity enchanter, Player player, int ticks) {
            double far = enchanter.distanceToSqr(player);
            if (!player.isAlive() || !enchanter.isAlive() || !enchanter.isWritingBook() || far > sq(stage == FREE ? NOTICE_IN : NOTICE_OUT)
                    || Boolean.FALSE.equals(enchanter.isInEnchantingRoom(player.position()))) {
                unseen = 0;
                return FREE;
            }
            // The room is a box round its floor, so a wall can still stand between them: look, too.
            unseen = player.hasLineOfSight(enchanter) ? 0 : unseen + ticks;
            if (stage == FREE ? unseen > 0 : unseen >= UNSEEN_LIMIT) return FREE;
            if (stage == TAKEN) return far > sq(TAKE_OUT) ? NOTICED : TAKEN;
            // Nothing new starts before the book is open, or when it is as good as done.
            if (!enchanter.isWritingInOpenBook() || enchanter.isEnchantEnding()) return stage;
            return far <= sq(TAKE_IN) ? TAKEN : NOTICED;
        }

        private static double sq(double range) {
            return range * range;
        }
    }
}
