package com.alex.test.ui.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Passes every submission on, at full brightness and with models tinted: 1.21.1's {@code ViewConsumer}, which
 * tinted a block entity or entity drawn in a 3D view for selection and forced full light (a double chest otherwise
 * picked up the world's light and turned dark in an unlit room). Tint goes through the models' and block models'
 * own tint colour (items and text keep theirs).
 */
public final class TintedCollector extends TintedSubmits implements SubmitNodeCollector {
    private final SubmitNodeCollector root;

    private TintedCollector(SubmitNodeCollector inner, int tint) {
        super(inner, tint);
        this.root = inner;
    }

    /** A collector that tints by (r, g, b) multipliers and lights everything full bright. */
    public static SubmitNodeCollector of(SubmitNodeCollector inner, float red, float green, float blue) {
        return new TintedCollector(inner, ARGB.colorFromFloat(1F, red, green, blue));
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return new TintedSubmits(root.order(order), tint);
    }
}

/** {@link TintedCollector} for one ordered layer (and the base of the collector itself). */
class TintedSubmits extends ForwardingSubmits {
    private static final int FULL = LightTexture.FULL_BRIGHT;
    final int tint;

    TintedSubmits(OrderedSubmitNodeCollector inner, int tint) {
        super(inner);
        this.tint = tint;
    }

    private int tinted(int color) {
        return tint == -1 ? color : ARGB.multiply(color, tint);
    }

    @Override
    public void submitNameTag(PoseStack poseStack, @Nullable Vec3 pos, int yOffset, Component text, boolean seeThrough,
                              int packedLight, double distanceToCameraSq, CameraRenderState camera) {
        inner.submitNameTag(poseStack, pos, yOffset, text, seeThrough, FULL, distanceToCameraSq, camera);
    }

    @Override
    public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence string, boolean dropShadow,
                           Font.DisplayMode displayMode, int packedLight, int color, int backgroundColor,
                           int outlineColor) {
        inner.submitText(poseStack, x, y, string, dropShadow, displayMode, FULL, color, backgroundColor, outlineColor);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S renderState, PoseStack poseStack, RenderType renderType,
                                int packedLight, int packedOverlay, int tintColor, @Nullable TextureAtlasSprite sprite,
                                int outlineColor, ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay) {
        inner.submitModel(model, renderState, poseStack, renderType, FULL, packedOverlay, tinted(tintColor), sprite,
                outlineColor, crumblingOverlay);
    }

    @Override
    public void submitModelPart(ModelPart modelPart, PoseStack poseStack, RenderType renderType, int packedLight,
                                int packedOverlay, @Nullable TextureAtlasSprite sprite, boolean sheeted, boolean hasFoil,
                                int tintColor, ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay,
                                int outlineColor) {
        inner.submitModelPart(modelPart, poseStack, renderType, FULL, packedOverlay, sprite, sheeted, hasFoil,
                tinted(tintColor), crumblingOverlay, outlineColor);
    }

    @Override
    public void submitBlock(PoseStack poseStack, BlockState blockState, int packedLight, int packedOverlay,
                            int outlineColor) {
        inner.submitBlock(poseStack, blockState, FULL, packedOverlay, outlineColor);
    }

    @Override
    public void submitBlockModel(PoseStack poseStack, RenderType renderType, BlockStateModel model, float r, float g,
                                 float b, int packedLight, int packedOverlay, int outlineColor) {
        inner.submitBlockModel(poseStack, renderType, model, r * ARGB.redFloat(tint), g * ARGB.greenFloat(tint),
                b * ARGB.blueFloat(tint), FULL, packedOverlay, outlineColor);
    }

    @Override
    public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int packedLight, int packedOverlay,
                           int outlineColor, int[] tintLayers, List<BakedQuad> quads, RenderType renderType,
                           ItemStackRenderState.FoilType foilType) {
        inner.submitItem(poseStack, displayContext, FULL, packedOverlay, outlineColor, tintLayers, quads, renderType,
                foilType);
    }
}
