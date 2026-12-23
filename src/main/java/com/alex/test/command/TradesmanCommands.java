package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tradesman.behavior.TradeShow;
import com.alex.test.village.villagers.tradesman.behavior.TradesmanActivity;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * To look at the Tradesman's sale (docs/features/tradesman/2026-12-21-tradesman-animations.md):
 * <pre>
 *   /villager tradesman scene [mini|mid|large] [good]   two figures act a whole sale in front of you, no village needed
 *   /villager tradesman stop                            takes them away
 *   /villager tradesman sale                            the nearest Tradesman of this village goes to sell now, for real
 * </pre>
 */
final class TradesmanCommands {
    private TradesmanCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        var scene = Commands.literal("scene").executes(c -> scene(c, null, null));
        for (MerchantKind kind : MerchantKind.values()) {
            scene.then(Commands.literal(kind.name().toLowerCase(Locale.ROOT)).executes(c -> scene(c, kind, null))
                    .then(Commands.argument("good", ResourceLocationArgument.id())
                            .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet().stream()
                                    .filter(id -> BuiltInRegistries.ITEM.get(id) != Items.AIR), b))
                            .executes(c -> scene(c, kind, ResourceLocationArgument.getId(c, "good")))));
        }
        return Commands.literal("tradesman")
                .then(scene)
                .then(Commands.literal("stop").executes(TradesmanCommands::stop))
                .then(Commands.literal("sale").executes(TradesmanCommands::sale));
    }

    private static int scene(CommandContext<CommandSourceStack> ctx, @Nullable MerchantKind asked, @Nullable ResourceLocation goodId) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return no(ctx, Tr.c("chat.dynamicvillages.tradesman.player_only", "Only a player can do this."));
        Item good = goodId == null ? null : BuiltInRegistries.ITEM.getOptional(goodId).orElse(Items.AIR);
        if (good == Items.AIR)
            return no(ctx, Tr.c("chat.dynamicvillages.tradesman.no_item", "There is no item called %s.", goodId.toString()));
        MerchantKind kind = asked != null ? asked : MerchantKind.values()[player.getRandom().nextInt(MerchantKind.values().length)];
        int ticks = TradeShow.start(player, kind, good);
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.tradesman.no_room",
                "There is no room for them here. Look at a flat, free spot three blocks wide."));
        return yes(ctx, Tr.c("chat.dynamicvillages.tradesman.scene",
                "The two act a whole sale in front of you, about %s seconds. No goods or emeralds are used. "
                        + "To take them away: /villager tradesman stop", ticks / 20));
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        return player != null && TradeShow.stop(player)
                ? yes(ctx, Tr.c("chat.dynamicvillages.tradesman.stopped", "They are gone."))
                : no(ctx, Tr.c("chat.dynamicvillages.tradesman.no_scene", "There is no scene of yours to take away."));
    }

    private static int sale(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        VillageManager village = VillageManagerRegistry.get(source.getServer())
                .findVillageAt(source.getLevel(), BlockPos.containing(source.getPosition()));
        if (village == null) return no(ctx, Tr.c("chat.dynamicvillages.tradesman.no_village", "Stand inside a village first."));
        VillagerModel seller = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.level() != source.getLevel() || npc.getProfession() != Profession.TRADESMAN) continue;
            if (seller == null || npc.distanceToSqr(source.getPosition()) < seller.puppet().distanceToSqr(source.getPosition()))
                seller = model;
        }
        if (seller == null)
            return no(ctx, Tr.c("chat.dynamicvillages.tradesman.none_here", "There is no Tradesman near you in this village."));
        var context = new Activity.Context(seller.brain(), seller, village, source.getLevel(), seller.puppet());
        if (!VillagerBrain.isWorkHours(context)) return no(ctx, Tr.c("chat.dynamicvillages.tradesman.after_work",
                "The Tradesman is not at work at this hour. Try again in the morning."));
        return switch (TradesmanActivity.startSaleNow(context)) {
            case READY -> yes(ctx, Tr.c("chat.dynamicvillages.tradesman.sale",
                    "The Tradesman gets his goods and goes to sell them now. Stay near the merchant to see it."));
            case AT_IT_ALREADY -> no(ctx, Tr.c("chat.dynamicvillages.tradesman.at_it", "The Tradesman is already at work."));
            case NEEDS_HIS_TIME -> no(ctx, Tr.c("chat.dynamicvillages.tradesman.needs_his_time",
                    "The Tradesman is hungry, eating, resting or hiding from danger. Try again in a moment."));
            case SWITCHED_OFF -> no(ctx, Tr.c("chat.dynamicvillages.tradesman.switched_off",
                    "The Tradesman's work is switched off in his settings."));
            case MERCHANT_LEAVING -> no(ctx, Tr.c("chat.dynamicvillages.tradesman.leaving",
                    "The merchant is packing up or on his way out. He buys nothing more now."));
            case NOTHING_TO_SELL -> no(ctx, Tr.c("chat.dynamicvillages.tradesman.nothing",
                    "There is nothing to sell. The village keeps what it has, or the merchant buys none of it."));
            case NO_MERCHANT -> no(ctx, noMerchant(village));
        };
    }

    private static Component noMerchant(VillageManager village) {
        if (village.visitors().activeMerchantId() != null) return Tr.c("chat.dynamicvillages.tradesman.not_yet",
                "The merchant is not trading right now. Wait until he stands at his stall.");
        boolean stall = village.getBuildings().stream().anyMatch(b -> b instanceof MerchantStallBuilding && b.isShapeValid());
        return stall ? Tr.c("chat.dynamicvillages.tradesman.no_merchant", "No merchant is visiting this village.")
                : Tr.c("chat.dynamicvillages.tradesman.no_stall", "This village has no Merchant Stall, so no merchant is here.");
    }

    private static int yes(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendSuccess(() -> text, false);
        return 1;
    }

    private static int no(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendFailure(text);
        return 0;
    }
}
