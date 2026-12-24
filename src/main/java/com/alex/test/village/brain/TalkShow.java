package com.alex.test.village.brain;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.ChairSeatEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.TalkManner;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkMoves.Move;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.TalkRoom;
import com.alex.test.village.social.TalkTouch;
import com.alex.test.village.social.ThoughtBubbles;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tradesman.behavior.TradeShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * To look at the talk moves ({@link TalkMoves}) without a village, with figures that have no brain and are never saved:
 * <ul>
 *   <li>{@code /villager talk show}: two of them talk about everything a bubble can say, through the same
 *       {@link TalkActor} as a real talk, and in the end show every touch;</li>
 *   <li>{@code /villager preview talk [sit]}: one makes every move once, its name over his head.</li>
 * </ul>
 * One a player; gone at its end, with {@code stop}, with the next, and when the player walks off (see TradeShow).
 */
public final class TalkShow {

    private static final double LEFT = 28.0;
    private static final int AFTERWARDS = 40;
    /** A move preview: he stands still this long between two moves, and listens this long. */
    private static final int BETWEEN = 12, LISTENS = 200;

    private static final Map<UUID, TalkShow> SHOWS = new HashMap<>();

    private final ServerLevel level;
    private final List<NpcEntity> figures = new ArrayList<>(2);
    private final List<Direction> facings = new ArrayList<>(2);
    @Nullable private Entity seat;
    /** The two who talk; null while one shows the moves. */
    @Nullable private ConversationScript script;
    private TalkActor first, second;
    /** The touch that is shown, and since when; null before the first. */
    @Nullable private TalkTouches touches;
    private int touchesFrom;
    private int ticks, line = -1, nextAt;

    private TalkShow(ServerLevel level) { this.level = level; }

    /** Every bubble there is, the two in turns, between a hello and a goodbye. */
    static ConversationScript everything() {
        List<ConversationScript.Line> lines = new ArrayList<>();
        lines.add(new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING));
        lines.add(new ConversationScript.Line(false, ThoughtIcon.EMOTE_GREETING));
        for (ThoughtIcon icon : ThoughtIcon.values())
            if (icon != ThoughtIcon.EMOTE_GREETING) lines.add(new ConversationScript.Line(lines.size() % 2 == 0, icon));
        lines.add(new ConversationScript.Line(lines.size() % 2 == 0, ThoughtIcon.EMOTE_GREETING));
        lines.add(new ConversationScript.Line(lines.size() % 2 == 0, ThoughtIcon.EMOTE_GREETING));
        return new ConversationScript(lines, 40);
    }

    /** Two figures talk in front of {@code player}. Returns how long, in ticks; 0: no flat free ground for two. */
    public static int talk(ServerPlayer player) {
        stop(player);
        ServerLevel level = player.level();
        Direction ahead = Direction.fromYRot(player.getYRot()), right = ahead.getClockWise();
        BlockPos left = room(level, player.blockPosition(), ahead, right, 3);
        if (left == null) return 0;
        TalkShow show = new TalkShow(level);
        // Neither with a hat that is in the way of a touch (TalkTouch.Hat), whatever set of clothes the player looks at.
        if (!show.add(left, right, Profession.BUTCHER) || !show.add(left.relative(right, 2), right.getOpposite(), Profession.BUILDER)) {
            show.end();
            return 0;
        }
        show.stand(TalkRoom.WANTED);
        show.script = everything();
        show.first = new TalkActor(show.figures.get(0), show.figures.get(1));
        show.second = new TalkActor(show.figures.get(1), show.figures.get(0));
        SHOWS.put(player.getUUID(), show);
        return show.script.durationTicks() + touchesTicks();
    }

    /** One figure stands in front of {@code player} and makes every move. Returns as {@link #talk}. */
    public static int moves(ServerPlayer player) {
        stop(player);
        ServerLevel level = player.level();
        Direction ahead = Direction.fromYRot(player.getYRot());
        BlockPos at = room(level, player.blockPosition(), ahead, ahead.getClockWise(), 1);
        if (at == null) return 0;
        TalkShow show = new TalkShow(level);
        if (!show.add(at, ahead.getOpposite(), Profession.FARMER)) return 0;
        SHOWS.put(player.getUUID(), show);
        return movesTicks();
    }

    /** The same on the wooden chair at {@code chair}. 0: it is no such chair, or somebody sits there. */
    public static int movesSeated(ServerPlayer player, BlockPos chair) {
        stop(player);
        ServerLevel level = player.level();
        BlockState state = level.getBlockState(chair);
        if (!(state.getBlock() instanceof WoodenChairBlock)) return 0;
        TalkShow show = new TalkShow(level);
        if (!show.add(chair, state.getValue(WoodenChairBlock.FACING), Profession.FARMER)) return 0;
        NpcEntity npc = show.figures.get(0);
        if (!npc.sitOnChair(chair)) {
            show.end();
            return 0;
        }
        npc.addTag(NpcEntity.CHAIR_PREVIEW_TAG);
        npc.setAnimation(VillagerAnimationState.CHAIR_SIT);
        show.seat = npc.getVehicle();
        SHOWS.put(player.getUUID(), show);
        return movesTicks();
    }

    private static int movesTicks() {
        int total = AFTERWARDS;
        for (Move move : ALONE) total += shown(move) + BETWEEN;
        return total;
    }

    /** What one makes by himself: the touches need two ({@link #tickTouches}). */
    private static final List<Move> ALONE = Arrays.stream(Move.values()).filter(move -> move.kind() != TalkMoves.Kind.PAIR).toList();

    private static int shown(Move move) { return move.kind() == TalkMoves.Kind.LISTEN ? LISTENS : move.lasts(1f); }

    /** Takes away {@code player}'s figures. False if there were none. */
    public static boolean stop(ServerPlayer player) {
        TalkShow show = SHOWS.remove(player.getUUID());
        if (show != null) show.end();
        return show != null;
    }

    private boolean add(BlockPos at, Direction facing, Profession job) {
        NpcEntity npc = com.alex.test.util.Legacy.create(DynamicVillages.NPC.get(), level);
        if (npc == null) return false;
        npc.setProfession(job);
        npc.addTag(NpcEntity.MOCAP_PREVIEW_TAG);        // no village takes him in
        npc.addTag(TradeShow.TAG);                      // and he has no props to dig up when that is cleared
        npc.neverSave();
        npc.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, facing.toYRot(), 0f);
        npc.setNoAi(true);
        npc.setPermanentlyInvulnerable(true);
        face(npc, facing);
        npc.yRotO = npc.yBodyRotO = npc.yHeadRotO = facing.toYRot();
        figures.add(npc);
        facings.add(facing);
        return level.addFreshEntity(npc);
    }

    /** The two who talk stand {@code apart}, the middle between them where it is. */
    private void stand(double apart) {
        Vec3 a = figures.get(0).position(), b = figures.get(1).position(), middle = a.add(b).scale(0.5);
        Vec3 half = b.subtract(a).normalize().scale(apart / 2);
        figures.get(0).setPos(middle.subtract(half));
        figures.get(1).setPos(middle.add(half));
    }

    /** Nothing turns a figure without a brain, so its body and head are set outright. */
    private static void face(NpcEntity npc, Direction facing) {
        npc.setYRot(facing.toYRot());
        npc.setYBodyRot(facing.toYRot());
        npc.setYHeadRot(facing.toYRot());
    }

    /** The left one of {@code wide} free cells on one floor across the player's view, about 3 blocks ahead. */
    @Nullable
    private static BlockPos room(ServerLevel level, BlockPos from, Direction ahead, Direction right, int wide) {
        for (int far : new int[] {3, 4, 2, 5}) for (int side : new int[] {0, -1, 1, -2, 2}) for (int up : new int[] {0, 1, -1, 2, -2}) {
            BlockPos left = from.relative(ahead, far).relative(right, side).above(up);
            boolean free = true;
            for (int i = 0; i < wide && free; i++) free = free(level, left.relative(right, i));
            if (free) return left;
        }
        return null;
    }

    private static boolean free(ServerLevel level, BlockPos feet) {
        return open(level, feet) && open(level, feet.above())
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP);
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (SHOWS.isEmpty()) return;
        SHOWS.entrySet().removeIf(entry -> {
            if (entry.getValue().tick(event.getServer(), entry.getKey())) return false;
            entry.getValue().end();
            return true;
        });
    }

    /** Quitting the world takes them away before it is saved. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SHOWS.values().forEach(TalkShow::end);
        SHOWS.clear();
    }

    /** They are only to be looked at. */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() || !isFigure(event.getTarget())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** Nobody hurts them, or the town around would read that one of its people was hit. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingIncomingDamageEvent event) {
        LivingEntity figure = event.getEntity();
        if (figure.level().isClientSide() || !isFigure(figure)) return;
        event.setCanceled(true);
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) figure.discard();
    }

    private static boolean isFigure(Entity entity) {
        return !SHOWS.isEmpty() && entity instanceof NpcEntity npc
                && SHOWS.values().stream().anyMatch(show -> show.figures.contains(npc));
    }

    private boolean tick(MinecraftServer server, UUID watcher) {
        ServerPlayer player = server.getPlayerList().getPlayer(watcher);
        if (player == null || player.level() != level || player.distanceToSqr(figures.get(0)) > LEFT * LEFT) return false;
        for (NpcEntity npc : figures) if (!npc.isAlive()) return false;
        if (!level.tickRateManager().runsNormally()) return true;
        if (seat == null) for (int i = 0; i < figures.size(); i++) face(figures.get(i), facings.get(i));
        boolean goesOn = script != null ? tickTalk(script) : tickMoves();
        ticks++;
        return goesOn;
    }

    private boolean tickTalk(ConversationScript script) {
        int index = script.indexAt(ticks);
        if (index >= 0 && index != line) {
            line = index;
            ThoughtIcon icon = script.line(index).icon();
            boolean begins = script.line(index).initiator();
            figures.get(begins ? 1 : 0).clearBubble();
            NpcEntity speaker = figures.get(begins ? 0 : 1);
            speaker.showBubble(icon, true, script.lineTicks() + 12);
            ThoughtBubbles.huh(speaker, level, icon, 0.8f);
            (begins ? first : second).say(icon, icon == ThoughtIcon.EMOTE_GREETING
                    ? TalkMoves.greeting(index, script.size(), true, true) : null, nextLineOf(script, index, begins));
            (begins ? second : first).hear(icon, nextLineOf(script, index, !begins));
        }
        int after = ticks - script.durationTicks();
        if (after < 0) {
            first.tick();
            second.tick();
            return true;
        }
        if (after == 0) {
            first.rest();
            second.rest();
            // From here on they step, and stand on the floor by their own weight, like the villagers of a town.
            for (NpcEntity npc : figures) npc.setNoAi(false);
        }
        return tickTouches(after);
    }

    /**
     * At the end every touch there is ({@link TalkTouch}), its name over their heads: through the same {@link TalkTouches} as
     * in a real talk, stepping up and back. One that is left out here would be left out in a town.
     */
    private boolean tickTouches(int after) {
        int begins = BETWEEN;
        for (TalkTouch touch : TalkTouches.shipped()) {
            if (after == begins) {
                var line = new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING);
                touches = TalkTouches.forced(new ConversationScript(List.of(line), shown(touch)), shown(touch), figures.get(0), figures.get(1), touch);
                touchesFrom = after;
                for (int i = 0; i < figures.size(); i++) {
                    figures.get(i).setCustomName(Component.literal(touch.move(i == 0).clip()));
                    figures.get(i).setCustomNameVisible(true);
                }
            }
            begins += shown(touch);
        }
        if (touches != null) for (int i = 0; i < figures.size(); i++) {
            TalkActor actor = i == 0 ? first : second;
            touches.tick(figures.get(i), actor, after - touchesFrom);
            if (!touches.drives(figures.get(i))) actor.tick();
        }
        return after < begins + AFTERWARDS;
    }

    /** Up to each other, the touch, back again, and a moment's rest. */
    private static int shown(TalkTouch touch) { return 2 * TalkTouch.STEP_TICKS + touch.lasts() + BETWEEN; }

    private static int touchesTicks() {
        int total = BETWEEN + AFTERWARDS;
        for (TalkTouch touch : TalkTouches.shipped()) total += shown(touch);
        return total;
    }

    private long nextLineOf(ConversationScript script, int index, boolean initiator) {
        return level.getGameTime() + TalkPart.freeUntil(script, index, initiator, script.durationTicks()) - ticks;
    }

    private boolean tickMoves() {
        NpcEntity npc = figures.get(0);
        if (line >= 0 && line < ALONE.size() && ALONE.get(line).kind() == TalkMoves.Kind.LISTEN && ticks < nextAt - BETWEEN) npc.keepListening();
        else if (ticks == nextAt - BETWEEN) npc.endTalk();
        if (ticks < nextAt) return true;
        if (++line >= ALONE.size()) return false;
        Move move = ALONE.get(line);
        npc.setCustomName(Component.literal(move.clip()));
        npc.setCustomNameVisible(true);
        npc.playTalk(move, new TalkManner(false, TalkManner.Pace.NORMAL, true));
        nextAt = ticks + shown(move) + BETWEEN;
        return true;
    }

    private void end() {
        figures.forEach(Entity::discard);
        if (seat instanceof ChairSeatEntity) seat.discard();
    }
}
