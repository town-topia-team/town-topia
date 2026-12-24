package com.alex.test.village.villagers.butcher.behavior;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.butcher.lead.LeadWalk;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import javax.annotation.Nullable;
import net.minecraft.world.entity.EntityTypes;

/**
 * The still animal of {@code /villager preview butcher}, and of the rancher's moves with the lead, one at a time,
 * placed as the clips are made (tools/butcher/CONTRACT.md):
 * across in front of it for a blow, nose to nose for the lead, further off on the rope for the pull, behind it for the walk.
 * As {@code RanchPreviewAnimal}: it goes when the preview goes and is never read back from a save.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID)
public final class ButcherPreviewAnimal {

    /** The rancher's preview animals carry the same one: no ranch counts them, nobody works on them ({@code RanchPreviewAnimal.isOne}). */
    public static final String TAG = "towntopia_ranch_preview";

    private ButcherPreviewAnimal() {}

    @Nullable
    private static EntityType<? extends Animal> kindFor(VillagerAnimationState clip) {
        return switch (clip) {
            case BUTCHER_BLOW_TALL, BUTCHER_CLEAN_COW, BUTCHER_LEAD_ON, BUTCHER_LEAD_PULL, BUTCHER_LEAD_WALK -> EntityTypes.COW;
            case BUTCHER_BLOW_SHEEP, BUTCHER_CLEAN_SHEEP -> EntityTypes.SHEEP;
            case BUTCHER_BLOW_PIG, BUTCHER_CLEAN_PIG, BUTCHER_LEAD_ON_LOW -> EntityTypes.PIG;
            case BUTCHER_BLOW_CHICKEN, BUTCHER_CLEAN_CHICKEN -> EntityTypes.CHICKEN;
            default -> null;
        };
    }

    /** What a clip shows in its hands or on the block, as {@code ButcherActivity} gives it at work. */
    public static ItemStack prop(VillagerAnimationState clip) {
        return switch (clip) {
            case BUTCHER_GATHER, BUTCHER_STEEL, BUTCHER_CUT_BIG -> new ItemStack(Items.BEEF);
            case BUTCHER_CUT_CHICKEN -> new ItemStack(Items.CHICKEN);
            default -> ItemStack.EMPTY;
        };
    }

    /**
     * The preview's animal for this tick, made, changed or taken away as the clip needs it.
     *
     * @param clipTicks ticks since the preview's clip started, its blend in included
     */
    @Nullable
    public static Animal tick(NpcEntity butcher, @Nullable Animal animal, int clipTicks, float speed) {
        VillagerAnimationState clip = butcher.getAnimation();
        EntityType<? extends Animal> kind = kindFor(clip);
        boolean leading = clip.isButcherLoop(), leadOn = clip.isButcherLeadOn();
        float yaw = butcher.getYRot() + (clip == VillagerAnimationState.BUTCHER_LEAD_WALK ? 0f : leading || leadOn ? 180f : 90f);
        double ahead = switch (clip) {
            case BUTCHER_LEAD_ON -> 1.35;
            case BUTCHER_LEAD_ON_LOW -> 1.2;
            case BUTCHER_LEAD_PULL -> 2.9;
            case BUTCHER_LEAD_WALK -> -2.2;
            default -> 0;   // a blow: as near as the two bodies stand
        };
        if (animal != null && (animal.isRemoved() || animal.getType() != kind
                || Math.abs(Mth.wrapDegrees(animal.getYRot() - yaw)) > 1f
                || animal.position().distanceToSqr(spot(butcher, animal, ahead)) > 0.01)) {
            discard(animal);
            animal = null;
        }
        if (kind == null) return null;
        if (animal == null) animal = place(butcher, kind, ahead, yaw);
        if (animal == null) return null;
        int into = (int) (clipTicks * speed);
        boolean roped = leading || leadOn && into >= VillagerAnimationState.BUTCHER_LEAD_ON_ROPE;
        if (roped && !animal.isLeashed()) animal.setLeashedTo(butcher, true);
        else if (!roped && animal.isLeashed()) animal.removeLeash();
        if (clip.isButcherBlow() && into >= VillagerAnimationState.BUTCHER_BLOW_HIT
                && (int) ((clipTicks - 1) * speed) < VillagerAnimationState.BUTCHER_BLOW_HIT) {
            animal.level().broadcastDamageEvent(animal, butcher.damageSources().mobAttack(butcher));   // the red flash only
        }
        return animal;
    }

    /** Away with it, its rope too: nothing drops. */
    public static void discard(Animal animal) {
        if (animal.isLeashed()) animal.removeLeash();
        animal.discard();
    }

    private static Vec3 spot(NpcEntity butcher, Animal animal, double ahead) {
        return butcher.position().add(Vec3.directionFromRotation(0f, butcher.getYRot())
                .scale(ahead == 0 ? LeadWalk.keepOff(butcher, animal) : ahead));
    }

    @Nullable
    private static Animal place(NpcEntity butcher, EntityType<? extends Animal> kind, double ahead, float yaw) {
        Animal animal = com.alex.test.util.Legacy.create(kind, butcher.level());
        if (animal == null) return null;
        Vec3 at = spot(butcher, animal, ahead);
        animal.snapTo(at.x, at.y, at.z, yaw, 0f);
        animal.setYBodyRot(yaw);
        animal.setYHeadRot(yaw);
        animal.setNoAi(true);
        animal.setNoGravity(true);
        animal.setSilent(true);
        animal.setPermanentlyInvulnerable(true);
        // A hen without a mind still lays.
        if (animal instanceof Chicken hen) hen.eggTime = Integer.MAX_VALUE;
        animal.addTag(TAG); // before it is there: a rancher or butcher at work must never see it without
        if (!butcher.level().addFreshEntity(animal)) return null;
        // Told after it is there, or no player hears of it: a hen in the air flaps its wings for ever.
        animal.setOnGround(true);
        return animal;
    }

    /** A preview's animal that got into a save stays out of the world: a running preview makes itself a new one. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof Animal animal && animal.entityTags().contains(TAG))
            event.setCanceled(true);
    }
}
