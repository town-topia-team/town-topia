package com.alex.test.testkit;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.LibraryActivity;
import com.alex.test.village.brain.LibraryMoves;
import com.alex.test.village.brain.LibraryPlan;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.LibraryBuilding;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * An evening at the library at any hour. The visits teach nothing and are not written in the diary; hunger, danger and a
 * player's screen still call them away as always.
 *
 * <pre>
 *   /vtest library start [any|funny|scary|adventure|sad|clever|dull] [how many]   the nearest villagers go and read, two minutes
 *   /vtest library pair      the two nearest take two chairs side by side and look into one book
 *   /vtest library info      what every reader is at
 *   /vtest library stop      the test readers shut their books and put them back
 * </pre>
 */
final class LibraryTestCommands {
    private LibraryTestCommands() {}

    /** How far from the caller villagers are looked for, how long a test visit is, and how many read unless said. */
    private static final double RANGE = 128.0;
    private static final int VISIT_TICKS = 2400, PAIR_TICKS = 3600, READERS = 3;

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("library")
                .then(Commands.literal("start").executes(ctx -> start(ctx, "any", READERS))
                        .then(Commands.argument("book", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(books(), builder))
                                .executes(ctx -> start(ctx, StringArgumentType.getString(ctx, "book"), READERS))
                                .then(Commands.argument("readers", IntegerArgumentType.integer(1, 30))
                                        .executes(ctx -> start(ctx, StringArgumentType.getString(ctx, "book"),
                                                IntegerArgumentType.getInteger(ctx, "readers"))))))
                .then(Commands.literal("pair").executes(LibraryTestCommands::pair))
                .then(Commands.literal("info").executes(LibraryTestCommands::info))
                .then(Commands.literal("stop").executes(LibraryTestCommands::stop));
    }

    private static List<String> books() {
        List<String> names = new ArrayList<>(List.of("any"));
        for (LibraryMoves.Kind kind : LibraryMoves.Kind.values()) names.add(kind.name().toLowerCase(Locale.ROOT));
        return names;
    }

    private static int start(CommandContext<CommandSourceStack> ctx, String book, int readers) {
        LibraryMoves.Kind kind = LibraryMoves.Kind.named(book);
        if (kind == null && !book.equals("any")) return err(ctx, "no such book: one of " + String.join(", ", books()));
        Place place = place(ctx);
        if (place == null) return err(ctx, "no valid library in a village with villagers within " + (int) RANGE + " blocks");
        LibraryMoves.Kind[] kinds = LibraryMoves.Kind.values();
        int sent = 0;
        for (VillagerModel model : place.people()) {
            if (sent == readers) break;
            LibraryMoves.Kind his = kind != null ? kind : kinds[(int) (ctx.getSource().getLevel().getGameTime() + sent) % kinds.length];
            model.brain().forceActivity(LibraryActivity.staged(place.library(), LibraryPlan.Action.READ, his, VISIT_TICKS));
            sent++;
        }
        return ok(ctx, sent + " villagers go to the library at " + place.library().getDoorPos().toShortString()
                + " and read for two minutes; /vtest library stop ends it");
    }

    private static int pair(CommandContext<CommandSourceStack> ctx) {
        Place place = place(ctx);
        if (place == null) return err(ctx, "no valid library in a village with villagers within " + (int) RANGE + " blocks");
        if (place.people().size() < 2) return err(ctx, "there must be two villagers");
        VillagerModel first = place.people().get(0), second = place.people().get(1);
        List<VillageChairs.Chair> chairs = LibraryActivity.chairsFor(context(place, first, ctx), place.library());
        for (VillageChairs.Chair chair : chairs) for (VillageChairs.Chair next : chairs) {
            if (next.front() != chair.front() || !next.pos().equals(chair.pos().relative(chair.front().getClockWise()))) continue;
            if (!VillageChairs.isFreeFor(ctx.getSource().getLevel(), chair.pos(), first.puppet().getUUID())
                    || !VillageChairs.isFreeFor(ctx.getSource().getLevel(), next.pos(), second.puppet().getUUID())) continue;
            // Two funny books: each has one scene of its own to bring, the others two, and those may leave no time for the shared page.
            LibraryActivity one = LibraryActivity.staged(place.library(), LibraryPlan.Action.READ, LibraryMoves.Kind.FUNNY, PAIR_TICKS);
            LibraryActivity two = LibraryActivity.staged(place.library(), LibraryPlan.Action.READ, LibraryMoves.Kind.FUNNY, PAIR_TICKS);
            one.pairsUpOn(chair.pos());
            two.pairsUpOn(next.pos());
            first.brain().forceActivity(one);
            second.brain().forceActivity(two);
            return ok(ctx, "two villagers take the chairs at " + chair.pos().toShortString() + " and " + next.pos().toShortString()
                    + " and look into one book soon after both read");
        }
        return err(ctx, "the library has no two free chairs side by side, facing the same way, with a bookshelf in view");
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        List<String> lines = new ArrayList<>();
        for (VillagerModel model : readers(ctx, false))
            lines.add(StateDump.shortId(model.npcId) + ": "
                    + ((LibraryActivity) model.brain().currentActivity()).describe(ctx.getSource().getLevel().getGameTime()));
        return lines.isEmpty() ? err(ctx, "nobody is at a library within " + (int) RANGE + " blocks") : ok(ctx, String.join("\n", lines));
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        List<VillagerModel> readers = readers(ctx, true);
        for (VillagerModel model : readers)
            ((LibraryActivity) model.brain().currentActivity()).endStaged(ctx.getSource().getLevel().getGameTime());
        return readers.isEmpty() ? err(ctx, "nobody is on a test visit") : ok(ctx, readers.size() + " readers finish and put their books back");
    }

    private static List<VillagerModel> readers(CommandContext<CommandSourceStack> ctx, boolean stagedOnly) {
        List<VillagerModel> out = new ArrayList<>();
        for (VillageManager village : VillageManagerRegistry.get(ctx.getSource().getServer()).all())
            for (VillagerModel model : near(ctx, village))
                if (model.brain().currentActivity() instanceof LibraryActivity visit && (!stagedOnly || visit.isStaged())) out.add(model);
        return out;
    }

    /** A library, and the villagers of its village, the nearest first. */
    private record Place(VillageManager village, LibraryBuilding library, List<VillagerModel> people) {}

    @Nullable
    private static Place place(CommandContext<CommandSourceStack> ctx) {
        Place best = null;
        double nearest = RANGE * RANGE;
        Vec3 from = ctx.getSource().getPosition();
        for (VillageManager village : VillageManagerRegistry.get(ctx.getSource().getServer()).all()) {
            List<VillagerModel> people = near(ctx, village);
            if (people.isEmpty()) continue;
            for (Building building : village.getBuildings()) {
                double far = building.getDoorPos().distToCenterSqr(from);
                if (!(building instanceof LibraryBuilding library) || !library.isValid() || far >= nearest) continue;
                nearest = far;
                best = new Place(village, library, people);
            }
        }
        return best;
    }

    private static List<VillagerModel> near(CommandContext<CommandSourceStack> ctx, VillageManager village) {
        Vec3 from = ctx.getSource().getPosition();
        List<VillagerModel> out = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive() && npc.level() == ctx.getSource().getLevel() && npc.distanceToSqr(from) < RANGE * RANGE) out.add(model);
        }
        out.sort(Comparator.comparingDouble(model -> model.puppet().distanceToSqr(from)));
        return out;
    }

    private static Activity.Context context(Place place, VillagerModel model, CommandContext<CommandSourceStack> ctx) {
        return new Activity.Context(model.brain(), model, place.village(), ctx.getSource().getLevel(), model.puppet());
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
