package com.alex.test.animation;

import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/** Client: whom one villager looks up at just now, and until when, in its own ticks (client/PlayerGlance). */
public final class Glance {
    @Nullable public Entity at;
    public int until;
    /** Whether it looks at the player when they meet. */
    public final GlancePace pace = new GlancePace();
    /** It looks up from a book ({@link #up}: how far up from level): the clip has the face down in it, and the eyes on the lines. */
    public boolean overBook;
    public float up;
    /** On its way: a place beside it that it looks at, until when, and when it looks round again (client/WalkLayer). */
    @Nullable public net.minecraft.world.phys.Vec3 point;
    public int pointUntil, nextOnWay;
}
