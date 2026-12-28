package com.alex.test.village.brain;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.ChairSeatEntity;
import com.alex.test.entity.NpcEntity;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * {@code /villager preview library [sit]}: a figure without a brain, never saved, makes every move with a library book once,
 * its name over his head. Standing he uses the bookshelf the player looks at, or none. On a chair a second figure on the
 * next one, if there is one, leans over to the page he shows. One a player; gone as in {@link TalkShow}.
 */
public final class LibraryShow {

    private static final double LEFT = 28.0;
    private static final int AFTERWARDS = 40;

    private static final List<VillagerAnimationState> READING = List.of(LIB_SETTLE, LIB_CALM, LIB_DEEP, LIB_EASY, LIB_THINK,
            LIB_LOST, LIB_STRETCH, LIB_LINE, LIB_SHIFT, LIB_ROUND, LIB_FUNNY, LIB_SCARY, LIB_ADVENTURE, LIB_SAD, LIB_CLEVER, LIB_DULL, LIB_SHOW_L, LIB_SHOW_R,
            LIB_LEAN_L, LIB_LEAN_R, LIB_SHH_L, LIB_SHH_R, LIB_DONE);
    private static final List<VillagerAnimationState> AT_THE_SHELF = List.of(LIB_BROWSE, LIB_WRONG, LIB_PULL_HIGH, LIB_PULL_LOW, LIB_PULL_STUCK);
    private static final List<VillagerAnimationState> BACK_AT_IT = List.of(LIB_PUT_HIGH, LIB_PUT_LOW);

    private static final Map<UUID, LibraryShow> SHOWS = new HashMap<>();

    private final ServerLevel level;
    private final List<NpcEntity> figures = new ArrayList<>(2);
    private final List<Entity> seats = new ArrayList<>(2);
    private final List<VillagerAnimationState> moves;
    private final boolean seated;
    /** The way he looks while he reads, and to the shelf. */
    private final Direction room, shelf;
    /** The second figure sits on the first one's left. */
    private boolean neighbourLeft;
    private int ticks, line = -1, nextAt, startedAt, blend;

    private LibraryShow(ServerLevel level, boolean seated, Direction room, Direction shelf) {
        this.level = level;
        this.seated = seated;
        this.room = room;
        this.shelf = shelf;
        List<VillagerAnimationState> all = new ArrayList<>();
        if (!seated) all.addAll(AT_THE_SHELF);
        if (!seated) all.add(LIB_CARRY);
        for (VillagerAnimationState move : READING)
            if (seated ? LibraryMoves.hasSeated(move) : LibraryMoves.hasStanding(move)) all.add(move);
        if (!seated) all.addAll(BACK_AT_IT);
        moves = List.copyOf(all);
    }

    /** Standing, at the bookshelf {@code target} if that is one, else in front of the player. Returns how long in ticks; 0: no room. */
    public static int standing(ServerPlayer player, @Nullable BlockPos target, @Nullable Direction side) {
        stop(player);
        ServerLevel level = player.serverLevel();
        BlockPos at = null;
        Direction toShelf = Direction.fromYRot(player.getYRot());
        if (target != null && side != null && side.getAxis().isHorizontal() && level.getBlockState(target).is(Blocks.BOOKSHELF)) {
            BlockPos before = target.relative(side);
            for (int down = 0; down < 2 && at == null; down++) if (free(level, before.below(down))) at = before.below(down);
            if (at != null) toShelf = side.getOpposite();
        }
        for (int far : new int[]{3, 4, 2, 5}) for (int up : new int[]{0, 1, -1, 2, -2}) {
            BlockPos ahead = player.blockPosition().relative(toShelf, far).above(up);
            if (at == null && free(level, ahead)) at = ahead;
        }
        if (at == null) return 0;
        LibraryShow show = new LibraryShow(level, false, toShelf.getOpposite(), toShelf);
        if (!show.add(at, toShelf)) return 0;
        SHOWS.put(player.getUUID(), show);
        return show.lasts();
    }

    /** On the wooden chair at {@code chair}. 0: it is no such chair, or somebody sits there. */
    public static int seated(ServerPlayer player, BlockPos chair) {
        stop(player);
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(chair);
        if (!(state.getBlock() instanceof WoodenChairBlock)) return 0;
        Direction front = state.getValue(WoodenChairBlock.FACING);
        LibraryShow show = new LibraryShow(level, true, front, front);
        if (!show.sit(chair, front)) {
            show.end();
            return 0;
        }
        for (boolean left : new boolean[]{true, false}) {
            BlockPos next = chair.relative(left ? front.getCounterClockWise() : front.getClockWise());
            BlockState other = level.getBlockState(next);
            if (!(other.getBlock() instanceof WoodenChairBlock) || other.getValue(WoodenChairBlock.FACING) != front) continue;
            show.neighbourLeft = left;
            if (show.sit(next, front)) break;
            while (show.figures.size() > 1) show.figures.remove(1).discard();
        }
        SHOWS.put(player.getUUID(), show);
        return show.lasts();
    }

    private int lasts() {
        int total = AFTERWARDS;
        for (VillagerAnimationState move : moves) total += LibraryMoves.BLEND + LibraryMoves.ticks(move, seated);
        return total;
    }

    /** Takes away {@code player}'s figures. False if there were none. */
    public static boolean stop(ServerPlayer player) {
        LibraryShow show = SHOWS.remove(player.getUUID());
        if (show != null) show.end();
        return show != null;
    }

    private boolean sit(BlockPos chair, Direction front) {
        if (!add(chair, front)) return false;
        NpcEntity npc = figures.get(figures.size() - 1);
        if (!npc.sitOnChair(chair)) return false;
        npc.addTag(NpcEntity.CHAIR_PREVIEW_TAG);
        seats.add(npc.getVehicle());
        return true;
    }

    private boolean add(BlockPos at, Direction facing) {
        NpcEntity npc = DynamicVillages.NPC.get().create(level);
        if (npc == null) return false;
        npc.setProfession(Profession.FARMER);
        npc.addTag(NpcEntity.MOCAP_PREVIEW_TAG);        // no village takes him in
        npc.addTag(TradeShow.TAG);                      // and he has no props to dig up when that is cleared
        npc.neverSave();
        npc.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, facing.toYRot(), 0f);
        npc.setNoAi(true);
        npc.setInvulnerable(true);
        face(npc, facing);
        npc.yRotO = npc.yBodyRotO = npc.yHeadRotO = facing.toYRot();
        figures.add(npc);
        return level.addFreshEntity(npc);
    }

    /** Nothing turns a figure without a brain, so its body and head are set outright. */
    private static void face(NpcEntity npc, Direction facing) {
        npc.setYRot(facing.toYRot());
        npc.setYBodyRot(facing.toYRot());
        npc.setYHeadRot(facing.toYRot());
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
        SHOWS.values().forEach(LibraryShow::end);
        SHOWS.clear();
    }

    /** They are only to be looked at. */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide || !isFigure(event.getTarget())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** Nobody hurts them, or the town around would read that one of its people was hit. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingIncomingDamageEvent event) {
        LivingEntity figure = event.getEntity();
        if (figure.level().isClientSide || !isFigure(figure)) return;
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
        if (ticks >= nextAt) {
            if (++line > moves.size()) return false;
            if (line == moves.size()) {
                figures.forEach(npc -> npc.setAnimation(seated ? CHAIR_SIT : IDLE));
                nextAt = ticks + AFTERWARDS;
            } else next(moves.get(line));
        }
        if (!seated) {
            VillagerAnimationState move = line < moves.size() ? moves.get(line) : LIB_PUT_LOW;
            boolean atShelf = AT_THE_SHELF.contains(move) || BACK_AT_IT.contains(move);
            face(figures.get(0), atShelf ? shelf : room);
        }
        ticks++;
        return true;
    }

    private void next(VillagerAnimationState move) {
        VillagerAnimationState last = line == 0 ? null : moves.get(line - 1);
        blend = LibraryMoves.blendInto(move, last, seated, blend, ticks - startedAt);
        startedAt = ticks;
        nextAt = ticks + blend + LibraryMoves.ticks(move, seated);
        NpcEntity npc = figures.get(0);
        npc.setCustomName(Component.literal(LibraryMoves.clip(move, seated)));
        npc.setCustomNameVisible(true);
        npc.startWorkAnimation(move, 1f);
        if (figures.size() < 2) return;
        // The one beside him reads calmly, and answers what is meant for his side.
        boolean shows = move == (neighbourLeft ? LIB_SHOW_L : LIB_SHOW_R), leans = move == (neighbourLeft ? LIB_LEAN_L : LIB_LEAN_R);
        VillagerAnimationState his = shows ? LibraryMoves.leanFor(move) : leans ? (neighbourLeft ? LIB_SHOW_R : LIB_SHOW_L) : LIB_CALM;
        NpcEntity other = figures.get(1);
        if (his != LIB_CALM || other.getAnimation() != LIB_CALM) other.startWorkAnimation(his, 1f);
    }

    private void end() {
        figures.forEach(Entity::discard);
        for (Entity seat : seats) if (seat instanceof ChairSeatEntity) seat.discard();
    }
}
