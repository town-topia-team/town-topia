package com.alex.test.village.villagers.mage.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.BarracksDrills;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import com.alex.test.village.villagers.mage.MageCastTiming;
import com.alex.test.village.villagers.mage.MageReagents;
import com.alex.test.village.villagers.mage.MageSettingsBridge;
import com.alex.test.village.villagers.mage.settings.MageSettingsSchema;
import com.alex.test.village.villagers.registry.VillagerRegistry;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import com.alex.test.village.villagers.sculptor.SnowStock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Mage makes snow for the Golem Sculptor, in the hours it is off duty: it goes to the Golem Workshop, stands by the
 * blue ice if there is some, and calls down one block of snow after the other. Each costs one reagent, burned in the same
 * tick the block is there. The blocks go to storage with the village's mark, where the Sculptor fetches them.
 */
public final class ConjureSnowActivity extends Activity {

    private enum Step { FETCH, WALK, CAST, STORE }

    /** Blocks in one go; ticks between looks whether snow is wanted, and after a visit that failed. */
    private static final int MOST = 4, LOOKS_EVERY = 100, RETRY_TICKS = 1200;
    private static final int GATHERS = 26, SHOWS = 30;
    private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>();
    private static final MageCastTiming.Clip CLIP = MageCastTiming.Clip.STARFALL;

    private final BlockPos stand;
    /** What it looks at: the blue ice, or the middle of the workshop. */
    private final BlockPos before;
    /** The cold of the ice helps: no pause between two blocks. */
    private final boolean cold;
    private int left, ticks, made;
    /** Reagents it had on it for its spells: these stay. */
    private int own;
    private Step step = Step.FETCH;
    @Nullable private Activity sub;

    private ConjureSnowActivity(BlockPos stand, BlockPos before, boolean cold, int blocks) {
        this.stand = stand;
        this.before = before;
        this.cold = cold;
        this.left = blocks;
    }

    /** Snow for the Sculptor now, or null when none is wanted, this is not the hour, or there is nothing to pay with. */
    @Nullable
    public static Activity forMage(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!isItsHour(ctx)) return null;
        long now = ctx.level().getGameTime();
        Long until = NOT_BEFORE.get(ctx.model().npcId);
        if (until != null && now < until && until - now <= RETRY_TICKS) return null;
        wait(ctx, LOOKS_EVERY);
        // Called away before it could put its snow in storage: that first, nobody else would.
        if (SculptorSupplies.carried(npc, Items.SNOW_BLOCK) > 0) {
            wait(ctx, RETRY_TICKS);
            return new ConjureSnowActivity(npc.blockPosition(), npc.blockPosition(), false, 0);
        }
        // One Mage at it is enough.
        for (VillagerModel other : ctx.mgr().getVillagers()) if (other.brain().currentActivity() instanceof ConjureSnowActivity) return null;
        int wanted = Math.min(MOST, SnowStock.wanted(ctx.mgr(), ctx.level()));
        int pays = forSnow(ctx, Items.AMETHYST_SHARD) + forSnow(ctx, Items.LAPIS_LAZULI);
        wanted = Math.min(wanted, pays / SculptorBalance.REAGENTS_PER_SNOW_BLOCK);
        if (wanted < 1) return null;
        ConjureSnowActivity best = null;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof GolemWorkshopBuilding workshop) || workshop.workshop() == null) continue;
            ConjureSnowActivity one = in(ctx, workshop, workshop.workshop().plinth(), wanted);
            if (one != null && (best == null || one.cold && !best.cold)) best = one;
        }
        if (best == null) wait(ctx, RETRY_TICKS);
        return best;
    }

    private static int forSnow(Context ctx, Item reagent) {
        return SculptorSupplies.forSnow(ctx.mgr(), ctx.level(), ctx.npc(), reagent);
    }

    private static void wait(Context ctx, int ticks) {
        NOT_BEFORE.put(ctx.model().npcId, ctx.level().getGameTime() + ticks);
        if (NOT_BEFORE.size() > 256) NOT_BEFORE.clear();
    }

    private static boolean isItsHour(Context ctx) {
        return ctx.npc().getProfession() == Profession.MAGE && MageSettingsBridge.setting(ctx.npc(), MageSettingsSchema.WORK_ENABLED)
                && BarracksDrills.inWindow(ctx) && !VillagerBrain.heldAsleepAfterSkip(ctx);
    }

    /** A free tile of the workshop, beside its blue ice if it has some, else as far from the plinth as there is room. */
    @Nullable
    private static ConjureSnowActivity in(Context ctx, GolemWorkshopBuilding workshop, BlockPos plinth, int blocks) {
        ServerLevel level = ctx.level();
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || !level.isLoaded(plinth)) return null;
        BlockPos best = null, ice = null;
        double most = -1;
        for (BlockPos tile : workshop.getNavMeshBlocks()) {
            double off = Math.sqrt(tile.distSqr(plinth));
            if (off < 2 || !BuildingAccess.isUsableNode(graph.nodeAt(tile.getX(), tile.getY(), tile.getZ()))
                    || !StandClaims.isFreeFor(level, tile, ctx.npc().getUUID()) || ctx.model().hasRecentMoveFailure(tile)) continue;
            BlockPos cold = iceBeside(level, tile);
            double worth = off + (cold != null ? 100 : 0);
            if (worth <= most) continue;
            most = worth;
            best = tile.immutable();
            ice = cold;
        }
        return best == null ? null : new ConjureSnowActivity(best, ice != null ? ice : plinth, ice != null, blocks);
    }

    @Nullable
    private static BlockPos iceBeside(ServerLevel level, BlockPos tile) {
        for (Direction side : Direction.Plane.HORIZONTAL) for (int up = 0; up <= 1; up++)
            if (level.getBlockState(tile.relative(side).above(up)).is(Blocks.BLUE_ICE)) return tile.relative(side);
        return null;
    }

    @Override
    public String name() { return "conjuring_snow"; }

    @Override
    protected void start(Context ctx) {
        ctx.npc().setActivityLabel("conjure snow");
        own = MageReagents.count(ctx.npc().getInventory());
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " MAGE off to conjure " + left + " snow for the Golem Sculptor");
    }

    @Override
    protected Status tick(Context ctx) {
        if (step == Step.FETCH && left == 0) return store(ctx);
        if (step != Step.STORE) {
            if (GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level()) || GuardAlertSystem.isOnAlert(ctx.npc())) return Status.DONE;
            // Its watch begins: what is made still goes to storage.
            if (!isItsHour(ctx) || VillagerRegistry.shouldWorkNow(Profession.MAGE, ctx)) {
                if (made == 0) return Status.DONE;
                endSub(ctx);
                return store(ctx);
            }
        }
        if (step == Step.WALK || step == Step.CAST) StandClaims.claim(ctx.level(), stand, ctx.npc().getUUID());
        return switch (step) {
            case FETCH -> fetch(ctx);
            case WALK -> walk(ctx);
            case CAST -> cast(ctx);
            case STORE -> {
                Status status = sub.tickOuter(ctx);
                yield status == Status.RUNNING ? Status.RUNNING : Status.DONE;
            }
        };
    }

    private Status fetch(Context ctx) {
        if (sub != null) {
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            endSub(ctx);
            if (status == Status.FAILED) return failed(ctx);
        }
        int missing = own + left * SculptorBalance.REAGENTS_PER_SNOW_BLOCK - MageReagents.count(ctx.npc().getInventory());
        if (missing > 0) {
            int amethyst = forSnow(ctx, Items.AMETHYST_SHARD), lapis = forSnow(ctx, Items.LAPIS_LAZULI);
            if (amethyst + lapis < missing) return failed(ctx);
            Item what = amethyst > 0 ? Items.AMETHYST_SHARD : Items.LAPIS_LAZULI;
            sub = FetchFromStorageActivity.forItem(new ItemStack(what), Math.min(missing, amethyst > 0 ? amethyst : lapis), "fetch_reagents_for_snow");
            return Status.RUNNING;
        }
        sub = new MoveActivity(stand, VillagerModel.WALK_SPEED, true, true);
        step = Step.WALK;
        return Status.RUNNING;
    }

    private Status walk(Context ctx) {
        Status status = sub.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        endSub(ctx);
        if (status == Status.FAILED) return failed(ctx);
        ctx.model().stopMoving();
        ticks = 0;
        step = Step.CAST;
        return Status.RUNNING;
    }

    private Status failed(Context ctx) {
        wait(ctx, RETRY_TICKS);
        return Status.FAILED;
    }

    private Status cast(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        npc.holdStillForAnimation();
        GuardCombatRules.face(npc, Vec3.atCenterOf(before));
        int release = MageCastTiming.releaseTicks(CLIP, 1);
        if (ticks == 0) {
            npc.clearDisplayItem();
            npc.startWorkAnimation(MageCastTiming.state(CLIP), MageCastTiming.clipSpeed(CLIP, release));
        }
        // Flakes come down out of nowhere round its raised hands, more and more of them.
        Vec3 ahead = Vec3.directionFromRotation(0, npc.getYRot()), over = npc.position().add(ahead.scale(0.6)).add(0, 2.2, 0);
        if (ticks < release && ticks % 2 == 0) {
            double wide = 1.1 * (1 - ticks / (double) release) + 0.15;
            level.sendParticles(ParticleTypes.SNOWFLAKE, over.x, over.y + 0.5, over.z, 1 + ticks / 8, wide, 0.25, wide, 0.01);
        }
        if (ticks == release - GATHERS / 2) sound(level, over, 0.6F, 1.5F);
        if (ticks == release) {
            if (!conjure(ctx)) return left > 0 && made == 0 ? failed(ctx) : store(ctx);
            Vec3 at = over.subtract(0, 0.9, 0);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, 26, 0.25, 0.25, 0.25, 0.05);
            level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 18, 0.3, 0.3, 0.3, 0.06);
            level.playSound(null, npc.blockPosition(), SoundEvents.SNOW_PLACE, SoundSource.NEUTRAL, 1F, 0.8F);
            sound(level, at, 0.9F, 1.1F);
        }
        ticks++;
        int ends = release + MageCastTiming.followThroughTicks(CLIP);
        if (ticks == ends) npc.setAnimation(VillagerAnimationState.IDLE);
        // The block in its hand for a moment, as big as when a player holds it.
        if (ticks == ends) npc.holdDisplayItem(new ItemStack(Items.SNOW_BLOCK), level.getGameTime() + SHOWS);
        if (ticks < ends + (cold ? SHOWS : SHOWS * 3)) return Status.RUNNING;
        ticks = 0;
        return left > 0 ? Status.RUNNING : store(ctx);
    }

    private static void sound(ServerLevel level, Vec3 at, float loud, float high) {
        level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, loud, high);
    }

    /** The reagent burns and the block is there, or neither. */
    private boolean conjure(Context ctx) {
        var pack = ctx.npc().getInventory();
        if (MageReagents.count(pack) < own + SculptorBalance.REAGENTS_PER_SNOW_BLOCK) return false;
        if (!pack.addItem(VillageItemOwnership.produce(new ItemStack(Items.SNOW_BLOCK), ctx.mgr()))) return false;
        MageReagents.spend(pack, SculptorBalance.REAGENTS_PER_SNOW_BLOCK);
        left--;
        // Told with the first block: an alarm can come before the last one.
        if (made++ == 0) DiaryMoments.did(ctx.npc(), DiaryMoments.What.SNOW, null);
        return true;
    }

    private Status store(Context ctx) {
        ctx.npc().clearDisplayItem();
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " MAGE conjured " + made + " snow");
        if (DepositActivity.countDepositable(ctx) <= 0) return Status.DONE;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        StandClaims.release(ctx.level(), stand, ctx.npc().getUUID());
        sub = new DepositActivity();
        step = Step.STORE;
        return Status.RUNNING;
    }

    private void endSub(Context ctx) {
        if (sub != null) sub.stop(ctx);
        sub = null;
    }

    @Override
    public void stop(Context ctx) {
        endSub(ctx);
        StandClaims.release(ctx.level(), stand, ctx.npc().getUUID());
        ctx.npc().clearDisplayItem();
        if (ctx.npc().getAnimation().isMageCast()) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }
}
