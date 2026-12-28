package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VanillaNavCount;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.social.TalkManner;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.Path;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/**
 * About once a village day the golem walks up to one of our villagers and gives them a flower: held out, picked off the
 * grass, or on one knee for a child. The villager stops, takes it, shows it and says thanks, then goes on with what
 * they were doing. Minecraft's own flower goal looks only for Minecraft's villagers, so ours never got one.
 */
final class GolemFlowerGoal extends Goal {

    private static final double LOOKS_FOR = 16;
    /** Between their middles when it stops: its hand then ends just in front of the villager. */
    private static final double STANDS_AT = 2.1;
    private static final int WALK_TICKS = 240, RETRY_TICKS = 300;
    /** This near the villager sees it coming and waits for it, that long. */
    private static final double NOTICED_AT = 6;
    private static final int WAITS_FOR = 100;
    /** Ways it looks for in one go: each one costs, and in a full street the first is nearly always good. */
    private static final int MOST_TRIED = 3;
    /** From the hand being out until the villager takes the flower, and how long it shows it. */
    private static final int TAKES_AFTER = 16, SHOWS_FOR = 70;

    private enum Step { WALK, GIVE, TAKEN }

    private final IronGolem golem;
    private final VillageGolem own;
    private Step step = Step.WALK;
    @Nullable private NpcEntity villager;
    @Nullable private VillagerBrain held;
    private GolemMove move = GolemMove.FLOWER_OFFER;
    private int ticks, retryAt;
    private boolean over;

    GolemFlowerGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        boolean asked = own.wishes(VillageGolem.Wish.FLOWER);
        if (!asked && golem.tickCount < retryAt || (golem.tickCount + golem.getId()) % 40 != 0) return false;
        VillageManager village = own.village();
        if (village == null || !golem.onGround() || !calm()) return false;
        long time = golem.level().getDayTime();
        int hour = (int) (time % 24000);
        if (!asked && (hour < GolemPick.hour(golem.getUUID().getLeastSignificantBits()) || hour > 11500 || !own.hasFlowerLeft(time / 24000))) return false;
        villager = choose();
        if (villager == null) retryAt = golem.tickCount + RETRY_TICKS;
        return villager != null;
    }

    private boolean calm() {
        return golem.getTarget() == null && golem.hurtTime == 0 && !golem.isLeashed()
                && !golem.isPassenger() && !golem.isVehicle() && !golem.isInWater()
                && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    @Nullable
    private NpcEntity choose() {
        List<NpcEntity> near = golem.level().getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 3, LOOKS_FOR),
                npc -> npc.isAlive() && free(npc));
        return near.stream().filter(npc -> liking(npc) > 0)
                .sorted(Comparator.comparingDouble(this::liking).reversed()).limit(MOST_TRIED)
                .filter(npc -> {
                    Path way = golem.getNavigation().createPath(npc, 2);
                    return way != null && way.canReach();
                }).findFirst().orElse(null);
    }

    private double liking(NpcEntity npc) {
        return GolemPick.liking(golem.distanceTo(npc), LOOKS_FOR, npc.getUUID().equals(own.friend()), npc.getProfession() == Profession.CHILD);
    }

    @Nullable
    private VillagerBrain brainOf(NpcEntity npc) {
        VillageManager village = own.village();
        if (village == null || npc.getNpcId() == null) return null;
        com.alex.test.village.VillagerModel model = village.getModel(npc.getNpcId());
        return model != null && model.puppet() == npc ? model.brain() : null;
    }

    private boolean free(NpcEntity npc) {
        VillagerBrain brain = brainOf(npc);
        return brain != null && brain.isFreeToChat() && !npc.isChairSeated() && npc.onGround();
    }

    @Override
    public void start() {
        own.wish(VillageGolem.Wish.NONE);
        step = Step.WALK;
        ticks = 0;
        over = false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !over && villager != null && villager.isAlive() && calm();
    }

    @Override
    public void tick() {
        ticks++;
        golem.getLookControl().setLookAt(villager, 30, 30);
        switch (step) {
            case WALK -> walk();
            case GIVE -> give();
            case TAKEN -> {
                turnTo();
                if (ticks >= move.back() + 30) over = true;
            }
        }
    }

    private void walk() {
        double apart = Math.sqrt(golem.distanceToSqr(villager.getX(), golem.getY(), villager.getZ()));
        if (apart <= STANDS_AT * golem.getScale() + 0.5 && Math.abs(golem.getY() - villager.getY()) < 0.6 && golem.onGround() && golem.getSensing().hasLineOfSight(villager)) {
            golem.getNavigation().stop();
            boolean child = villager.getProfession() == Profession.CHILD;
            BlockPos under = golem.blockPosition().below();
            move = switch (GolemPick.style(child, golem.level().getBlockState(under).is(BlockTags.DIRT), own.flowersGiven())) {
                case KNEEL -> GolemMove.FLOWER_KNEEL;
                case PICK -> GolemMove.FLOWER_PICK;
                case OFFER -> GolemMove.FLOWER_OFFER;
            };
            VillagerBrain brain = brainOf(villager);
            if (brain == null || !brain.requestCareHold(golem, move.reached() + TAKES_AFTER + SHOWS_FOR)) {
                giveUp();
                return;
            }
            held = brain;
            step = Step.GIVE;
            ticks = 0;
            turnTo();
            own.showFlower(true);
            own.play(move);
            return;
        }
        if (held == null && apart < NOTICED_AT && golem.getSensing().hasLineOfSight(villager)) {
            VillagerBrain brain = brainOf(villager);
            if (brain != null && brain.requestCareHold(golem, WAITS_FOR)) held = brain;
        }
        if (ticks > WALK_TICKS || !(held != null && held.isHeldBy(golem)) && !free(villager)) {
            giveUp();
        } else if (ticks % 10 == 1) {
            golem.getNavigation().moveTo(villager, own.pace());
            VanillaNavCount.note(VanillaNavCount.Site.GOLEM, golem);
        }
    }

    private void give() {
        turnTo();
        if (held == null || !held.isHeldBy(golem)) {             // an alarm, or somebody else took over
            giveUp();
            return;
        }
        if (ticks == move.reached() - 6) villager.showBubble(ThoughtIcon.EMOTE_LOVE, false, 60);
        if (ticks < move.reached() + TAKES_AFTER) return;
        ServerLevel level = (ServerLevel) golem.level();
        long now = level.getGameTime();
        villager.holdDisplayItem(new ItemStack(own.flower()), now + SHOWS_FOR);
        villager.playTalk(golem.getRandom().nextBoolean() ? TalkMoves.Move.TALK_THANKS : TalkMoves.Move.TALK_LOVE,
                new TalkManner(false, TalkManner.Pace.NORMAL, true));
        level.sendParticles(ParticleTypes.HEART, villager.getX(), villager.getEyeY() + 0.5, villager.getZ(), 2, 0.25, 0.1, 0.25, 0);
        level.playSound(null, villager.blockPosition(), SoundEvents.GRASS_PLACE, villager.getSoundSource(), 0.6F, 1.3F);
        own.gaveFlower(level.getDayTime() / 24000, villager);
        own.showFlower(false);
        own.release();
        step = Step.TAKEN;
        ticks = 0;
    }

    /** Both feet stay put while it gives, so the body is turned here and not by the walk. */
    private void turnTo() {
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);          // no last bit of a slide with planted feet
        double dx = villager.getX() - golem.getX(), dz = villager.getZ() - golem.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, 12));
        golem.yBodyRot = Mth.approachDegrees(golem.yBodyRot, yaw, 12);
    }

    private void giveUp() {
        retryAt = golem.tickCount + RETRY_TICKS;
        over = true;
    }

    @Override
    public void stop() {
        if (held != null && step != Step.TAKEN) held.releaseCareHold(golem);
        own.stop();
        held = null;
        villager = null;
        golem.getNavigation().stop();
    }
}
