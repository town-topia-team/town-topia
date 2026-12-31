package com.alex.test.village.golem;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.social.TalkManner;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/**
 * The garden on its back. Crops it passes grow a step now and then; and once a day it goes to a Farmer who has a moment, turns its
 * back to him and holds still while he picks what is ripe there: a flower, or a few berries.
 */
final class GolemGardenGoal extends Goal {

    private static final double LOOKS_FOR = 24, STANDS_AT = 1.5, NOTICED_AT = 5;
    private static final int WALK_TICKS = 300, RETRY = 400, FIRST_HOUR = 1500, LAST_HOUR = 11500, TURNS_FOR = 20, PICKS_FOR = 44, HAS_IT_AT = 24, SHOWS_FOR = 60;
    private static final List<Item> BEARS = List.of(Items.POPPY, Items.SWEET_BERRIES, Items.DANDELION, Items.CORNFLOWER, Items.SWEET_BERRIES, Items.OXEYE_DAISY, Items.AZURE_BLUET);

    private enum Step { WALK, TURN, PICK, THANKS }

    private final IronGolem golem;
    private final VillageGolem own;
    private Step step = Step.WALK;
    @Nullable private NpcEntity farmer;
    @Nullable private VillagerBrain held;
    private int ticks, nextLook, growsAt;
    private boolean over, gotIt;

    GolemGardenGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        growsAt = golem.tickCount + golem.getRandom().nextInt(SculptorBalance.GARDEN_EVERY);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    // ---- the crops it passes --------------------------------------------------------------------------------------

    /** Every tick, whatever else it is doing; a step grown is paid for with a wait. */
    static int grow(IronGolem golem, VillageGolem own, ServerLevel level, int nextAt) {
        VillageManager village = own.village();
        if (village == null || !own.has(GolemUpgrade.GARDEN)) return golem.tickCount + SculptorBalance.GARDEN_EVERY;
        List<BlockPos> young = new ArrayList<>();
        int r = SculptorBalance.GARDEN_REACH;
        for (BlockPos at : BlockPos.betweenClosed(golem.blockPosition().offset(-r, -1, -r), golem.blockPosition().offset(r, 1, r)))
            if (level.isLoaded(at) && level.getBlockState(at).getBlock() instanceof CropBlock crop && !crop.isMaxAge(level.getBlockState(at)) && village.contains(at)) young.add(at.immutable());
        if (young.isEmpty()) return golem.tickCount + 20;
        BlockPos at = young.get(golem.getRandom().nextInt(young.size()));
        BlockState crop = level.getBlockState(at);
        CropBlock kind = (CropBlock) crop.getBlock();
        level.setBlock(at, kind.getStateForAge(Math.min(kind.getMaxAge(), kind.getAge(crop) + 1)), 2);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 6, 0.3, 0.25, 0.3, 0);
        level.playSound(null, at, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 0.5F, 1.1F);
        return golem.tickCount + SculptorBalance.GARDEN_EVERY;
    }

    // ---- the Farmer ------------------------------------------------------------------------------------------------

    @Override
    public boolean canUse() {
        if (golem.tickCount >= growsAt && golem.level() instanceof ServerLevel level) growsAt = grow(golem, own, level, growsAt);
        if (golem.tickCount < nextLook) return false;
        nextLook = golem.tickCount + 40;
        if (!own.has(GolemUpgrade.GARDEN) || own.isPickedOn(VillageDays.dayIndex(golem.level().getDayTime())) || own.move() != null || !calm()) return false;
        long hour = golem.level().getDayTime() % 24000;
        if (hour < FIRST_HOUR || hour > LAST_HOUR || own.isStillIndoors((ServerLevel) golem.level())) return false;
        if (own.village() == null) return false;
        ItemStack bears = bears(VillageDays.dayIndex(golem.level().getDayTime()));
        // One whose pack is full gets nothing, so he is not kept from his work either.
        farmer = golem.level().getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 3, LOOKS_FOR),
                npc -> isFree(npc) && npc.getInventory().capacityFor(bears) >= bears.getCount()).stream()
                .min(Comparator.comparingDouble(golem::distanceToSqr)).orElse(null);
        nextLook = golem.tickCount + (farmer == null ? 100 : RETRY);
        return farmer != null;
    }

    private boolean calm() {
        return golem.getTarget() == null && golem.hurtTime == 0 && golem.onGround() && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle()
                && !golem.isInWater() && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    private boolean isFree(NpcEntity npc) {
        VillagerBrain brain = npc.isAlive() && npc.getProfession() == Profession.FARMER ? brainOf(npc) : null;
        return brain != null && brain.isFreeToChat() && !npc.isChairSeated() && npc.onGround();
    }

    @Nullable
    private VillagerBrain brainOf(NpcEntity npc) {
        VillageManager village = own.village();
        VillagerModel model = village == null || npc.getNpcId() == null ? null : village.getModel(npc.getNpcId());
        return model != null && model.puppet() == npc ? model.brain() : null;
    }

    @Override
    public void start() {
        next(Step.WALK);
        over = gotIt = false;
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !over && farmer != null && farmer.isAlive() && calm();
    }

    @Override
    public void tick() {
        ticks++;
        if (golem.tickCount >= growsAt) growsAt = grow(golem, own, (ServerLevel) golem.level(), growsAt);
        if (step == Step.WALK) {
            walk();
            return;
        }
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        if (held == null || !held.isHeldBy(golem)) {
            over = true;
            return;
        }
        switch (step) {
            case TURN -> {
                // Its back to him.
                float yaw = (float) (Mth.atan2(golem.getZ() - farmer.getZ(), golem.getX() - farmer.getX()) * Mth.RAD_TO_DEG) - 90;
                golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, 12));
                golem.yBodyRot = golem.yHeadRot = golem.getYRot();
                if (ticks < TURNS_FOR) return;
                own.play(GolemMove.FITTED);
                farmer.startWorkAnimation(VillagerAnimationState.PICK, 1F);
                next(Step.PICK);
            }
            case PICK -> {
                if (ticks == HAS_IT_AT) pick((ServerLevel) golem.level());
                if (ticks < PICKS_FOR) return;
                if (gotIt) farmer.playTalk(TalkMoves.Move.TALK_THANKS, new TalkManner(false, TalkManner.Pace.NORMAL, true));
                own.release();
                next(Step.THANKS);
            }
            default -> {
                golem.getLookControl().setLookAt(farmer, 30, 30);
                if (ticks > SHOWS_FOR) over = true;
            }
        }
    }

    private void walk() {
        golem.getLookControl().setLookAt(farmer, 30, 30);
        double apart = Math.hypot(golem.getX() - farmer.getX(), golem.getZ() - farmer.getZ());
        VillagerBrain brain = brainOf(farmer);
        boolean mine = held != null && held.isHeldBy(golem);
        if (brain == null || ticks > WALK_TICKS || !mine && !isFree(farmer)) {
            over = true;
            return;
        }
        if (!mine && apart < NOTICED_AT && golem.getSensing().hasLineOfSight(farmer) && brain.requestCareHold(golem, 100)) held = brain;
        if (apart <= STANDS_AT * golem.getScale() && Math.abs(golem.getY() - farmer.getY()) < 0.6 && brain.requestCareHold(golem, TURNS_FOR + PICKS_FOR + SHOWS_FOR + 10)) {
            held = brain;
            next(Step.TURN);
        } else if (ticks % 10 == 1) golem.getNavigation().moveTo(farmer, own.pace());
    }

    /** What hangs on it that day, as goods of its village. */
    private ItemStack bears(long day) {
        Item item = BEARS.get((int) Math.floorMod(day + golem.getId(), (long) BEARS.size()));
        return com.alex.test.village.tokens.VillageItemOwnership.produce(new ItemStack(item, item == Items.SWEET_BERRIES ? 3 : 1), own.village());
    }

    private void pick(ServerLevel level) {
        long day = VillageDays.dayIndex(level.getDayTime());
        ItemStack found = bears(day);
        Item item = found.getItem();
        if (found.isEmpty() || !farmer.getInventory().addItem(found.copy())) return;              // his pack has filled up since: it is still there later
        gotIt = true;
        own.picked(day);
        farmer.holdDisplayItem(new ItemStack(item), level.getGameTime() + PICKS_FOR - HAS_IT_AT + SHOWS_FOR);
        level.playSound(null, farmer.blockPosition(), item == Items.SWEET_BERRIES ? SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES : SoundEvents.FLOWERING_AZALEA_BREAK, SoundSource.NEUTRAL, 0.8F, 1.1F);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, golem.getX(), golem.getY() + 1.9, golem.getZ(), 6, 0.4, 0.3, 0.4, 0);
    }

    @Override
    public void stop() {
        if (held != null) held.releaseCareHold(golem);
        if (farmer != null && farmer.getAnimation() == VillagerAnimationState.PICK) farmer.setAnimation(VillagerAnimationState.IDLE);
        if (own.move() == GolemMove.FITTED) own.stop();
        held = null;
        farmer = null;
        golem.getNavigation().stop();
    }
}
