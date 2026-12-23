package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;

import javax.annotation.Nullable;

/**
 * Somebody who reads outside the library: homework, reading time at school, the cleric's morning prayer. Calm reading and
 * now and then a quiet move ({@link BookReader} without a kind of book), standing or on its chair. One per activity.
 */
public final class QuietReader {

    /** The most ticks a class waits before it opens its books, each child its own, so that they do not all move as one. */
    private static final int STAGGER = 50;

    private final boolean settles;
    @Nullable private BookReader reader;
    private int wait;

    /** {@code settles}: it makes itself comfortable with the shut book first; else it opens it when it gets to it. */
    public QuietReader(boolean settles) {
        this.settles = settles;
    }

    /** Every tick it reads, {@code left} ticks before it stops. The clip alone moves the head. */
    public void tick(NpcEntity npc, int left) {
        boolean seated = npc.isChairSeated();
        if (reader == null || reader.isSeated() != seated) {
            boolean first = reader == null;
            reader = new BookReader(npc.getRandom().nextLong(), null, seated);
            reader.begin(first && settles);
            wait = first && !settles ? npc.getRandom().nextInt(STAGGER) : 0;
        } else if (wait <= 0 && reader.move() != null && npc.getAnimation() != reader.move()) {
            reader.begin(false);              // something else had its body meanwhile
        }
        npc.setYHeadRot(npc.getYRot());
        npc.setXRot(0f);
        if (wait > 0 && wait-- > 0) return;
        VillagerAnimationState now = reader.tick(left);
        if (now != null) npc.startWorkAnimation(now, 1f);
    }

    /** It does not read any more; what it does instead is up to the caller ({@link #putAway} for the pose). */
    public void stop() {
        reader = null;
    }

    /** Stops, and back to plain sitting or standing if it still has the book. */
    public void putAway(NpcEntity npc) {
        stop();
        if (npc.getAnimation().isLibraryMove() || npc.getAnimation() == VillagerAnimationState.READ)
            npc.setAnimation(npc.isChairSeated() ? VillagerAnimationState.CHAIR_SIT : VillagerAnimationState.IDLE);
    }
}
