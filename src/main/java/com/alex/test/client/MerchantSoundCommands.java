package com.alex.test.client;

import com.alex.test.entity.merchant.StallSounds;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * {@code /merchantsounds}: try the merchants' set-up and pack-up sounds louder, quieter, earlier or later. Each player's own
 * game plays them ({@link StallSounds}), so it is a client command, for that player only; not saved.
 *
 * <pre>
 *   /merchantsounds volume &lt;0 to 4&gt;    times the volume of all of them (1 = as built)
 *   /merchantsounds shift &lt;ticks&gt;      later, or earlier below 0 (20 ticks = 1 second)
 * </pre>
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class MerchantSoundCommands {

    private MerchantSoundCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("merchantsounds")
                .executes(MerchantSoundCommands::tell)
                .then(Commands.literal("volume").then(Commands.argument("times", FloatArgumentType.floatArg(0, 4)).executes(c -> {
                    StallSounds.loudness = FloatArgumentType.getFloat(c, "times");
                    return tell(c);
                })))
                .then(Commands.literal("shift").then(Commands.argument("ticks", IntegerArgumentType.integer(-20, 20)).executes(c -> {
                    StallSounds.shift = IntegerArgumentType.getInteger(c, "ticks");
                    return tell(c);
                }))));
    }

    private static int tell(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal("Merchant stall sounds: volume x" + StallSounds.loudness
                + ", shifted by " + StallSounds.shift + " ticks"), false);
        return 1;
    }
}
