package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.function.BiConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * A captain's cape: the player's cape, hung from the villager's shoulders.
 *
 * <p>Same box (10 by 16 by 1 pixels) and texture layout (64 by 32) as a vanilla
 * cape, so any player cape image can be dropped in as
 * {@code textures/entity/captain_cape.png}. It swings the vanilla way: a point
 * trailing behind the villager (NpcEntity.moveCloak) tilts it back when
 * walking and lifts it on a fall, and the walk cycle makes it bob.
 *
 * <p>Drawn at the torso bone, in that bone's animated frame, so it stays on the back through every animation that
 * leans or twists the body. 1.21.11: a GeckoLib 5 per-bone render, stepped back from the pivot to the model-origin frame
 * the measurements below were taken in.
 */
public class CapeGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/captain_cape.png");

    /** Top of the villager's body (model pixels): where the cape hangs from. */
    private static final float SHOULDER_Y = 24f / 16f;
    /**
     * The body's back face: half its 6-pixel depth. Vanilla pins the cape's
     * inner face exactly on the back the same way (0.125 on a player's 4-deep
     * body), so the top sits on the shoulders and only the swing lifts it off.
     */
    private static final float BACK_Z = 3f / 16f;

    private final ModelPart cape;

    public CapeGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("cape",
                CubeListBuilder.create().texOffs(0, 0).addBox(-5f, 0f, -1f, 10f, 16f, 1f),
                PartPose.ZERO);
        this.cape = LayerDefinition.create(mesh, 64, 32).bakeRoot().getChild("cape");
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        NpcEntity entity = VillagerRenderData.entity(renderPassInfo.renderState());
        if (entity == null || entity.getProfession() != Profession.CAPTAIN || entity.isInvisible()) return;
        // A set's own captain skin dresses its shoulders itself (pauldrons, plume): no cape over it.
        if (VillagerGeoModel.ownCaptainSkin()) return;
        GeoBone torso = torso(renderPassInfo);
        if (torso == null) return;
        float partialTick = renderPassInfo.renderState().partialTick;
        consumer.accept(torso, (pass, bone, renderTasks) -> {
            PoseStack poseStack = pass.poseStack();
            bone.translateAwayFromPivotPoint(poseStack);
            poseStack.translate(0f, SHOULDER_Y, BACK_Z);
            // Into vanilla's model frame (y down), where its cape maths is written.
            poseStack.scale(-1f, -1f, 1f);

            // The swing is worked out once a tick (NpcEntity.moveCloak); blend the last two.
            float back = Mth.lerp(partialTick, entity.capeBackO, entity.capeBack);
            float side = Mth.lerp(partialTick, entity.capeSideO, entity.capeSide);
            float lift = Mth.lerp(partialTick, entity.capeLiftO, entity.capeLift);

            poseStack.mulPose(Axis.XP.rotationDegrees(6f + back / 2f + lift));
            poseStack.mulPose(Axis.ZP.rotationDegrees(side / 2f));
            poseStack.mulPose(Axis.YP.rotationDegrees(180f - side / 2f));

            int light = pass.packedLight();
            renderTasks.submitCustomGeometry(poseStack, RenderTypes.entitySolid(TEXTURE), (pose, buffer) -> {
                PoseStack at = new PoseStack();
                at.last().set(pose);
                cape.render(at, buffer, light, OverlayTexture.NO_OVERLAY);
            });
        });
    }

    /**
     * The bone that carries the torso cube. On the base_villager rig that is
     * {@code hips} -- {@code body} is only an empty root at the feet, which
     * never bobs or sways with the walk. The original rig puts the cube on
     * {@code body} itself.
     */
    private static GeoBone torso(RenderPassInfo<LivingEntityRenderState> renderPassInfo) {
        GeoBone hips = GeoCompat.bone(renderPassInfo.model(), "hips");
        if (hips != null) return hips;
        GeoBone body = GeoCompat.bone(renderPassInfo.model(), "body");
        return body != null && !GeoCompat.cubes(body).isEmpty() ? body : null;
    }
}
