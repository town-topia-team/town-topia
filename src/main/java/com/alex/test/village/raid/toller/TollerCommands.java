package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.TollerPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.raid.TollerRaid;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * {@code /vtest toller ...} (he comes by these only so far):
 * <ul>
 * <li>{@code here}: he stands four blocks in front of you, facing you</li>
 * <li>{@code toll}: one toll now; {@code tolls}: he goes on tolling, eight beats apart, until you say it again</li>
 * <li>{@code delay <ms>}: feel a line that slow; {@code 0} ends it</li>
 * <li>{@code score}: your last ten blows on the bell; {@code score clear} forgets them</li>
 * <li>{@code walk}: he marches to the bell of the village you are in (or nearest to), eight beats of steps, four of tolling; again: he stops</li>
 * <li>{@code arrive [short]}: he climbs out of the ground ahead of you, with his fog; short: from the hood on, no camera shot</li>
 * <li>{@code raid [here]}: the whole of it: he rises outside the village (here: ahead of you) and marches on the bell; four CLANGs: he is beaten; half his way: he has won</li>
 * <li>{@code raid natural}: now, but as when he comes by himself: as hard as this village has got to, and it counts as his visit</li>
 * <li>{@code raid step <n> [here]}: the same as one of a village's later raids: from step 2 on his bell tears off and act two follows</li>
 * <li>{@code act 1|2}: into that act at once; {@code tear [own]}: his bell tears off now, struck off or by his own hands</li>
 * <li>{@code wave}: the other toll now, the one that sends a ring over the ground</li>
 * <li>{@code blow}: he hits back once now, as he does in a raid; you must be in survival; {@code blow sweep|slam|ring|fall|catch|under}: that one, in act two</li>
 * <li>{@code raid how}: how the raid stands</li>
 * <li>{@code call [name]}: he calls somebody without a toll; with a name that one, however far off</li>
 * <li>{@code gone}: takes every Toller near you away</li>
 * </ul>
 */
public final class TollerCommands {

    private static final double NEAR = 96;
    private static final int VILLAGE_NEAR = 200;

    private TollerCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("toller")
                .then(Commands.literal("here").executes(TollerCommands::here))
                .then(Commands.literal("toll").executes(ctx -> toll(ctx, TollerClip.TOLL)).then(Commands.literal("fake").executes(TollerCommands::fake)))
                .then(Commands.literal("today").executes(TollerCommands::today))
                .then(Commands.literal("comes").then(Commands.argument("fog", IntegerArgumentType.integer(0, 2)).then(Commands.argument("torn", IntegerArgumentType.integer(0, 3)).executes(TollerCommands::comes))))
                .then(Commands.literal("wave").executes(ctx -> toll(ctx, TollerClip.WAVE)))
                .then(Commands.literal("hush").executes(ctx -> toll(ctx, TollerClip.HUSH)))
                .then(Commands.literal("grave").executes(ctx -> toll(ctx, TollerClip.GRAVE)))
                .then(Commands.literal("silence").executes(TollerCommands::silence))
                .then(Commands.literal("blow").executes(ctx -> blow(ctx, null))
                        .then(Commands.literal("sweep").executes(ctx -> blow(ctx, TollerClip.CHAIN_SWEEP)))
                        .then(Commands.literal("slam").executes(ctx -> blow(ctx, TollerClip.CHAIN_SLAM)))
                        .then(Commands.literal("fall").executes(TollerCommands::fall))
                        .then(Commands.literal("catch").executes(ctx -> later(ctx, true)))
                        .then(Commands.literal("under").executes(ctx -> later(ctx, false)))
                        .then(Commands.literal("ring").executes(ctx -> blow(ctx, TollerClip.CHAIN_BOLT))))
                .then(Commands.literal("tolls").executes(TollerCommands::tolls))
                .then(Commands.literal("walk").executes(TollerCommands::walk))
                .then(Commands.literal("arrive").executes(ctx -> arrive(ctx, false)).then(Commands.literal("short").executes(ctx -> arrive(ctx, true))))
                .then(Commands.literal("raid").executes(ctx -> raid(ctx, false, 1)).then(Commands.literal("here").executes(ctx -> raid(ctx, true, 1)))
                        .then(Commands.literal("step").then(Commands.argument("step", IntegerArgumentType.integer(1, 9))
                                .executes(ctx -> raid(ctx, false, IntegerArgumentType.getInteger(ctx, "step")))
                                .then(Commands.literal("here").executes(ctx -> raid(ctx, true, IntegerArgumentType.getInteger(ctx, "step"))))))
                        .then(Commands.literal("natural").executes(TollerCommands::natural))
                        .then(Commands.literal("how").executes(TollerCommands::how)))
                .then(Commands.literal("call").executes(ctx -> call(ctx, null))
                        .then(Commands.argument("name", StringArgumentType.greedyString()).executes(ctx -> call(ctx, StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("act").then(Commands.argument("act", IntegerArgumentType.integer(1, 3)).executes(ctx -> act(ctx, IntegerArgumentType.getInteger(ctx, "act")))))
                .then(Commands.literal("tear").executes(ctx -> tear(ctx, false)).then(Commands.literal("own").executes(ctx -> tear(ctx, true))))
                .then(Commands.literal("gone").executes(TollerCommands::gone))
                .then(Commands.literal("delay").then(Commands.argument("ms", IntegerArgumentType.integer(0, 1000))
                        .executes(ctx -> delay(ctx, IntegerArgumentType.getInteger(ctx, "ms")))))
                .then(Commands.literal("music").then(Commands.literal("old").executes(ctx -> music(ctx, false, false))).then(Commands.literal("new").executes(ctx -> music(ctx, false, true)))
                        .then(Commands.literal("third").then(Commands.literal("old").executes(ctx -> music(ctx, true, false))).then(Commands.literal("new").executes(ctx -> music(ctx, true, true)))))
                .then(Commands.literal("score").executes(TollerCommands::score)
                        .then(Commands.literal("clear").executes(TollerCommands::clearScore)));
    }

    private static int here(CommandContext<CommandSourceStack> ctx) {
        return stand(ctx) == null ? 0 : say(ctx, "The Toller stands before you. /vtest toller toll, or tolls to go on and on. Hit the bell while it hangs low.");
    }

    /** A new one, four blocks in front of the player and facing them; null (and said why) when he cannot stand there. */
    @Nullable
    private static Toller stand(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = player(ctx);
        if (player == null) return null;
        ServerLevel level = ctx.getSource().getLevel();
        Toller toller = DynamicVillages.TOLLER.get().create(level);
        if (toller == null) return null;
        Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot()).scale(4);
        toller.moveTo(player.getX() + ahead.x, player.getY(), player.getZ() + ahead.z, player.getYRot() + 180, 0);
        toller.setYHeadRot(toller.getYRot());
        toller.setYBodyRot(toller.getYRot());
        if (!level.noCollision(toller)) {
            fail(ctx, "no room for him four blocks in front of you");
            return null;
        }
        level.addFreshEntity(toller);
        return toller;
    }

    /** A new one on the ground ahead of the player, as far off as there is room for him, facing them; null: nowhere. */
    @Nullable
    private static Toller ahead(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = player(ctx);
        if (player == null) return null;
        ServerLevel level = ctx.getSource().getLevel();
        Toller toller = DynamicVillages.TOLLER.get().create(level);
        if (toller == null) return null;
        for (double far = 9; far >= 4; far--) {
            Vec3 at = player.position().add(Vec3.directionFromRotation(0, player.getYRot()).scale(far));
            for (int up : new int[] {0, 1, -1, 2, -2, 3, -3}) {
                BlockPos feet = BlockPos.containing(at.x, player.getY() + up + 0.01, at.z);
                if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)) continue;
                toller.moveTo(at.x, feet.getY(), at.z, player.getYRot() + 180, 0);
                if (!level.noCollision(toller)) continue;
                toller.setYHeadRot(toller.getYRot());
                toller.setYBodyRot(toller.getYRot());
                return toller;
            }
        }
        fail(ctx, "no firm ground with room for him within 9 blocks ahead of you");
        return null;
    }

    private static int arrive(CommandContext<CommandSourceStack> ctx, boolean quick) {
        Toller toller = ahead(ctx);
        if (toller == null) return 0;
        toller.arrive(quick);
        ctx.getSource().getLevel().addFreshEntity(toller);
        return say(ctx, "He comes");
    }

    private static int act(CommandContext<CommandSourceStack> ctx, int act) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        if (act == 3 && toller.raid() != null) {
            if (toller.clip().isInGround()) return fail(ctx, "he is in the ground");
            if (toller.act() == TollerAct.ONE) toller.into(TollerAct.TWO);
            toller.goesToBell(true);
            toller.sinksNow();
            return say(ctx, "Act three: he goes to the village's bell");
        }
        toller.into(act == 3 ? TollerAct.THREE : act == 2 ? TollerAct.TWO : TollerAct.ONE);
        return say(ctx, act == 3 ? "Act three, where he stands" : act == 2 ? "Act two: the bell is off his staff" : "Act one: the bell hangs from his staff");
    }

    private static int tear(CommandContext<CommandSourceStack> ctx, boolean own) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        if (toller.act().isChained()) return fail(ctx, "his bell is off already: /vtest toller act 1");
        toller.tearsOff(own);
        return say(ctx, "His bell tears off");
    }

    private static int raid(CommandContext<CommandSourceStack> ctx, boolean here, int step) {
        VillageManager village = village(ctx);
        if (village == null) return 0;
        ServerLevel level = ctx.getSource().getLevel();
        if (here) {
            Toller toller = ahead(ctx);
            if (toller == null) return 0;
            return TollerRaid.beginHere(level, village, toller, step) ? 1 : fail(ctx, "nothing in this village to walk to");
        }
        return TollerRaid.begin(level, village, step) != null ? 1 : fail(ctx, "no open ground outside with a way to this village's bell");
    }

    /** How hard he is, is the village's own; the rest goes the way of his own days ({@code TollerVisits.comesNow}). */
    private static int natural(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, BlockPos.containing(ctx.getSource().getPosition()));
        if (village == null) return fail(ctx, "no village here: stand inside it");
        var visits = village.raids().tollerVisits();
        String problem = visits.comesNow(level);
        if (problem != null) return fail(ctx, problem);
        return say(ctx, "He is on his way: step " + visits.stepNow() + " of " + TollerSteps.LAST + " (" + visits.grownNow() + " grown villagers, "
                + visits.calendar().wins() + " won and " + visits.calendar().losses() + " lost against him)");
    }

    private static int how(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        for (net.minecraft.world.entity.Entity one : level.getAllEntities()) {
            if (one instanceof Toller toller && toller.raid() != null) return say(ctx, toller.raid().tell(level) + "; " + toller.cracks() + " cracks; " + toller.tellWay(level));
        }
        return fail(ctx, "no raid of his is on");
    }

    /** The village the player is in or nearest to; null (and said so) when there is none. */
    @Nullable
    private static VillageManager village(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos at = BlockPos.containing(ctx.getSource().getPosition());
        VillageManagerRegistry villages = VillageManagerRegistry.get(level.getServer());
        VillageManager village = villages.findVillageAt(level, at);
        if (village == null) village = villages.findNearestVillage(level, at, VILLAGE_NEAR);
        if (village == null) fail(ctx, "no village within " + VILLAGE_NEAR + " blocks");
        return village;
    }

    private static int walk(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        List<Toller> all = near(ctx);
        if (!all.isEmpty() && all.get(0).isMarching()) {
            String way = all.get(0).tellWay(level);
            all.get(0).halt();
            return say(ctx, "He stops (" + way + ")");
        }
        VillageManager village = village(ctx);
        if (village == null) return 0;
        Toller toller = all.isEmpty() ? stand(ctx) : all.get(0);
        if (toller == null) return 0;
        return toller.marchOn(level, village) ? say(ctx, "He marches: " + toller.tellWay(level)) : fail(ctx, "nothing in this village to walk to");
    }

    /** His day is today, in the village one stands in: he is heard at noon, if one is still there. */
    private static int today(CommandContext<CommandSourceStack> ctx) {
        var level = ctx.getSource().getLevel();
        var village = com.alex.test.village.VillageManagerRegistry.get(level.getServer()).findVillageAt(level, net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()));
        if (village == null) return fail(ctx, "no village here");
        village.raids().markMayorUsed();
        village.raids().tollerVisits().comesToday(level);
        return say(ctx, "He comes today: listen at noon");
    }

    private static int fake(CommandContext<CommandSourceStack> ctx) {
        Toller toller = nearest(ctx);
        return toller == null ? 0 : toller.toll(TollerClip.TOLL, true) ? say(ctx, "He feigns a toll") : say(ctx, "He is busy");
    }

    /** What he remembers, for looking at it: his fog and his torn robe. */
    private static int comes(CommandContext<CommandSourceStack> ctx) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        toller.remembers(IntegerArgumentType.getInteger(ctx, "fog"), IntegerArgumentType.getInteger(ctx, "torn"), TollerClip.TOLL);
        return say(ctx, "He comes otherwise");
    }

    private static int toll(CommandContext<CommandSourceStack> ctx, TollerClip kind) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        return toller.toll(kind) ? say(ctx, kind == TollerClip.WAVE ? "He strikes the ground: jump the ring, or stop him" : kind == TollerClip.HUSH ? "The Hush: stop him, or ring a bell of the village" : kind == TollerClip.GRAVE ? "The Grave: stop him, keep moving, or break the hands" : "He raises the bell") : fail(ctx, "he is busy (" + toller.clip().id() + ")");
    }

    private static int silence(CommandContext<CommandSourceStack> ctx) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        toller.hush();
        return say(ctx, "The Hush: 10 seconds, or until a bell of the village rings");
    }

    private static int blow(CommandContext<CommandSourceStack> ctx, @Nullable TollerClip wish) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        if (toller.clip().kin() != TollerClip.IDLE) return fail(ctx, "he is busy (" + toller.clip().id() + ")");
        if (wish != null && toller.act() != TollerAct.TWO) return fail(ctx, "only with the bell on its chain: /vtest toller act 2");
        return toller.beginBlow(ctx.getSource().getLevel(), wish) ? say(ctx, "He hits back (" + toller.clip().id() + ")")
                : fail(ctx, "nobody he can hit: a player in survival within 24 blocks whom he sees, and not on peaceful");
    }

    /** The two moves of his later raids. */
    private static int later(CommandContext<CommandSourceStack> ctx, boolean catches) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        if (toller.clip().kin() != TollerClip.IDLE) return fail(ctx, "he is busy (" + toller.clip().id() + ")");
        ServerLevel level = ctx.getSource().getLevel();
        if (catches) {
            return toller.beginCatch(level) ? say(ctx, "He flings the bell at somebody")
                    : fail(ctx, "only in act two with room over him, at somebody in survival 3 to 24 blocks off whom he sees and could haul to him over safe ground, and not on peaceful");
        }
        return toller.beginUnder(level) ? say(ctx, "He goes under the ground")
                : fail(ctx, "only in act two, at somebody in survival within 30 blocks with open ground behind their back, and not on peaceful");
    }

    private static int fall(CommandContext<CommandSourceStack> ctx) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        if (toller.clip().kin() != TollerClip.IDLE) return fail(ctx, "he is busy (" + toller.clip().id() + ")");
        return toller.beginFall(ctx.getSource().getLevel()) ? say(ctx, "He throws the bell")
                : fail(ctx, "only in act two, at somebody in survival under the open sky on ground one can walk to, 20 blocks off at most, and not on peaceful");
    }

    private static int tolls(CommandContext<CommandSourceStack> ctx) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        toller.setGoesOn(!toller.goesOn());
        if (toller.goesOn()) toller.toll();
        return say(ctx, toller.goesOn() ? "He goes on tolling, a rest of 8 seconds between two" : "He tolls no more by himself");
    }

    private static int call(CommandContext<CommandSourceStack> ctx, @Nullable String name) {
        Toller toller = nearest(ctx);
        if (toller == null) return 0;
        List<NpcEntity> called = toller.callNow(ctx.getSource().getLevel(), name);
        if (called.isEmpty()) return fail(ctx, name != null ? "nobody called " + name + " can come to him"
                : "nobody he can call: someone is on the way already, or no grown villager within 30 blocks can walk to him");
        return say(ctx, "He calls " + String.join(", ", called.stream().map(npc -> npc.getName().getString()).toList())
                + ". Hold the use button on them for a second, or strike the bell");
    }

    private static int gone(CommandContext<CommandSourceStack> ctx) {
        List<Toller> all = near(ctx);
        all.forEach(Toller::discard);
        return all.isEmpty() ? fail(ctx, "none near you") : say(ctx, all.size() + " gone");
    }

    private static int delay(CommandContext<CommandSourceStack> ctx, int ms) {
        ServerPlayer player = player(ctx);
        if (player == null) return 0;
        PacketDistributor.sendToPlayer(player, new TollerPayloads.Slow(ms));
        TollerDelays.forget(player.getUUID());
        return say(ctx, ms == 0 ? "Your line is as it is" : "The bell fight now reaches you over a line " + ms
                + " ms longer. Wait 5 seconds: he measures it anew" + (ms > TollClock.MOST_DELAY_MS ? " (only " + TollClock.MOST_DELAY_MS + " ms are allowed for)" : ""));
    }

    private static int music(CommandContext<CommandSourceStack> ctx, boolean third, boolean musicians) {
        ServerPlayer player = player(ctx);
        if (player == null) return 0;
        PacketDistributor.sendToPlayer(player, new TollerPayloads.Music(third, musicians));
        return say(ctx, (third ? "Act three plays " : "Act one plays ") + (musicians ? "the musician's music" + (third ? " (drum and dread)" : "") : "our own music"));
    }

    private static int score(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = player(ctx);
        return player == null ? 0 : say(ctx, TollerScore.tell(player.getUUID()));
    }

    private static int clearScore(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = player(ctx);
        if (player == null) return 0;
        TollerScore.clear(player.getUUID());
        return say(ctx, "Forgotten");
    }

    private static List<Toller> near(CommandContext<CommandSourceStack> ctx) {
        Vec3 at = ctx.getSource().getPosition();
        List<Toller> all = new java.util.ArrayList<>(ctx.getSource().getLevel().getEntitiesOfClass(Toller.class,
                net.minecraft.world.phys.AABB.ofSize(at, 2 * NEAR, 2 * NEAR, 2 * NEAR)));
        all.sort(java.util.Comparator.comparingDouble(toller -> toller.distanceToSqr(at)));
        return all;
    }

    @Nullable
    private static Toller nearest(CommandContext<CommandSourceStack> ctx) {
        List<Toller> all = near(ctx);
        if (all.isEmpty()) fail(ctx, "no Toller near you: /vtest toller here");
        return all.isEmpty() ? null : all.get(0);
    }

    @Nullable
    private static ServerPlayer player(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) fail(ctx, "needs a player to run it");
        return player;
    }

    private static int say(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendFailure(Component.literal("toller: " + text));
        return 0;
    }
}
