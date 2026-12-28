package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.SnowGolem;

import javax.annotation.Nullable;

/** What a village's snow golem and copper golem have in common: a home, and a place at the workshop where the Sculptor sees to them. */
public interface SmallGolem {

    /** Ours, or null: also for a snow golem that is only Minecraft's. */
    @Nullable
    static SmallGolem of(@Nullable Entity entity) {
        if (entity instanceof CopperGolemEntity copper) return copper;
        return entity instanceof SnowGolem snow && VillageSnowGolem.isOurs(snow) ? VillageSnowGolem.of(snow) : null;
    }

    @Nullable
    VillageManager village();

    /** Where it is seen to, or on its way to be; null when it is not. */
    @Nullable
    MendPlace mendPlace();

    void setMendPlace(@Nullable MendPlace place, boolean isThere);

    boolean isAtItsPlace();

    /** The player asked for it in the workshop's window. */
    void callHome(boolean now);

    boolean isCalled();

    boolean isWaking();

    /** On its own business inside a building, which it leaves by itself. */
    default boolean isOnAnErrand() { return false; }

    /** Nothing at all for the Sculptor to do. */
    boolean isWhole();

    /** Bad enough to go to the workshop by itself. */
    boolean needsCare();

    /** Well enough to go on when he does not come. */
    boolean isFitAgain();

    /** Rises with whatever is done for it. */
    float condition();

    /** It has got to its place; it has been seen to; it leaves the place either way. */
    void playSettled();
    void playMended();
    void stopSettled();

    /** The one way it gets health inside a village. */
    void mend(float health);

    boolean isMending();
}
