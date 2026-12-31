package com.alex.test.client;

import com.alex.test.animation.GlancePace;
import com.alex.test.animation.WalkBody;
import com.alex.test.village.WalkFeel;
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

import java.util.Locale;

/**
 * {@code /walkfeel}: live tuning for the drawing-only round of the
 * walking-feel plan. Client side and not saved: copy a value that looks right
 * into WalkFeel's defaults. The movement switches are on {@code /villager walkfeel}.
 *
 * <pre>
 *   /walkfeel                 the setting
 *   /walkfeel turn &lt;deg&gt;      round 4: most the drawn body turns per tick while walking
 *                             (20 = default; lower is softer; 0 = snap as before)
 *   /walkfeel body on|off     leaning into a start, a stop, a curve, a stair; small steps on the spot
 *   /walkfeel ladder on|off   climbing a ladder hand over hand; off: standing straight on it, as before
 *   /walkfeel looks on|off    looks round on the way, a shoulder turned to somebody close
 *   /walkfeel glance &lt;n&gt;     one villager in n looks up at you as you meet (6 = default; 1 = each; 0 = nobody)
 *   /walkfeel mood on|off     tired in the evening, light when happy, less swing with a tool, swaying home
 * </pre>
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class WalkFeelClientCommands {

    private WalkFeelClientCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("walkfeel")
                .executes(ctx -> report(ctx.getSource()));
        root.then(Commands.literal("turn").then(Commands.argument("degrees", FloatArgumentType.floatArg(0f, 180f))
                .executes(ctx -> {
                    WalkFeel.drawnTurnDegrees = FloatArgumentType.getFloat(ctx, "degrees");
                    return report(ctx.getSource());
                })));
        root.then(Commands.literal("glance").then(Commands.argument("one in", IntegerArgumentType.integer(0, 100))
                .executes(ctx -> {
                    GlancePace.oneIn = IntegerArgumentType.getInteger(ctx, "one in");
                    return report(ctx.getSource());
                })));
        for (boolean on : new boolean[] {true, false}) {
            String word = on ? "on" : "off";
            root.then(Commands.literal("body").then(Commands.literal(word).executes(ctx -> {
                WalkBody.body = on;
                return report(ctx.getSource());
            })));
            root.then(Commands.literal("ladder").then(Commands.literal(word).executes(ctx -> {
                com.alex.test.animation.ClimbBody.on = on;
                return report(ctx.getSource());
            })));
            root.then(Commands.literal("looks").then(Commands.literal(word).executes(ctx -> {
                WalkBody.looks = on;
                return report(ctx.getSource());
            })));
            root.then(Commands.literal("mood").then(Commands.literal(word).executes(ctx -> {
                WalkBody.mood = on;
                return report(ctx.getSource());
            })));
        }
        event.getDispatcher().register(root);
    }

    private static int report(CommandSourceStack source) {
        float turn = WalkFeel.drawnTurnDegrees;
        String turning = turn <= 0f || turn >= 180f ? "snaps (off)"
                : String.format(Locale.ROOT, "%.0f deg per tick", turn);
        source.sendSuccess(() -> Component.literal("Drawn body turn while walking: " + turning
                + ". Starts, stops, curves, stairs: " + (WalkBody.body ? "on" : "off")
                + ". Climbing ladders by hand: " + (com.alex.test.animation.ClimbBody.on ? "on" : "off")
                + ". Looks and shoulders on the way: " + (WalkBody.looks ? "on" : "off")
                + ". Look up at you as you meet: " + (GlancePace.oneIn == 0 ? "nobody" : "one in " + GlancePace.oneIn)
                + ". Mood and hour: " + (WalkBody.mood ? "on" : "off")
                + ". Movement switches: /villager walkfeel"), false);
        return 1;
    }
}
