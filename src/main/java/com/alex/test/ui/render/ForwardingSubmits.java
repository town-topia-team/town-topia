package com.alex.test.ui.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Hands every submission on unchanged; the views' collectors override the few they change. */
class ForwardingSubmits implements OrderedSubmitNodeCollector {
    final OrderedSubmitNodeCollector inner;

    ForwardingSubmits(OrderedSubmitNodeCollector inner) {
        this.inner = inner;
    }

    @Override
    public void submitShadow(PoseStack poseStack, float radius, List<EntityRenderState.ShadowPiece> pieces) {
        inner.submitShadow(poseStack, radius, pieces);
    }

    @Override
    public void submitNameTag(PoseStack poseStack, @Nullable Vec3 pos, int yOffset, Component text, boolean seeThrough,
                              int packedLight, double distanceToCameraSq, CameraRenderState camera) {
        inner.submitNameTag(poseStack, pos, yOffset, text, seeThrough, packedLight, distanceToCameraSq, camera);
    }

    @Override
    public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence string, boolean dropShadow,
                           Font.DisplayMode displayMode, int packedLight, int color, int backgroundColor,
                           int outlineColor) {
        inner.submitText(poseStack, x, y, string, dropShadow, displayMode, packedLight, color, backgroundColor,
                outlineColor);
    }

    @Override
    public void submitFlame(PoseStack poseStack, EntityRenderState renderState, Quaternionf rotation) {
        inner.submitFlame(poseStack, renderState, rotation);
    }

    @Override
    public void submitLeash(PoseStack poseStack, EntityRenderState.LeashState leashState) {
        inner.submitLeash(poseStack, leashState);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S renderState, PoseStack poseStack, RenderType renderType,
                                int packedLight, int packedOverlay, int tintColor, @Nullable TextureAtlasSprite sprite,
                                int outlineColor, ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay) {
        inner.submitModel(model, renderState, poseStack, renderType, packedLight, packedOverlay, tintColor, sprite,
                outlineColor, crumblingOverlay);
    }

    @Override
    public void submitModelPart(ModelPart modelPart, PoseStack poseStack, RenderType renderType, int packedLight,
                                int packedOverlay, @Nullable TextureAtlasSprite sprite, boolean sheeted, boolean hasFoil,
                                int tintColor, ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay,
                                int outlineColor) {
        inner.submitModelPart(modelPart, poseStack, renderType, packedLight, packedOverlay, sprite, sheeted, hasFoil,
                tintColor, crumblingOverlay, outlineColor);
    }

    @Override
    public void submitBlock(PoseStack poseStack, BlockState blockState, int packedLight, int packedOverlay,
                            int outlineColor) {
        inner.submitBlock(poseStack, blockState, packedLight, packedOverlay, outlineColor);
    }

    @Override
    public void submitMovingBlock(PoseStack poseStack, MovingBlockRenderState renderState) {
        inner.submitMovingBlock(poseStack, renderState);
    }

    @Override
    public void submitBlockModel(PoseStack poseStack, RenderType renderType, BlockStateModel model, float r, float g,
                                 float b, int packedLight, int packedOverlay, int outlineColor) {
        inner.submitBlockModel(poseStack, renderType, model, r, g, b, packedLight, packedOverlay, outlineColor);
    }

    @Override
    public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int packedLight, int packedOverlay,
                           int outlineColor, int[] tintLayers, List<BakedQuad> quads, RenderType renderType,
                           ItemStackRenderState.FoilType foilType) {
        inner.submitItem(poseStack, displayContext, packedLight, packedOverlay, outlineColor, tintLayers, quads,
                renderType, foilType);
    }

    @Override
    public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
                                     SubmitNodeCollector.CustomGeometryRenderer renderer) {
        inner.submitCustomGeometry(poseStack, renderType, renderer);
    }

    @Override
    public void submitParticleGroup(SubmitNodeCollector.ParticleGroupRenderer renderer) {
        inner.submitParticleGroup(renderer);
    }
}
