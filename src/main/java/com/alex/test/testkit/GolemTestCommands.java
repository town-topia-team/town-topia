package com.alex.test.testkit;

import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.golem.AncientFinds;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.Frost;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.SnowMove;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.CopperMove;
import com.alex.test.village.golem.copper.CopperPatina;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.golem.VillageSnowGolem;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The nearest iron golem, on demand.
 *
 * <pre>
 *   /vtest golem play FLOWER_OFFER   starts a move; one with a hold stays there until it is let go
 *   /vtest golem release | stop      lets the move play out | breaks it off
 *   /vtest golem flower | visit      it gives a flower | goes through a door as soon as it can, whatever the hour
 *   /vtest golem waker DRUID       marks and gift of a Druid, a MAGE or NONE, as if that magic had woken it
 *   /vtest golem helper BARD        the same for who lent a hand: BLACKSMITH, ENCHANTER, CLERIC, BARD or NONE
 *   /vtest golem info                its village, friend, flower and where it is
 *   /vtest golem snow THROW_OVER     the nearest village snow golem plays that move
 *   /vtest golem freeze              ice round the nearest monster
 *   /vtest golem piece               the next block a Delver of this village digs, 4 deep or more, holds a piece of the old golem
 *   /vtest golem pieces              all its pieces are there, the Sculptor can begin
 * </pre>
 */
final class GolemTestCommands {

    private static final double RANGE = 64;

    private GolemTestCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("golem")
                .then(Commands.literal("play").then(Commands.argument("move", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(GolemMove.values()).map(Enum::name), builder))
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "move");
                            for (GolemMove move : GolemMove.values())
                                if (move.name().equalsIgnoreCase(name)) return with(ctx, "plays " + name, golem -> golem.play(move));
                            ctx.getSource().sendFailure(Component.literal("[vtest] no such move: " + name));
                            return 0;
                        })))
                .then(Commands.literal("release").executes(ctx -> with(ctx, "lets go", VillageGolem::release)))
                .then(Commands.literal("stop").executes(ctx -> with(ctx, "stops", VillageGolem::stop)))
                .then(Commands.literal("flower").executes(ctx -> with(ctx, "gives a flower", golem -> golem.wish(VillageGolem.Wish.FLOWER))))
                .then(Commands.literal("visit").executes(ctx -> with(ctx, "goes indoors", golem -> golem.wish(VillageGolem.Wish.VISIT))))
                .then(Commands.literal("logs").executes(ctx -> with(ctx, "goes along with a Lumberjack", golem -> golem.wish(VillageGolem.Wish.LOGS))))
                .then(Commands.literal("waker").then(Commands.argument("who", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(GolemWaker.values()).map(Enum::name), builder))
                        .executes(ctx -> {
                            GolemWaker waker = GolemWaker.byName(StringArgumentType.getString(ctx, "who").toUpperCase(java.util.Locale.ROOT));
                            return with(ctx, "woken by " + waker, golem -> golem.setMaking(waker, golem.helper(), golem.seams()));
                        })))
                .then(Commands.literal("helper").then(Commands.argument("who", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(GolemHelper.values()).map(Enum::name), builder))
                        .executes(ctx -> {
                            GolemHelper helper = GolemHelper.byName(StringArgumentType.getString(ctx, "who").toUpperCase(java.util.Locale.ROOT));
                            return with(ctx, "helped by " + helper, golem -> golem.setMaking(golem.waker(), helper, golem.seams()));
                        })))
                .then(Commands.literal("snow").then(Commands.argument("move", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(SnowMove.values()).map(Enum::name), builder))
                        .executes(ctx -> snow(ctx, StringArgumentType.getString(ctx, "move")))))
                .then(Commands.literal("copper").then(Commands.argument("move", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(CopperMove.values()).map(Enum::name), builder))
                        .executes(ctx -> copper(ctx, StringArgumentType.getString(ctx, "move")))))
                .then(Commands.literal("day").executes(ctx -> day(ctx, com.alex.test.village.golem.day.GolemCalendar.Game.TUG, null))
                        .then(Commands.literal("golem").executes(ctx -> day(ctx, com.alex.test.village.golem.day.GolemCalendar.Game.TUG, false)))
                        .then(Commands.literal("villagers").executes(ctx -> day(ctx, com.alex.test.village.golem.day.GolemCalendar.Game.TUG, true)))
                        .then(Commands.literal("snow").executes(ctx -> day(ctx, com.alex.test.village.golem.day.GolemCalendar.Game.SNOW, null))))
                .then(Commands.literal("green").executes(GolemTestCommands::green))
                .then(Commands.literal("freeze").executes(GolemTestCommands::freeze))
                .then(Commands.literal("piece").executes(ctx -> pieces(ctx, false)))
                .then(Commands.literal("pieces").executes(ctx -> pieces(ctx, true)))
                .then(Commands.literal("info").executes(ctx -> with(ctx, "", golem -> { })));
    }

    /** A golem day begins now, in the village the command is given in; who wins may be said beforehand. */
    private static int day(CommandContext<CommandSourceStack> ctx, com.alex.test.village.golem.day.GolemCalendar.Game game, @javax.annotation.Nullable Boolean villagersWin) {
        net.minecraft.server.level.ServerLevel level = ctx.getSource().getLevel();
        com.alex.test.village.VillageManager village = com.alex.test.village.VillageManagerRegistry.get(level.getServer()).findVillageAt(level, net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()));
        String trouble = village == null ? "no village here" : com.alex.test.village.golem.day.GolemDay.startNow(level, village, game, villagersWin);
        if (trouble != null) {
            ctx.getSource().sendFailure(Component.literal("[vtest] no golem game: " + trouble));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[vtest] golem game begun"), true);
        return 1;
    }

    /** The nearest village snow golem plays one of its moves. */
    private static int snow(CommandContext<CommandSourceStack> ctx, String name) {
        SnowGolem nearest = nearest(ctx, SnowGolem.class, VillageSnowGolem::isOurs);
        SnowMove move = Arrays.stream(SnowMove.values()).filter(one -> one.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (nearest == null || move == null) {
            ctx.getSource().sendFailure(Component.literal("[vtest] " + (move == null ? "no such move: " + name : "no village snow golem near")));
            return 0;
        }
        VillageSnowGolem.of(nearest).play(move);
        ctx.getSource().sendSuccess(() -> Component.literal("[vtest] snow golem plays " + move + ", woken by " + VillageSnowGolem.of(nearest).waker()), false);
        return 1;
    }

    /** The nearest copper golem plays one of its moves. */
    private static int copper(CommandContext<CommandSourceStack> ctx, String name) {
        CopperGolemEntity nearest = nearest(ctx, CopperGolemEntity.class, one -> true);
        CopperMove move = Arrays.stream(CopperMove.values()).filter(one -> one.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (nearest == null || move == null) {
            ctx.getSource().sendFailure(Component.literal("[vtest] " + (move == null ? "no such move: " + name : "no copper golem near")));
            return 0;
        }
        nearest.play(move);
        return 1;
    }

    /** Ten days of weather for the nearest copper golem: one step greener, and after the last one a statue. */
    private static int green(CommandContext<CommandSourceStack> ctx) {
        CopperGolemEntity nearest = nearest(ctx, CopperGolemEntity.class, one -> true);
        if (nearest == null) return 0;
        nearest.grow(CopperPatina.STEP_TICKS * 2);
        ctx.getSource().sendSuccess(() -> Component.literal("[vtest] copper golem is " + nearest.age() + (nearest.isFrozenStiff() ? ", frozen" : "")), false);
        return 1;
    }

    /** Ice round the nearest monster, as from a Mage's snow golem. */
    private static int pieces(CommandContext<CommandSourceStack> ctx, boolean all) {
        ServerLevel level = ctx.getSource().getLevel();
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, BlockPos.containing(ctx.getSource().getPosition()));
        if (village == null) {
            ctx.getSource().sendFailure(Component.literal("[vtest] no village here"));
            return 0;
        }
        GolemBook book = GolemBook.get(level.getServer());
        if (all) while (book.digDeep(village.getVillageId(), 0, 0, "Tester", VillageDays.dayIndex(level.getDayTime())) != null) { }
        else book.dugDeepAway(village.getVillageId(), AncientFinds.SURE_AT);
        int have = AncientFinds.count(book.ancientPieces(village.getVillageId()));
        ctx.getSource().sendSuccess(() -> Component.literal("[vtest] old golem: " + have + " of 5 pieces" + (all ? "" : ", the next deep block holds one")), false);
        return 1;
    }

    private static int freeze(CommandContext<CommandSourceStack> ctx) {
        Mob nearest = nearest(ctx, Mob.class, one -> one instanceof Enemy);
        boolean did = nearest != null && Frost.freeze(ctx.getSource().getLevel(), nearest, SculptorBalance.FREEZE_TICKS_MAGE, true);
        ctx.getSource().sendSuccess(() -> Component.literal("[vtest] " + (did ? "froze " + nearest.getName().getString() : "nobody froze")), false);
        return did ? 1 : 0;
    }

    private static <T extends Mob> T nearest(CommandContext<CommandSourceStack> ctx, Class<T> kind, Predicate<T> which) {
        CommandSourceStack source = ctx.getSource();
        return source.getLevel().getEntitiesOfClass(kind, AABB.ofSize(source.getPosition(), RANGE * 2, RANGE * 2, RANGE * 2), one -> one.isAlive() && which.test(one))
                .stream().min(Comparator.comparingDouble(one -> one.distanceToSqr(source.getPosition()))).orElse(null);
    }

    private static int with(CommandContext<CommandSourceStack> ctx, String what, Consumer<VillageGolem> does) {
        CommandSourceStack source = ctx.getSource();
        IronGolem nearest = source.getLevel().getEntitiesOfClass(IronGolem.class, AABB.ofSize(source.getPosition(), RANGE * 2, RANGE * 2, RANGE * 2))
                .stream().filter(IronGolem::isAlive).min(Comparator.comparingDouble(golem -> golem.distanceToSqr(source.getPosition()))).orElse(null);
        if (nearest == null) {
            source.sendFailure(Component.literal("[vtest] no iron golem within " + (int) RANGE + " blocks"));
            return 0;
        }
        VillageGolem golem = VillageGolem.of(nearest);
        does.accept(golem);
        source.sendSuccess(() -> Component.literal("[vtest] golem " + what + " | " + golem.describe()), false);
        return 1;
    }
}
