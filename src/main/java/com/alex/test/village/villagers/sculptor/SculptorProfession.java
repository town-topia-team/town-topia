package com.alex.test.village.villagers.sculptor;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.behavior.SculptorActivity;

/** Wires the Golem Sculptor profession to its behavior implementation. */
public final class SculptorProfession {

    public static final Profession PROFESSION = Profession.SCULPTOR;

    private SculptorProfession() {}

    public static WorkActivity createWorkActivity() {
        return new SculptorActivity();
    }

    public static boolean hasImmediateWork(Activity.Context ctx) {
        WorkTrouble.startCheck();
        boolean work = SculptorActivity.hasWork(ctx);
        // With work it stays as it is: the work itself says when it has no iron for the next golem.
        if (!work) WorkTrouble.say(ctx, false, WorkTrouble.takeCheck(), SculptorActivity.class, "SCULPTOR");
        return work;
    }
}
