package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.Frost;
import com.alex.test.village.raid.toller.Risen;
import com.alex.test.village.raid.toller.RisenClip;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/** The Risen's body, skins and clips, all made by tools/toller/risen. The clips are played by {@code RisenAnimator}. */
public final class RisenModel extends GeoModel<Risen> {

    private static final ResourceLocation GEO = file("geo/entity/risen.geo.json"), CLIPS = file("animations/entity/risen.animation.json");
    private static final ResourceLocation[] SKINS = new ResourceLocation[Risen.SKINS];
    /** Furthest the head turns from the body, and nods (degrees); and how far it leans to shoot up or down. */
    private static final float MAX_YAW = 50, MAX_PITCH = 25, MAX_LEAN = 35;

    static {
        for (int i = 0; i < SKINS.length; i++) SKINS[i] = file("textures/entity/risen/risen_" + i + ".png");
    }

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override public ResourceLocation getModelResource(Risen risen) { return GEO; }
    @Override public ResourceLocation getTextureResource(Risen risen) { return SKINS[risen.skin()]; }
    @Override public ResourceLocation getAnimationResource(Risen risen) { return CLIPS; }

    @Override
    public void handleAnimations(Risen risen, long instanceId, AnimationState<Risen> state, float partialTick) {
        // Frozen in ice: its time stands still within a tick too, or it would tremble.
        super.handleAnimations(risen, instanceId, state, Frost.isFrozen(risen) ? 0 : partialTick);
    }

    @Override
    public void setCustomAnimations(Risen risen, long instanceId, AnimationState<Risen> state) {
        GeoBone quiver = getAnimationProcessor().getBone("quiver");
        if (quiver != null) quiver.setHidden(!risen.hasBow());
        RisenClip clip = risen.clip();
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (data == null || clip != RisenClip.STAND && clip != RisenClip.SHOOT || risen.isDeadOrDying()) return;
        // Every clip has keys for these, so adding never piles up.
        if (clip == RisenClip.SHOOT) {
            GeoBone chest = getAnimationProcessor().getBone("chest");
            if (chest != null) chest.setRotX(chest.getRotX() + Mth.clamp(data.headPitch(), -MAX_LEAN, MAX_LEAN) * Mth.DEG_TO_RAD);
            return;
        }
        GeoBone head = getAnimationProcessor().getBone("head");
        if (head == null) return;
        head.setRotX(head.getRotX() + Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD);
        head.setRotY(head.getRotY() + Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD);
    }
}
