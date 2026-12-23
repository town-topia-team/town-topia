package com.alex.test.testkit;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The enchanter's trance at any time: a real book is half a minute, at most a
 * few times a day, and only with lapis in storage.
 *
 * <pre>
 *   /vtest enchanter write    the nearest enchanter goes to its table and writes without end
 *   /vtest enchanter finish   the book it writes ends in 5 seconds (the clap), then it starts the next
 *   /vtest enchanter day      all its jobs in turn, over and over: paper, a binding, reading up, a whole book
 *   /vtest enchanter stop     it ends this book and goes back to its own day
 * </pre>
 *
 * <p>The books are pretend: no lapis or blank book is used and none is made.
 * Meals, bed and danger still call it away as always; it comes back after.
 */
final class EnchanterTestCommands {
    private EnchanterTestCommands() {}

    /** How far from the caller an enchanter is looked for. */
    private static final double RANGE = 128.0;

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("enchanter")
                .then(Commands.literal("write").executes(EnchanterTestCommands::write))
                .then(Commands.literal("finish").executes(EnchanterTestCommands::finish))
                .then(Commands.literal("day").executes(EnchanterTestCommands::day))
                .then(Commands.literal("stop").executes(EnchanterTestCommands::stop));
    }

    private static int write(CommandContext<CommandSourceStack> ctx) {
        VillagerModel enchanter = nearest(ctx, false);
        if (enchanter == null) return err(ctx, "no enchanter within " + (int) RANGE + " blocks");
        EnchanterActivity.setTestWriting(enchanter.npcId, EnchanterActivity.TestWriting.WRITE);
        enchanter.brain().forceActivity(new EnchanterActivity());
        return ok(ctx, "enchanter " + StateDump.shortId(enchanter.npcId)
                + " writes pretend books until /vtest enchanter stop");
    }

    private static int day(CommandContext<CommandSourceStack> ctx) {
        VillagerModel enchanter = nearest(ctx, false);
        if (enchanter == null) return err(ctx, "no enchanter within " + (int) RANGE + " blocks");
        EnchanterActivity.setTestWriting(enchanter.npcId, EnchanterActivity.TestWriting.DAY);
        enchanter.brain().forceActivity(new EnchanterActivity());
        return ok(ctx, "enchanter " + StateDump.shortId(enchanter.npcId)
                + " does all its jobs in turn, pretending, until /vtest enchanter stop");
    }

    private static int finish(CommandContext<CommandSourceStack> ctx) {
        VillagerModel enchanter = nearest(ctx, true);
        if (enchanter == null) return err(ctx, "no enchanter is test writing; use /vtest enchanter write first");
        EnchanterActivity.setTestWriting(enchanter.npcId, EnchanterActivity.TestWriting.FINISH);
        return ok(ctx, "enchanter " + StateDump.shortId(enchanter.npcId) + " finishes this book in 5 seconds");
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        VillagerModel enchanter = nearest(ctx, true);
        if (enchanter == null) return err(ctx, "no enchanter is test writing");
        EnchanterActivity.setTestWriting(enchanter.npcId, null);
        return ok(ctx, "enchanter " + StateDump.shortId(enchanter.npcId) + " ends this book and goes back to its day");
    }

    /** The enchanter closest to the caller, in the caller's world. */
    @Nullable
    private static VillagerModel nearest(CommandContext<CommandSourceStack> ctx, boolean testWriting) {
        CommandSourceStack source = ctx.getSource();
        Vec3 from = source.getPosition();
        VillagerModel best = null;
        double bestDistance = RANGE * RANGE;
        for (VillageManager village : VillageManagerRegistry.get(source.getServer()).all()) {
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || npc.level() != source.getLevel()
                        || npc.getProfession() != Profession.ENCHANTER) continue;
                if (testWriting && !EnchanterActivity.isTestWriting(model.npcId)) continue;
                double distance = npc.distanceToSqr(from);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = model;
                }
            }
        }
        return best;
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendSuccess(() -> Component.literal("OK " + message), false);
        return 1;
    }

    private static int err(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFailure(Component.literal("ERR " + message));
        return 0;
    }
}
