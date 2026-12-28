package com.alex.test.client;

import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.Locale;

/**
 * {@code /mayorwidth}: try the Mayor window at other sizes without changing the game window. Not saved: copy a
 * size that looks right into {@code MayorLook.NORMAL_WIDTH} / {@code HEIGHT}.
 *
 * <pre>
 *   /mayorwidth                   the sizes, and what they are on this screen
 *   /mayorwidth &lt;356-480&gt;         every tab (usually 480)
 *   /mayorwidth height &lt;200-314&gt;  how high (usually 314)
 *   /mayorwidth reset             back to 480 and 314
 * </pre>
 *
 * Never bigger than the screen allows; odd numbers round down. Typed in chat, so the Mayor is closed meanwhile: the
 * size shows the next time it opens.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class MayorWidthCommands {

    private MayorWidthCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("mayorwidth")
                .executes(ctx -> report(ctx.getSource()));
        root.then(Commands.literal("reset").executes(ctx -> {
            MayorStatsScreen.setTestWidth(0);
            MayorStatsScreen.setTestHeight(0);
            return report(ctx.getSource());
        }));
        // From the window's smallest (MayorLayout) to its usual size.
        root.then(Commands.literal("height").then(Commands.argument("height", IntegerArgumentType.integer(200, 314))
                .executes(ctx -> {
                    MayorStatsScreen.setTestHeight(IntegerArgumentType.getInteger(ctx, "height"));
                    return report(ctx.getSource());
                })));
        root.then(Commands.argument("width", IntegerArgumentType.integer(356, 480)).executes(ctx -> {
            MayorStatsScreen.setTestWidth(IntegerArgumentType.getInteger(ctx, "width"));
            return report(ctx.getSource());
        }));
        event.getDispatcher().register(root);
    }

    private static int report(CommandSourceStack source) {
        int screen = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        String text = String.format(Locale.ROOT,
                "Mayor window: %d wide, %d high (on this screen %d and %d). Shows the next time the Mayor opens.",
                MayorStatsScreen.wantedWidth(), MayorStatsScreen.wantedHeight(),
                MayorStatsScreen.windowWidthFor(screen), MayorStatsScreen.windowHeightFor(screenHeight));
        source.sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }
}
