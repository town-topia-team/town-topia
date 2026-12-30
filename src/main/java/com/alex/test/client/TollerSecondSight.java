package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.client.cinema.CameraKick;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerBlows;
import com.alex.test.village.raid.toller.TollerChainBlows;
import com.alex.test.village.raid.toller.TollerCatch;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerFall;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** Act two's half of {@link TollerSight}: the bell off its staff and on its chain. */
final class TollerSecondSight {

    private TollerSecondSight() {}

    static void tick(Toller toller, TollerClip clip, double before, double time) {
        if (clip.act() == TollerAct.THREE) {
            TollerThirdSight.tick(toller, clip, before, time);
            return;
        }
        if (clip == TollerClip.CHAIN_FALL) toller.show().heard.stuck = time >= com.alex.test.village.raid.toller.TollerFall.FALLS ? toller.fallsAt() : null;
        else if (clip != TollerClip.CHAIN_BEATEN) toller.show().heard.stuck = null;
        switch (clip) {
            case TEAR, TEAR_OWN -> tear(toller, clip, before, time);
            case CHAIN_IDLE -> {
                if (passed(before, time, 18)) chain(toller, 0.5F, 0.8F);
                if (passed(before, time, 34)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.4F, 0.8F);
            }
            case CHAIN_WALK -> walk(toller, before, time);
            case CHAIN_TOLL -> toll(toller, before, time);
            case CHAIN_WAVE -> wave(toller, before, time);
            case CHAIN_HUSH, CHAIN_GRAVE -> TollerTollSight.tick(toller, clip, before, time);
            case CHAIN_CLANG, CHAIN_CLANG_PERFECT -> clang(toller, clip, before, time, clip == TollerClip.CHAIN_CLANG_PERFECT);
            case CHAIN_FALL -> fall(toller, before, time);
            case CHAIN_CATCH -> flings(toller, before, time);
            case CHAIN_BELOW -> below(toller, before, time);
            case CHAIN_BURST -> burst(toller, before, time);
            case CHAIN_SWEEP -> sweep(toller, before, time);
            case CHAIN_SLAM -> slam(toller, before, time);
            case CHAIN_BOLT -> bolt(toller, before, time);
            case CHAIN_SINK -> sink(toller, before, time);
            case CHAIN_RISE -> rise(toller, before, time);
            case CHAIN_BEATEN -> beaten(toller, before, time);
            case CHAIN_WON -> won(toller, before, time);
            default -> {}
        }
    }

    private static boolean passed(double before, double time, double at) {
        return TollerSight.passed(before, time, at);
    }

    private static void chain(Toller toller, float volume, float pitch) {
        TollerSight.sound(toller, ModSounds.TOLLER_CHAIN.get(), volume, pitch);
    }

    private static Vec3 bell(Toller toller, TollerClip clip, double time) {
        return toller.bellAt(clip.id(), time);
    }

    /** The bell comes down: iron on the ground, and the ground shakes. */
    static void lands(Toller toller, TollerClip clip, double time, float hard) {
        TollerSight.sound(toller, ModSounds.TOLLER_CRASH.get(), 1.4F * hard, hard < 0.9F ? 1.25F : 1.0F);
        TollerSight.dust(toller, bell(toller, clip, time).multiply(1, 0, 1).add(0, toller.getY(), 0), (int) (18 * hard), 0.16);
        CameraKick.shake(TollerSight.near(toller) * 0.55F * hard, 10);
    }

    /** The bell comes off, the staff stays in the ground, he hauls the bell in twice and stands up straight. */
    private static void tear(Toller toller, TollerClip clip, double before, double time) {
        boolean own = clip == TollerClip.TEAR_OWN;
        int off = clip.splits();
        if (own && passed(before, time, 0) || !own && passed(before, time, off)) TollerArrival.tears(toller, time);
        if (!own && passed(before, time, 0)) {
            // The blow itself, for those who did not strike it.
            TollerSight.sound(toller, ModSounds.TOLLER_CLANG_PERFECT.get(), 3.5F, 0.9F);
            TollerSight.sparks(toller, bell(toller, clip, 0), 46);
            CameraKick.shake(TollerSight.near(toller), 12);
        }
        if (passed(before, time, off)) {
            TollerSight.sound(toller, ModSounds.TOLLER_TEAR.get(), 2.5F, 1.0F);
            CameraKick.shake(TollerSight.near(toller) * 0.5F, 8);
        }
        if (passed(before, time, own ? 13 : 14)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STAFF.get(), 1.8F, 0.6F);
            TollerSight.dust(toller, TollerSight.foot(toller, -12.5 / 16, 0.5), 16, 0.14);
        }
        if (own && passed(before, time, 21)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.4F, 0.8F);
        if (passed(before, time, own ? 29 : 27)) {
            lands(toller, clip, time, 0.8F);
            chain(toller, 1.6F, 0.7F);
        }
        if (passed(before, time, 34) || passed(before, time, 44)) {
            chain(toller, 1.6F, time < 40 ? 0.65F : 0.75F);
            TollerSight.sound(toller, ModSounds.TOLLER_DRAG.get(), 1.4F, 0.8F);
            TollerSight.dust(toller, bell(toller, clip, time).multiply(1, 0, 1).add(0, toller.getY(), 0), 8, 0.08);
        }
        // To his full height, and the breath he takes there.
        if (passed(before, time, 49)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.8F, 0.6F);
        if (passed(before, time, 56)) lands(toller, clip, time, 1);
    }

    /** Two steps, both alike heavy, and after each the bell comes on over the ground with a jerk. */
    private static void walk(Toller toller, double before, double time) {
        float share = Math.min(1, toller.paceShare(1)), loud = 0.45F + 0.55F * share;
        if (passed(before, time, 0) || passed(before, time, 15)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STEP.get(), 0.9F * loud, time < 10 ? 0.95F : 1.05F);
            if (share > 0.4F) TollerSight.dust(toller, TollerSight.foot(toller, time < 10 ? -0.2 : 0.2, 0.4), 4, 0.05);
            CameraKick.shake(TollerSight.near(toller) * TollerSight.near(toller) * 0.1F * share, 4);
        }
        if (share > 0.4F && (passed(before, time, 6) || passed(before, time, 21))) {
            TollerSight.sound(toller, ModSounds.TOLLER_DRAG.get(), 0.8F, 0.8F);
            chain(toller, 0.5F, 0.75F);
            TollerSight.dust(toller, bell(toller, TollerClip.CHAIN_WALK, time).multiply(1, 0, 1).add(0, toller.getY(), 0), 4, 0.05);
        }
    }

    /** It opens at two beats and closes at three; the breath he draws lasts just as long. */
    private static void opens(Toller toller, double before, double time) {
        if (passed(before, time, 9)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 0.8F, 0.7F);
        if (passed(before, time, 27)) chain(toller, 1.2F, 0.6F);
        if (passed(before, time, TollerAct.TWO.opens())) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 1.0F, toller.show().isFirst() ? 0.66F : 1.33F);
    }

    /** The Calling: the thin high note, the bell held still, then up with a jerk. */
    private static void toll(Toller toller, double before, double time) {
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_CALLING.get(), 0.7F, 1.25F);
        opens(toller, before, time);
        if (passed(before, time, TollerAct.TWO.rings())) {
            TollerSight.sound(toller, ModSounds.TOLLER_TOLL.get(), 4.0F, 0.94F);
            TollerSight.dustRing(toller);
            CameraKick.shake(TollerSight.near(toller) * 0.5F, 14);
        }
        if (passed(before, time, 57)) lands(toller, TollerClip.CHAIN_TOLL, time, 0.6F);
    }

    /** The bell on the ground and a deep note, and at the end both hands drive it into the ground. */
    private static void wave(Toller toller, double before, double time) {
        if (passed(before, time, 8)) {
            TollerSight.sound(toller, ModSounds.TOLLER_GROUND_NOTE.get(), 2.0F, 1.0F);
            lands(toller, TollerClip.CHAIN_WAVE, time, 0.8F);
        }
        opens(toller, before, time);
        if (passed(before, time, TollerAct.TWO.rings())) {
            TollerSight.sound(toller, ModSounds.TOLLER_WAVE.get(), 4.0F, 0.95F);
            lands(toller, TollerClip.CHAIN_WAVE, time, 1.4F);
            CameraKick.shake(TollerSight.near(toller) * 0.9F, 18);
            TollerWaveSight.begin(toller, (int) (time - TollerAct.TWO.rings()));
        }
    }

    /** The bell flies round him and drags him after it, until it comes down. */
    private static void clang(Toller toller, TollerClip clip, double before, double time, boolean perfect) {
        int down = perfect ? 22 : 28;
        if (passed(before, time, 0)) {
            TollerSight.sound(toller, (perfect ? ModSounds.TOLLER_CLANG_PERFECT : ModSounds.TOLLER_CLANG).get(), 3.0F, 0.94F);
            TollerSight.sparks(toller, bell(toller, clip, 0), perfect ? 46 : 26);
            float near = TollerSight.near(toller);
            CameraKick.shake(near * (perfect ? 1.0F : 0.65F), perfect ? 12 : 8);
            CameraKick.zoom(near * (perfect ? 0.13F : 0.08F), perfect ? 9 : 6);
        }
        if (passed(before, time, 5)) chain(toller, 1.8F, 0.8F);
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.4F, perfect ? 0.8F : 0.95F);
        if (passed(before, time, 15)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.2F, 0.75F);
        if (passed(before, time, down)) {
            lands(toller, clip, time, perfect ? 1.2F : 0.9F);
            chain(toller, 1.6F, 0.65F);
            TollerSight.dust(toller, toller.position(), 12, 0.14);
        }
        if (perfect && passed(before, time, 60)) chain(toller, 1.2F, 0.7F);
    }

    /** The chain drags behind him, tightens, and goes once round with a howl. */
    private static void sweep(Toller toller, double before, double time) {
        if (passed(before, time, 2)) chain(toller, 1.6F, 0.6F);
        if (passed(before, time, 9)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.4F, 0.9F);
        if (passed(before, time, 16)) chain(toller, 1.2F, 0.7F);
        if (passed(before, time, TollerChainBlows.FALLS - 1)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.0F, 0.6F);
        if (passed(before, time, TollerChainBlows.FALLS + 4)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.6F, 0.75F);
        for (int at = TollerChainBlows.FALLS; at <= TollerChainBlows.FALLS + 10; at += 2) {
            if (passed(before, time, at)) TollerSight.dust(toller, bell(toller, TollerClip.CHAIN_SWEEP, time).multiply(1, 0, 1).add(0, toller.getY(), 0), 5, 0.1);
        }
        if (passed(before, time, 44)) lands(toller, TollerClip.CHAIN_SWEEP, time, 0.5F);
    }

    /** Up over his head, a held breath, and down before him. */
    private static void slam(Toller toller, double before, double time) {
        if (passed(before, time, 2)) chain(toller, 1.4F, 0.7F);
        if (passed(before, time, 9)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.5F, 0.75F);
        if (passed(before, time, 15)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.2F, 0.9F);
        if (passed(before, time, TollerChainBlows.FALLS - 3)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.0F, 0.6F);
        if (passed(before, time, TollerChainBlows.FALLS)) {
            lands(toller, TollerClip.CHAIN_SLAM, TollerChainBlows.FALLS, 1.7F);
            TollerSight.sparks(toller, bell(toller, TollerClip.CHAIN_SLAM, TollerChainBlows.FALLS), 12);
        }
        if (passed(before, time, 37)) chain(toller, 1.4F, 0.6F);
    }

    /** He lets it circle beside him until it hums, then the pale ring flies off it. */
    private static void bolt(Toller toller, double before, double time) {
        if (passed(before, time, 2)) chain(toller, 1.0F, 0.8F);
        if (passed(before, time, TollerChainBlows.FALLS - TollerBlows.FALLS + 2)) TollerSight.sound(toller, ModSounds.TOLLER_HUM.get(), 1.4F, 1.0F);
        if (passed(before, time, TollerChainBlows.FALLS)) TollerSight.sound(toller, ModSounds.TOLLER_TAP.get(), 1.8F, 0.94F);
    }

    /** Up it goes, a howl that comes nearer, the crash where it falls, and three heaves on the beat until it is out. */
    private static void fall(Toller toller, double before, double time) {
        TollerShadowSight.watch(toller);
        Vec3 spot = toller.fallsAt();
        if (spot == null) return;
        if (passed(before, time, 3)) chain(toller, 1.6F, 0.7F);
        if (passed(before, time, 8)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.6F, 0.8F);
        if (passed(before, time, TollerFall.THROWN - 1)) {
            TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.2F, 0.6F);
            chain(toller, 2.0F, 0.9F);
        }
        // It lasts as long as the last second of the shadow.
        if (passed(before, time, TollerFall.AIMED)) sound(toller, spot, ModSounds.TOLLER_HOWL.get(), 2.6F, 1.0F);
        if (passed(before, time, TollerFall.FALLS)) {
            sound(toller, spot, ModSounds.TOLLER_CRASH.get(), 3.5F, 0.9F);
            for (int i = 0; i < 16; i++) {
                double turn = Math.PI * 2 * i / 16;
                TollerSight.dust(toller, spot.add(Math.cos(turn) * 1.2, 0, Math.sin(turn) * 1.2), 5, 0.2);
            }
            var player = net.minecraft.client.Minecraft.getInstance().player;
            float near = player == null ? 0 : (float) Math.max(0, 1 - Math.sqrt(player.distanceToSqr(spot)) / 24);
            CameraKick.shake(near * 1.1F, 16);
        }
        for (int heave = 60; heave <= 90; heave += 15) {
            if (!passed(before, time, heave)) continue;
            chain(toller, 1.6F, 0.6F);
            TollerSight.sound(toller, ModSounds.TOLLER_HEAVE.get(), 1.4F, 1.0F);
            TollerSight.dust(toller, spot, 8, 0.08);
            if (heave == 75) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 0.9F, 0.9F);
        }
        if (passed(before, time, TollerFall.OUT)) {
            sound(toller, spot, ModSounds.TOLLER_STEP.get(), 2.0F, 0.7F);
            chain(toller, 2.2F, 0.8F);
            TollerSight.dust(toller, spot, 26, 0.2);
        }
        if (passed(before, time, 118)) lands(toller, TollerClip.CHAIN_FALL, time, 0.6F);
    }

    /** Two rounds over his head, louder each, the throw, and the chain hauled in hand over hand. */
    private static void flings(Toller toller, double before, double time) {
        for (int round = 6; round <= 26; round += 8) if (passed(before, time, round)) {
            TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 0.8F + round / 26F, 0.8F + round / 60F);
            chain(toller, 1.0F, 1.0F + round / 90F);
        }
        if (passed(before, time, TollerCatch.THROWN)) {
            TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.0F, 1.3F);
            chain(toller, 2.2F, 1.2F);
        }
        for (int haul = 38; haul <= 50; haul += 4) if (passed(before, time, haul)) chain(toller, 1.5F, 0.8F + (haul - 38) / 60F);
        if (passed(before, time, 57)) lands(toller, TollerClip.CHAIN_CATCH, time, 0.6F);
    }

    /** Nobody sees him: one toll from below, the ground stirred up along his way, and a hum where he will come out. */
    private static void below(Toller toller, double before, double time) {
        Vec3 spot = toller.fallsAt();
        if (spot == null) return;
        Vec3 at = toller.position().lerp(spot, TollerCatch.gone(time));
        double floor = new com.alex.test.village.raid.toller.TollerGround(toller.level()).floor(at.x, at.z, at.y, 4);
        if (!Double.isNaN(floor)) at = new Vec3(at.x, floor, at.z);
        if (passed(before, time, TollerCatch.TOLLS)) {
            TollerSight.sound(toller, ModSounds.TOLLER_BELOW.get(), 2.6F, 1.0F);
            CameraKick.shake(TollerSight.near(toller) * 0.4F, 24);
        }
        if (time < TollerCatch.HUMS) {
            if (time > TollerCatch.TOLLS) TollerSight.earth(toller, at, before, time, 4);
            return;
        }
        if (passed(before, time, TollerCatch.HUMS)) sound(toller, spot, ModSounds.TOLLER_HUM.get(), 2.6F, 0.7F);
        if (passed(before, time, TollerCatch.HUMS + 4)) sound(toller, spot, ModSounds.TOLLER_RUMBLE.get(), 1.8F, 1.2F);
        // All of what he will meet stirs, thicker from tick to tick.
        double part = (time - TollerCatch.HUMS) / 30;
        for (int i = 0; i < 3 + part * 6; i++) {
            double turn = toller.getRandom().nextDouble() * Math.PI * 2, far = Math.sqrt(toller.getRandom().nextDouble()) * TollerCatch.BURST_WIDE;
            TollerSight.dust(toller, spot.add(Math.cos(turn) * far, 0, Math.sin(turn) * far), 1, 0.05 + 0.1 * part);
        }
    }

    private static void burst(Toller toller, double before, double time) {
        if (passed(before, time, 3)) {
            TollerSight.sound(toller, ModSounds.TOLLER_BURST.get(), 3.0F, 1.0F);
            chain(toller, 2.0F, 0.9F);
        }
        if (passed(before, time, TollerCatch.BURSTS)) {
            TollerSight.dustRing(toller);
            TollerSight.dust(toller, toller.position(), 40, 0.32);
            CameraKick.shake(TollerSight.near(toller) * 1.0F, 14);
        }
        if (passed(before, time, 18)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STEP.get(), 2.2F, 0.6F);
            TollerSight.dust(toller, toller.position(), 14, 0.16);
        }
        if (passed(before, time, 22)) lands(toller, TollerClip.CHAIN_BURST, time, 1);
        if (passed(before, time, 34)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.8F, 0.8F);
    }

    private static void sound(Toller toller, Vec3 at, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        toller.level().playLocalSound(at.x, at.y + 0.5, at.z, sound, net.minecraft.sounds.SoundSource.HOSTILE, volume, pitch, false);
    }

    private static void sink(Toller toller, double before, double time) {
        if (passed(before, time, 14)) {
            TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.5F, 1.1F);
            CameraKick.shake(TollerSight.near(toller) * 0.35F, 28);
        }
        if (passed(before, time, 20)) chain(toller, 1.4F, 0.7F);
        if (passed(before, time, 24)) TollerSight.sound(toller, ModSounds.TOLLER_DRAG.get(), 1.2F, 0.9F);
        if (time >= 14 && time <= 42) TollerSight.earth(toller, before, time, 5);
    }

    private static void rise(Toller toller, double before, double time) {
        if (passed(before, time, 1)) {
            TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.5F, 1.15F);
            TollerSight.dust(toller, toller.position(), 24, 0.22);
            CameraKick.shake(TollerSight.near(toller) * 0.4F, 30);
        }
        if (time >= 1 && time <= 38) TollerSight.earth(toller, before, time, 4);
        if (passed(before, time, 12)) lands(toller, TollerClip.CHAIN_RISE, time, 1);
        if (passed(before, time, 19)) chain(toller, 1.4F, 0.7F);
        if (passed(before, time, 27)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 0.9F, 0.9F);
        if (passed(before, time, 37)) TollerSight.sound(toller, ModSounds.TOLLER_STEP.get(), 1.0F, 0.85F);
    }

    /** The bell bursts; down on both knees with the empty chain, a look at whoever did it, and the ground takes him. */
    private static void beaten(Toller toller, double before, double time) {
        if (passed(before, time, 0)) {
            TollerSight.sound(toller, ModSounds.TOLLER_CLANG_PERFECT.get(), 4.0F, 0.7F);
            TollerSight.sound(toller, SoundEvents.ANVIL_DESTROY, 1.2F, 0.6F);
            Vec3 stuck = toller.show().heard.stuck;
            TollerSight.sparks(toller, stuck != null ? stuck.add(0, 0.5, 0) : bell(toller, TollerClip.CHAIN_IDLE, 0), 90);
            float near = TollerSight.near(toller);
            CameraKick.shake(near, 16);
            CameraKick.zoom(near * 0.13F, 10);
        }
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.8F, 0.7F);
        if (passed(before, time, 12)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_WON.get());
        if (passed(before, time, 21)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STEP.get(), 1.8F, 0.6F);
            chain(toller, 1.6F, 0.6F);
            TollerSight.dust(toller, toller.position(), 24, 0.16);
            CameraKick.shake(TollerSight.near(toller) * 0.45F, 9);
        }
        if (passed(before, time, 34)) chain(toller, 0.7F, 0.9F);
        if (passed(before, time, 56)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.9F, 0.6F);
        if (passed(before, time, 75)) {
            TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.6F, 0.9F);
            CameraKick.shake(TollerSight.near(toller) * 0.35F, 30);
        }
        if (time >= 77 && time <= 103) TollerSight.earth(toller, before, time, 5);
        if (passed(before, time, 82)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.0F, 0.6F);
    }

    /** Once round over his head and down before him: that toll nobody stops. Then he laughs. */
    private static void won(Toller toller, double before, double time) {
        if (passed(before, time, TollerClip.CHAIN_WON.wonRings() + 8) && time < TollerClip.CHAIN_WON.wonRings() + 16) TollerArrival.leaves(toller, time - TollerClip.CHAIN_WON.wonRings() - 8);
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.5F, 0.85F);
        if (passed(before, time, 12) || passed(before, time, 20)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.3F, 0.75F);
        if (passed(before, time, TollerClip.CHAIN_WON.wonRings())) {
            TollerSight.sound(toller, ModSounds.TOLLER_TOLL.get(), 6.0F, 0.75F);
            TollerSight.dustRing(toller);
            lands(toller, TollerClip.CHAIN_WON, time, 1.3F);
            CameraKick.shake(TollerSight.near(toller), 24);
        }
        if (passed(before, time, 46)) TollerSight.sound(toller, ModSounds.TOLLER_LAUGH.get(), 2.0F, 0.95F);
        if (passed(before, time, 60)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_LOST.get());
        if (passed(before, time, 84)) TollerSight.sound(toller, ModSounds.TOLLER_LAUGH.get(), 1.5F, 0.85F);
    }
}
