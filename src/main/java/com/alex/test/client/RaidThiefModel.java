package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.raid.ThiefClip;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;

/**
 * The Raiding Thief's GeckoLib model (geo, clips and skin all made from the user's Blockbench file by
 * tools/thief/ThiefBuild.java): {@code geckolib/models/entity/raiding_thief.geo.json}, its clips and its skin. The bag
 * shows only while it is being filled or has something in it.
 *
 * <p>26.3 (GeckoLib 5): a draw is made from a render state with no entity at hand, so the thief goes into it
 * ({@link #THIEF}); the bag and the head are set per draw in {@link #adjustModelBonesForRender}, which
 * {@link RaidThiefRenderer} has to hand on (GeckoLib 5 asks the renderer, 1.21.1 ran the model's
 * {@code setCustomAnimations}).
 */
public final class RaidThiefModel extends DefaultedEntityGeoModel<RaidThief> {

    /** The thief a render state was made from; read back while drawing in the same frame, on the render thread. */
    private static final DataTicket<RaidThief> THIEF = DataTicket.create("towntopia_raiding_thief", RaidThief.class);
    /** Furthest the head turns from the body, and nods (degrees). */
    private static final float MAX_YAW = 60.0F, MAX_PITCH = 30.0F;

    public RaidThiefModel() {
        super(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "raiding_thief"));
    }

    @Override
    public void addAdditionalStateData(RaidThief animatable, @javax.annotation.Nullable Object relatedObject, GeoRenderState renderState) {
        renderState.addGeckolibData(THIEF, animatable);
    }

    /** The bag and the head's look of this draw, after the clips have posed the model. */
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        RaidThief thief = renderPassInfo.getOrDefaultGeckolibData(THIEF, null);
        if (thief == null) return;
        ThiefClip clip = thief.clip();
        GeoBone bag = GeoCompat.bone(renderPassInfo.model(), "bag");
        // with everything under it, as GeckoLib 4's setHidden did (GeckoLib 5's skipRender is the bone's own cubes only);
        // a snapshot is this draw's alone, so there is nothing to show again
        if (bag != null && clip != ThiefClip.STUFF && !thief.hasFullBag())
            snapshots.get(bag).skipRender(true).skipChildrenRender(true);
        // Its look on top of the clip's own head keys (every clip has some, so adding never piles up). The bag and the
        // run have the head to themselves: there it looks round for trouble, or where it runs.
        if (clip == ThiefClip.STUFF || clip == ThiefClip.RUN) return;
        LivingEntityRenderState state = renderPassInfo.renderState();
        // PORT-CHECK: 1.21.1 read the look from GeckoLib 4's headPitch() / netHeadYaw(); the port's rule is the render
        // state's xRot / yRot (the Warlord's and the merchants' heads). Check in game that the head turns toward
        // what the thief looks at, not away from it.
        float pitch = Mth.clamp(state.xRot, -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD;
        float yaw = Mth.clamp(Mth.wrapDegrees(state.yRot), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD;
        snapshots.ifPresent("head", head -> head.setRotX(head.getRotX() + pitch).setRotY(head.getRotY() + yaw));
    }
}
