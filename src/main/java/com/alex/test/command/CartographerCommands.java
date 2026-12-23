package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;

/**
 * To try out what a Cartographer learns without waiting for it (docs/features/cartographer/2026-12-21-cartographer.md):
 * {@code /villager cartographer level <1 to 100>} for the nearest one of the village you stand in. The map knows it within a second.
 */
final class CartographerCommands {
    private CartographerCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("cartographer").requires(source -> CartographerSwitch.ON).then(Commands.literal("level")
                .then(Commands.argument("level", IntegerArgumentType.integer(1, CartographerBalance.MAX_LEVEL)).executes(CartographerCommands::level)));
    }

    private static int level(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        VillageManager village = VillageManagerRegistry.get(source.getServer())
                .findVillageAt(source.getLevel(), BlockPos.containing(source.getPosition()));
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.cartographer.no_village", "Stand inside a village first."));
            return 0;
        }
        VillagerModel nearest = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.level() != source.getLevel() || npc.getProfession() != Profession.CARTOGRAPHER || npc.isOnTrip()) continue;
            if (nearest == null || npc.distanceToSqr(source.getPosition()) < nearest.puppet().distanceToSqr(source.getPosition())) nearest = model;
        }
        if (nearest == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.cartographer.none_here", "There is no Cartographer at home in this village."));
            return 0;
        }
        int level = IntegerArgumentType.getInteger(ctx, "level");
        VillagerSkills skills = nearest.brain().skills();
        skills.clearExperience(Profession.CARTOGRAPHER);
        skills.setCartographerLevelAtLeast(level);
        // Written down at once: a villager seen for the first time reads his skills from there.
        skills.save(nearest.puppet().getBrainData());
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.cartographer.level", "The Cartographer is level %s now. Open the map again to see it.", level), true);
        return 1;
    }
}
