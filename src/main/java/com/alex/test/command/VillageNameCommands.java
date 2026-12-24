package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.names.VillageNames;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import com.alex.test.util.Legacy;

/**
 * {@code /village rename <new name>} names the village whose border you stand in; {@code /village rename} on its
 * own gives it back the name it was founded with ("Village of Evergreen"). For the village's owner and for operators (who can clear
 * a rude name anywhere). The Mayor's Village rules page does the same.
 * {@code /village founded} says when the village was founded; {@code /village founded <yyyy-mm-dd>} lets an operator
 * set it (a village owned before founding dates were kept counts from the day this version was installed).
 */
public final class VillageNameCommands {

    private VillageNameCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("rename")
                        .executes(ctx -> rename(ctx.getSource(), null))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> rename(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("founded")
                        .executes(ctx -> founded(ctx.getSource()))
                        .then(Commands.argument("date", StringArgumentType.greedyString())
                                .requires(source -> Legacy.hasPermission(source, 2))
                                .executes(ctx -> setFounded(ctx.getSource(), StringArgumentType.getString(ctx, "date"))))));
    }

    /** "The Village of Evergreen: founded on the 11th of November 2026. 19 days old." */
    private static int founded(CommandSourceStack source) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        Component name = VillageNames.get(village, VillageNames.Form.TITLE);
        Component line = com.alex.test.village.names.FoundedDate.line(VillageNames.foundedAt(village),
                VillageNames.foundedDateOnly(village));
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.founded.show", "%1$s: %2$s", name, line), false);
        return 1;
    }

    /** An operator sets the founding date: a real day, not in the future. */
    private static int setFounded(CommandSourceStack source, String typed) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        java.time.LocalDate day;
        try {
            day = java.time.LocalDate.parse(typed.strip());
        } catch (java.time.format.DateTimeParseException bad) {
            source.sendFailure(Tr.c("chat.dynamicvillages.founded.bad_date",
                    "Write the date as year-month-day, like 2026-11-11."));
            return 0;
        }
        if (day.isAfter(java.time.LocalDate.now())) {
            source.sendFailure(Tr.c("chat.dynamicvillages.founded.future", "The founding date can't be in the future."));
            return 0;
        }
        // A calendar day: every player sees the date typed, whatever their time zone.
        VillageNames.setFoundedDay(village, day);
        long millis = VillageNames.foundedAt(village);
        Component name = VillageNames.get(village, VillageNames.Form.TITLE);
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.founded.set", "%1$s: %2$s", name,
                com.alex.test.village.names.FoundedDate.line(millis, true)), true);
        return 1;
    }

    private static int rename(CommandSourceStack source, @Nullable String name) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        Component refused = VillageNames.rename(source.getServer(), source.getPlayer(), village, name);
        if (refused != null) {
            source.sendFailure(refused);
            return 0;
        }
        // A player stands in the village, so the village's own line ("[Village] Anna renamed the village to ...")
        // already told them; only the console (or a command block) gets an answer of its own.
        if (source.getPlayer() != null) return 1;
        Component now = VillageNames.get(village, VillageNames.Form.TITLE);
        source.sendSuccess(() -> name == null || name.isBlank()
                ? Tr.c("chat.dynamicvillages.name.reset_done", "The village is called %s again.", now)
                : Tr.c("chat.dynamicvillages.name.renamed_done", "The village is now called %s.", now), true);
        return 1;
    }

    /** The village whose border holds the command's spot, running or paused; null for none. */
    @Nullable
    private static VillageManager villageAt(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        for (VillageManager village : VillageManagerRegistry.get(source.getServer()).all()) {
            if (village.getLevel() != level || village.getBellPos() == null) continue;
            if (village.contains(pos)) return village;
        }
        return null;
    }
}
