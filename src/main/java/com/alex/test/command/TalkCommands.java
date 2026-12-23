package com.alex.test.command;

import com.alex.test.Tr;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.ConverseActivity;
import com.alex.test.village.brain.TalkShow;
import com.alex.test.village.brain.TalkTouches;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.TalkTouch;
import com.alex.test.village.social.ThoughtIcon;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * To look at the talk moves (docs/features/village-life/2026-12-22-talk-animations.md):
 * <pre>
 *   /villager talk show           two figures talk about everything there is to talk about, no village needed
 *   /villager talk stop           takes them away
 *   /villager preview talk        one figure makes every move once, its name over his head
 *   /villager preview talk sit    the same on the wooden chair you look at
 * </pre>
 * With real villagers: {@code /villager thoughts talk [bubble]} (NpcPreviewCommands), and
 * {@code /villager thoughts talk touch [shake|five|pat|hug]} here.
 */
final class TalkCommands {
    private TalkCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("talk")
                .then(Commands.literal("show").executes(TalkCommands::show))
                .then(Commands.literal("stop").executes(TalkCommands::stop));
    }

    /** Under {@code /villager preview}. */
    static LiteralArgumentBuilder<CommandSourceStack> previewTree() {
        return Commands.literal("talk").executes(TalkCommands::moves)
                .then(Commands.literal("sit").executes(TalkCommands::movesSeated))
                .then(Commands.literal("stop").executes(TalkCommands::stop));
    }

    /** Under {@code /villager thoughts talk}. */
    static LiteralArgumentBuilder<CommandSourceStack> touchTree() {
        LiteralArgumentBuilder<CommandSourceStack> tree = Commands.literal("touch").executes(ctx -> touch(ctx, null));
        for (TalkTouch touch : TalkTouch.values())
            tree.then(Commands.literal(touch.name().toLowerCase(Locale.ROOT)).executes(ctx -> touch(ctx, touch)));
        return tree;
    }

    /** The two nearest real villagers begin a short talk with {@code wanted} (null: any), if they can where they stand. */
    private static int touch(CommandContext<CommandSourceStack> ctx, @Nullable TalkTouch wanted) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        ServerLevel level = player.serverLevel();
        List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(24.0), npc -> {
            if (!npc.isAlive() || npc.isPreviewPuppet() || npc.getNpcId() == null) return false;
            VillagerModel model = npc.resolveVillageModel(level);
            return model != null && model.puppet() == npc;
        });
        near.sort(Comparator.comparingDouble(npc -> npc.distanceToSqr(player)));
        if (near.size() < 2) return no(ctx, Tr.c("chat.dynamicvillages.talk.touch.two", "There must be two villagers of a village within 24 blocks."));
        NpcEntity a = near.get(0), b = near.get(1);
        // By name every one there is a clip for; otherwise one these two would make in a talk of their own.
        List<TalkTouch> shipped = List.copyOf(wanted != null ? TalkTouches.shipped() : TalkTouches.can(a, b));
        TalkTouches.No why = shipped.isEmpty() || wanted != null && !shipped.contains(wanted) ? TalkTouches.No.CLIPS : TalkTouches.why(a, b);
        if (why == TalkTouches.No.UNSEEN) why = null;       // a spectator asks for it himself
        // Such work swallows a talk without a word (VillagerBrain).
        if (why == null && (isLocked(a, level) || isLocked(b, level))) why = TalkTouches.No.BUSY;
        if (why != null) return no(ctx, reason(why));
        TalkTouch touch = wanted != null ? wanted : shipped.get(player.getRandom().nextInt(shipped.size()));

        ConversationScript script = new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_TALKING),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_AGREE)), 40);
        int duration = script.durationTicks();
        TalkTouches both = TalkTouches.forced(script, duration, a, b, touch);
        a.resolveVillageModel(level).brain().forceActivity(new ConverseActivity(b, true, duration, true, false, script).touches(both));
        b.resolveVillageModel(level).brain().forceActivity(new ConverseActivity(a, false, duration, true, false, script).touches(both));
        return yes(ctx, Tr.c("chat.dynamicvillages.talk.touch.done",
                "The two villagers nearest to you step up to each other now: %s.", touch.name().toLowerCase(Locale.ROOT)));
    }

    /** At work he may not be called away from: a tree half felled, a bard's set. */
    private static boolean isLocked(NpcEntity npc, ServerLevel level) {
        return npc.resolveVillageModel(level).brain().currentActivity() instanceof WorkActivity work && !work.allowsRoutineInterruption();
    }

    private static Component reason(TalkTouches.No why) {
        return switch (why) {
            case CLIPS -> Tr.c("chat.dynamicvillages.talk.touch.clips", "This move is not in the game yet.");
            case SEATED -> Tr.c("chat.dynamicvillages.talk.touch.seated", "They cannot: one of the two is sitting.");
            case CHILD -> Tr.c("chat.dynamicvillages.talk.touch.child", "They cannot: one of the two is a child.");
            case SIZE -> Tr.c("chat.dynamicvillages.talk.touch.size", "They cannot: the two are not the same size.");
            case HANDS -> Tr.c("chat.dynamicvillages.talk.touch.hands", "They cannot: one of the two has something in hand to show or to drink.");
            case BUSY -> Tr.c("chat.dynamicvillages.talk.touch.busy", "They cannot: one of the two is busy, asleep or hurt.");
            case FAR -> Tr.c("chat.dynamicvillages.talk.touch.far", "They must stand one to two blocks apart.");
            case FLOOR -> Tr.c("chat.dynamicvillages.talk.touch.floor", "They must stand at the same height.");
            case ROOM -> Tr.c("chat.dynamicvillages.talk.touch.room", "There must be flat, free floor between them.");
            case SOMEBODY -> Tr.c("chat.dynamicvillages.talk.touch.somebody", "Somebody stands in their way. It may be you.");
            case UNSEEN -> Tr.c("chat.dynamicvillages.talk.touch.unseen", "You are too far away to see them.");
        };
    }

    private static int show(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        int ticks = TalkShow.talk(player);
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.talk.no_room",
                "There is no room for two here. Look at a flat, free spot three blocks wide."));
        return yes(ctx, Tr.c("chat.dynamicvillages.talk.show",
                "The two talk about everything there is to talk about, for about %s seconds. "
                        + "To take them away: /villager talk stop", ticks / 20));
    }

    private static int moves(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        int ticks = TalkShow.moves(player);
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.talk.no_spot",
                "There is no room for him here. Look at a flat, free spot."));
        return shows(ctx, ticks);
    }

    private static int movesSeated(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        HitResult target = player.pick(6.0D, 1.0F, false);
        if (!(target instanceof BlockHitResult hit) || target.getType() != HitResult.Type.BLOCK
                || !(player.level().getBlockState(hit.getBlockPos()).getBlock() instanceof WoodenChairBlock))
            return no(ctx, Tr.c("chat.dynamicvillages.talk.no_chair", "Look at a wooden chair close by."));
        int ticks = TalkShow.movesSeated(player, hit.getBlockPos());
        if (ticks == 0) return no(ctx, Tr.c("chat.dynamicvillages.talk.chair_taken", "Somebody is sitting on that chair."));
        return shows(ctx, ticks);
    }

    private static int shows(CommandContext<CommandSourceStack> ctx, int ticks) {
        return yes(ctx, Tr.c("chat.dynamicvillages.talk.moves",
                "He shows every talk move once, its name over his head, for about %s seconds. "
                        + "To take him away: /villager talk stop", ticks / 20));
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return playerOnly(ctx);
        return TalkShow.stop(player) ? yes(ctx, Tr.c("chat.dynamicvillages.talk.stopped", "They are gone."))
                : no(ctx, Tr.c("chat.dynamicvillages.talk.nobody", "Nobody is talking for you here."));
    }

    private static int playerOnly(CommandContext<CommandSourceStack> ctx) {
        return no(ctx, Tr.c("chat.dynamicvillages.talk.player_only", "Only a player can do this."));
    }

    private static int yes(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendSuccess(() -> text, false);
        return 1;
    }

    private static int no(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendFailure(text);
        return 0;
    }
}
