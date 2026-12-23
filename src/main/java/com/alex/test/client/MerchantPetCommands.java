package com.alex.test.client;

import com.alex.test.entity.merchant.MerchantPetSettings;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;

/**
 * {@code /merchantpets}: the merchants' pets are drawn only by each player's own game ({@link MerchantPets}), so their
 * switch is a client command (works on a server too, for that player only; not saved, on again at restart).
 *
 * <pre>
 *   /merchantpets on|off               drawn or not
 *   /merchantpets parrot &lt;y&gt; &lt;side&gt;   the Mid's parrot on his shoulder: height and how far out (live-tune)
 * </pre>
 * Moved here on 12-19 from {@code /villager merchant pets|parrot}, which set the server's copy only.
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT)
public final class MerchantPetCommands {

    private MerchantPetCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("merchantpets")
                .then(Commands.literal("on").executes(c -> pets(c, true)))
                .then(Commands.literal("off").executes(c -> pets(c, false)))
                .then(Commands.literal("parrot")
                        .then(Commands.argument("y", DoubleArgumentType.doubleArg(0, 3))
                                .then(Commands.argument("side", DoubleArgumentType.doubleArg(-1, 1))
                                        .executes(MerchantPetCommands::parrot)))));
    }

    private static int pets(CommandContext<CommandSourceStack> ctx, boolean on) {
        MerchantPetSettings.enabled = on;
        ctx.getSource().sendSuccess(() -> Component.literal("Merchant pets: " + (on ? "on" : "off")), false);
        return 1;
    }

    private static int parrot(CommandContext<CommandSourceStack> ctx) {
        double y = DoubleArgumentType.getDouble(ctx, "y");
        double side = DoubleArgumentType.getDouble(ctx, "side");
        MerchantPetSettings.parrotY = y;
        MerchantPetSettings.parrotSide = side;
        ctx.getSource().sendSuccess(() -> Component.literal("Parrot on the shoulder at height " + y + ", out " + side), false);
        return 1;
    }
}
