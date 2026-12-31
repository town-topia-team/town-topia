package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.builder.BuilderBalance;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;

/**
 * To try out what a Builder learns without waiting for it: {@code /villager builder level <1 to 100>} for the
 * nearest one of the village you stand in.
 */
final class BuilderCommands {
    private BuilderCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("builder").then(Commands.literal("level")
                .then(Commands.argument("level", IntegerArgumentType.integer(1, BuilderBalance.MAX_LEVEL)).executes(BuilderCommands::level)));
    }

    private static int level(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        VillageManager village = VillageManagerRegistry.get(source.getServer())
                .findVillageAt(source.getLevel(), BlockPos.containing(source.getPosition()));
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.builder.no_village", "Stand inside a village first."));
            return 0;
        }
        VillagerModel nearest = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.level() != source.getLevel() || npc.getProfession() != Profession.BUILDER) continue;
            if (nearest == null || npc.distanceToSqr(source.getPosition()) < nearest.puppet().distanceToSqr(source.getPosition())) nearest = model;
        }
        if (nearest == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.builder.none_here", "This village has no Builder."));
            return 0;
        }
        int level = IntegerArgumentType.getInteger(ctx, "level");
        VillagerSkills skills = nearest.brain().skills();
        skills.clearExperience(Profession.BUILDER);
        skills.setBuilderLevelAtLeast(level);
        // The level players see is the floor of his skill: down again only when that goes down too.
        nearest.puppet().setProfessionSkillLevel(Profession.BUILDER, level);
        // Written down at once: a villager seen for the first time reads his skills from there.
        skills.save(nearest.puppet().getBrainData());
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.builder.level", "The Builder is level %s now.", level), true);
        return 1;
    }
}
