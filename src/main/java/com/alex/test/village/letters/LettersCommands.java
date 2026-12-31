package com.alex.test.village.letters;

import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Arrays;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * For operators, in the village they stand in: {@code /letters openall} opens every job at once; {@code state} lists
 * everything; {@code letter <job>} hangs a letter and {@code come <job>} sends somebody on their way now, to watch a visit.
 */
public final class LettersCommands {
    private static final double NEAR_BLOCKS = 128.0;

    private LettersCommands() {}

    private interface Deed { int run(CommandSourceStack source, VillageManager village, ServerLevel level, Newcomer who); }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("letters").requires(source -> source.hasPermission(2))
                .then(Commands.literal("state").executes(ctx -> run(ctx, null, LettersCommands::state)))
                .then(Commands.literal("openall").executes(ctx -> run(ctx, null, LettersCommands::openAll)))
                .then(Commands.literal("letter").then(job(LettersCommands::letter)))
                .then(Commands.literal("come").then(job(LettersCommands::come))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> job(Deed deed) {
        return Commands.argument("job", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        Arrays.stream(Newcomer.values()).map(who -> who.name().toLowerCase(java.util.Locale.ROOT)), builder))
                .executes(ctx -> {
                    Newcomer who = Newcomer.forJob(StringArgumentType.getString(ctx, "job").toUpperCase(java.util.Locale.ROOT));
                    if (who == null) {
                        ctx.getSource().sendFailure(Component.literal("Nobody writes letters for that job."));
                        return 0;
                    }
                    return run(ctx, who, deed);
                });
    }

    private static int run(CommandContext<CommandSourceStack> ctx, @Nullable Newcomer who, Deed deed) {
        CommandSourceStack source = ctx.getSource();
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Component.literal("Stand in the village first (or near its Town Hall)."));
            return 0;
        }
        return deed.run(source, village, source.getLevel(), who);
    }

    @Nullable
    private static VillageManager villageAt(CommandSourceStack source) {
        BlockPos pos = BlockPos.containing(source.getPosition());
        VillageManager nearest = null;
        double best = NEAR_BLOCKS * NEAR_BLOCKS;
        for (VillageManager village : VillageManagerRegistry.get(source.getServer()).all()) {
            if (village == VillageManager.INSTANCE || village.getLevel() != source.getLevel()) continue;
            if (village.contains(pos)) return village;
            double far = village.getBellPos().distSqr(pos);
            if (far >= best) continue;
            best = far;
            nearest = village;
        }
        return nearest;
    }

    private static int openAll(CommandSourceStack source, VillageManager village, ServerLevel level, Newcomer nobody) {
        int opened = OpenJobs.openAll(village, level);
        source.sendSuccess(() -> Component.literal("Every job of this village is open now (" + opened
                + " new). People can still write and visit."), true);
        return 1;
    }

    private static int letter(CommandSourceStack source, VillageManager village, ServerLevel level, Newcomer who) {
        LettersData data = LettersData.get(level.getServer());
        boolean brings = BuildingSale.brings(village, level, who);
        boolean hangs = data.of(village).hang(who);
        data.setDirty();
        if (hangs && brings) BuildingSale.tellNew(village, level, who);
        VillageBoards.changed(village, level);
        source.sendSuccess(() -> Component.literal(hangs ? "A letter from " + who.fullName() + " hangs on the board."
                : "No room, or they were met or have written already."), false);
        return hangs ? 1 : 0;
    }

    private static int come(CommandSourceStack source, VillageManager village, ServerLevel level, Newcomer who) {
        VillageLetters letters = LettersData.get(level.getServer()).of(village);
        if (village.getGraph() == null || letters.isVisiting(who)) {
            source.sendFailure(Component.literal(who.fullName() + " is here already, or the village is still being read."));
            return 0;
        }
        NomadEntity npc = village.nomads().spawnNewcomer(level, who, true);
        if (npc == null) {
            source.sendFailure(Component.literal("No free spot to come in."));
            return 0;
        }
        boolean brings = BuildingSale.brings(village, level, who);
        letters.arrived(who, npc.getUUID(), TravelerLifecycleRules.dayIndex(level.getDayTime()));
        LettersData.get(level.getServer()).setDirty();
        if (brings) BuildingSale.tellNew(village, level, who);
        source.sendSuccess(() -> Component.literal(who.fullName() + " is on the way from " + npc.blockPosition().toShortString() + "."), false);
        return 1;
    }

    private static int state(CommandSourceStack source, VillageManager village, ServerLevel level, Newcomer nobody) {
        VillageLetters letters = LettersData.get(level.getServer()).of(village);
        StringBuilder text = new StringBuilder("Letters: ").append(letters.letters()).append("\nInvited:");
        letters.invitations().forEach((who, one) -> text.append(' ').append(who).append(' ')
                .append(Integer.bitCount(one.metBits())).append('/').append(who.wishes().size())
                .append(one.comesOn() < 0 ? "" : " comes on day " + one.comesOn()));
        text.append("\nOpen:");
        for (Newcomer who : Newcomer.values()) if (letters.isOpen(who)) text.append(' ').append(who).append('=').append(letters.whyOpen(who));
        text.append("\nBuildings on sale:");
        for (Newcomer who : Newcomer.values()) {
            if (who.brings() != null && letters.sells(who)) text.append(' ').append(who.brings()).append(letters.broughtQuietly.contains(who) ? "=had" : "=new");
        }
        text.append("\nHere:");
        for (Newcomer who : Newcomer.values()) {
            UUID id = letters.visitor(who);
            if (id == null) continue;
            text.append(' ').append(who).append(level.getEntity(id) instanceof NomadEntity npc && npc.visit() != null
                    ? " " + npc.visit().state() + " at " + npc.blockPosition().toShortString() : " (not loaded)");
        }
        text.append("\nSize ").append(letters.size()).append(", met ").append(letters.metCount()).append(", wanted ").append(letters.wanted());
        source.sendSuccess(() -> Component.literal(text.toString()), false);
        return 1;
    }
}
