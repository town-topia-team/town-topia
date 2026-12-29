package com.alex.test.client;

import com.alex.test.village.raid.toller.TollerStaff;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.util.RenderUtil;

/** The staff he left standing: the very same boxes he had in his hand, out of his own model. */
final class TollerStaffRenderer extends EntityRenderer<TollerStaff> {

    private static final String[] BONES = {"staff", "staff_top", "crook_end"};
    /** His hand was that high on it when he let go (blocks; tools/toller TollerBroken.STAFF_GRIP). */
    private static final float GRIP = 1;

    TollerStaffRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(TollerStaff staff, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BakedGeoModel model = GeckoLibCache.getBakedModels().get(TollerModel.GEO);
        if (model == null || !staff.isLeft(partialTick)) return;
        GeoBone held = model.getBone("staff").orElse(null);
        if (held == null) return;
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(staff)));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - staff.getYRot()));
        pose.translate(-held.getPivotX() / 16, GRIP - held.getPivotY() / 16 + 0.01F, -held.getPivotZ() / 16);
        for (String name : BONES) {
            if (name.equals("crook_end") && staff.isSplit(partialTick)) continue;
            model.getBone(name).ifPresent(bone -> bone.getCubes().forEach(cube -> draw(cube, pose, buffer, light)));
        }
        pose.popPose();
        super.render(staff, yaw, partialTick, pose, buffers, light);
    }

    private static void draw(GeoCube cube, PoseStack pose, VertexConsumer buffer, int light) {
        pose.pushPose();
        RenderUtil.translateToPivotPoint(pose, cube);
        RenderUtil.rotateMatrixAroundCube(pose, cube);
        RenderUtil.translateAwayFromPivotPoint(pose, cube);
        for (GeoQuad quad : cube.quads()) {
            if (quad == null) continue;
            Vector3f normal = quad.normal();
            for (GeoVertex corner : quad.vertices()) {
                Vector3f at = corner.position();
                buffer.addVertex(pose.last(), at.x(), at.y(), at.z()).setColor(-1).setUv(corner.texU(), corner.texV()).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose.last(), normal.x(), normal.y(), normal.z());
            }
        }
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(TollerStaff staff) {
        return TollerModel.SKINS[0];
    }
}
