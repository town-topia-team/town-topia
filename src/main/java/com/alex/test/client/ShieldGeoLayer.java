package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;

/**
 * Draws a guard's or captain's shield: raised, and lowered on the arm while the sword is out
 * ({@link NpcEntity#showsShieldOnArm}).
 *
 * <p>The shield is placed by the {@code shield} bone of the model
 * ({@code geckolib/models/base_villager.json}, under the left forearm), so it can be moved
 * and turned in Blockbench like any other part: the bone's box -- 12 wide, 22
 * tall, 1 thick, centred on the bone's pivot -- is where the shield's face plate
 * is drawn, front on the box's south face. The box itself is hidden in game
 * ({@code VillagerGeoModel}).
 *
 * <p>Blockbench shows an arm as two rigid boxes hinged at the elbow, but the
 * game draws it as one smooth bend ({@link BentLimb}), and the drawn forearm is
 * not where the rigid forearm box would be. Hung on the forearm bone, the shield
 * came out somewhere else than in Blockbench as soon as the arm bent. So the
 * shield is drawn from the arm's upper bone instead: the {@code shield} bone's
 * rest-pose pivot is carried through the same bend the arm is drawn with, then
 * turned by the bone's own rotation -- exactly how the sword follows the hand.
 *
 * <p>{@link HeldItemTransform#SHIELD} is applied on top for live fine-tuning with
 * {@code /helditem shield}; it is zero by default.
 *
 * <p>1.21.11: a GeckoLib 5 per-bone render on the upper arm, stepped back from its pivot to the model-origin frame
 * BentLimb's grip is in; the bend was worked out by the body walk just before.
 */
public class ShieldGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    public static final String SHIELD_BONE = "shield";

    /**
     * The vanilla shield, drawn with no display transform, has its face plate
     * centred at (-0.5, -0.5, -0.5 + 1.5/16) of its own frame (the item frame's
     * half-block shift, then the plate's 1-pixel slab two pixels back, flipped).
     * Shifting by this puts the plate's centre on the bone's pivot.
     */
    private static final float PLATE_CENTRE_X = 0.5f;
    private static final float PLATE_CENTRE_Y = 0.5f;
    private static final float PLATE_CENTRE_Z = 0.5f - 1.5f / 16f;

    public ShieldGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        NpcEntity entity = VillagerRenderData.entity(renderPassInfo.renderState());
        if (entity == null) return;
        // Lowered it goes with the sword: put away with it for a meal, a book, a wash, a nap.
        // In a talk never, not even beside a sword he holds up for the other to see.
        if (!entity.showsShieldUp() && !(entity.showsShieldOnArm() && !entity.makesTalkMove()
                && HeldItemGeoLayer.displayedStack(entity).is(net.minecraft.tags.ItemTags.SWORDS))) return;
        float partialTick = renderPassInfo.renderState().partialTick;
        for (String arm : new String[]{"left_arm", "right_arm"}) {
            GeoBone upper = GeoCompat.bone(renderPassInfo.model(), arm);
            GeoBone lower = upper == null ? null : BentLimb.lowerOf(upper);
            GeoBone shieldBone = lower == null ? null : childNamed(lower, SHIELD_BONE);
            if (shieldBone == null) continue;
            consumer.accept(upper, (pass, bone, renderTasks) -> {
                PoseStack poseStack = pass.poseStack();
                bone.translateAwayFromPivotPoint(poseStack);
                Vector3f rest = new Vector3f(shieldBone.pivotX() / 16f, shieldBone.pivotY() / 16f,
                        shieldBone.pivotZ() / 16f);
                BentLimb.Grip grip = BentLimb.gripAt(bone, rest);
                if (grip == null) return;

                HeldItemTransform.Adjust tune = HeldItemTransform.SHIELD;
                poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
                poseStack.mulPose(grip.rotation());
                // The bone's own move and turn as the guard's clips key them, or the lowered carry (GuardHold).
                GuardHold.SHIELD.apply(poseStack, entity, shieldBone, partialTick);
                poseStack.translate(tune.offsetX() / 16f, tune.offsetY() / 16f, tune.offsetZ() / 16f);
                poseStack.mulPose(Axis.XP.rotationDegrees(tune.rotX()));
                poseStack.mulPose(Axis.YP.rotationDegrees(tune.rotY()));
                poseStack.mulPose(Axis.ZP.rotationDegrees(tune.rotZ()));
                float scale = tune.scale();
                poseStack.scale(scale, scale, scale);
                poseStack.translate(PLATE_CENTRE_X, PLATE_CENTRE_Y, PLATE_CENTRE_Z);

                GeoCompat.submitItem(poseStack, renderTasks, entity, DisplayStacks.of(Items.SHIELD), ItemDisplayContext.NONE,
                        pass.packedLight(), OverlayTexture.NO_OVERLAY);
            });
        }
    }

    private static GeoBone childNamed(GeoBone bone, String name) {
        for (GeoBone child : bone.children()) {
            if (child.name().equals(name)) return child;
        }
        return null;
    }
}
