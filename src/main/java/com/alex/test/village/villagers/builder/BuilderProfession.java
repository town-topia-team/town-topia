package com.alex.test.village.villagers.builder;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.villagers.builder.behavior.BuilderActivity;
import com.alex.test.village.villagers.core.Profession;

/** Wires the Builder profession to its behavior implementation. */
public final class BuilderProfession {

    public static final Profession PROFESSION = Profession.BUILDER;

    private BuilderProfession() {}

    public static WorkActivity createWorkActivity() {
        return new BuilderActivity();
    }

    public static boolean hasImmediateWork(Activity.Context ctx) {
        WorkTrouble.startCheck();
        boolean work = BuilderActivity.hasWork(ctx);
        WorkReason why = WorkTrouble.takeCheck();
        // There is nearly always a house to look at: an order that waits is told all the same.
        if (why == WorkReason.WORK_SWITCHED_OFF || !BuilderActivity.tellWhy(ctx)) {
            WorkTrouble.say(ctx, work, why, BuilderActivity.class, "BUILDER");
        }
        return work;
    }
}
