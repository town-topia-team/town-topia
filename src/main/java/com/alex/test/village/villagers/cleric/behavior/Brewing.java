package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A cleric making three bottles: at a brewing stand, or, with none free, where
 * it is, in twice the time. Herb bottles need nothing; with nether wart and
 * melon in its bag ({@link ClericGoods}) they become healing potions. A brew for
 * a player's order ({@link OrderWork}) is made the same way.
 *
 * <p>It pours, then shakes, smells and looks at the brew in an order of its
 * own with short waits between, and packs the bottles. Every move is a
 * {@link ClericGesture}, so somebody hurt never waits longer than one of them;
 * how far the brew is, and that its goods are already in it, is saved with the
 * cleric, and it goes on from there.
 *
 * <p>The stand is only worked at, never used: what a player put in stays as it
 * is. An empty one shows three bottles meanwhile.
 */
final class Brewing {

    private static final String TAG_DONE = "ClericBrewTicks", TAG_STRONG = "ClericBrewStrong";
    /** The wait between two moves, in ticks: this and up to as much again. */
    private static final int WAIT_TICKS = 24;

    /** Where it stands and looks; null: no stand, wherever it is. */
    @Nullable final BrewingStands.Spot spot;
    private final int needs;
    private final ClericMoves.Deck deck;
    /** Whether a brew begun now is the order's it has the goods for, not its own. */
    private final boolean forOrder;
    private int wait;
    private boolean over;
    /** What goes in is in: only at a stand, after the pouring. */
    private boolean dropped;

    private Brewing(@Nullable BrewingStands.Spot spot, ClericMoves.Deck deck, boolean forOrder, boolean dropped) {
        this.spot = spot;
        this.deck = deck;
        this.forOrder = forOrder;
        this.dropped = dropped;
        this.needs = spot != null ? ClericBalance.BREW_TICKS : ClericBalance.BREW_TICKS_BY_HAND;
    }

    /** Begins a brew, or goes on with the one it was called away from. {@code atStand}: false in a fight, where it does not walk off. */
    static Brewing begin(Activity.Context ctx, ClericMoves.Deck deck, boolean atStand, boolean forOrder) {
        BrewingStands.Spot spot = atStand ? BrewingStands.nearest(ctx) : null;
        Brewing brewing = new Brewing(spot, deck, forOrder && OrderWork.isAt(ctx.npc(), OrderWork.Stage.GOODS), underWay(ctx.npc()));
        CompoundTag data = ctx.npc().getBrainData();
        // Half done by hand is half done at the stand.
        int before = data.getInt(TAG_DONE), beforeOf = data.getInt(TAG_DONE + "Of");
        if (before > 0 && beforeOf > 0) data.putInt(TAG_DONE, (int) Math.max(1, (long) before * brewing.needs / beforeOf));
        data.putInt(TAG_DONE + "Of", brewing.needs);
        return brewing;
    }

    /** Whether there is room on the belt for three more, or herb bottles to replace by potions it has the goods for. */
    static boolean isWanted(NpcEntity cleric, int level, boolean goods) {
        if (underWay(cleric)) return true;
        int most = ClericBalance.bottles(level);
        if (ClericBottles.left(cleric, level) <= most - ClericBalance.BREW_BATCH) return true;
        return goods && needsPotions(cleric, level);
    }

    /** Whether three more healing potions keep to its share of them; a small belt has room for one brew of them. */
    static boolean needsPotions(NpcEntity cleric, int level) {
        int potions = ClericBottles.potions(cleric);
        return potions == 0 || potions <= ClericBalance.potionsWanted(level) - ClericBalance.BREW_BATCH;
    }

    /** A brew it was called away from. */
    static boolean underWay(NpcEntity cleric) {
        return cleric.getBrainData().getInt(TAG_DONE) > 0;
    }

    /** How far the brew under way is, 0 to 99; -1 for none. */
    static int percent(NpcEntity cleric) {
        CompoundTag data = cleric.getBrainData();
        int done = data.getInt(TAG_DONE), of = data.getInt(TAG_DONE + "Of");
        return done <= 0 ? -1 : Math.min(99, (int) (100L * done / Math.max(1, of)));
    }

    /** What the brew under way will be, or the next one. */
    static boolean isStrong(NpcEntity cleric, int level) {
        return underWay(cleric) ? cleric.getBrainData().getBoolean(TAG_STRONG) : ClericGoods.batches(cleric) > 0 && needsPotions(cleric, level);
    }

    /** The brew under way is a player's order. */
    static boolean isOrder(NpcEntity cleric) {
        return underWay(cleric) && OrderWork.isAt(cleric, OrderWork.Stage.BREWING);
    }

    /** What it says it is doing. */
    String label(NpcEntity cleric, int level) {
        return isOrder(cleric) || forOrder && !underWay(cleric) ? FightPotions.isOwn(OrderWork.of(cleric)) ? "brewing potions for a fight" : "brewing potions for an order"
                : isStrong(cleric, level) ? "brewing healing potions" : "brewing herb bottles";
    }

    /** Keeps the stand and its tile; false once somebody else has it or it is gone. */
    boolean keep(Activity.Context ctx) {
        if (spot == null) return true;
        if (ctx.npc().getNpcId() != null) StandClaims.claim(ctx.level(), spot.tile(), ctx.npc().getNpcId());
        return BrewingStands.keep(ctx.level(), spot.stand(), ctx.npc().getUUID());
    }

    /** Into its place in front of the stand, in small steps. True once it is there. */
    boolean stepUp(NpcEntity cleric) {
        return spot == null || stepUp(cleric, spot.tile(), spot.stand());
    }

    /** Into the middle of {@code tile}, facing the block it works at. True once it is there. */
    static boolean stepUp(NpcEntity cleric, BlockPos tile, BlockPos before) {
        Vec3 at = new Vec3(tile.getX() + 0.5, cleric.getY(), tile.getZ() + 0.5);
        float yaw = (float) Math.toDegrees(Mth.atan2(before.getZ() - tile.getZ(), before.getX() - tile.getX())) - 90f;
        Tending.place(cleric, at, yaw);
        return Tending.isInPlace(cleric, at, yaw);
    }

    /** One tick in its place. The next move to make, or null while it waits. */
    @Nullable
    ClericMove tick(Activity.Context ctx, int level) {
        NpcEntity cleric = ctx.npc();
        cleric.holdStillForAnimation();
        CompoundTag data = cleric.getBrainData();
        int done = data.getInt(TAG_DONE);
        if (done == 0) {
            OrderWork.Job job = forOrder ? OrderWork.of(cleric) : null;
            if (job != null) OrderWork.advance(cleric, OrderWork.Stage.BREWING);
            boolean strong = job == null && needsPotions(cleric, level) && ClericGoods.useBatch(cleric);
            data.putBoolean(TAG_STRONG, strong);
            dropped = spot == null || job == null && !strong;
            data.putInt(TAG_DONE, 1);
            showBottles(ctx.level(), true);
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC brews "
                    + (job != null ? job.kind().potion + (FightPotions.isOwn(job) ? " for the fight" : " for an order") : strong ? "healing potions" : "herb bottles")
                    + (spot == null ? " by hand" : " at the stand " + spot.stand().toShortString()));
            return move(ctx, spot == null ? VillagerAnimationState.CLERIC_BREW_SHAKE
                    : spot.high() ? VillagerAnimationState.CLERIC_BREW_POUR_HIGH : VillagerAnimationState.CLERIC_BREW_POUR,
                    ClericMoves.POUR_RUNS, now -> sound(now, spot == null ? SoundEvents.BOTTLE_FILL : SoundEvents.BOTTLE_EMPTY));
        }
        if (done >= needs) {
            // Out of the stand and into the satchel; by hand the last one is held to the light and that is that.
            return move(ctx, spot == null ? VillagerAnimationState.CLERIC_BREW_LIGHT
                    : spot.high() ? VillagerAnimationState.CLERIC_BREW_PACK_HIGH : VillagerAnimationState.CLERIC_BREW_PACK,
                    ClericMoves.PACK_SECOND, now -> finish(now, level));
        }
        data.putInt(TAG_DONE, done + 1);
        if (spot != null && done % 20 == 0) {
            showBottles(ctx.level(), true);
            ctx.level().sendParticles(ParticleTypes.BUBBLE_POP, spot.stand().getX() + 0.5, spot.stand().getY() + 0.75, spot.stand().getZ() + 0.5,
                    2, 0.15, 0.05, 0.15, 0.0);
        }
        if (!dropped) {
            dropped = true;
            return move(ctx, spot.high() ? VillagerAnimationState.CLERIC_BREW_DROP_HIGH : VillagerAnimationState.CLERIC_BREW_DROP,
                    ClericMoves.DROP_FIRST, now -> sound(now, SoundEvents.GENERIC_SPLASH));
        }
        if (--wait > 0) return null;
        return move(ctx, deck.next(cleric.getRandom()::nextInt), 0, now -> {});
    }

    private ClericMove move(Activity.Context ctx, VillagerAnimationState state, int at, java.util.function.Consumer<Activity.Context> moment) {
        NpcEntity cleric = ctx.npc();
        wait = WAIT_TICKS + cleric.getRandom().nextInt(WAIT_TICKS);
        CompoundTag data = cleric.getBrainData();
        // It brews on while he does it. Short of the end: he has to pack them yet.
        data.putInt(TAG_DONE, Math.min(needs, data.getInt(TAG_DONE) + ClericMoves.whole(cleric.getAnimation(), state)));
        return ClericGesture.brewing(ctx, state, at, moment);
    }

    private void finish(Activity.Context ctx, int level) {
        NpcEntity cleric = ctx.npc();
        boolean strong = isStrong(cleric, level), order = isOrder(cleric);
        forget(cleric);
        OrderWork.Job job = order ? OrderWork.of(cleric) : null;
        boolean fight = FightPotions.isOwn(job);
        if (fight) {
            FightPotions.add(cleric, job.kind(), ClericBalance.BREW_BATCH);
            OrderWork.clear(cleric);
        } else if (order) OrderWork.advance(cleric, OrderWork.Stage.BOTTLES);
        else ClericBottles.add(cleric, level, ClericBalance.BREW_BATCH, strong);
        over = true;
        com.alex.test.village.brain.DiaryWork.count(ctx, "BREWED", ClericBalance.BREW_BATCH);
        showBottles(ctx.level(), false);
        sound(ctx, SoundEvents.BREWING_STAND_BREW);
        if (order) {
            ctx.brain().onClericCare(ctx, ClericBalance.POINTS_BREW, fight ? "brewed " + job.kind().potion + " for the fight" : "brewed potions for an order");
            return;
        }
        ctx.brain().onClericCare(ctx, ClericBalance.POINTS_BREW, strong ? "brewed healing potions" : "brewed herb bottles");
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + String.format(" CLERIC has %d herb bottles and %d healing potions now",
                ClericBottles.herbs(cleric, level), ClericBottles.potions(cleric)));
    }

    /** All three are in the satchel. */
    boolean isOver() { return over; }

    private static void forget(NpcEntity cleric) {
        CompoundTag data = cleric.getBrainData();
        data.remove(TAG_DONE);
        data.remove(TAG_DONE + "Of");
        data.remove(TAG_STRONG);
    }

    private void sound(Activity.Context ctx, net.minecraft.sounds.SoundEvent sound) {
        NpcEntity cleric = ctx.npc();
        ctx.level().playSound(null, cleric.getX(), cleric.getY(), cleric.getZ(), sound, SoundSource.NEUTRAL, 0.5f, 1.0f);
    }

    /** Done or called away. */
    void stop(ServerLevel level, NpcEntity cleric) {
        if (spot == null) return;
        showBottles(level, false);
        BrewingStands.release(level, spot.stand(), cleric.getUUID());
        if (cleric.getNpcId() != null) StandClaims.release(level, spot.tile(), cleric.getNpcId());
    }

    /**
     * Three bottles in an empty stand, or what is really in it. Only the look of
     * the block: the stand itself puts it right whenever its contents change or
     * it is loaded again.
     */
    private void showBottles(ServerLevel level, boolean brewing) {
        if (spot == null || !level.isLoaded(spot.stand())) return;
        BlockPos pos = spot.stand();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof BrewingStandBlock) || !(level.getBlockEntity(pos) instanceof BrewingStandBlockEntity stand)) return;
        boolean empty = true;
        for (int i = 0; i < 3; i++) empty &= stand.getItem(i).isEmpty();
        BlockState shows = state;
        for (int i = 0; i < 3; i++) shows = shows.setValue(BrewingStandBlock.HAS_BOTTLE[i], empty ? brewing : !stand.getItem(i).isEmpty());
        if (shows != state) level.setBlock(pos, shows, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }
}
