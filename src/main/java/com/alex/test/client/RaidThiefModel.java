package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.Frost;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.raid.ThiefClip;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * The Raiding Thief's GeckoLib model (geo, clips and skin all made from the user's Blockbench file by
 * tools/thief/ThiefBuild.java). The bag shows only while it is being filled or has something in it.
 */
public final class RaidThiefModel extends GeoModel<RaidThief> {

    private static final ResourceLocation GEO = file("geo/entity/raiding_thief.geo.json");
    private static final ResourceLocation SKIN = file("textures/entity/raiding_thief.png");
    /** tools/thief/TollerServantSkin.java makes it. */
    private static final ResourceLocation SERVANT = file("textures/entity/raiding_thief_toller.png");
    private static final ResourceLocation CLIPS = file("animations/entity/raiding_thief.animation.json");
    /** Furthest the head turns from the body, and nods (degrees). */
    private static final float MAX_YAW = 60.0F, MAX_PITCH = 30.0F;

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override public ResourceLocation getModelResource(RaidThief thief) { return GEO; }
    @Override public ResourceLocation getTextureResource(RaidThief thief) { return thief.isServant() ? SERVANT : SKIN; }
    @Override public ResourceLocation getAnimationResource(RaidThief thief) { return CLIPS; }

    @Override
    public void handleAnimations(RaidThief thief, long instanceId, AnimationState<RaidThief> state, float partialTick) {
        // Frozen in ice: its time stands still within a tick too, or it would tremble.
        super.handleAnimations(thief, instanceId, state, Frost.isFrozen(thief) ? 0 : partialTick);
    }

    @Override
    public void setCustomAnimations(RaidThief thief, long instanceId, AnimationState<RaidThief> state) {
        ThiefClip clip = thief.clip();
        GeoBone bag = getAnimationProcessor().getBone("bag");
        if (bag != null) bag.setHidden(clip != ThiefClip.STUFF && !thief.hasFullBag());
        // Its look on top of the clip's own head keys (every clip has some, so adding never piles up). The bag and the
        // run have the head to themselves: there it looks round for trouble, or where it runs.
        if (clip == ThiefClip.STUFF || clip == ThiefClip.RUN) return;
        GeoBone head = getAnimationProcessor().getBone("head");
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (head == null || data == null) return;
        head.setRotX(head.getRotX() + Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD);
        head.setRotY(head.getRotY() + Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD);
    }
}
