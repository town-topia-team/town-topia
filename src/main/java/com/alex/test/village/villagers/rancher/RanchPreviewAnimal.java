package com.alex.test.village.villagers.rancher;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import javax.annotation.Nullable;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;

/**
 * The still animal in front of {@code /villager preview rancher}, one at a time: the clip's own kind, placed as the clips
 * are made (tools/rancher/CONTRACT.md), its side toward the rancher and its head to the rancher's left, or its nose toward
 * him for feeding. A sheep loses its wool when the clip takes it off and has it back when the clip starts over. It goes
 * when the preview goes and is never read back from a save, so none is left over.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID)
public final class RanchPreviewAnimal {

    private static final String TAG = "towntopia_ranch_preview";

    private RanchPreviewAnimal() {}

    /** Whether it is a preview's: only a picture, so no ranch counts it and nobody works on it, wherever it is put. */
    public static boolean isOne(Animal animal) {
        return animal.entityTags().contains(TAG);
    }

    /** The kind of animal a ranch clip is shown on; null for every other clip. */
    @Nullable
    private static EntityType<? extends Animal> kindFor(VillagerAnimationState clip) {
        return switch (clip) {
            case RANCH_SHEAR -> EntityTypes.SHEEP;
            case RANCH_MILK, RANCH_FEED_TALL, RANCH_BRUSH -> EntityTypes.COW;
            case RANCH_FEED_PIG -> EntityTypes.PIG;
            case RANCH_EGG, RANCH_FEED_HEN -> EntityTypes.CHICKEN;
            default -> null;
        };
    }

    private static boolean isFeeding(VillagerAnimationState clip) {
        return clip == VillagerAnimationState.RANCH_FEED_TALL || clip == VillagerAnimationState.RANCH_FEED_PIG
                || clip == VillagerAnimationState.RANCH_FEED_HEN;
    }

    /** What a ranch clip draws in his hands or takes its colour from, as {@code RancherActivity} gives it at work. */
    public static ItemStack prop(VillagerAnimationState clip) {
        return new ItemStack(switch (clip) {
            case RANCH_SHEAR -> Items.WOOL.pick(DyeColor.WHITE);
            case RANCH_MILK -> Items.MILK_BUCKET;
            case RANCH_EGG -> Items.EGG;
            case RANCH_FEED_TALL -> Items.WHEAT;
            case RANCH_FEED_PIG -> Items.CARROT;
            case RANCH_FEED_HEN -> Items.WHEAT_SEEDS;
            case RANCH_BRUSH -> Items.LEATHER;
            default -> Items.AIR;
        });
    }

    /**
     * The preview's animal for this tick, made, changed or taken away as the clip needs it.
     *
     * @param clipTicks ticks since the preview's clip started, its blend in included
     */
    @Nullable
    public static Animal tick(NpcEntity rancher, @Nullable Animal animal, int clipTicks, float speed) {
        VillagerAnimationState clip = rancher.getAnimation();
        EntityType<? extends Animal> kind = kindFor(clip);
        float yaw = rancher.getYRot() + (isFeeding(clip) ? 180f : -90f);
        // The next clip may want another animal, or the same kind the other way round.
        // One on the lead is ButcherPreviewAnimal's, from the move before.
        if (animal != null && (animal.isRemoved() || animal.getType() != kind || animal.isLeashed()
                || Math.abs(RanchStand.off(animal.getYRot(), yaw)) > 1f)) {
            ButcherPreviewAnimal.discard(animal);
            animal = null;
        }
        if (kind == null) return null;
        if (animal == null) animal = place(rancher, kind, isFeeding(clip), yaw);
        if (animal instanceof Sheep sheep) {
            int into = (int) (clipTicks * speed) - VillagerAnimationState.WORK_BLEND_TICKS;
            boolean shorn = into >= 0 && into % VillagerAnimationState.RANCH_TICKS >= clip.ranchMoment();
            if (shorn && !sheep.isSheared())
                sheep.level().playSound(null, sheep, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1f, 1f);
            if (shorn != sheep.isSheared()) sheep.setSheared(shorn);
        }
        return animal;
    }

    @Nullable
    private static Animal place(NpcEntity rancher, EntityType<? extends Animal> kind, boolean feeding, float yaw) {
        Animal animal = com.alex.test.util.Legacy.create(kind, rancher.level());
        if (animal == null) return null;
        Vec3 at = rancher.position().add(Vec3.directionFromRotation(0f, rancher.getYRot())
                .scale(RanchStepUp.away(animal, feeding)));
        // Its chunk and his may not unload together: the one left standing there goes first.
        for (Animal old : rancher.level().getEntitiesOfClass(Animal.class, AABB.ofSize(at, 1.0, 1.0, 1.0),
                old -> isOne(old) && old.distanceToSqr(at) < 0.01)) old.discard();
        animal.snapTo(at.x, at.y, at.z, yaw, 0f);
        animal.setYBodyRot(yaw);
        animal.setYHeadRot(yaw);
        animal.setNoAi(true);
        animal.setNoGravity(true);
        animal.setSilent(true);
        animal.setPermanentlyInvulnerable(true);
        // A hen without a mind still lays.
        if (animal instanceof Chicken hen) hen.eggTime = Integer.MAX_VALUE;
        animal.addTag(TAG); // before it is there: a rancher at work must never see it without
        if (!rancher.level().addFreshEntity(animal)) return null;
        // Told after it is there, or no player hears of it: a hen in the air flaps its wings for ever.
        animal.setOnGround(true);
        return animal;
    }

    /** A preview's animal that got into a save stays out of the world: a running preview makes itself a new one. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof Animal animal && isOne(animal))
            event.setCanceled(true);
    }
}
