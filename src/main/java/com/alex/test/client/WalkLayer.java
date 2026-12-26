package com.alex.test.client;

import com.alex.test.animation.Glance;
import com.alex.test.animation.WalkBody;
import com.alex.test.animation.WalkStyle;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;

import javax.annotation.Nullable;
import java.util.function.Function;

import static com.alex.test.animation.WalkBody.*;

/**
 * Client: the small things over a villager's walk (sums: {@link WalkBody}), and where it looks on its way. Only near the
 * camera, only while its body is its own; the head goes through {@link TalkGaze}. Nothing here moves the villager.
 */
public final class WalkLayer {

    /** Blocks from the camera: nobody sees these further off. */
    private static final double SEEN = 40, LOOKS = 28;
    /** Somebody passed closer than this makes it turn a shoulder; looked for every so many ticks. */
    private static final double CLOSE = 1.6;
    private static final int CLOSE_EVERY = 3;
    /** A look on the way: at somebody within so many blocks, or at a wall, a tree, a stall. */
    private static final double PASSER = 8, PLACE = 11;
    private static final float ASIDE = 70f, KEEPS = 80f;

    private static final WalkBody.Seen SEES = new WalkBody.Seen();

    private WalkLayer() {}

    /** Every tick of every villager, before its head. */
    public static void tick(NpcEntity npc) {
        WalkBody pose = npc.walkBody();
        double far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(npc.position());
        double fell = npc.takeLanding();
        if (far > SEEN * SEEN) {
            if (!pose.still()) pose.clear();
            npc.glance().point = null;
            return;
        }
        WalkBody.Seen s = SEES;
        s.free = npc.bodyIsItsOwn();
        s.walks = npc.walksNow();
        if (!s.free && pose.still()) {
            npc.glance().point = null;
            return;
        }
        s.arms = !npc.liesOverWalk() && !npc.isSad();
        s.pace = (float) (npc.clientGroundSpeed() / com.alex.test.animation.RunPace.WALK_PACE);
        s.rise = npc.climbsNow();
        s.turned = Mth.wrapDegrees(npc.yBodyRot - npc.yBodyRotO);
        s.landed = (float) fell;
        s.middle = npc.walkArms();
        s.tool = !npc.getMainHandItem().isEmpty();
        s.happy = npc.walksHappy();
        s.tipsy = npc.walksTipsy();
        s.weary = npc.isWeary() && !npc.isSad(); // the sad walk droops by itself
        s.tires = !npc.isSad() && npc.walkStyle() != WalkStyle.MARCH && npc.getProfession() != Profession.CHILD;
        s.dayTime = (int) (npc.level().getDayTime() % 24000L);
        boolean passes = WalkBody.looks && s.free && s.walks && far < LOOKS * LOOKS;
        if (!passes) npc.passesClose = 0f;
        else if ((npc.tickCount + npc.getId()) % CLOSE_EVERY == 0) npc.passesClose = close(npc);
        s.passing = npc.passesClose;
        pose.tick(s);
        look(npc, passes);
    }

    /** Whom it passes: + on its right, up to 1 the closer; 0 for nobody, or one on each side. One who goes its way is no reason. */
    private static float close(NpcEntity npc) {
        double vx = npc.getX() - npc.xo, vz = npc.getZ() - npc.zo, v = vx * vx + vz * vz;
        if (v < 1.0E-4) return 0f;
        float found = 0f;
        for (LivingEntity other : npc.level().getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(CLOSE, 0.2, CLOSE))) {
            if (other == npc || other.isSpectator() || other.isInvisible() || other.isSleeping() || other.getBbHeight() < 0.9f) continue;
            if (((other.getX() - other.xo) * vx + (other.getZ() - other.zo) * vz) > 0.5 * v) continue;
            float off = PlayerGlance.off(npc, other);
            if (Math.abs(off) > 115f || Math.abs(off) < 4f) continue;
            double dx = other.getX() - npc.getX(), dz = other.getZ() - npc.getZ();
            float near = (float) Mth.clamp((CLOSE - Math.sqrt(dx * dx + dz * dz)) / 0.8, 0, 1);
            found += Math.signum(off) * near;
        }
        return Mth.clamp(found, -1f, 1f);
    }

    /** Now and then a look at somebody or something beside the way; who it is says how often. */
    private static void look(NpcEntity npc, boolean may) {
        Glance look = npc.glance();
        int tick = npc.tickCount;
        if (look.point != null && (!may || tick >= look.pointUntil || Math.abs(off(npc, look.point)) > KEEPS)) look.point = null;
        if (!may) return;
        RandomSource random = npc.getRandom();
        if (look.nextOnWay == 0) look.nextOnWay = tick + random.nextInt(rest(npc.walkStyle()));
        if (look.at != null || look.point != null || tick < look.nextOnWay) return;
        int rest = rest(npc.walkStyle());
        look.nextOnWay = tick + rest / 2 + random.nextInt(rest);
        int lasts = 45 + random.nextInt(35);
        LivingEntity passer = random.nextInt(3) == 0 ? null : passer(npc);
        if (passer != null) {
            look.at = passer;
            look.until = tick + lasts;
            return;
        }
        look.point = place(npc, random);
        look.pointUntil = tick + lasts;
    }

    /** The nearest villager in front; the player has a rule of its own ({@link PlayerGlance}). */
    @Nullable
    private static LivingEntity passer(NpcEntity npc) {
        LivingEntity best = null;
        double nearest = PASSER * PASSER;
        for (LivingEntity other : npc.level().getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(PASSER, 2, PASSER))) {
            if (other == npc || !(other instanceof NpcEntity) || other.isInvisible() || other.isSleeping()) continue;
            double d = npc.distanceToSqr(other);
            if (d < nearest && d > 2.5 && Math.abs(PlayerGlance.off(npc, other)) < ASIDE) {
                nearest = d;
                best = other;
            }
        }
        return best != null && npc.hasLineOfSight(best) ? best : null;
    }

    /** Something that stands beside the way; for a dreamer, and at times for others out of doors, the sky. */
    @Nullable
    private static Vec3 place(NpcEntity npc, RandomSource random) {
        float yaw = npc.yBodyRot + (random.nextBoolean() ? 1 : -1) * (25 + random.nextInt(20));
        Vec3 eyes = npc.getEyePosition();
        boolean sky = random.nextInt(npc.walkStyle() == WalkStyle.DREAMER ? 2 : 8) == 0
                && npc.level().canSeeSky(npc.blockPosition());
        if (sky) return eyes.add(Vec3.directionFromRotation(-26, yaw).scale(40));
        Vec3 there = eyes.add(Vec3.directionFromRotation(-4 - random.nextInt(8), yaw).scale(PLACE));
        HitResult hit = npc.level().clip(new ClipContext(eyes, there, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, npc));
        return hit.getType() == HitResult.Type.BLOCK && hit.getLocation().distanceToSqr(eyes) > 6 ? hit.getLocation() : null;
    }

    private static int rest(WalkStyle style) {
        return switch (style) {
            case GOSSIP, PATTER, SKIP -> 400;
            case WORRIER, DREAMER, JOKER -> 600;
            case GRUMBLER -> 1200;
            default -> 800;
        };
    }

    /** Degrees to its right. */
    static float off(NpcEntity npc, Vec3 at) {
        return Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(at.z - npc.getZ(), at.x - npc.getX())) - 90f - npc.yBodyRot);
    }

    /** Degrees up from its eyes. */
    static float up(NpcEntity npc, Vec3 at) {
        double dx = at.x - npc.getX(), dz = at.z - npc.getZ();
        return (float) Math.toDegrees(Math.atan2(at.y - npc.getEyeY(), Math.max(0.5, Math.sqrt(dx * dx + dz * dz))));
    }

    /** After the clips have posed the bones, before a greeting and the head ({@link VillagerGeoModel}). */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        WalkBody pose = npc.walkBody();
        if (pose.still()) return;
        float free = at(pose, FREE, partialTick);
        GeoBone hips = bones.apply("hips"), head = bones.apply("head");
        if (free <= 0f || hips == null || head == null) return;
        float legs = at(pose, LEGS, partialTick), arms = at(pose, ARMS, partialTick);
        float lean = at(pose, LEAN, partialTick), tilt = at(pose, TILT, partialTick), pass = at(pose, PASS, partialTick);
        float up = at(pose, UP, partialTick) * legs, down = at(pose, DOWN, partialTick) * legs, give = at(pose, GIVE, partialTick) * free;
        float bearing = smooth(at(pose, BEARING, partialTick)) * free;
        float tired = at(pose, TIRED, partialTick), happy = at(pose, HAPPY, partialTick), tipsy = at(pose, TIPSY, partialTick) * legs;

        // The walk alone goes tired or light; the stands have ways of their own.
        float on = lean * free + 8f * up - 4.5f * down + 7f * give + (3f * tired - 1.2f * happy) * bearing;
        float round = pass * free, side = tilt * free;
        // The head stays level over all that comes and goes in the body.
        float nod = -(lean * free + 8f * up - 4.5f * down + 7f * give) + (6f * tired - 3f * happy) * bearing + 3f * down;
        float roll = 0f;
        if (tipsy > 0f) {
            float t = npc.tickCount + partialTick + (npc.getId() & 255);
            roll = 3.2f * Mth.sin(t * 0.105f) * tipsy;
            round += 6f * Mth.sin(t * 0.063f + 1f) * tipsy;
            side += 3.5f * Mth.sin(t * 0.105f - 0.7f) * tipsy;
            nod += 5f * (1f + Mth.sin(t * 0.08f)) * 0.5f * tipsy;
        }
        turn(hips, on, round, side);
        turn(head, nod, -0.8f * pass * free, -side);

        if (legs > 0f) {
            double walk = npc.walkRound();
            if (!Double.isNaN(walk) && npc.walkStyle() != WalkStyle.SKIP) {
                if (up > 0f) {
                    climb(bones.apply("left_leg"), bones.apply("left_shin"), up * inAir(walk, true));
                    climb(bones.apply("right_leg"), bones.apply("right_shin"), up * inAir(walk, false));
                }
            }
        }
        if (give > 0f || roll != 0f) {
            GeoBone body = bones.apply("body"), leftLeg = bones.apply("left_leg"), leftShin = bones.apply("left_shin"),
                    rightLeg = bones.apply("right_leg"), rightShin = bones.apply("right_shin");
            if (body != null && leftLeg != null && leftShin != null && rightLeg != null && rightShin != null) {
                // The body comes down by as much as the leg it stands on gets shorter: that foot stays where it is.
                float before = Math.max(reach(leftLeg.getRotX(), -leftShin.getRotX()), reach(rightLeg.getRotX(), -rightShin.getRotX()));
                knee(leftLeg, leftShin, 24f * give, 48f * give);
                knee(rightLeg, rightShin, 24f * give, 48f * give);
                float after = Math.max(reach(leftLeg.getRotX(), -leftShin.getRotX()), reach(rightLeg.getRotX(), -rightShin.getRotX()));
                body.setPosY(body.getPosY() - (before - after));
                body.setRotZ(body.getRotZ() - roll * Mth.DEG_TO_RAD);
                body.resetStateChanges();
            }
        }
        if (arms > 0f) {
            float own = WalkStyle.swingOf(npc.getUUID().hashCode());
            float left = WalkBody.swing(own, tired, happy, 0f), right = WalkBody.swing(own, tired, happy, at(pose, TOOL, partialTick));
            swing(bones.apply("left_arm"), middle(pose, 0, partialTick), 1f + (left - 1f) * arms);
            swing(bones.apply("bone"), middle(pose, 1, partialTick), 1f + (left - 1f) * arms);
            swing(bones.apply("right_arm"), middle(pose, 2, partialTick), 1f + (right - 1f) * arms);
            swing(bones.apply("bone2"), middle(pose, 3, partialTick), 1f + (right - 1f) * arms);
        }
    }

    private static float middle(WalkBody pose, int arm, float partialTick) {
        return Mth.lerp(partialTick, pose.middleBefore[arm], pose.middle[arm]);
    }

    private static float at(WalkBody pose, int what, float partialTick) {
        return Mth.lerp(partialTick, pose.before[what], pose.now[what]);
    }

    /** Degrees more: forward, to its right, over to its right. */
    private static void turn(GeoBone bone, float forward, float right, float over) {
        if (forward == 0f && right == 0f && over == 0f) return;
        bone.setRotX(bone.getRotX() - forward * Mth.DEG_TO_RAD);
        bone.setRotY(bone.getRotY() - right * Mth.DEG_TO_RAD);
        bone.setRotZ(bone.getRotZ() - over * Mth.DEG_TO_RAD);
        // Not the clip's doing (as TalkGaze): left marked, the next villager posed on this bone would keep the turn.
        bone.resetStateChanges();
    }

    /** Up a stair the leg in the air comes higher, {@code share} of the most; a knee that is up already has no more room. */
    private static void climb(@Nullable GeoBone thigh, @Nullable GeoBone shin, float share) {
        if (shin != null) knee(thigh, shin, 15f * share, WalkBody.knee(-shin.getRotX() * Mth.RAD_TO_DEG, 22f * share));
    }

    /** The thigh so far forward, the knee so far bent. */
    private static void knee(@Nullable GeoBone thigh, @Nullable GeoBone shin, float forward, float bent) {
        if (thigh == null || shin == null || forward == 0f && bent == 0f) return;
        thigh.setRotX(thigh.getRotX() + forward * Mth.DEG_TO_RAD);
        shin.setRotX(shin.getRotX() - bent * Mth.DEG_TO_RAD);
        thigh.resetStateChanges();
        shin.resetStateChanges();
    }

    /** The arm's swing about where it is on average ({@code mean}, the file's degrees) made smaller or larger. */
    private static void swing(@Nullable GeoBone arm, float mean, float share) {
        if (arm == null || share == 1f) return;
        float middle = arm.getInitialSnapshot().getRotX() - mean * Mth.DEG_TO_RAD;
        arm.setRotX(middle + (arm.getRotX() - middle) * share);
        arm.resetStateChanges();
    }
}
