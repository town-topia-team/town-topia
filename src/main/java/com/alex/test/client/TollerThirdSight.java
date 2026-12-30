package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.client.cinema.CameraKick;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerChainBlows;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Act three's half of {@link TollerSight}: at the village's bell, quicker, and how he ends. The moments are those of tools/toller TollerThird. */
final class TollerThirdSight {

    private static final int FALLS = TollerChainBlows.falls(TollerAct.THREE);

    private TollerThirdSight() {}

    static void tick(Toller toller, TollerClip clip, double before, double time) {
        toller.show().heard.stuck = null;
        switch (clip) {
            case THIRD_IDLE -> {
                if (passed(before, time, 14)) chain(toller, 0.5F, 0.85F);
                if (passed(before, time, 27)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.4F, 0.9F);
            }
            case THIRD_WALK -> walk(toller, before, time);
            case THIRD_TOLL -> toll(toller, before, time);
            case THIRD_CLANG, THIRD_CLANG_PERFECT -> clang(toller, clip, before, time, clip == TollerClip.THIRD_CLANG_PERFECT);
            case THIRD_SWEEP -> sweep(toller, before, time);
            case THIRD_SLAM -> slam(toller, before, time);
            case THIRD_BOLT -> {
                if (passed(before, time, 2)) chain(toller, 1.0F, 0.9F);
                if (passed(before, time, 6)) TollerSight.sound(toller, ModSounds.TOLLER_HUM.get(), 1.4F, 1.15F);
                if (passed(before, time, FALLS)) TollerSight.sound(toller, ModSounds.TOLLER_TAP.get(), 1.8F, 1.0F);
            }
            case THIRD_SINK -> {
                if (passed(before, time, 10)) {
                    lands(toller, clip, time, 0.6F);
                    TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.5F, 1.2F);
                    CameraKick.shake(TollerSight.near(toller) * 0.35F, 22);
                }
                if (passed(before, time, 16)) chain(toller, 1.4F, 0.75F);
                if (time >= 10 && time <= 32) TollerSight.earth(toller, before, time, 6);
            }
            case THIRD_RISE -> rise(toller, before, time);
            case THIRD_KNEEL -> kneel(toller, before, time);
            case THIRD_KNELT -> {
                if (passed(before, time, 20)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.7F, 0.55F);
                if (passed(before, time, 66)) TollerSight.sound(toller, ModSounds.TOLLER_CREAK.get(), 0.6F, 0.6F);
            }
            case THIRD_SHATTER -> {
                if (passed(before, time, 0) && time < 8) TollerArrival.bursts(toller, time);
                shatter(toller, before, time);
            }
            case THIRD_WON -> won(toller, before, time);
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

    private static void lands(Toller toller, TollerClip clip, double time, float hard) {
        TollerSecondSight.lands(toller, clip, time, hard);
    }

    private static void walk(Toller toller, double before, double time) {
        float share = Math.min(1, toller.paceShare(1));
        if (passed(before, time, 0) || passed(before, time, 12)) {
            TollerSight.footstep(toller, (time < 8 ? 1 : 0.7F) * (0.4F + 0.5F * share), time < 8 ? 1.0F : 1.08F);
            if (share > 0.4F) TollerSight.dust(toller, TollerSight.foot(toller, time < 8 ? -0.2 : 0.2, 0.4), 4, 0.05);
        }
        if (share > 0.4F && (passed(before, time, 5) || passed(before, time, 17))) TollerSight.sound(toller, ModSounds.TOLLER_DRAG.get(), 0.8F, 0.9F);
    }

    /** Round over his head, the bell held open beside the village's, and then into it: two bells at once. */
    private static void toll(Toller toller, double before, double time) {
        if (passed(before, time, 5)) TollerSight.sound(toller, ModSounds.TOLLER_CALLING.get(), 0.7F, 1.4F);
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.1F, 0.8F);
        if (passed(before, time, 21)) chain(toller, 1.2F, 0.65F);
        if (passed(before, time, TollerAct.THREE.opens())) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 1.0F, 1.6F);
        if (passed(before, time, 38)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.4F, 0.9F);
        if (passed(before, time, TollerAct.THREE.rings())) strikesTheirs(toller, TollerClip.THIRD_TOLL, 4.0F, 1.0F, 0.5F);
        if (passed(before, time, 46)) chain(toller, 0.8F, 0.8F);
    }

    /** His bell on the village's: his deep one, and theirs over it, out of tune. */
    private static void strikesTheirs(Toller toller, TollerClip clip, float loud, float pitch, float shakes) {
        TollerSight.sound(toller, ModSounds.TOLLER_TOLL.get(), loud, pitch);
        TollerSight.sound(toller, SoundEvents.BELL_BLOCK, loud * 0.75F, 0.6F * pitch);
        TollerSight.sparks(toller, bell(toller, clip, clip == TollerClip.THIRD_WON ? clip.wonRings() : TollerAct.THREE.rings()), 14);
        TollerSight.dustRing(toller);
        CameraKick.shake(TollerSight.near(toller) * shakes, 14);
    }

    private static void clang(Toller toller, TollerClip clip, double before, double time, boolean perfect) {
        int down = perfect ? 17 : 22;
        if (passed(before, time, 0)) {
            TollerSight.sound(toller, (perfect ? ModSounds.TOLLER_CLANG_PERFECT : ModSounds.TOLLER_CLANG).get(), 3.0F, 0.9F);
            TollerSight.sparks(toller, bell(toller, clip, 0), perfect ? 46 : 26);
            float near = TollerSight.near(toller);
            CameraKick.shake(near * (perfect ? 1.0F : 0.65F), perfect ? 12 : 8);
            CameraKick.zoom(near * (perfect ? 0.13F : 0.08F), perfect ? 9 : 6);
        }
        if (passed(before, time, 4)) chain(toller, 1.8F, 0.85F);
        if (passed(before, time, 6)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.6F, perfect ? 0.75F : 0.9F);
        if (passed(before, time, 12)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.2F, 0.8F);
        if (passed(before, time, down)) {
            lands(toller, clip, time, perfect ? 1.2F : 0.9F);
            chain(toller, 1.6F, 0.7F);
            TollerSight.dust(toller, toller.position(), 12, 0.14);
        }
        if (perfect && passed(before, time, 47)) chain(toller, 1.2F, 0.75F);
    }

    private static void sweep(Toller toller, double before, double time) {
        if (passed(before, time, 2)) chain(toller, 1.6F, 0.65F);
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.4F, 1.0F);
        if (passed(before, time, FALLS - 1)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.0F, 0.65F);
        if (passed(before, time, FALLS + 4)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.6F, 0.8F);
        for (int at = FALLS; at <= FALLS + 10; at += 2) {
            if (passed(before, time, at)) TollerSight.dust(toller, bell(toller, TollerClip.THIRD_SWEEP, time).multiply(1, 0, 1).add(0, toller.getY(), 0), 5, 0.1);
        }
        if (passed(before, time, 35)) lands(toller, TollerClip.THIRD_SWEEP, time, 0.5F);
    }

    private static void slam(Toller toller, double before, double time) {
        if (passed(before, time, 2)) chain(toller, 1.4F, 0.75F);
        if (passed(before, time, 7)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.5F, 0.85F);
        if (passed(before, time, FALLS - 3)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 2.0F, 0.65F);
        if (passed(before, time, FALLS)) {
            lands(toller, TollerClip.THIRD_SLAM, FALLS, 1.7F);
            TollerSight.sparks(toller, bell(toller, TollerClip.THIRD_SLAM, FALLS), 12);
        }
        if (passed(before, time, 30)) chain(toller, 1.4F, 0.65F);
    }

    private static void rise(Toller toller, double before, double time) {
        if (passed(before, time, 1)) {
            TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.8F, 1.2F);
            TollerSight.dust(toller, toller.position(), 26, 0.24);
            CameraKick.shake(TollerSight.near(toller) * 0.5F, 26);
        }
        if (time >= 1 && time <= 29) TollerSight.earth(toller, before, time, 5);
        if (passed(before, time, 5)) TollerSight.sound(toller, ModSounds.TOLLER_EARTH.get(), 1.4F, 0.9F);
        if (passed(before, time, 21)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.2F, 0.85F);
        if (passed(before, time, 31)) lands(toller, TollerClip.THIRD_RISE, time, 1);
    }

    /** No music any more: only his chain, his knees and his breath. */
    private static void kneel(Toller toller, double before, double time) {
        if (passed(before, time, 0)) {
            TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 2.0F, 0.6F);
            CameraKick.shake(TollerSight.near(toller) * 0.4F, 10);
        }
        if (passed(before, time, 8)) chain(toller, 1.4F, 0.7F);
        if (passed(before, time, 24)) lands(toller, TollerClip.THIRD_KNEEL, time, 0.6F);
        if (passed(before, time, 28)) {
            TollerSight.sound(toller, ModSounds.TOLLER_STEP.get(), 1.8F, 0.6F);
            TollerSight.dust(toller, toller.position(), 18, 0.14);
            CameraKick.shake(TollerSight.near(toller) * 0.4F, 9);
        }
        if (passed(before, time, 40)) TollerSight.sound(toller, ModSounds.TOLLER_TAP.get(), 1.2F, 0.6F);
        if (passed(before, time, 55)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.9F, 0.5F);
    }

    /** The village's bell is in his: it hums, it cracks, it bursts, and the ground has him. */
    private static void shatter(Toller toller, double before, double time) {
        Vec3 bell = bell(toller, TollerClip.THIRD_SHATTER, Math.min(time, TollerClip.BURSTS - 1));
        if (passed(before, time, 2)) TollerSight.sound(toller, ModSounds.TOLLER_HUM.get(), 2.0F, 0.6F);
        for (int crack = 14; crack <= 42; crack += 14) if (passed(before, time, crack)) {
            TollerSight.sound(toller, ModSounds.TOLLER_CREAK.get(), 1.0F + crack / 40F, 0.7F + crack / 80F);
            TollerSight.sparks(toller, bell, 5 + crack / 4);
            CameraKick.shake(TollerSight.near(toller) * crack / 120F, 6);
        }
        if (passed(before, time, TollerClip.BURSTS)) {
            TollerSight.sound(toller, ModSounds.TOLLER_CLANG_PERFECT.get(), 4.0F, 0.6F);
            TollerSight.sound(toller, ModSounds.TOLLER_TEAR.get(), 2.5F, 0.8F);
            TollerSight.sound(toller, SoundEvents.ANVIL_DESTROY, 1.4F, 0.6F);
            TollerSight.sparks(toller, bell, 90);
            shards(toller, bell);
            TollerSight.dustRing(toller);
            float near = TollerSight.near(toller);
            CameraKick.shake(near, 18);
            CameraKick.zoom(near * 0.13F, 10);
        }
        if (passed(before, time, 62)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_WON.get());
        if (passed(before, time, 80)) TollerSight.sound(toller, ModSounds.TOLLER_BREATH.get(), 0.9F, 0.5F);
        if (passed(before, time, 89)) {
            TollerSight.sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.6F, 0.9F);
            CameraKick.shake(TollerSight.near(toller) * 0.35F, 24);
        }
        if (time >= 90 && time <= 113) TollerSight.earth(toller, before, time, 5);
        if (passed(before, time, 93)) TollerSight.sound(toller, ModSounds.TOLLER_GROAN.get(), 1.0F, 0.5F);
    }

    /** Pieces of a bell in every direction, some with the sick green on them. */
    private static void shards(Toller toller, Vec3 bell) {
        var random = toller.getRandom();
        BlockParticleOption gold = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BELL.defaultBlockState());
        BlockParticleOption green = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OXIDIZED_COPPER.defaultBlockState());
        for (int i = 0; i < 110; i++) {
            double turn = random.nextDouble() * Math.PI * 2, out = 0.15 + random.nextDouble() * 0.45;
            toller.level().addParticle(i % 3 == 0 ? green : gold, bell.x + Math.cos(turn) * 0.3, bell.y + random.nextDouble() * 0.6, bell.z + Math.sin(turn) * 0.3,
                    Math.cos(turn) * out, 0.15 + random.nextDouble() * 0.5, Math.sin(turn) * out);
        }
    }

    private static void won(Toller toller, double before, double time) {
        if (passed(before, time, TollerClip.THIRD_WON.wonRings() + 8) && time < TollerClip.THIRD_WON.wonRings() + 16) TollerArrival.leaves(toller, time - TollerClip.THIRD_WON.wonRings() - 8);
        if (passed(before, time, 6) || passed(before, time, 15) || passed(before, time, 25)) TollerSight.sound(toller, ModSounds.TOLLER_WHIRL.get(), 1.5F, 0.8F);
        if (passed(before, time, TollerClip.THIRD_WON.wonRings())) strikesTheirs(toller, TollerClip.THIRD_WON, 6.0F, 0.75F, 1);
        if (passed(before, time, 52)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_LOST.get());
        if (passed(before, time, 56)) TollerSight.sound(toller, ModSounds.TOLLER_LAUGH.get(), 2.0F, 0.9F);
    }
}
