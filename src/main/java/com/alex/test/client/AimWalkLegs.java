package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.animation.AnimationProcessor;
import software.bernie.geckolib.animation.object.LoopType;
import software.bernie.geckolib.animation.state.AnimationPoint;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.animation.state.ControllerState;
import software.bernie.geckolib.cache.animation.Animation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import it.unimi.dsi.fastutil.objects.Reference2DoubleMaps;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;

/**
 * Legs for an archer that steps back while it draws.
 *
 * <p>The shot clip ({@code ki_bow_shot}) keys every bone, legs included, and it
 * outranks the walk, so an archer backing away from a mob mid-draw glided
 * across the ground in its planted stance. While it moves, this blends its legs
 * into the villager's own walk cycle, played backwards when it backs away. The
 * upper body -- bow arm, drawing hand, head -- stays on the shot clip, so the aim
 * and the release frame are untouched.
 *
 * <p>The stance turns the lower body 44 degrees side-on (the clip's {@code body}
 * key). The walking legs are turned back toward the target by {@link #turn} of
 * that: all the way, they would twist right round under a side-on chest; not at
 * all, they would step out at 44 degrees to the way the archer moves.
 *
 * <p>Steps are paced by distance, off vanilla's leg-swing counter, at the rate
 * the walk clip has on an ordinary walk. The blend follows vanilla's leg-swing
 * speed, which eases in and out over a few ticks, so an archer that stops
 * mid-draw settles back into its stance instead of snapping to it.
 *
 * <p>{@code /aimwalk} tunes it live; see {@link #registerCommands}.
 *
 * <p>1.21.11: the pose of one draw is in its bone snapshots, as turns off the model's own; the walk's pose is read from the
 * clip by GeckoLib itself.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class AimWalkLegs {

    private static final String WALK_CLIP = "mixamo_walk";
    private static final String[] LEG_BONES = {"left_leg", "left_shin", "right_leg", "right_shin"};

    /**
     * Walk clip ticks per unit of vanilla's leg swing. An ordinary villager walk
     * swings about 0.8 a tick while the clip plays one tick a tick, so 1.25
     * keeps the steps as long as on any other walk.
     */
    static final float DEFAULT_PACE = 1.25f;
    /** How much of the stance's side-on turn the walking legs take back: 0 none, 1 all. */
    static final float DEFAULT_TURN = 0.5f;
    /** Leg-swing speed at which the walk has fully replaced the stance (backing off swings about 0.5). */
    static final float DEFAULT_FULL_SWING = 0.3f;
    static float pace = DEFAULT_PACE;
    static float turn = DEFAULT_TURN;
    static float fullSwing = DEFAULT_FULL_SWING;
    static boolean enabled = true;

    /** Per archer, client side: where it is in the walk cycle and which way it last walked. */
    private static final class State {
        float lastSwing = Float.NaN;
        double phaseTicks;
        /** -1 backing away from what it faces, +1 walking toward it. */
        int direction = -1;
    }

    /** Render thread only. Weak, so a villager that unloads takes its state with it. */
    private static final Map<NpcEntity, State> STATES = new WeakHashMap<>();

    private AimWalkLegs() {}

    /**
     * Called for each draw from the model, after the clips have posed it: when
     * {@code npc} is mid-shot and moving, its leg bones are blended toward the walk.
     */
    static void apply(NpcEntity npc, GeoModel<?> model, GeoRenderState renderState, BoneSnapshots bones, float partialTick) {
        if (!enabled || npc.getAnimation() != VillagerAnimationState.AIM
                || npc.isProfessionAnimationPreview() || npc.getMocapClip() > 0
                || npc.isInWater() || npc.isPassenger()) {
            STATES.remove(npc);
            return;
        }
        State state = STATES.computeIfAbsent(npc, k -> new State());
        @SuppressWarnings("unchecked") Animation walk = ((GeoModel<NpcEntity>) model).getBakedAnimation(npc, WALK_CLIP);
        if (walk == null || walk.length() <= 0) return;
        double lengthTicks = walk.length() * 20;

        // Which way it walks, against the way it faces. Mostly sideways (or still)
        // keeps the last answer, so the cycle does not flip back and forth.
        double dx = npc.getX() - npc.xo;
        double dz = npc.getZ() - npc.zo;
        double moved = dx * dx + dz * dz;
        if (moved > 1.0E-5) {
            float yaw = npc.yBodyRot * Mth.DEG_TO_RAD;
            double ahead = -Mth.sin(yaw) * dx + Mth.cos(yaw) * dz;
            if (ahead * ahead > 0.1 * moved) state.direction = ahead < 0 ? -1 : 1;
        }

        // Distance walked since the last frame, from vanilla's leg swing.
        float swing = npc.walkAnimation.position(partialTick);
        float stepped = Float.isNaN(state.lastSwing) ? 0f : Mth.clamp(swing - state.lastSwing, 0f, 3f);
        state.lastSwing = swing;
        state.phaseTicks = Mth.positiveModulo(state.phaseTicks + state.direction * stepped * pace, lengthTicks);

        float weight = Mth.clamp(npc.walkAnimation.speed(partialTick) / Math.max(0.01f, fullSwing), 0f, 1f);
        weight = weight * weight * (3f - 2f * weight);
        if (weight <= 0.001f) return;

        BoneSnapshot body = bones.get("body").orElse(null);
        float bodyYaw = body == null ? 0f : body.getRotY() + body.getBone().baseRotY();
        AnimationPoint now = AnimationPoint.createFor(walk, null, LoopType.LOOP, state.phaseTicks / 20);
        ControllerState clip = new ControllerState(now, null, -1, 0, false, null, renderState, Reference2DoubleMaps.emptyMap());
        Quaternionf stance = new Quaternionf();
        Quaternionf walking = new Quaternionf();
        Vector3f euler = new Vector3f();
        for (String name : LEG_BONES) {
            BoneSnapshot bone = bones.get(name).orElse(null);
            int track = bone == null ? -1 : now.findBoneIndex(bone.getBone());
            if (track < 0) continue;
            float restX = bone.getBone().baseRotX(), restY = bone.getBone().baseRotY(), restZ = bone.getBone().baseRotZ();

            walking.rotationZYX(restZ + at(bone, clip, track, AnimationPoint.Transform.ROTATION, AnimationPoint.Axis.Z),
                    restY + at(bone, clip, track, AnimationPoint.Transform.ROTATION, AnimationPoint.Axis.Y),
                    restX + at(bone, clip, track, AnimationPoint.Transform.ROTATION, AnimationPoint.Axis.X));
            // The thighs hang from the turned lower body; the shins follow the thighs.
            if (turn != 0f && !name.endsWith("shin")) {
                walking.premul(new Quaternionf().rotationY(-turn * bodyYaw));
            }
            stance.rotationZYX(restZ + bone.getRotZ(), restY + bone.getRotY(), restX + bone.getRotX());
            stance.slerp(walking, weight).getEulerAnglesZYX(euler);
            bone.setRotation(euler.x - restX, euler.y - restY, euler.z - restZ);
            bone.setTranslation(
                    Mth.lerp(weight, bone.getTranslateX(), at(bone, clip, track, AnimationPoint.Transform.TRANSLATION, AnimationPoint.Axis.X)),
                    Mth.lerp(weight, bone.getTranslateY(), at(bone, clip, track, AnimationPoint.Transform.TRANSLATION, AnimationPoint.Axis.Y)),
                    Mth.lerp(weight, bone.getTranslateZ(), at(bone, clip, track, AnimationPoint.Transform.TRANSLATION, AnimationPoint.Axis.Z)));
        }
    }

    /** The walk clip's own number for one bone; 0 where it keys nothing. */
    private static float at(BoneSnapshot bone, ControllerState clip, int track, AnimationPoint.Transform channel, AnimationPoint.Axis axis) {
        return AnimationProcessor.findAnimationPointValue(bone, clip, clip.animationPoint(), null, track, channel, axis, null);
    }

    /**
     * <pre>
     *   /aimwalk               show the values
     *   /aimwalk pace &lt;x&gt;      steps per distance (default 1.25; higher = quicker, shorter steps)
     *   /aimwalk turn &lt;x&gt;      0 = legs stay side-on with the hips, 1 = legs face the target (default 0.5)
     *   /aimwalk blend &lt;x&gt;     leg swing at which the walk is fully in (default 0.3; lower = sooner)
     *   /aimwalk on|off|reset
     * </pre>
     * Client side and not saved: copy a good value into the defaults above.
     */
    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("aimwalk")
                .executes(ctx -> report(ctx.getSource()))
                .then(Commands.literal("pace").then(Commands.argument("value", FloatArgumentType.floatArg(0.1f, 5f))
                        .executes(ctx -> {
                            pace = FloatArgumentType.getFloat(ctx, "value");
                            return report(ctx.getSource());
                        })))
                .then(Commands.literal("turn").then(Commands.argument("value", FloatArgumentType.floatArg(-1f, 2f))
                        .executes(ctx -> {
                            turn = FloatArgumentType.getFloat(ctx, "value");
                            return report(ctx.getSource());
                        })))
                .then(Commands.literal("blend").then(Commands.argument("value", FloatArgumentType.floatArg(0.01f, 2f))
                        .executes(ctx -> {
                            fullSwing = FloatArgumentType.getFloat(ctx, "value");
                            return report(ctx.getSource());
                        })))
                .then(Commands.literal("on").executes(ctx -> {
                    enabled = true;
                    return report(ctx.getSource());
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    enabled = false;
                    return report(ctx.getSource());
                }))
                .then(Commands.literal("reset").executes(ctx -> {
                    pace = DEFAULT_PACE;
                    turn = DEFAULT_TURN;
                    fullSwing = DEFAULT_FULL_SWING;
                    enabled = true;
                    return report(ctx.getSource());
                })));
    }

    private static int report(CommandSourceStack source) {
        String line = String.format(Locale.ROOT, "Archer walking legs %s: pace %.2f, turn %.2f, blend %.2f",
                enabled ? "ON" : "OFF", pace, turn, fullSwing);
        source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }
}
