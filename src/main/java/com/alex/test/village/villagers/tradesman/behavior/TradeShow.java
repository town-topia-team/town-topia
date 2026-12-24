package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.MiniMerchantPreview;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves.Say;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@code /villager tradesman scene}: a Tradesman and a merchant, both without a village or a brain, act a whole sale
 * ({@link ShowTalk}) in front of a player through the same {@link TradeScene} and {@link TradeActor} as a real one. No
 * goods, no money, no blocks. One a player; gone after the goodbye, with {@code stop}, with the next scene, and as soon
 * as the player leaves, changes worlds or walks off. The two figures are never saved.
 */
public final class TradeShow {

    /** On the Tradesman's figure, beside {@link NpcEntity#MOCAP_PREVIEW_TAG}: no props of his to dig up when that is cleared. */
    public static final String TAG = "dynamicvillages.trade_show";
    /** The player has left when he is this far away. Well inside the smallest view distance, so no figure is ever unloaded. */
    private static final double LEFT = 28.0;
    /** They stand a moment after the goodbye. */
    private static final int AFTERWARDS = 40;

    private static final Map<UUID, TradeShow> SHOWS = new HashMap<>();

    private final ServerLevel level;
    private final NpcEntity seller;
    private final MiniMerchantPreview merchant;
    private final Direction sellerFaces;
    private final List<Item> goods;
    private final List<TradeMoves.Line> lines;
    private final ConversationScript script;
    private final TradeActor actor;
    private int ticks, line = -1, moveOverAt;

    private TradeShow(ServerLevel level, NpcEntity seller, MiniMerchantPreview merchant, Direction sellerFaces, List<Item> goods) {
        this.level = level;
        this.seller = seller;
        this.merchant = merchant;
        this.sellerFaces = sellerFaces;
        this.goods = goods;
        lines = ShowTalk.lines(TradesmanActivity.kindOf(goods.get(0)), TradesmanActivity.kindOf(goods.get(1)),
                TradesmanActivity.kindOf(goods.get(2)));
        List<TradeMoves.Move> moves = ShowTalk.moves(lines, seller.getRandom()::nextLong);
        script = new ConversationScript(lines.stream()
                .map(l -> new ConversationScript.Line(!l.merchant(), ThoughtIcon.EMOTE_TALKING)).toList(),
                TradesmanActivity.TALK_LINE_TICKS, TradeTalkTiming.pauses(TradesmanActivity.TALK_LINE_TICKS,
                TradeMoves.wants(moves), Collections.nCopies(lines.size(), 0)), List.of());
        actor = new TradeActor(seller, (talk, good) -> merchant.talk(talk, seller, good), new TradeScene(lines, moves));
    }

    /**
     * Puts a scene in front of {@code player}, in place of the one before.
     *
     * @param good what he sells; null: a log, a bread and an iron pickaxe, so every way he praises a good is seen
     * @return its length in ticks; 0: no flat free ground there for two
     */
    public static int start(ServerPlayer player, MerchantKind kind, @Nullable Item good) {
        stop(player);
        ServerLevel level = player.level();
        Direction ahead = Direction.fromYRot(player.getYRot()), right = ahead.getClockWise();
        BlockPos middle = room(level, player.blockPosition(), ahead, right);
        NpcEntity seller = com.alex.test.util.Legacy.create(DynamicVillages.NPC.get(), level);
        MiniMerchantPreview merchant = com.alex.test.util.Legacy.create((switch (kind) {
            case MINI -> DynamicVillages.MINI_MERCHANT_PREVIEW;
            case MID -> DynamicVillages.MID_MERCHANT_PREVIEW;
            case LARGE -> DynamicVillages.LARGE_MERCHANT_PREVIEW;
        }).get(), level);
        if (middle == null || seller == null || merchant == null) return 0;
        // Side on, two blocks apart, his good hand and the merchant's free one towards the player.
        seller.setProfession(Profession.TRADESMAN);
        seller.addTag(NpcEntity.MOCAP_PREVIEW_TAG);         // no village takes him in
        seller.addTag(TAG);
        seller.neverSave();
        merchant.neverSave();
        place(seller, middle.relative(right.getOpposite()), right);
        place(merchant, middle.relative(right), right.getOpposite());
        if (!level.addFreshEntity(seller)) return 0;
        if (!level.addFreshEntity(merchant)) {
            seller.discard();
            return 0;
        }
        TradeShow show = new TradeShow(level, seller, merchant, right, good != null ? List.of(good, good, good)
                : List.of(Items.OAK_LOG, Items.BREAD, Items.IRON_PICKAXE));
        SHOWS.put(player.getUUID(), show);
        return show.script.startTick(show.lines.size()) + AFTERWARDS;
    }

    /** Takes away {@code player}'s scene. False if there was none. */
    public static boolean stop(ServerPlayer player) {
        TradeShow show = SHOWS.remove(player.getUUID());
        if (show != null) show.end();
        return show != null;
    }

    private static void place(LivingEntity figure, BlockPos at, Direction facing) {
        figure.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, facing.toYRot(), 0f);
        if (figure instanceof net.minecraft.world.entity.Mob mob) mob.setNoAi(true);
        figure.setPermanentlyInvulnerable(true);
        face(figure, facing);
        figure.yRotO = figure.yBodyRotO = figure.yHeadRotO = facing.toYRot();
    }

    /** Nothing turns a figure without a brain, so its body and head are set outright. */
    private static void face(LivingEntity figure, Direction facing) {
        figure.setYRot(facing.toYRot());
        figure.setYBodyRot(facing.toYRot());
        figure.setYHeadRot(facing.toYRot());
    }

    /** The middle of three free cells on one floor, side by side across the player's view, the nearest to 4 blocks ahead. */
    @Nullable
    private static BlockPos room(ServerLevel level, BlockPos from, Direction ahead, Direction right) {
        for (int far : new int[] {4, 3, 5, 6}) for (int side : new int[] {0, 1, -1, 2, -2}) for (int up : new int[] {0, 1, -1, 2, -2}) {
            BlockPos middle = from.relative(ahead, far).relative(right, side).above(up);
            if (free(level, middle) && free(level, middle.relative(right)) && free(level, middle.relative(right.getOpposite())))
                return middle;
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
        SHOWS.values().forEach(TradeShow::end);
        SHOWS.clear();
    }

    /** They are only to be looked at: no window, no name tag, no job token. */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;           // another thread in single player: the shows are the server's
        if (SHOWS.isEmpty() || SHOWS.values().stream().noneMatch(show -> show.has(event.getTarget()))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /**
     * Nobody hurts them, a creative player neither (whom the game lets through): the town they stand in would read that
     * one of its people was hit. {@code /kill} and the void take them away without a word; the next tick ends the show.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingIncomingDamageEvent event) {
        LivingEntity figure = event.getEntity();
        if (figure.level().isClientSide() || SHOWS.isEmpty() || SHOWS.values().stream().noneMatch(show -> show.has(figure))) return;
        event.setCanceled(true);
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) figure.discard();
    }

    private boolean has(Entity entity) { return entity == seller || entity == merchant; }

    /** One tick, the talk's clock as {@code ConverseActivity} runs it. False when it is over. */
    private boolean tick(MinecraftServer server, UUID watcher) {
        ServerPlayer player = server.getPlayerList().getPlayer(watcher);
        if (player == null || player.level() != level || player.distanceToSqr(seller) > LEFT * LEFT
                || !seller.isAlive() || !merchant.isAlive()) return false;
        if (!level.tickRateManager().runsNormally()) return true;
        face(seller, sellerFaces);
        face(merchant, sellerFaces.getOpposite());
        int index = script.indexAt(ticks);
        if (index >= 0 && index != line) {
            line = index;
            TradeMoves.Line now = lines.get(index);
            due(actor.act(index, ShowTalk.fallsThrough(now),
                    now.say() == Say.SHOW ? new ItemStack(goods.get(now.goodNumber() - 1)) : null));
        }
        if (moveOverAt > 0 && ticks >= moveOverAt || line >= 0 && seller.getAnimation() == VillagerAnimationState.IDLE)
            due(actor.next());
        return ++ticks < script.startTick(lines.size()) + AFTERWARDS;
    }

    private void due(int moveTicks) { moveOverAt = moveTicks <= 0 ? 0 : ticks + moveTicks - 1; }

    private void end() {
        seller.discard();
        merchant.discard();
    }
}
