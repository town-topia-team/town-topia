package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.goal.GolemRandomStrollInVillageGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Iron golems belong to our villages: our villagers claim no vanilla village
 * spots, so Minecraft never sees a village here and a golem drifts away. Each
 * golem gets a home (the village whose border it stands in), walks back when
 * it strays out, and wanders inside the border instead of anywhere. There it
 * has a life: flowers, a friend, company on a walk, visits indoors.
 */
public final class GolemEvents {

    /** Above the vanilla stroll (4), below fighting (1); the vanilla walk-back (2) finds no village here. */
    private static final int RETURN_PRIORITY = 2;
    private static final int STILL_PRIORITY = -1, RESCUE_PRIORITY = -1, OUT_TO_FIGHT_PRIORITY = 0, MEND_PRIORITY = 0, FIGHT_PRIORITY = 0, RAID_PRIORITY = 2, VISIT_PRIORITY = 2, FLOWER_PRIORITY = 3, COMPANY_PRIORITY = 4;

    private GolemEvents() {}

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof IronGolem golem) || !(event.getLevel() instanceof ServerLevel)) return;
        WrappedGoal stroll = null;
        for (WrappedGoal wrapped : golem.goalSelector.getAvailableGoals()) {
            // Already set up (the same golem joining again).
            if (wrapped.getGoal() instanceof GolemReturnHomeGoal) return;
            if (wrapped.getGoal() instanceof GolemRandomStrollInVillageGoal) stroll = wrapped;
        }
        VillageGolem own = VillageGolem.of(golem);
        GolemHome home = own.home();
        golem.goalSelector.addGoal(RETURN_PRIORITY, new GolemReturnHomeGoal(golem, home));
        // Doors, moves and mending are made for Minecraft's own golem: another mod's only gets a home.
        if (VillageGolem.isIronGolem(golem)) {
            own.fullSize();
            golem.goalSelector.addGoal(STILL_PRIORITY, new GolemStillGoal(golem, own));
            golem.goalSelector.addGoal(RESCUE_PRIORITY, new GolemRescueGoal(golem, own));
            golem.goalSelector.getAvailableGoals().stream().filter(w -> w.getGoal().getClass() == MeleeAttackGoal.class).findFirst().ifPresent(swing -> {
                GolemFightGoal fight = new GolemFightGoal(golem, own);
                golem.goalSelector.removeGoal(swing.getGoal());
                golem.goalSelector.addGoal(swing.getPriority(), new GolemMeleeGoal(golem, fight));
                golem.goalSelector.addGoal(FIGHT_PRIORITY, fight);
            });
            golem.goalSelector.addGoal(MEND_PRIORITY, new GolemMendGoal(golem, own));
            golem.goalSelector.addGoal(MEND_PRIORITY, new GolemDruidGoal(golem, own));
            golem.goalSelector.addGoal(MEND_PRIORITY, new GolemGiftGoal(golem, own));
            golem.goalSelector.addGoal(MEND_PRIORITY, new GolemBellGoal(golem, own));
            golem.goalSelector.addGoal(FIGHT_PRIORITY, new GolemShieldGoal(golem, own));
            golem.goalSelector.addGoal(MEND_PRIORITY, new GolemSeatGoal(golem, own));
            golem.goalSelector.addGoal(RAID_PRIORITY, new GolemRaidGoal(golem, home, own::village, () -> own.indoors() != null));
            golem.goalSelector.addGoal(OUT_TO_FIGHT_PRIORITY, new GolemVisitGoal(golem, own, true));
            golem.goalSelector.addGoal(VISIT_PRIORITY, new TugGoal(golem, own));
            golem.goalSelector.addGoal(VISIT_PRIORITY, new GolemVisitGoal(golem, own, false));
            golem.goalSelector.addGoal(FLOWER_PRIORITY, new GolemFlowerGoal(golem, own));
            golem.goalSelector.addGoal(FLOWER_PRIORITY, new GolemGardenGoal(golem, own));
            golem.goalSelector.addGoal(FLOWER_PRIORITY, new AncientVisitGoal(golem, own));
            golem.goalSelector.addGoal(FLOWER_PRIORITY, new GolemLogGoal(golem, own));
            golem.goalSelector.addGoal(COMPANY_PRIORITY, new GolemCompanyGoal(golem, own));
            golem.targetSelector.addGoal(0, new GolemFriendGuardGoal(golem, own));
            golem.targetSelector.addGoal(0, new GolemOtherFoeGoal(golem, home));
            golem.targetSelector.getAvailableGoals().stream().filter(w -> w.getGoal().getClass() == HurtByTargetGoal.class).map(WrappedGoal::getGoal).toList().forEach(golem.targetSelector::removeGoal);
            golem.targetSelector.addGoal(2, new GolemHurtByGoal(golem, home));
            // Minecraft's own two again, without the foe it has just given up.
            golem.targetSelector.getAvailableGoals().stream().filter(w -> w.getPriority() == 3 && w.getGoal().getClass() == NearestAttackableTargetGoal.class).map(WrappedGoal::getGoal).toList().forEach(golem.targetSelector::removeGoal);
            golem.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(golem, Player.class, 10, true, false, one -> golem.isAngryAt(one) && home.mayChase(one)));
            golem.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(golem, Mob.class, 5, false, false, one -> one instanceof Enemy && !(one instanceof Creeper) && !GolemFightGoal.isTame(one) && home.mayChase(one)));
        }
        if (stroll != null) {
            golem.goalSelector.removeGoal(stroll.getGoal());
            golem.goalSelector.addGoal(stroll.getPriority(), new GolemHomeStrollGoal(golem, home, stroll.getGoal()));
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof IronGolem golem && event.getEntity() instanceof ServerPlayer player)
            VillageGolem.of(golem).sendTo(player);
    }

    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (event.getEntity() instanceof IronGolem one && !one.level().isClientSide()) VillageGolem.of(one).home().keepInside();
        if (event.getEntity() instanceof IronGolem golem && golem.level() instanceof ServerLevel level && VillageGolem.isIronGolem(golem)) {
            VillageGolem.of(golem).home().forgetTheDead();
            VillageGolem.of(golem).bellTick(level);
            VillageGolem.of(golem).growTick();
            if (golem.isVehicle()) GolemSeat.tick(golem);
        }
    }

    /** Bumping into somebody's tame monster is no fight: Minecraft's golem makes whatever monster it touches its target. */
    @SubscribeEvent
    public static void onChangeTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof IronGolem && event.getNewAboutToBeSetTarget() != null && GolemFightGoal.isTame(event.getNewAboutToBeSetTarget())) event.setCanceled(true);
    }

    /** Small only in a doorway. Asked for every entity while it is being made, so it must stay this cheap. */
    @SubscribeEvent
    public static void onSize(EntityEvent.Size event) {
        if (event.getEntity() instanceof IronGolem golem && VillageGolem.isInDoorway(golem))
            event.setNewSize(EntityDimensions.scalable(0.7F, 1.95F).withEyeHeight(1.6F));
    }

    /** A flower in the hand of a player: from now on that is the kind it gives. */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof IronGolem golem) || !VillageGolem.isIronGolem(golem) || event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack held = event.getItemStack();
        if (!held.is(ItemTags.SMALL_FLOWERS)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        VillageGolem own = VillageGolem.of(golem);
        VillageManager village = own.village();
        if (village == null || golem.getTarget() != null || own.move() != null || own.flower() == held.getItem()) return;
        own.setFlower(held.getItem());
        held.consume(1, event.getEntity());
        golem.getLookControl().setLookAt(event.getEntity(), 30, 30);
        own.play(GolemMove.HEAD_NOD);
        level.playSound(null, golem.blockPosition(), SoundEvents.GRASS_PLACE, SoundSource.NEUTRAL, 0.8F, 1.1F);
        level.sendParticles(ParticleTypes.HEART, golem.getX(), golem.getY() + 2.9, golem.getZ(), 3, 0.3, 0.1, 0.3, 0);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /** In a village golems are mended by their Sculptor alone, so nothing else that heals reaches them. */
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof AbstractGolem golem && GolemRule.onlySculptorMends(golem)
                && !(SmallGolem.of(golem) instanceof SmallGolem small ? small.isMending() : golem instanceof IronGolem iron && VillageGolem.of(iron).isMending())) event.setCanceled(true);
    }

    /** An ingot by hand, as Minecraft mends them. The server knows the village, so a client never guesses the outcome. */
    @SubscribeEvent
    public static void onIronByHand(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof IronGolem golem) || !VillageGolem.isIronGolem(golem) || !event.getItemStack().is(Items.IRON_INGOT)
                || golem.getHealth() >= golem.getMaxHealth()) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            if (!GolemRule.onlySculptorMends(golem)) return;
            GolemRule.tellWhoMends(player, golem);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /** Squeezing past a door frame is part of the walk through it: Minecraft would take it for stuck in the wall. */
    @SubscribeEvent
    public static void onSqueeze(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof IronGolem golem && event.getSource().is(DamageTypes.IN_WALL) && VillageGolem.isInDoorway(golem)) event.setCanceled(true);
    }

    /** Small in a doorway it would fit into a boat or a cart, and grow in it. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.isMounting() && event.getEntityMounting() instanceof IronGolem golem && VillageGolem.isInDoorway(golem)) event.setCanceled(true);
    }
}
