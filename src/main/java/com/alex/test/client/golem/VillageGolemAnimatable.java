package com.alex.test.client.golem;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Stands in for Minecraft's own iron golem in GeckoLib's eyes: the golem stays a vanilla entity, only its picture is
 * ours. One of these serves every golem; what a single golem is doing is in {@link GolemMotion}, which also works out
 * its pose, so there are no GeckoLib controllers here.
 */
public final class VillageGolemAnimatable implements GeoReplacedEntity {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.IRON_GOLEM;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
