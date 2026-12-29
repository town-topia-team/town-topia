package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

/**
 * The eyes of a Cursed villager: one pale green pixel each, bright in the dark, no shine round them. They lie on the
 * pupils, so they look where those look and are gone while the eyes are shut. The green skin is {@link CursedLook}'s.
 * Drawn from the head as {@link CalledEyesLayer}'s, so villagers who are not Cursed cost no further bone.
 */
final class CursedLayer<T extends NpcEntity> extends GeoRenderLayer<T> implements NpcGeoRenderer.PerBone {

    private static final RenderType GREEN = RenderType.entityTranslucentEmissive(ResourceLocation.withDefaultNamespace("textures/misc/white.png"), false);
    /** The pupils in model pixels (geo/base_villager.json, L_eye and R_eye); a hair before them. */
    private static final float MIDDLE_X = 1.75f, MIDDLE_Y = 27.5f, HALF = 0.5f, FRONT = -4.145f;
    /** Eyes shut further than this show nothing. */
    private static final float SHUT = 0.1f;

    private final Predicate<? super T> cursed;
    @Nullable private PoseStack.Pose headPose;
    @Nullable private T headOf;
    private float lookX, lookY, wide, open;

    CursedLayer(GeoRenderer<T> renderer, Predicate<? super T> cursed) {
        super(renderer);
        this.cursed = cursed;
    }

    @Override
    public boolean usesBone(GeoBone bone) {
        return "head".equals(bone.getName());
    }

    @Override
    public void renderForBone(PoseStack poseStack, T entity, GeoBone bone, RenderType renderType, MultiBufferSource bufferSource,
                              VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
        if (!usesBone(bone) || !cursed.test(entity)) return;
        if (entity.isInvisible() || IrisShadowPass.active()) return;
        lookX = lookY = 0f;
        wide = open = 1f;
        GeoBone eyes = child(bone, "eyes_bg");
        if (eyes != null) {
            wide = eyes.getScaleX();
            open = eyes.getScaleY();
            GeoBone pupils = child(eyes, "eyes");
            // GeckoLib moves a bone against its own x.
            lookX = -eyes.getPosX() - (pupils == null ? 0f : pupils.getPosX() * wide);
            lookY = eyes.getPosY() + (pupils == null ? 0f : pupils.getPosY() * open);
        }
        if (wide < SHUT || open < SHUT) return;
        headPose = DrawBatching.keep(poseStack);
        headOf = entity;
    }

    @Nullable
    private static GeoBone child(GeoBone of, String name) {
        List<GeoBone> children = of.getChildBones();
        for (int i = 0; i < children.size(); i++)
            if (name.equals(children.get(i).getName())) return children.get(i);
        return null;
    }

    @Override
    public void render(PoseStack poseStack, T entity, BakedGeoModel bakedModel, @Nullable RenderType renderType, MultiBufferSource bufferSource,
                       @Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
        if (headPose == null) return;
        if (headOf == entity) {
            VertexConsumer out = bufferSource.getBuffer(GREEN);
            eye(out, headPose, lookX + MIDDLE_X * wide);
            eye(out, headPose, lookX - MIDDLE_X * wide);
        }
        headPose = null;
        headOf = null;
    }

    private void eye(VertexConsumer out, PoseStack.Pose head, float x) {
        float y = MIDDLE_Y + lookY, left = x + HALF * wide, right = x - HALF * wide, low = y - HALF * open, high = y + HALF * open;
        corner(out, head, left, low);
        corner(out, head, right, low);
        corner(out, head, right, high);
        corner(out, head, left, high);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose head, float x, float y) {
        out.addVertex(head, x / 16f, y / 16f, FRONT / 16f).setColor(0xFF000000 | CursedTint.PUPIL).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(head, 0f, 0f, -1f);
    }
}
