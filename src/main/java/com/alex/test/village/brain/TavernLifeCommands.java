package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;

/**
 * {@code /vtest tavern ...}: try the livelier tavern's pieces on the villager nearest you, any time of day,
 * no tavern needed (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md).
 *
 * <p>{@code /vtest tavern tankard}: the nearest adult villager holds a tankard for 60 s (round 1). Tune how it
 * sits in the fist with the client command {@code /helditem tankard offset|rotation|scale ...}.
 *
 * <p>{@code /vtest tavern play sip|look|laugh}: the nearest villager plays that doing now, on a chair or standing
 * (round 2); adults get a tankard for it. No sound here: the tavern tick plays those.
 * Round 3 adds {@code story|leanback|chin|yawn|doze} (leanback, chin and doze on a chair only). A mood (leanback, chin)
 * loops until {@code /vtest tavern play end} sits the villager up (or a safety stop after 70 s).
 *
 * <p>{@code /vtest tavern cheers}: the two nearest adult villagers toast each other now (round 4), if they sit on chairs side
 * by side or facing each other up to 3 blocks apart, or stand on neighbouring tile middles (they are turned to face).
 * No clink or swallow here: the tavern tick plays those.
 *
 * <p>{@code /vtest tavern toast|clap}: as if a song just ended at the nearest guest's tavern (round 5).
 *
 * <p>{@code /vtest tavern wrestle}: the two nearest adults, seated on chairs facing each other with one table block between,
 * set their tankards down and lock hands (round 7); they strain until {@code /vtest tavern wrestle end} (a random winner
 * slams), or a 15 s safety stop. In a tavern at night the bout picks its own guests and ends by itself.
 *
 * <p>{@code /vtest tavern dice}: a whole dice game, with sounds, for the villagers seated round the table of the nearest seated
 * adult (round 8, two to four players); {@code /vtest tavern dice end} breaks it off. {@code /vtest tavern play dice}: one throw alone.
 */
public final class TavernLifeCommands {

    /** How far from you the villager may be. */
    private static final double REACH = 16.0;
    private static final int TANKARD_TEST_TICKS = 1200;

    private TavernLifeCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("tavern")
                .then(Commands.literal("tankard").executes(TavernLifeCommands::tankard))
                .then(Commands.literal("cheers").executes(TavernLifeCommands::cheers))
                .then(Commands.literal("wrestle").executes(TavernLifeCommands::wrestle)
                        .then(Commands.literal("end").executes(TavernLifeCommands::wrestleEnd)))
                .then(Commands.literal("dice").executes(TavernLifeCommands::dice)
                        .then(Commands.literal("end").executes(TavernLifeCommands::diceEnd)))
                .then(Commands.literal("toast").executes(c -> songEnd(c, true)))
                .then(Commands.literal("clap").executes(c -> songEnd(c, false)))
                .then(Commands.literal("info").executes(TavernLifeCommands::info))
                .then(Commands.literal("reset").executes(TavernLifeCommands::reset))
                .then(Commands.literal("play")
                        .then(Commands.literal("sip").executes(c -> play(c, VillagerAnimationState.TAVERN_SIP)))
                        .then(Commands.literal("look").executes(c -> play(c, VillagerAnimationState.TAVERN_LOOK)))
                        .then(Commands.literal("laugh").executes(c -> play(c, VillagerAnimationState.TAVERN_LAUGH)))
                        .then(Commands.literal("story").executes(c -> play(c, VillagerAnimationState.TAVERN_STORY)))
                        .then(Commands.literal("leanback").executes(c -> play(c, VillagerAnimationState.TAVERN_LEAN_BACK)))
                        .then(Commands.literal("chin").executes(c -> play(c, VillagerAnimationState.TAVERN_CHIN)))
                        .then(Commands.literal("yawn").executes(c -> play(c, VillagerAnimationState.TAVERN_YAWN)))
                        .then(Commands.literal("doze").executes(c -> play(c, VillagerAnimationState.TAVERN_DOZE)))
                        .then(Commands.literal("toast").executes(c -> play(c, VillagerAnimationState.TAVERN_TOAST)))
                        .then(Commands.literal("clap").executes(c -> play(c, VillagerAnimationState.TAVERN_CLAP)))
                        .then(Commands.literal("counter").executes(c -> play(c, VillagerAnimationState.TAVERN_COUNTER_LEAN)))
                        .then(Commands.literal("raise").executes(c -> play(c, VillagerAnimationState.TAVERN_RAISE)))
                        .then(Commands.literal("dice").executes(c -> play(c, VillagerAnimationState.TAVERN_DICE_THROW)))
                        .then(Commands.literal("end").executes(TavernLifeCommands::endMood)));
    }

    private static int tankard(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        NpcEntity npc = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && TavernLife.mayHoldTankard(n))
                .stream().min(Comparator.comparingDouble(n -> n.distanceToSqr(player))).orElse(null);
        if (npc == null) return fail(ctx, "no adult villager within " + (int) REACH + " blocks");
        TavernLife.holdTankard(npc, level.getGameTime() + TANKARD_TEST_TICKS);
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + npc.getName().getString()
                + " holds a tankard for 60 s (tune it with /helditem tankard)"), false);
        return 1;
    }

    private static int play(CommandContext<CommandSourceStack> ctx, VillagerAnimationState doing) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        NpcEntity npc = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH), NpcEntity::isAlive)
                .stream().min(Comparator.comparingDouble(n -> n.distanceToSqr(player))).orElse(null);
        if (npc == null) return fail(ctx, "no villager within " + (int) REACH + " blocks");
        if (TavernLife.chairOnly(doing) && !npc.isChairSeated())
            return fail(ctx, doing.name().toLowerCase(java.util.Locale.ROOT) + " plays on a chair only; " + npc.getName().getString() + " is standing");
        if (TavernLife.standOnly(doing) && npc.isChairSeated())
            return fail(ctx, doing.name().toLowerCase(java.util.Locale.ROOT) + " plays standing only; " + npc.getName().getString() + " is on a chair");
        if (doing == VillagerAnimationState.TAVERN_COUNTER_LEAN) {   // side-on to a counter beside it, if there is one
            TavernTables.CounterSpot spot = TavernTables.spotAt(level, npc.blockPosition());
            if (spot != null) TavernMoments.settleOnTile(npc, spot.yaw());
        }
        int ticks = (int) VillagerAnimationState.getDuration(doing);
        TavernLife.holdTankard(npc, level.getGameTime() + ticks + 40);
        if (doing == VillagerAnimationState.TAVERN_DICE_THROW) npc.setTavernDie(1 + npc.getRandom().nextInt(6), 0);
        TavernLife.playNow(npc, doing);
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + npc.getName().getString() + " plays "
                + doing.name().toLowerCase(java.util.Locale.ROOT) + (npc.isChairSeated() ? " (seated)" : " (standing)")), false);
        return 1;
    }

    /**
     * As if a song just ended at the tavern of the nearest settled guest: its room raises a toast or claps (round 5),
     * whatever the gaps and chances. Guests doing something else sit it out, as after a real song.
     */
    private static int songEnd(CommandContext<CommandSourceStack> ctx, boolean toast) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        Activity.Context guest = nearestGuest(ctx, player);
        if (guest == null) return fail(ctx, NO_GUEST);
        TavernMoments.forceSongEnd(((EveningActivity) guest.brain().currentActivity()).venue().getItemFrameId(), level.getGameTime(), toast);
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: song ended, the room " + (toast ? "raises a toast" : "claps")
                + " (guests settled 10 s and free)"), false);
        return 1;
    }

    private static final String NO_GUEST = "no villager is settled at a tavern here (stand in a village in the evening, once guests have sat down)";

    /** The nearest villager settled at a tavern of the village the player stands in, as its own tick context; null for none. */
    @javax.annotation.Nullable
    private static Activity.Context nearestGuest(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        ServerLevel level = ctx.getSource().getLevel();
        com.alex.test.village.VillageManager village = com.alex.test.village.VillageManagerRegistry.get(ctx.getSource().getServer())
                .findVillageAt(level, player.blockPosition());
        if (village == null) return null;
        com.alex.test.village.VillagerModel nearest = null;
        double best = Double.MAX_VALUE;
        for (com.alex.test.village.VillagerModel m : village.getVillagers()) {
            NpcEntity npc = m.puppet();
            if (npc == null || !(m.brain().currentActivity() instanceof EveningActivity e) || e.mode() != EveningActivity.Mode.TAVERN
                    || e.venue() == null || !e.isHangingAround()) continue;
            double d = npc.distanceToSqr(player);
            if (d < best) { best = d; nearest = m; }
        }
        return nearest == null ? null : new Activity.Context(nearest.brain(), nearest, village, level, nearest.puppet());
    }

    /** What the nearest tavern could do right now, and what each thing still waits for. */
    private static int info(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        Activity.Context guest = nearestGuest(ctx, player);
        if (guest == null) return fail(ctx, NO_GUEST);
        com.alex.test.village.building.Building venue = ((EveningActivity) guest.brain().currentActivity()).venue();
        java.util.List<String> lines = new java.util.ArrayList<>(TavernMoments.describe(guest, venue));
        lines.add(EveningActivity.standingLine(guest, venue));      // standing guests plan R2: room to stand tonight
        lines.addAll(TavernMoments.sitStand(guest, venue));         // standing guests plan R1: sitting vs standing happiness
        lines.addAll(TavernTables.layout(guest.level(), venue));   // 12-21 plan R1: what the room allows,
        lines.addAll(TavernLife.played());                          // and what actually played tonight
        for (String line : lines)
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    /** The nearest tavern waits for nothing, and everyone may wrestle and play dice again tonight. */
    private static int reset(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        Activity.Context guest = nearestGuest(ctx, player);
        if (guest == null) return fail(ctx, NO_GUEST);
        TavernMoments.resetWaits(guest.level(), ((EveningActivity) guest.brain().currentActivity()).venue());
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: all waits cleared; cheers, arm wrestling and dice may start within seconds"), false);
        return 1;
    }

    /** The two nearest adults toast each other, if they are placed for it ({@link TavernTables}). */
    private static int cheers(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        java.util.List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && TavernLife.mayHoldTankard(n))
                .stream().sorted(Comparator.comparingDouble(n -> n.distanceToSqr(player))).limit(2).toList();
        if (near.size() < 2) return fail(ctx, "needs two adult villagers within " + (int) REACH + " blocks");
        NpcEntity a = near.get(0), b = near.get(1);
        TavernTables.Match m = TavernTables.match(level, a, b);
        if (m == null) return fail(ctx, a.getName().getString() + " and " + b.getName().getString() + " are not placed for a toast: chairs side by"
                + " side facing the same way, chairs facing each other up to 3 blocks apart, or standing on neighbouring tile middles");
        if (m.standing()) {
            TavernMoments.settleOnTile(a, m.yawA());
            TavernMoments.settleOnTile(b, m.yawB());
        }
        long until = level.getGameTime() + (long) VillagerAnimationState.getDuration(m.forA()) + 40;
        TavernLife.holdTankard(a, until);
        TavernLife.holdTankard(b, until);
        TavernLife.playNow(a, m.forA());
        TavernLife.playNow(b, m.forB());
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + a.getName().getString() + " (" + name(m.forA()) + ") and "
                + b.getName().getString() + " (" + name(m.forB()) + ") toast"), false);
        return 1;
    }

    /** The two nearest adults lock hands across a table, if they sit exactly placed for it ({@link TavernTables#acrossTable}). */
    private static int wrestle(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        java.util.List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && TavernLife.mayHoldTankard(n))
                .stream().sorted(Comparator.comparingDouble(n -> n.distanceToSqr(player))).limit(2).toList();
        if (near.size() < 2) return fail(ctx, "needs two adult villagers within " + (int) REACH + " blocks");
        NpcEntity a = near.get(0), b = near.get(1);
        if (!TavernTables.acrossTable(level, a, b)) return fail(ctx, a.getName().getString() + " and " + b.getName().getString()
                + " are not placed for arm wrestling: both on chairs facing each other, exactly one table block between them");
        long until = level.getGameTime() + (long) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_WRESTLE) + 120;
        TavernLife.holdTankard(a, until);
        TavernLife.holdTankard(b, until);
        TavernLife.playNow(a, VillagerAnimationState.TAVERN_WRESTLE);
        TavernLife.playNow(b, VillagerAnimationState.TAVERN_WRESTLE);
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + a.getName().getString() + " and " + b.getName().getString()
                + " arm wrestle; /vtest tavern wrestle end to finish"), false);
        return 1;
    }

    /** The two nearest villagers straining in a bout finish it now: a random winner slams the other's hand down. */
    private static int wrestleEnd(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        java.util.List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && n.getAnimation() == VillagerAnimationState.TAVERN_WRESTLE)
                .stream().sorted(Comparator.comparingDouble(n -> n.distanceToSqr(player))).limit(2).toList();
        if (near.size() < 2) return fail(ctx, "no two villagers arm wrestling within " + (int) REACH + " blocks");
        boolean firstWins = level.getRandom().nextBoolean();
        NpcEntity winner = near.get(firstWins ? 0 : 1), loser = near.get(firstWins ? 1 : 0);
        winner.setAnimation(VillagerAnimationState.TAVERN_WRESTLE_WIN);
        loser.setAnimation(VillagerAnimationState.TAVERN_WRESTLE_LOSE);
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + winner.getName().getString() + " wins against "
                + loser.getName().getString()), false);
        return 1;
    }

    /** A dice game for everyone seated round the table of the nearest seated adult ({@link TavernTables#roundTable}). */
    private static int dice(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        ServerLevel level = ctx.getSource().getLevel();
        java.util.List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && n.isChairSeated() && TavernLife.mayHoldTankard(n))
                .stream().sorted(Comparator.comparingDouble(n -> n.distanceToSqr(player))).toList();
        if (near.isEmpty()) return fail(ctx, "no adult villager on a chair within " + (int) REACH + " blocks");
        java.util.List<NpcEntity> table = java.util.List.of();
        for (NpcEntity n : near) {
            table = TavernTables.roundTable(level, n, near);
            if (table.size() >= 2) break;
        }
        if (table.size() < 2) return fail(ctx, "needs two to four villagers on chairs round one table: the block right in front of each"
                + " chair the same full-height, bare table block (or one right beside it)");
        long ticks = TavernDice.startTest(level, table);
        int players = table.size();
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + players + " villagers play dice for " + ticks / 20
                + " s; /vtest tavern dice end to stop"), false);
        return 1;
    }

    /** Breaks off the nearest test dice game. */
    private static int diceEnd(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        boolean ended = ctx.getSource().getLevel().getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH), NpcEntity::isAlive)
                .stream().sorted(Comparator.comparingDouble(n -> n.distanceToSqr(player))).anyMatch(TavernDice::endTest);
        if (!ended) return fail(ctx, "no test dice game within " + (int) REACH + " blocks");
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: the dice game stops"), false);
        return 1;
    }

    private static String name(VillagerAnimationState s) {
        return s.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Sits the nearest villager up out of a mood (lean back, head in hand) with its sit-up clip. */
    private static int endMood(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return fail(ctx, "needs a player to run it");
        NpcEntity npc = ctx.getSource().getLevel().getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(REACH),
                        n -> n.isAlive() && TavernLife.moodEnd(n.getAnimation()) != null)
                .stream().min(Comparator.comparingDouble(n -> n.distanceToSqr(player))).orElse(null);
        if (npc == null) return fail(ctx, "no villager in a mood within " + (int) REACH + " blocks");
        npc.setAnimation(TavernLife.moodEnd(npc.getAnimation()));
        ctx.getSource().sendSuccess(() -> Component.literal("tavern: " + npc.getName().getString() + " sits up"), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String why) {
        ctx.getSource().sendFailure(Component.literal("tavern: " + why));
        return 0;
    }
}
