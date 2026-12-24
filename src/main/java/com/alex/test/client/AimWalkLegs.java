package com.alex.test.client;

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
import java.util.Locale;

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
 * <p>26.3 port: not drawn yet. It sampled the walk clip's keyframes by hand from GeckoLib 4.8.4's keyframe stacks
 * and wrote the leg bones after posing; GeckoLib 5 keeps both elsewhere (keyframe points per animation, per-draw bone
 * snapshots). Until it is redone on those (the renderer's {@code adjustModelBonesForRender} is the place), an archer
 * backing off mid-draw glides in its stance again. The 1.21.1 code is in git at dcb7f9a.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class AimWalkLegs {

    static final float DEFAULT_PACE = 1.25f;
    static final float DEFAULT_TURN = 0.5f;
    static final float DEFAULT_FULL_SWING = 0.3f;
    static float pace = DEFAULT_PACE;
    static float turn = DEFAULT_TURN;
    static float fullSwing = DEFAULT_FULL_SWING;
    static boolean enabled = true;

    private AimWalkLegs() {}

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
