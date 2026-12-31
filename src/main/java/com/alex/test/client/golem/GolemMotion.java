package com.alex.test.client.golem;

import com.alex.test.client.golem.GolemGait.Part;
import com.alex.test.client.golem.GolemGait.Pose;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.IronGolem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * What one golem on this screen is doing: how far it is in its stride, which move it is in and which it is coming out
 * of. Works from what every client already knows of a vanilla golem (where it is, that it hits, holds a flower, is hurt
 * or dies); moves the server asks for come in through {@link #play}. Render thread only.
 */
final class GolemMotion {

    /** Moves it does on its own while it stands about; every one comes up once before any comes again. */
    static final List<String> IDLES = List.of("idle_look", "idle_shift", "idle_stretch", "idle_dust", "idle_hand", "idle_bird");
    private static final int IDLE_WAIT_MIN = 80, IDLE_WAIT_MORE = 140;
    /** Below this share of its health it limps. */
    private static final float LIMPS_BELOW = 0.4F;

    private static final Map<IronGolem, GolemMotion> ALL = new com.google.common.collect.MapMaker().weakKeys().makeMap();

    /** A move under way. Times are in ticks of the golem's own age. */
    private static final class Playing {
        final GolemClip clip;
        final double began;
        final boolean own;                  // an idle: given up as soon as the golem has something to do
        double released = -1;
        double endedAt = -1;
        double makesWay;                    // ticks it stays under the move that took over, until that one is fully in
        @Nullable com.alex.test.network.GolemStatePayload.Door door;          // a walk through a door: where it began

        Playing(GolemClip clip, double began, boolean own) {
            this.clip = clip;
            this.began = began;
            this.own = own;
        }

        /** Whether this is the move the server calls so, done with somebody on its shoulder or not. */
        boolean is(String name) {
            return clip.name().equals(name) || clip.name().equals(name + CARRYING);
        }

        double elapsed(double now) {
            return (now - began) / 20.0 * (door == null ? 1 : door.pace());
        }

        double releasedSeconds() {
            return released < 0 ? -1 : (released - began) / 20.0;
        }

        /** Eased in over 4 ticks, out over 5. */
        double weight(double now) {
            double in = Mth.clamp((now - began) / 4.0, 0, 1);
            double out = endedAt < 0 ? 1 : 1 - Mth.clamp((now - endedAt - makesWay) / 5.0, 0, 1);
            double w = Math.min(in, out);
            return w * w * (3 - 2 * w);
        }
    }

    private final Pose pose = new Pose();
    private final RandomSource random;
    private final List<String> shuffled = new ArrayList<>();
    private final List<Playing> playing = new ArrayList<>();
    private int lastTick = Integer.MIN_VALUE;
    private double phase, phaseBefore, speed, speedBefore, weight, weightBefore, limp, limpBefore;
    private float lastYaw;
    private int idleAt;
    private int attackBefore, flowerBefore, hurtBefore;
    private boolean dying;

    private GolemMotion(IronGolem golem) {
        random = RandomSource.create(golem.getUUID().getLeastSignificantBits());
        phase = phaseBefore = random.nextDouble();
        idleAt = golem.tickCount + 40 + random.nextInt(IDLE_WAIT_MORE);
        lastYaw = golem.yBodyRot;
    }

    static GolemMotion of(IronGolem golem) {
        return ALL.computeIfAbsent(golem, GolemMotion::new);
    }

    /** Starts a move by name; {@code late} ticks of it are already past. Unknown moves are skipped. */
    void play(IronGolem golem, String name, double late) {
        String carrying = name + CARRYING;
        start(golem.isVehicle() && GolemClips.get(carrying) != null ? carrying : name, golem.tickCount - late, false);
    }

    /** The server's word on the move it is in: the same one goes on, a new one starts where it is by now, none ends it. */
    void follow(IronGolem golem, @Nullable com.alex.test.network.GolemStatePayload before, com.alex.test.network.GolemStatePayload state) {
        String was = before == null ? "" : before.clip();
        // The same nod asked for a second time is a new one once the first has played out.
        boolean again = was.equals(state.clip()) && before != null && state.elapsed() >= before.elapsed()
                && playing.stream().anyMatch(p -> p.is(was) && p.endedAt < 0);
        if (state.clip().isEmpty()) {
            for (Playing p : playing) if (!was.isEmpty() && p.is(was) && p.endedAt < 0) p.endedAt = golem.tickCount;
        } else {
            if (!again) {
                play(golem, state.clip(), state.elapsed());
                Playing now = current();
                if (now != null && now.is(state.clip())) now.door = state.door();
            }
            if (state.released() >= 0)
                for (Playing p : playing) if (p.is(state.clip()) && p.released < 0) p.released = golem.tickCount - state.released();
        }
    }

    /** Lets a held move play out. */
    void release(IronGolem golem, String name) {
        for (Playing p : playing) if (p.is(name) && p.released < 0) p.released = golem.tickCount;
    }

    /** How it does a move with somebody on its shoulder: the plain slam sends its arm up through them. Same length, same hit. */
    private static final String CARRYING = "_carrying";

    private void start(String name, double at, boolean own) {
        GolemClip clip = GolemClips.get(name);
        if (clip == null) return;
        for (Playing p : playing) if (p.endedAt < 0) {
            p.endedAt = Math.max(at, p.began);
            p.makesWay = 4;
        }
        playing.add(new Playing(clip, at, own));
    }

    @Nullable
    private Playing current() {
        for (int i = playing.size() - 1; i >= 0; i--) if (playing.get(i).endedAt < 0) return playing.get(i);
        return null;
    }

    /** It hits, throws, slams or is asked to do something: no idle of its own, no plain walk. */
    boolean isAtWork() {
        Playing now = current();
        return now != null && !now.own;
    }

    /** How many ticks it is into this move, or -1 when it is not in it. */
    double ticksInto(String name, double now) {
        for (Playing p : playing) if (p.endedAt < 0 && p.is(name)) return Math.max(0, now - p.began);
        return -1;
    }

    /** Blocks a second its feet go. */
    double pace() {
        return speed;
    }

    /** Catches up with the golem, once per game tick. */
    void tick(IronGolem golem) {
        int now = golem.tickCount;
        if (now == lastTick) return;
        boolean fresh = lastTick == Integer.MIN_VALUE || now - lastTick > 10 || now < lastTick;
        int steps = fresh ? 1 : now - lastTick;
        lastTick = now;
        phaseBefore = phase;
        speedBefore = speed;
        weightBefore = weight;
        limpBefore = limp;

        double dx = golem.getX() - golem.xo, dz = golem.getZ() - golem.zo;
        double moved = golem.isPassenger() || !golem.onGround() ? 0 : Math.sqrt(dx * dx + dz * dz);
        if (moved > 1 || isInDoor()) moved = 0;                                   // put somewhere else, or walked by the move itself
        moved /= golem.getScale();                                                // a Colossus takes the same steps, only bigger ones
        // Turning on the spot is walked too: small steps, as wide as its feet are apart.
        double turned = Math.abs(Mth.wrapDegrees(golem.yBodyRot - lastYaw)) * Mth.DEG_TO_RAD * 0.30;
        lastYaw = golem.yBodyRot;
        double way = Math.max(moved, Math.min(turned, 0.09));
        speed += (way * 20 - speed) * (way * 20 > speed ? 0.45 : 0.3);
        weight = Mth.clamp(weight + (way > 0.012 ? 0.25 : -0.2), 0, 1);
        double hurt = golem.getHealth() < golem.getMaxHealth() * LIMPS_BELOW ? 1 : 0;
        limp += Mth.clamp(hurt - limp, -0.05, 0.05);
        phase += way * steps / GolemGait.strideBlocks(speed);
        if (fresh) {
            phaseBefore = phase;
            speedBefore = speed;
            weightBefore = weight = way > 0.012 ? 1 : 0;
            limpBefore = limp = hurt;
        }

        signals(golem, now, fresh);
        // A walk through a door ends when the server says so: on a slow server the golem is not through yet, and would be drawn sliding back.
        for (Playing p : playing) if (p.endedAt < 0 && p.door == null && p.clip.over(p.elapsed(now + 5), p.releasedSeconds()) && !dying) p.endedAt = now;
        playing.removeIf(p -> p.endedAt >= 0 && now - p.endedAt - p.makesWay > 6);
        idles(golem, now);
    }

    private void signals(IronGolem golem, int now, boolean fresh) {
        int attack = golem.getAttackAnimationTick(), flower = golem.getOfferFlowerTick(), hurt = golem.hurtTime;
        if (golem.deathTime > 0) {
            if (!dying) {
                dying = true;
                start("crumble", now - golem.deathTime, false);
            }
            return;
        }
        if (!fresh) {
            if (attack > attackBefore) play(golem, "swing", golem.tickCount - now);
            else if (hurt > hurtBefore && current() == null) start(random.nextBoolean() ? "hurt_left" : "hurt_right", now, true);
        }
        if (flower > 0 && flowerBefore == 0) start("flower_offer", now, false);
        else if (flower == 0 && flowerBefore > 0) release(golem, "flower_offer");
        attackBefore = attack;
        flowerBefore = flower;
        hurtBefore = hurt;
    }

    private void idles(IronGolem golem, int now) {
        Playing current = current();
        if (weight > 0.05 || golem.hurtTime > 0) {
            if (current != null && current.own && current.clip.legs()) current.endedAt = now;
            idleAt = now + IDLE_WAIT_MIN / 2 + random.nextInt(IDLE_WAIT_MORE);
            return;
        }
        if (current != null || now < idleAt || golem.isPassenger()) return;
        if (shuffled.isEmpty()) {
            shuffled.addAll(IDLES);
            for (int i = shuffled.size() - 1; i > 0; i--) Collections.swap(shuffled, i, random.nextInt(i + 1));
        }
        String next = shuffled.remove(shuffled.size() - 1);
        if (next.equals("idle_stretch") && golem.isVehicle()) {          // both arms go straight up, through the one on its shoulder
            idleAt = now + 20;
            return;
        }
        start(next, now, true);
        GolemClip clip = GolemClips.get(next);
        idleAt = now + (clip == null ? 0 : (int) (clip.length() * 20)) + IDLE_WAIT_MIN + random.nextInt(IDLE_WAIT_MORE);
    }

    /** The pose for this frame. {@code headYaw} and {@code headPitch}: degrees as GeckoLib gives them (left and up positive). */
    Pose pose(IronGolem golem, float partial, float headYaw, float headPitch) {
        tick(golem);
        double now = golem.tickCount + partial;
        double w = Mth.lerp(partial, weightBefore, weight);
        w = w * w * (3 - 2 * w);
        GolemGait.walk(pose, GolemGait.frac(Mth.lerp(partial, phaseBefore, phase)), Mth.lerp(partial, speedBefore, speed), w,
                Mth.lerp(partial, limpBefore, limp), crouch(now));
        breathe(now, 1 - w);
        double look = 1;
        for (Playing p : playing) {
            double layer = p.weight(now) * (p.own && p.clip.legs() ? 1 - w : 1);
            p.clip.lay(pose, p.elapsed(now), p.releasedSeconds(), layer);
            if (p.door != null) standOnTheGround(golem, p.door, partial, layer);
            look += (p.clip.look() - look) * layer;
        }
        double[] head = pose.turn[Part.HEAD.ordinal()];
        head[0] += Mth.clamp(headPitch, -35, 30) * Mth.DEG_TO_RAD * look;
        // Head and body are counted apart, so there can be a full circle between them (always in a window).
        head[1] += Mth.clamp(Mth.wrapDegrees(headYaw), -60, 60) * Mth.DEG_TO_RAD * look;
        return pose;
    }

    /** How far the bell on its hip swings aside now, radians: thrown by its own move, and still ringing out after it. */
    float bellSwing(double now) {
        double swing = 0;
        for (Playing p : playing) {
            if (!p.clip.name().equals("ring")) continue;
            double t = p.elapsed(now);
            swing += 0.7 * Math.sin((t - 0.3) / 0.6 * 2 * Math.PI) * Mth.clamp((t - 0.1) / 0.3, 0, 1) * Mth.clamp((2.4 - t) / 0.7, 0, 1);
        }
        return (float) swing;
    }

    private boolean isInDoor() {
        for (Playing p : playing) if (p.door != null) return true;
        return false;
    }

    /**
     * A walk through a door is keyed from the spot where it began, the way included. The golem itself is moved along as
     * well, so as much as it has come is taken off again: feet and hands stay where they stand, however late its place
     * arrives here.
     */
    private void standOnTheGround(IronGolem golem, com.alex.test.network.GolemStatePayload.Door door, float partial, double layer) {
        double dx = Mth.lerp(partial, golem.xOld, golem.getX()) - door.x(), dz = Mth.lerp(partial, golem.zOld, golem.getZ()) - door.z();
        double yaw = door.yaw() * Mth.DEG_TO_RAD, aheadX = -Math.sin(yaw), aheadZ = Math.cos(yaw);
        double[] hips = pose.shift[Part.HIPS.ordinal()];
        hips[0] -= (dx * -aheadZ + dz * aheadX) * 16 * layer;
        hips[2] += (dx * aheadX + dz * aheadZ) * 16 * layer;
    }

    /** How low a move that leaves the legs to the walk wants the hips, in pixels. */
    private double crouch(double now) {
        double low = 0;
        for (Playing p : playing) if (!p.clip.legs()) low = Math.max(low, p.clip.crouch(p.clip.time(p.elapsed(now), p.releasedSeconds())) * p.weight(now));
        return low;
    }

    /** Standing still is not frozen: iron settles and rises, slowly. */
    private void breathe(double now, double w) {
        if (w <= 0) return;
        double a = Math.sin(now * 0.075), b = Math.sin(now * 0.075 - 0.7);
        pose.shift[Part.BODY.ordinal()][1] += 0.16 * a * w;
        pose.turn[Part.BODY.ordinal()][0] += -0.008 * a * w;
        pose.turn[Part.HEAD.ordinal()][0] += 0.010 * b * w;
        for (int side = -1; side <= 1; side += 2) {
            Part arm = side > 0 ? Part.RIGHT_ARM : Part.LEFT_ARM, forearm = side > 0 ? Part.RIGHT_FOREARM : Part.LEFT_FOREARM;
            pose.turn[arm.ordinal()][2] += side * (0.02 + 0.012 * b) * w;
            pose.turn[forearm.ordinal()][0] += (0.06 + 0.015 * b) * w;
        }
    }

    /** Whether what it has in its arms is somebody, and no trunk. */
    boolean bears() {
        for (Playing p : playing) if (p.clip.load() != null && p.clip.name().startsWith("rescue")) return true;
        return false;
    }

    /** The trunk or the body it handles now: three turns and its middle, in the space of its chest; null for none. */
    @Nullable
    double[] load(double now) {
        for (Playing p : playing) {
            if (p.clip.load() == null || p.endedAt >= 0 && now > p.endedAt) continue;
            double t = p.clip.time(p.elapsed(now), p.releasedSeconds());
            double[] lies = new double[6];
            for (int axis = 0; axis < 3; axis++) {
                lies[axis] = p.clip.load().turns().at(t, axis);
                lies[3 + axis] = p.clip.load().shifts().at(t, axis);
            }
            return lies;
        }
        return null;
    }

    /** Whether a flower is in its hand: every flower move says from when to when. */
    boolean showsFlower(IronGolem golem, double now) {
        com.alex.test.network.GolemStatePayload told = GolemStates.of(golem);
        if (told != null && told.clip().startsWith("flower") && told.flower().isEmpty()) return false;       // it has been taken
        for (Playing p : playing) {
            double[] shown = p.clip.flower();
            if (shown == null || p.endedAt >= 0 && now > p.endedAt + 3) continue;
            double t = p.clip.time(p.elapsed(now), p.releasedSeconds());
            if (t >= shown[0] && t <= shown[1]) return true;
        }
        return false;
    }
}
