package com.alex.test.village.villagers.cartographer;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.villagers.cartographer.behavior.CartographerActivity;
import com.alex.test.village.villagers.core.Profession;

/** Wires the Cartographer profession to its behavior implementation. */
public final class CartographerProfession {

    public static final Profession PROFESSION = Profession.CARTOGRAPHER;

    private CartographerProfession() {}

    public static WorkActivity createWorkActivity() {
        return new CartographerActivity();
    }

    public static boolean hasImmediateWork(Activity.Context ctx) {
        WorkTrouble.startCheck();
        boolean work = CartographerActivity.hasWork(ctx);
        WorkTrouble.say(ctx, work, WorkTrouble.takeCheck(), CartographerActivity.class, "MAP");
        return work;
    }
}
