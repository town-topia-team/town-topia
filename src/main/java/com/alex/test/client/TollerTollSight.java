package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.client.cinema.CameraKick;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.world.phys.Vec3;

/** Sounds, earth and shaking of the two later tolls, the Hush and the Grave, in both acts: {@link TollerSight} hands them on. */
final class TollerTollSight {

    private TollerTollSight() {}

    static void tick(Toller toller, TollerClip clip, double before, double time) {
        switch (clip) {
            case HUSH -> hush(toller, before, time);
            case GRAVE -> grave(toller, before, time);
            case CHAIN_HUSH -> chainHush(toller, before, time);
            case CHAIN_GRAVE -> chainGrave(toller, before, time);
            default -> {}
        }
    }

    private static boolean passed(double before, double time, double at) {
        return TollerSight.passed(before, time, at);
    }

    /** The breath he draws while the bell hangs open, as in every toll. */
    private static void opens(Toller toller, TollerClip clip, double before, double time) {
        boolean two = clip.act() == TollerAct.TWO;
        if (passed(before, time, clip.act().opens())) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 1.0F, (two ? 1.33F : 1) * (toller.show().isFirst() ? 0.5F : 1));
    }

    /** No note at all: a breath between his teeth, and at the end a hand closes on the bell. The silence itself: {@link TollerHush}. */
    private static void hush(Toller toller, double before, double time) {
        if (passed(before, time, 13)) TollerSight.sound(toller, ModSounds.TOLLER_HUSH.get(), 1.6F, 1.0F);
        if (passed(before, time, 28)) TollerSight.sound(toller, ModSounds.TOLLER_CREAK.get(), 0.5F, 0.8F);
        opens(toller, TollerClip.HUSH, before, time);
        if (passed(before, time, 65)) TollerSight.sound(toller, ModSounds.TOLLER_KNOCK.get(), 0.7F, 0.6F);
    }

    private static void chainHush(Toller toller, double before, double time) {
        if (passed(before, time, 10)) TollerSight.sound(toller, ModSounds.TOLLER_HUSH.get(), 1.6F, 1.1F);
        opens(toller, TollerClip.CHAIN_HUSH, before, time);
        if (passed(before, time, 50)) TollerSight.sound(toller, ModSounds.TOLLER_KNOCK.get(), 0.7F, 0.65F);
        if (passed(before, time, 58)) TollerSight.sound(toller, ModSounds.TOLLER_CHAIN.get(), 0.6F, 0.7F);
    }

    /** The staff goes into the ground in three heaves, and out again; at the end it is driven in for good. */
    private static void grave(Toller toller, double before, double time) {
        Vec3 staff = TollerSight.foot(toller, -0.5, 0.65);
        if (passed(before, time, 7)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STAFF.get(), 1.4F, 0.75F);
            TollerSight.dust(toller, staff, 8, 0.08);
        }
        if (passed(before, time, 10)) TollerSight.sound(toller, ModSounds.TOLLER_GRAVE_NOTE.get(), 2.0F, 1.0F);
        heaves(toller, staff, before, time, 12, 17, 23);
        if (passed(before, time, 28)) {
            TollerSight.sound(toller, ModSounds.TOLLER_EARTH.get(), 1.2F, 0.8F);
            TollerSight.dust(toller, staff, 14, 0.14);
        }
        opens(toller, TollerClip.GRAVE, before, time);
        driven(toller, staff, before, time, 65, 71);
    }

    /** The torn-off bell itself is pressed under. */
    private static void chainGrave(Toller toller, double before, double time) {
        Vec3 bell = flat(toller, toller.bellAt(TollerClip.CHAIN_GRAVE.id(), time));
        if (passed(before, time, 6)) {
            TollerSight.sound(toller, ModSounds.TOLLER_CRASH.get(), 0.9F, 1.2F);
            TollerSight.dust(toller, bell, 12, 0.12);
            CameraKick.shake(TollerSight.near(toller) * 0.35F, 8);
        }
        if (passed(before, time, 8)) TollerSight.sound(toller, ModSounds.TOLLER_GRAVE_NOTE.get(), 2.0F, 1.08F);
        heaves(toller, bell, before, time, 10, 15, 20);
        if (passed(before, time, 23)) {
            TollerSight.sound(toller, ModSounds.TOLLER_CHAIN.get(), 1.4F, 0.65F);
            TollerSight.sound(toller, ModSounds.TOLLER_EARTH.get(), 1.2F, 0.8F);
            TollerSight.dust(toller, bell, 18, 0.16);
        }
        opens(toller, TollerClip.CHAIN_GRAVE, before, time);
        driven(toller, bell, before, time, 50, 55);
    }

    private static void heaves(Toller toller, Vec3 at, double before, double time, int... when) {
        for (int i = 0; i < when.length; i++) if (passed(before, time, when[i])) {
            TollerSight.sound(toller, ModSounds.TOLLER_EARTH.get(), 1.1F, 0.95F - 0.08F * i);
            TollerSight.dust(toller, at, 9 + 3 * i, 0.09);
            CameraKick.shake(TollerSight.near(toller) * (0.14F + 0.07F * i), 7);
        }
    }

    /** The stroke that counts, and then his other hand comes up as if it had hold of something down there. */
    private static void driven(Toller toller, Vec3 at, double before, double time, int rings, int claws) {
        if (passed(before, time, rings)) {
            TollerSight.sound(toller, ModSounds.TOLLER_GRAVE.get(), 4.0F, rings == 50 ? 1.06F : 1.0F);
            TollerSight.dust(toller, at, 26, 0.18);
            CameraKick.shake(TollerSight.near(toller) * 0.75F, 18);
        }
        if (time >= rings + 1 && time <= claws) TollerSight.dust(toller, TollerSight.foot(toller, 0.85, 0.75), 4, 0.1);
        if (passed(before, time, claws - 3)) TollerSight.sound(toller, ModSounds.TOLLER_EARTH.get(), 1.0F, 1.1F);
    }

    private static Vec3 flat(Toller toller, Vec3 at) {
        return new Vec3(at.x, toller.getY(), at.z);
    }
}
