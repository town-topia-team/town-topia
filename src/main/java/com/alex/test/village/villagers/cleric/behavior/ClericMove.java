package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.village.brain.Activity;

/** Something the cleric is in the middle of: a throw, a bandaging, a sip. One at a time, ticked by whoever began it. */
interface ClericMove {

    /** @return true once it is over */
    boolean tick(Activity.Context ctx);

    /** Ends it, on time or early; whoever else was in it is let go. */
    void stop(Activity.Context ctx);
}
