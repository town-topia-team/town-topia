package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.client.cinema.CameraKick;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.network.TollerPayloads;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerBlows;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerShow;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Sounds, sparks, dust and shaking of the Toller, each at its moment of the clip this screen shows (not when the server
 * says so): what is heard is always what is seen, on every line.
 */
public final class TollerSight {

    /** Ears and shaking ground reach so far (blocks). */
    private static final double FAR = 28;

    private TollerSight() {}

    /** Once a tick for each Toller. */
    public static void tick(Toller toller) {
        TollerMarch.tick(toller);
        if (toller.bringsFog()) TollerFog.comesFrom(toller);
        HisDead.follow(toller);
        TollerShow show = toller.show();
        TollerShow.Heard heard = show.heard;
        double now = toller.tickCount;
        TollerShow.CutOff cut = show.takeCutOff(now);
        if (cut != null) {
            // The toll had gone on behind a CLANG that was none: what it did meanwhile is made up for.
            if (cut.toll().act().isChained()) TollerSecondSight.tick(toller, cut.toll(), cut.from(), cut.to());
            else if (cut.toll() == TollerClip.WAVE) wave(toller, cut.from(), cut.to());
            else if (cut.toll() != TollerClip.TOLL) TollerTollSight.tick(toller, cut.toll(), cut.from(), cut.to());
            else toll(toller, cut.from(), cut.to());
        }
        TollerClip is = show.clip();
        String clip = is.id();
        double time = show.clipTime(now), start = show.startedAt();
        // A CLANG shown on its own and then confirmed keeps its start, so it sounds once.
        if (!clip.equals(heard.clip) || start != heard.start) {
            boolean joined = time > 5;
            boolean sameClang = show.clip().isStruck() && start == heard.start;
            if (!sameClang) heard.time = joined ? time : -1;
            // The server's word on the last blow comes in after the CLANG was shown: the ending is still to be heard.
            else if (is.kin() == TollerClip.BEATEN) heard.time = Math.min(heard.time, 11);
            else if (is == TollerClip.TEAR) heard.time = Math.min(heard.time, 7);
            heard.clip = clip;
            heard.start = start;
        } else if (time < heard.time) heard.time = -1;                  // the idle clip begins again
        double before = heard.time;
        heard.time = time;
        switch (show.clip()) {
            case IDLE -> {
                if (passed(before, time, 34)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.35F, 0.85F);
            }
            case TOLL -> toll(toller, before, time);
            case WALK -> walk(toller, before, time);
            case SINK -> sink(toller, before, time);
            case RISE -> rise(toller, before, time);
            case CLIMB -> climb(toller, before, time);
            case BEATEN -> beaten(toller, before, time);
            case WON -> won(toller, before, time);
            case STRIKE -> strike(toller, before, time);
            case BOLT -> bolt(toller, before, time);
            case WAVE -> wave(toller, before, time);
            case HUSH, GRAVE -> TollerTollSight.tick(toller, is, before, time);
            case CLANG, CLANG_PERFECT -> clang(toller, before, time, show.clip() == TollerClip.CLANG_PERFECT);
            default -> TollerSecondSight.tick(toller, is, before, time);
        }
    }

    static boolean passed(double before, double now, double at) {
        return before < at && at <= now;
    }

    /** The right foot comes down on the beat with all his weight, the staff between the beats, the left foot is dragged after. */
    private static void walk(Toller toller, double before, double time) {
        float share = Math.min(1, toller.paceShare(1)), loud = 0.45F + 0.55F * share;
        if (passed(before, time, 0)) {
            footstep(toller, 0.9F * loud, 1.0F);
            if (share > 0.4F) dust(toller, foot(toller, -0.2, 0.35), 4, 0.04);
            CameraKick.shake(near(toller) * near(toller) * 0.1F * share, 4);
        }
        if (passed(before, time, 10) || passed(before, time, 30)) sound(toller, ModSounds.TOLLER_STAFF.get(), 0.8F * loud, time < 20 ? 1.0F : 0.94F);
        if (passed(before, time, 9) && share > 0.4F) {
            sound(toller, ModSounds.TOLLER_DRAG.get(), 0.6F, 1.0F);
            dust(toller, foot(toller, 0.2, -0.3), 3, 0.03);
        }
        if (passed(before, time, 20)) footstep(toller, 0.45F * loud, 1.12F);
        if (passed(before, time, 33)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.3F, 0.9F);
    }

    private static void sink(Toller toller, double before, double time) {
        if (passed(before, time, 12)) {
            sound(toller, ModSounds.TOLLER_STAFF.get(), 1.4F, 0.8F);
            sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.5F, 1.0F);
            CameraKick.shake(near(toller) * 0.35F, 40);
        }
        if (time >= 14 && time <= 54) earth(toller, before, time, 5);
    }

    private static void rise(Toller toller, double before, double time) {
        if (passed(before, time, 1)) {
            sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.5F, 1.05F);
            CameraKick.shake(near(toller) * 0.4F, 40);
        }
        if (time >= 2 && time <= 44) earth(toller, before, time, 4);
        if (passed(before, time, 17)) {
            sound(toller, ModSounds.TOLLER_STAFF.get(), 1.4F, 0.8F);
            sound(toller, ModSounds.TOLLER_STEP.get(), 1.0F, 0.8F);
        }
        if (passed(before, time, 26)) sound(toller, ModSounds.TOLLER_GROAN.get(), 0.9F, 0.9F);
        if (passed(before, time, 30)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.9F, 0.8F);
        if (passed(before, time, 45)) sound(toller, ModSounds.TOLLER_STEP.get(), 1.0F, 0.9F);
        // He shakes the earth off.
        if (time >= 47 && time <= 55) dust(toller, toller.position().add(0, 1.2, 0), 3, 0.09);
    }

/** Out of the ground: the ground heaves, a hand, the staff, the hood, then all of him. */
private static void climb(Toller toller, double before, double time) {
    TollerArrival.comes(toller, time);
    // One recording for all of it, six seconds as the clip: never faster or slower.
    if (passed(before, time, 0)) toller.level().playLocalSound(toller.getX(), toller.getY() + 1.4, toller.getZ(), ModSounds.TOLLER_CLIMB.get(), SoundSource.HOSTILE, 1.8F, 1, false);
    if (passed(before, time, 1)) {
        // Softer than the sound of his climb, which it lies under.
        sound(toller, ModSounds.TOLLER_RUMBLE.get(), 0.5F, 0.9F);
        CameraKick.shake(near(toller) * 0.3F, 40);
    }
    if (passed(before, time, 56)) sound(toller, ModSounds.TOLLER_RUMBLE.get(), 0.45F, 1.0F);
    Vec3 hand = foot(toller, 0.47, 0.8), staff = foot(toller, -0.45, 0.45);
    if (time >= 4 && time < 20) dust(toller, hand, 2, 0.05);
    if (passed(before, time, 20)) {
        sound(toller, ModSounds.TOLLER_EARTH.get(), 1.8F, 0.75F);
        sound(toller, ModSounds.TOLLER_STEP.get(), 1.2F, 0.7F);
        dust(toller, hand, 26, 0.2);
        CameraKick.shake(near(toller) * 0.45F, 10);
    }
    if (passed(before, time, 34)) {
        sound(toller, ModSounds.TOLLER_STEP.get(), 1.3F, 0.95F);
        dust(toller, hand, 12, 0.12);
    }
    if (passed(before, time, 44)) {
        sound(toller, ModSounds.TOLLER_EARTH.get(), 1.8F, 0.85F);
        dust(toller, staff, 22, 0.2);
    }
    if (passed(before, time, 49)) {
        sound(toller, ModSounds.TOLLER_STAFF.get(), 1.6F, 0.75F);
        sound(toller, ModSounds.TOLLER_KNOCK.get(), 1.0F, 0.6F);
        CameraKick.shake(near(toller) * 0.4F, 10);
    }
    if (time >= 54 && time <= 100) earth(toller, before, time, 5);
    if (passed(before, time, 76)) sound(toller, ModSounds.TOLLER_GROAN.get(), 1.3F, 0.8F);
    if (passed(before, time, 82)) sound(toller, ModSounds.TOLLER_CREAK.get(), 1.0F, 0.8F);
    if (passed(before, time, 97)) sound(toller, ModSounds.TOLLER_STEP.get(), 1.0F, 0.9F);
    if (passed(before, time, 106)) sound(toller, ModSounds.TOLLER_STEP.get(), 1.2F, 0.8F);
    // He shakes the earth off, then he looks up.
    if (time >= 101 && time <= 113) dust(toller, toller.position().add(0, 1.3, 0), 4, 0.1);
    if (passed(before, time, 114)) sound(toller, ModSounds.TOLLER_BREATH.get(), 0.9F, 0.8F);
}

/** The ground works round him: lumps fly every tick, and it is heard every {@code every} ticks. */
    static void earth(Toller toller, double before, double time, int every) {
        earth(toller, toller.position(), before, time, every);
    }

    static void earth(Toller toller, Vec3 at, double before, double time, int every) {
        dust(toller, at, 5, 0.1);
        if ((int) (before / every) != (int) (time / every)) sound(toller, ModSounds.TOLLER_EARTH.get(), 0.9F, 1.0F);
    }

    /** A spot beside and ahead of him (blocks; to his left is above 0). */
    static Vec3 foot(Toller toller, double left, double ahead) {
        Vec3 way = Vec3.directionFromRotation(0, toller.getYRot());
        return toller.position().add(way.x * ahead + way.z * left, 0, way.z * ahead - way.x * left);
    }

    private static void toll(Toller toller, double before, double time) {
        if (passed(before, time, 4)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.7F, 1.0F);
        // The thin high note: this one calls somebody.
        if (passed(before, time, 9)) sound(toller, ModSounds.TOLLER_CALLING.get(), 0.7F, 1.2F);
        if (passed(before, time, 23)) sound(toller, ModSounds.TOLLER_CREAK.get(), 1.0F, 0.8F);
        // The breath is drawn all through the opening: it ends when the opening does (half as fast at the first toll).
        if (passed(before, time, 40)) sound(toller, ModSounds.TOLLER_BREATH.get(), 1.0F, toller.show().isFirst() ? 0.5F : 1.0F);
        if (passed(before, time, 65)) {
            sound(toller, ModSounds.TOLLER_TOLL.get(), 4.0F, 1.0F);
            dustRing(toller);
            CameraKick.shake(near(toller) * 0.5F, 14);
        }
    }

    /** The staff on the ground and a deep note: this one goes through the ground. */
    private static void wave(Toller toller, double before, double time) {
        if (passed(before, time, 10)) {
            sound(toller, ModSounds.TOLLER_GROUND_NOTE.get(), 2.0F, 1.0F);
            dust(toller, foot(toller, -0.55, 0.65), 16, 0.14);
            CameraKick.shake(near(toller) * 0.4F, 9);
        }
        if (passed(before, time, 23)) sound(toller, ModSounds.TOLLER_CREAK.get(), 1.0F, 0.7F);
        if (passed(before, time, 40)) sound(toller, ModSounds.TOLLER_BREATH.get(), 1.0F, toller.show().isFirst() ? 0.5F : 1.0F);
        if (passed(before, time, 65)) {
            sound(toller, ModSounds.TOLLER_WAVE.get(), 4.0F, 1.0F);
            dust(toller, foot(toller, -0.35, 0.75), 24, 0.2);
            CameraKick.shake(near(toller) * 0.9F, 18);
            TollerWaveSight.begin(toller, (int) (TollerClip.WAVE.after(time) - TollerClip.WAVE.after(65)));
        }
    }

    private static void clang(Toller toller, double before, double time, boolean perfect) {
        if (passed(before, time, 0)) {
            sound(toller, (perfect ? ModSounds.TOLLER_CLANG_PERFECT : ModSounds.TOLLER_CLANG).get(), 3.0F, 1.0F);
            sparks(toller, perfect ? 46 : 26);
            float near = near(toller);
            CameraKick.shake(near * (perfect ? 1.0F : 0.65F), perfect ? 12 : 8);
            CameraKick.zoom(near * (perfect ? 0.13F : 0.08F), perfect ? 9 : 6);
        }
        if (passed(before, time, 7)) sound(toller, ModSounds.TOLLER_GROAN.get(), 1.4F, perfect ? 0.85F : 1.0F);
        if (passed(before, time, 9) || !perfect && passed(before, time, 17)) dust(toller, toller.position(), 10, 0.12);
        if (perfect && passed(before, time, 22)) {
            // Down on one knee, and the bell on the ground.
            sound(toller, ModSounds.TOLLER_KNOCK.get(), 1.6F, 0.7F);
            dust(toller, toller.bellAt(toller.show().clip().id(), time).multiply(1, 0, 1).add(0, toller.getY(), 0), 14, 0.14);
            dust(toller, toller.position(), 14, 0.16);
            CameraKick.shake(near(toller) * 0.4F, 8);
        }
        if (perfect && passed(before, time, 72) || !perfect && passed(before, time, 34)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.8F, 0.75F);
    }

    /** The last crack: his bell dies away, he goes down on one knee, looks up, and the ground takes him. */
    private static void beaten(Toller toller, double before, double time) {
        if (passed(before, time, 0)) {
            sound(toller, ModSounds.TOLLER_CLANG_PERFECT.get(), 3.5F, 0.85F);
            sparks(toller, 46);
            float near = near(toller);
            CameraKick.shake(near, 14);
            CameraKick.zoom(near * 0.13F, 10);
        }
        if (passed(before, time, 7)) sound(toller, ModSounds.TOLLER_GROAN.get(), 1.6F, 0.8F);
        if (passed(before, time, 12)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_WON.get());
        if (passed(before, time, 21)) {
            sound(toller, ModSounds.TOLLER_STEP.get(), 1.6F, 0.7F);
            sound(toller, ModSounds.TOLLER_STAFF.get(), 1.6F, 0.7F);
            dust(toller, toller.position(), 24, 0.16);
            CameraKick.shake(near(toller) * 0.45F, 9);
        }
        if (passed(before, time, 32)) sound(toller, ModSounds.TOLLER_CREAK.get(), 0.9F, 0.65F);
        // The breath goes out of him as he looks up.
        if (passed(before, time, 46)) sound(toller, ModSounds.TOLLER_BREATH.get(), 0.9F, 0.65F);
        if (passed(before, time, 64)) {
            sound(toller, ModSounds.TOLLER_RUMBLE.get(), 1.6F, 0.9F);
            CameraKick.shake(near(toller) * 0.35F, 34);
        }
        // He goes in ahead of his feet, over the staff.
        if (time >= 66 && time <= 94) earth(toller, foot(toller, -0.1, 0.45), before, time, 5);
        if (passed(before, time, 72)) sound(toller, ModSounds.TOLLER_GROAN.get(), 1.0F, 0.65F);
        if (passed(before, time, 92)) sound(toller, ModSounds.TOLLER_KNOCK.get(), 1.0F, 0.55F);
    }

    /** The staff goes up in both hands and down on the ground; everybody hears that toll. Then he laughs. */
    private static void won(Toller toller, double before, double time) {
        if (passed(before, time, TollerClip.WON.wonRings() + 8) && time < TollerClip.WON.wonRings() + 16) TollerArrival.leaves(toller, time - TollerClip.WON.wonRings() - 8);
        if (passed(before, time, 8)) sound(toller, ModSounds.TOLLER_CREAK.get(), 1.0F, 0.8F);
        if (passed(before, time, 24)) sound(toller, ModSounds.TOLLER_BREATH.get(), 1.2F, 0.75F);
        if (passed(before, time, TollerClip.WON.wonRings())) {
            sound(toller, ModSounds.TOLLER_TOLL.get(), 6.0F, 0.8F);
            sound(toller, ModSounds.TOLLER_STAFF.get(), 2.0F, 0.6F);
            dustRing(toller);
            dust(toller, foot(toller, -0.4, 0.75), 20, 0.18);
            CameraKick.shake(near(toller), 22);
        }
        if (passed(before, time, 54)) sound(toller, ModSounds.TOLLER_LAUGH.get(), 2.0F, 1.0F);
        // On his next beat: three strokes, and the last lies there when he is gone.
        if (passed(before, time, 60)) TollerMarch.end(toller, ModSounds.TOLLER_ENDING_LOST.get());
        // Still laughing as he goes down.
        if (passed(before, time, 96)) sound(toller, ModSounds.TOLLER_LAUGH.get(), 1.5F, 0.85F);
    }

    /** A rising creak while the staff goes back, then it comes through and the bell with it. */
    private static void strike(Toller toller, double before, double time) {
        if (passed(before, time, 1)) sound(toller, ModSounds.TOLLER_WINDUP.get(), 1.3F, 1.0F);
        if (passed(before, time, TollerBlows.FALLS - 2)) sound(toller, ModSounds.TOLLER_SHOVE.get(), 1.4F, 0.85F);
        if (passed(before, time, TollerBlows.FALLS)) {
            dust(toller, foot(toller, 0, 1.3), 10, 0.14);
            CameraKick.shake(near(toller) * near(toller) * 0.35F, 6);
        }
        if (passed(before, time, 27)) sound(toller, ModSounds.TOLLER_KNOCK.get(), 0.6F, 1.1F);
        if (passed(before, time, 36)) sound(toller, ModSounds.TOLLER_STAFF.get(), 0.7F, 1.0F);
    }

    /** The bell begins to hum by itself, louder and louder, until his finger sends it off. */
    private static void bolt(Toller toller, double before, double time) {
        if (passed(before, time, 2)) sound(toller, ModSounds.TOLLER_HUM.get(), 1.4F, 1.0F);
        if (passed(before, time, TollerBlows.FALLS)) sound(toller, ModSounds.TOLLER_TAP.get(), 1.8F, 1.0F);
    }

    /** What this player's own blow did, at once. A CLANG needs nothing here: its clip has begun. */
    static void ownBlow(Toller toller, TollerShow.Blow blow) {
        switch (blow) {
            case KNOCK -> {
                knock(toller);
                TollerEars.struck(Minecraft.getInstance().player.getId());
            }
            case SHOVE -> shoved(toller, true);
            default -> {}
        }
    }

    /** What the server says somebody's blow did. */
    public static void hear(TollerPayloads.Act act) {
        TollerLine.in(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || act.teller() == mc.player.getId()) return;
            if (!(mc.level.getEntity(act.toller()) instanceof Toller toller)) return;
            if (act.act() == TollerPayloads.Act.NOT_SO) {
                toller.notSo();
                shoved(toller, true);
            } else if (act.act() == TollerPayloads.Act.TAKEN_BACK) {
                toller.takenBack();
            } else if (act.act() == TollerPayloads.Act.SHOVE) {
                toller.shoveSeen();
                shoved(toller, false);
            } else {
                knock(toller);
                TollerEars.struck(act.teller());
            }
        });
    }

    private static void knock(Toller toller) {
        sound(toller, ModSounds.TOLLER_KNOCK.get(), 0.9F, 1.0F);
    }

    private static void shoved(Toller toller, boolean own) {
        sound(toller, ModSounds.TOLLER_SHOVE.get(), 1.3F, 1.0F);
        if (own) CameraKick.shake(0.55F, 7);
    }

    // -------------------------------------------------------------------------

    static void sound(Toller toller, SoundEvent sound, float volume, float pitch) {
        float off = 1 + (toller.getRandom().nextFloat() - 0.5F) * 0.04F;
        toller.level().playLocalSound(toller.getX(), toller.getY() + 1.4, toller.getZ(), sound, SoundSource.HOSTILE, volume, pitch * off, false);
    }

    /** A step of his walk. There is one recording: each time a little higher or lower, a little louder or softer. */
    static void footstep(Toller toller, float volume, float pitch) {
        RandomSource random = toller.getRandom();
        sound(toller, ModSounds.TOLLER_FOOTSTEP.get(), volume * (0.92F + 0.16F * random.nextFloat()), pitch * (0.95F + 0.1F * random.nextFloat()));
    }

    /** He is about to come up, and this player is to see it from wherever they are. */
    public static void isFilmed(int toller) {
        TollerArrival.isFilmed(toller);
    }

    /** 1 beside him, 0 from {@link #FAR} on. */
    static float near(Toller toller) {
        return (float) Mth.clamp((1 - away(toller) / FAR) * 1.15, 0, 1);
    }

    /** How far he is from this player (blocks); through the camera of a shot one is as near as that. */
    static double away(Toller toller) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return Double.MAX_VALUE;
        return (CameraShot.isOn() && mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player).distanceTo(toller);
    }

    private static void sparks(Toller toller, int count) {
        sparks(toller, toller.bellAt(TollerClip.TOLL.id(), 48), count);
    }

    static void sparks(Toller toller, Vec3 at, int count) {
        Level level = toller.level();
        RandomSource random = toller.getRandom();
        ParticleOptions bits = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BELL.defaultBlockState());
        for (int i = 0; i < count; i++) {
            Vec3 way = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.8 + 0.35, random.nextGaussian()).normalize();
            Vec3 from = at.add(way.scale(0.3));
            double speed = 0.5 + random.nextDouble() * 0.9;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, from.x, from.y, from.z, way.x * speed * 4, way.y * speed * 4, way.z * speed * 4);
            if (i % 2 == 0) level.addParticle(ParticleTypes.CRIT, from.x, from.y, from.z, way.x * speed, way.y * speed, way.z * speed);
            if (i % 3 == 0) level.addParticle(bits, from.x, from.y, from.z, way.x * 0.2, 0.15 + random.nextDouble() * 0.15, way.z * 0.2);
        }
    }

    /** What lies under his feet flies up; nothing over a hole or water. */
    static void dust(Toller toller, Vec3 at, int count, double speed) {
        // The fallen bell may lie higher or lower than he stands.
        double floor = toller.fallsAt() != null ? at.y : toller.getY();
        ParticleOptions bits = ground(toller.level(), new Vec3(at.x, floor, at.z));
        if (bits == null) return;
        double up = Math.max(floor, at.y) + 0.1;
        RandomSource random = toller.getRandom();
        for (int i = 0; i < count; i++) {
            toller.level().addParticle(bits, at.x + (random.nextDouble() - 0.5) * 0.7, up, at.z + (random.nextDouble() - 0.5) * 0.7,
                    random.nextGaussian() * speed, 0.1 + random.nextDouble() * speed, random.nextGaussian() * speed);
        }
    }

    /** The ring runs out from him over the ground. */
    static void dustRing(Toller toller) {
        Level level = toller.level();
        for (int i = 0; i < 40; i++) {
            double turn = Math.PI * 2 * i / 40, x = Math.cos(turn), z = Math.sin(turn);
            Vec3 at = toller.position().add(x * 1.1, 0, z * 1.1);
            ParticleOptions bits = ground(level, at);
            if (bits == null) continue;
            level.addParticle(bits, at.x, at.y + 0.1, at.z, x * 0.3, 0.12, z * 0.3);
            if (i % 2 == 0) level.addParticle(ParticleTypes.POOF, at.x, at.y + 0.15, at.z, x * 0.22, 0.01, z * 0.22);
        }
    }

    private static ParticleOptions ground(Level level, Vec3 at) {
        BlockState under = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        return under.isAir() || under.getRenderShape() == RenderShape.INVISIBLE || !under.getFluidState().isEmpty() ? null
                : new BlockParticleOption(ParticleTypes.BLOCK, under);
    }
}
