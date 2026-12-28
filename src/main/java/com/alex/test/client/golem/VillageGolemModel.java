package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.client.golem.GolemGait.Part;
import com.alex.test.client.golem.GolemGait.Pose;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/** The iron golem's body: Minecraft's own boxes, cut at the joints, in Minecraft's own skin. The pose comes from {@link GolemMotion}, not from GeckoLib clips. */
final class VillageGolemModel extends GeoModel<VillageGolemAnimatable> {

    private static final ResourceLocation BODY = id("geo/entity/village_golem.geo.json");
    /** Never read: there are no GeckoLib controllers. GeckoLib only wants a name. */
    private static final ResourceLocation NO_CLIPS = id("animations/entity/raid_warlord.animation.json");
    private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/entity/iron_golem/iron_golem.png");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override
    public ResourceLocation getModelResource(VillageGolemAnimatable animatable) {
        return BODY;
    }

    @Override
    public ResourceLocation getTextureResource(VillageGolemAnimatable animatable) {
        return SKIN;
    }

    @Override
    public ResourceLocation getAnimationResource(VillageGolemAnimatable animatable) {
        return NO_CLIPS;
    }

    @Override
    public void setCustomAnimations(VillageGolemAnimatable animatable, long instanceId, AnimationState<VillageGolemAnimatable> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof IronGolem golem)) return;
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        Pose pose = GolemMotion.of(golem).pose(golem, state.getPartialTick(), data.netHeadYaw(), data.headPitch());
        for (Part part : Part.values()) {
            GeoBone bone = getAnimationProcessor().getBone(part.bone);
            if (bone == null) continue;
            double[] turn = pose.turn[part.ordinal()], shift = pose.shift[part.ordinal()];
            bone.setRotX((float) turn[0]);
            bone.setRotY((float) turn[1]);
            bone.setRotZ((float) turn[2]);
            // GeckoLib draws a bone's x shift mirrored.
            bone.setPosX((float) -shift[0]);
            bone.setPosY((float) shift[1]);
            bone.setPosZ((float) shift[2]);
        }
    }
}
