package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.copper.CopperAge;
import com.alex.test.village.golem.copper.CopperGolemAnimations;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

import java.util.Locale;

/** The copper golem's files: a skin for each age, and its look at somebody on top of the clip's own head. */
final class CopperGolemModel extends GeoModel<CopperGolemEntity> {

    private static final ResourceLocation GEO = file("geo/entity/copper_golem.geo.json"), CLIPS = file("animations/copper_golem.animation.json");
    private static final ResourceLocation[] SKINS = new ResourceLocation[CopperAge.values().length];
    /** Its head turns and nods no further than this (degrees): beyond, the corners of the big head go into its shoulders. */
    private static final float MAX_YAW = 50, MAX_PITCH = 28;

    static {
        for (CopperAge age : CopperAge.values()) SKINS[age.ordinal()] = file("textures/entity/copper_golem/" + age.name().toLowerCase(Locale.ROOT) + ".png");
    }

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override public ResourceLocation getModelResource(CopperGolemEntity golem) { return GEO; }
    @Override public ResourceLocation getTextureResource(CopperGolemEntity golem) { return SKINS[golem.age().ordinal()]; }
    @Override public ResourceLocation getAnimationResource(CopperGolemEntity golem) { return CLIPS; }

    @Override
    public void setCustomAnimations(CopperGolemEntity golem, long instanceId, AnimationState<CopperGolemEntity> state) {
        GeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        float look = CopperGolemAnimations.look(golem);
        if (head == null || data == null || look <= 0) return;
        head.setRotX(head.getRotX() + look * Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD);
        head.setRotY(head.getRotY() + look * Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD);
    }
}
