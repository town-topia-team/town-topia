package com.alex.test.village.villagers.relichunter;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.relichunter.behavior.RelicHunterActivity;

/** Wires the Relic Hunter profession to its behavior implementation. */
public final class RelicHunterProfession {

    public static final Profession PROFESSION = Profession.RELIC_HUNTER;

    private RelicHunterProfession() {}

    public static WorkActivity createWorkActivity() {
        return new RelicHunterActivity();
    }

    public static boolean hasImmediateWork(Activity.Context ctx) {
        WorkTrouble.startCheck();
        boolean work = RelicHunterActivity.hasWork(ctx);
        WorkTrouble.say(ctx, work, WorkTrouble.takeCheck(), RelicHunterActivity.class, "RELIC");
        return work;
    }
}
