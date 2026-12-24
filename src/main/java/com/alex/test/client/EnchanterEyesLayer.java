package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;

import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;

/**
 * The enchanter's eyes while the book has it: white all over, over the pupils too, and bright in the dark (the eyes
 * themselves, no shine round them). Only for the player who draws it into the trance ({@link EnchanterTranceLook}). The
 * same two eyes of 2 by 1 pixels on every enchanter look.
 */
final class EnchanterEyesLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    /**
     * Plain white, bright in the dark. Minecraft's own {@code textures/misc/white.png} is gone on 26.3; NeoForge ships
     * a white picture of its own (16 by 16, every pixel white), which is the one used here.
     */
    // PORT-CHECK: on 1.21.1 this render type added its colour onto the face (the strength was the colour); on 26.3 it
    // lays it over by its alpha, so the strength is the alpha now (in corner). Full strength is the same plain
    // white; check the fade in and out by eye, and the eyes with shaders (Iris) and with improved transparency on.
    private static final RenderType WHITE = RenderTypes.eyes(Identifier.fromNamespaceAndPath("neoforge", "textures/white.png"));
    /** Model pixels: the eyes' inner and outer edge, their height, and just before the pupils (z -4.1). */
    private static final float IN = 1f, OUT = 3f, LOW = 27f, HIGH = 28f, FRONT = -4.13f;

    EnchanterEyesLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    /**
     * The eyes go with the head, so they are handed in where the head is drawn. 1.21.1 only noted the head's place
     * there and drew after the body ({@code DrawBatching}); 26.3 draws everything later in the frame anyway.
     */
    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        T entity = VillagerRenderData.entity(renderPassInfo.renderState());
        if (entity == null || entity.tranceEyes <= 0f && entity.tranceEyesBefore <= 0f) return;
        if (entity.isInvisible() || IrisShadowPass.active()) return;
        float white = Mth.lerp(renderPassInfo.renderState().partialTick, entity.tranceEyesBefore, entity.tranceEyes);
        GeoBone head = GeoCompat.bone(renderPassInfo.model(), "head");
        if (head == null || white <= 0f) return;
        consumer.accept(head, (pass, bone, renderTasks) -> {
            PoseStack poseStack = pass.poseStack();
            bone.translateAwayFromPivotPoint(poseStack);          // from the head's pivot, where GeckoLib 5 hands the frame, to the model's origin
            renderTasks.submitCustomGeometry(poseStack, WHITE, (headPose, eyes) -> {
                eye(eyes, headPose, IN, OUT, white);
                eye(eyes, headPose, -OUT, -IN, white);
            });
        });
    }

    /** Laid over what is there by its strength: at full strength plain white, whatever the colour under it. */
    private static void eye(VertexConsumer out, PoseStack.Pose head, float from, float to, float white) {
        corner(out, head, to, LOW, white);
        corner(out, head, from, LOW, white);
        corner(out, head, from, HIGH, white);
        corner(out, head, to, HIGH, white);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose head, float x, float y, float white) {
        out.addVertex(head, x / 16f, y / 16f, FRONT / 16f).setColor(1f, 1f, 1f, white).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(head, 0f, 0f, -1f);
    }
}
