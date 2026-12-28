package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.SculptorSkill;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;

/**
 * To try out what a Golem Sculptor learns without waiting for it: {@code /villager sculptor level <1 to 100>} for the
 * nearest one of the village you stand in.
 */
final class SculptorCommands {
    private SculptorCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("sculptor").then(Commands.literal("level")
                .then(Commands.argument("level", IntegerArgumentType.integer(1, SculptorSkill.MAX_LEVEL)).executes(SculptorCommands::level)));
    }

    private static int level(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        VillageManager village = VillageManagerRegistry.get(source.getServer())
                .findVillageAt(source.getLevel(), BlockPos.containing(source.getPosition()));
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.sculptor.no_village", "Stand inside a village first."));
            return 0;
        }
        VillagerModel nearest = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.level() != source.getLevel() || npc.getProfession() != Profession.SCULPTOR) continue;
            if (nearest == null || npc.distanceToSqr(source.getPosition()) < nearest.puppet().distanceToSqr(source.getPosition())) nearest = model;
        }
        if (nearest == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.sculptor.none_here", "This village has no Golem Sculptor."));
            return 0;
        }
        int level = IntegerArgumentType.getInteger(ctx, "level");
        VillagerSkills skills = nearest.brain().skills();
        skills.clearExperience(Profession.SCULPTOR);
        skills.setSculptorLevelAtLeast(level);
        // Written down at once: a villager seen for the first time reads his skills from there.
        skills.save(nearest.puppet().getBrainData());
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.sculptor.level", "The Golem Sculptor is level %s now.", level), true);
        return 1;
    }
}
