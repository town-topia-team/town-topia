package com.alex.test.client;

import com.alex.test.animation.FastPose;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * {@code /villagerfps} on 1.21.11: how far names show, how finely limbs bend, and drawing no villager at all.
 *
 * <p>On 1.21.1 this command also switched the GeckoLib 4.8.4 speed-ups (after-body batching, the fast cube writer,
 * crowd stand-ins, pose rate, face masks, ready items, crowd batching, fast posing, the cost log). Those were copies
 * of GeckoLib 4 code and are not on GeckoLib 5; 1.21.11 submits geometry and batches it by texture itself. Asked for,
 * the old subcommands say so.
 * <ul>
 *   <li>{@code /villagerfps names <blocks>}: how far away a villager still shows its name ({@link #nameDistance});
 *       {@code names count <n>}: only the nearest n show one ({@link NameTagLimit}).</li>
 *   <li>{@code /villagerfps limbs <smooth> <medium> <simple>}: how tall on screen, in pixels, a limb must be for each
 *       level of curve ({@link BentLimb#smoothPx}).</li>
 *   <li>{@code /villagerfps hide on|off}: no villager drawn at all, to read the frame's cost without them.</li>
 * </ul>
 * Client side, not saved.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class DrawBatching {

    /**
     * How far away, in blocks, a villager still shows its name over its head.
     * GeckoLib's own reach is 64; most of that is spent on tags too small to read.
     * Read by {@link NpcGeoRenderer#getNameRenderCutoffDistance}.
     */
    public static volatile double nameDistance = 24;

    private static final String GONE = " was a GeckoLib 4.8.4 speed-up; it is not on 1.21.11 (GeckoLib 5).";

    private DrawBatching() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("villagerfps")
                .executes(ctx -> report(ctx.getSource()))
                .then(Commands.literal("names")
                        .then(Commands.argument("blocks", DoubleArgumentType.doubleArg(0, 64)).executes(ctx -> {
                            nameDistance = DoubleArgumentType.getDouble(ctx, "blocks");
                            return report(ctx.getSource());
                        }))
                        .then(Commands.literal("count")
                                .then(Commands.argument("villagers", IntegerArgumentType.integer(0, 4096)).executes(ctx -> {
                                    // The nearest this many show a name; 0 = no limit (NameTagLimit).
                                    NameTagLimit.limit = IntegerArgumentType.getInteger(ctx, "villagers");
                                    return report(ctx.getSource());
                                }))))
                .then(Commands.literal("limbs")
                        .then(Commands.argument("smooth", FloatArgumentType.floatArg(0, 4096))
                                .then(Commands.argument("medium", FloatArgumentType.floatArg(0, 4096))
                                        .then(Commands.argument("simple", FloatArgumentType.floatArg(0, 4096)).executes(ctx -> {
                                            // Pixels of limb height on screen; each tier needs at most what the finer one does.
                                            float smooth = FloatArgumentType.getFloat(ctx, "smooth");
                                            float medium = Math.min(smooth, FloatArgumentType.getFloat(ctx, "medium"));
                                            float simple = Math.min(medium, FloatArgumentType.getFloat(ctx, "simple"));
                                            BentLimb.smoothPx = smooth;
                                            BentLimb.mediumPx = medium;
                                            BentLimb.simplePx = simple;
                                            return report(ctx.getSource());
                                        })))))
                .then(Commands.literal("hide")
                        .then(Commands.literal("on").executes(ctx -> {
                            VillagerGeoRenderer.hidden = true;
                            return report(ctx.getSource());
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            VillagerGeoRenderer.hidden = false;
                            return report(ctx.getSource());
                        })))
                .then(Commands.literal("anim").executes(ctx -> gone(ctx.getSource(), FastPose.report())));
        for (String old : new String[]{"batch", "detail", "armor", "budget", "crowd", "writer", "flat", "limbmath",
                "poserate", "empty", "faces", "standin", "items", "log"}) {
            root.then(Commands.literal(old).executes(ctx -> gone(ctx.getSource(), "/villagerfps " + old + GONE)));
        }
        event.getDispatcher().register(root);
    }

    private static int gone(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int report(CommandSourceStack source) {
        String text = "Names within " + nameDistance + " blocks (nearest " + NameTagLimit.limit + "); limbs curve at "
                + BentLimb.smoothPx + "/" + BentLimb.mediumPx + "/" + BentLimb.simplePx + " px; villagers "
                + (VillagerGeoRenderer.hidden ? "hidden" : "drawn") + ". " + FastPose.report();
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
