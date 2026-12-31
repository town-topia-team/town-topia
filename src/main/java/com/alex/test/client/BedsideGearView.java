package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.ArmorDressing;
import com.alex.test.village.brain.BedsideGear;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.WeakHashMap;

/**
 * Draws what a villager has put down beside its bed ({@link BedsideGear}): shield and sword or a tool against the wall, armor
 * on the floor. At a fixed place in the world, told from the tile and the number the server sent, wherever its body is.
 *
 * <p>In a guard's own moves a thing goes from the fist to its place, or back, over {@link BedsideGear#GLIDE} ticks: the held
 * item's layers tell where it is in the hand ({@link #inHand}). Everything is measured from the villager's own origin in world axes
 * ({@link #ORIGIN}). Render thread only.
 */
final class BedsideGearView {

    private BedsideGearView() {}

    private static final int SHIELD = 0, WEAPON = 1, ARMOR = 2, THINGS = ARMOR + 4;
    /** Not drawn for so many ticks: nothing glides, it is where it is. */
    private static final float FORGOTTEN = 3;
    /** A villager's things are as big as a player's, who is drawn at this size. */
    private static final float PLAYER = 0.9375f;

    private static final class Kept {
        float seenAt = Float.NEGATIVE_INFINITY;
        final boolean[] there = new boolean[THINGS];
        final float[] changedAt = new float[THINGS], handAt = new float[THINGS];
        final Matrix4f[] hand = new Matrix4f[THINGS];

        Kept() {
            java.util.Arrays.fill(changedAt, Float.NEGATIVE_INFINITY);
            java.util.Arrays.fill(handAt, Float.NEGATIVE_INFINITY);
        }
    }

    private static final WeakHashMap<NpcEntity, Kept> KEPT = new WeakHashMap<>();

    /** The villager being drawn now, if it has a place for its things; what follows is about that one. */
    @Nullable private static NpcEntity drawn;
    private static Kept kept;
    private static BedsideGear.Spot spot;
    private static float now, partial;
    private static boolean small;
    private static final Matrix4f ORIGIN = new Matrix4f();

    /** Before the villager is drawn, the pose stack at its place in the world and in world axes. */
    static void begin(NpcEntity entity, PoseStack poseStack, float partialTick) {
        drawn = null;
        spot = entity.bedsideSpot();
        if (spot == null) {
            KEPT.remove(entity);
            return;
        }
        // A picture in a window: no room around it.
        Matrix4f pose = poseStack.last().pose();
        if (BentLimb.distanceOf(pose, pose.getScale(new Vector3f()).y()) <= 0f) return;
        ORIGIN.set(pose);
        drawn = entity;
        partial = partialTick;
        now = entity.tickCount + partialTick;
        small = false;
        kept = KEPT.computeIfAbsent(entity, e -> new Kept());
        boolean fresh = now - kept.seenAt > FORGOTTEN || now < kept.seenAt - 1;
        kept.seenAt = now;
        for (int thing = 0; thing < THINGS; thing++) {
            boolean there = isThere(entity, thing);
            if (there != kept.there[thing]) {
                kept.there[thing] = there;
                kept.changedAt[thing] = !fresh && entity.getAnimation().isBedsideMove() ? now : Float.NEGATIVE_INFINITY;
            }
        }
    }

    /** Asked while {@link DetailCull} is about this villager. */
    static void size() {
        small = DetailCull.hidesItems();
    }

    private static boolean isThere(NpcEntity entity, int thing) {
        if (thing == SHIELD) return entity.gearPlaced(BedsideGear.SHIELD);
        if (thing == WEAPON) return entity.gearPlaced(BedsideGear.WEAPON);
        ArmorDressing.Piece piece = ArmorDressing.Piece.values()[thing - ARMOR];
        return spot.pile() != BedsideGear.Pile.NONE && (entity.armorOff() & entity.armorWorn() & piece.bit()) != 0
                && !(entity.getAnimation().armorPiece() == piece && !entity.armorInHand().isEmpty());
    }

    private static ItemStack stackOf(NpcEntity entity, int thing) {
        if (thing == SHIELD) return ShieldGeoLayer.SHIELD;
        if (thing == WEAPON) {
            ItemStack held = entity.getMainHandItem();
            return NpcEntity.isDisplayOnly(held) ? ItemStack.EMPTY : held;
        }
        return entity.armorPiece(ArmorDressing.Piece.values()[thing - ARMOR]);
    }

    // ------------------------------------------------------------------ in the hand

    /** The sword or the piece of armor about to be drawn in its hand: remembered, and still on its way there if just taken up. */
    static void inHand(NpcEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack poseStack) {
        if (entity != drawn || !entity.getAnimation().isBedsideMove()) return;
        ArmorDressing.Piece piece = entity.getAnimation().armorPiece();
        PoseStack display = new PoseStack();
        Minecraft.getInstance().getItemRenderer().getModel(stack, entity.level(), entity, entity.getId())
                .getTransforms().getTransform(context).apply(false, display);
        inHand(piece == null ? WEAPON : ARMOR + piece.ordinal(), display.last().pose(), poseStack);
    }

    /** The same for the shield on its arm. */
    static void shieldOnArm(NpcEntity entity, PoseStack poseStack) {
        if (entity == drawn && entity.getAnimation().isBedsideMove())
            inHand(SHIELD, ShieldGeoLayer.plate(new Matrix4f()).invert(), poseStack);
    }

    /** {@code own}: from the pose it is drawn with to the middle of the thing. */
    private static void inHand(int thing, Matrix4f own, PoseStack poseStack) {
        Matrix4f at = new Matrix4f(ORIGIN).invert().mul(poseStack.last().pose()).mul(own);
        kept.hand[thing] = at;
        kept.handAt[thing] = now;
        float u = (now - kept.changedAt[thing]) / BedsideGear.GLIDE;
        if (kept.there[thing] || u >= 1 || u < 0) return;
        Matrix4f from = place(drawn, thing);
        if (from == null || tooFar(from, at)) return;
        Matrix4f pose = new Matrix4f(ORIGIN).mul(between(from, at, u)).mul(own.invert(new Matrix4f()));
        poseStack.last().pose().set(pose);
        poseStack.last().normal().rotation(pose.getUnnormalizedRotation(new Quaternionf()));
    }

    // ------------------------------------------------------------------ beside the bed

    /** After the villager, the pose stack as in {@link #begin}. */
    static void render(NpcEntity entity, PoseStack poseStack, MultiBufferSource buffers) {
        if (entity != drawn) return;
        drawn = null;
        if (small || entity.isInvisible()) return;
        for (int thing = 0; thing < THINGS; thing++) {
            if (!kept.there[thing]) continue;
            ItemStack stack = stackOf(entity, thing);
            Matrix4f at = stack.isEmpty() ? null : place(entity, thing);
            if (at == null) continue;
            float u = (now - kept.changedAt[thing]) / BedsideGear.GLIDE;
            if (u >= 0 && u < 1 && kept.changedAt[thing] - kept.handAt[thing] < FORGOTTEN && !tooFar(kept.hand[thing], at))
                at = between(kept.hand[thing], at, u);
            if (thing == SHIELD) ShieldGeoLayer.plate(at);
            BlockPos tile = entity.bedsideTile();
            int light = LevelRenderer.getLightColor(entity.level(), thing >= ARMOR ? pileTile(tile)
                    : new BlockPos(spot.gearX(), tile.getY(), spot.gearZ()));
            poseStack.pushPose();
            poseStack.last().pose().mul(at);
            poseStack.last().normal().rotation(poseStack.last().pose().getUnnormalizedRotation(new Quaternionf()));
            if (!ReadyItem.render(entity, stack, ItemDisplayContext.NONE, poseStack, buffers, light, OverlayTexture.NO_OVERLAY))
                Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack, ItemDisplayContext.NONE, false, poseStack,
                        buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId());
            poseStack.popPose();
        }
    }

    private static BlockPos pileTile(BlockPos tile) {
        return spot.pile() == BedsideGear.Pile.BESIDE ? tile.relative(Direction.from2DDataValue(spot.toBed() + 1 & 3)) : tile;
    }

    /** The middle of the thing where it belongs, from the villager's origin; null: there is no place for it. */
    @Nullable
    private static Matrix4f place(NpcEntity entity, int thing) {
        BlockPos tile = entity.bedsideTile();
        ItemStack stack = stackOf(entity, thing);
        if (tile == null || stack.isEmpty() || thing < ARMOR && spot.kind() == null) return null;
        BedsideGear.Place place = thing == SHIELD ? BedsideGear.shield(spot.kind())
                : thing == WEAPON ? BedsideGear.tool(spot.kind(), !entity.hasShieldAndSword(), stack.is(ItemTags.SWORDS))
                : BedsideGear.armor(spot.pile(), ArmorDressing.Piece.values()[thing - ARMOR], entity.armorOff());
        int way = thing < ARMOR ? spot.way() : spot.toBed(), right = way + 1 & 3;
        boolean carpet = thing < ARMOR ? spot.carpet() : spot.pileCarpet();
        double ahead = place.ahead() / 16, side = place.right() / 16;
        double x = tile.getX() + 0.5 + BedsideGear.stepX(way) * ahead + BedsideGear.stepX(right) * side;
        double y = tile.getY() + (place.up() + (carpet ? 1 : 0)) / 16;
        double z = tile.getZ() + 0.5 + BedsideGear.stepZ(way) * ahead + BedsideGear.stepZ(right) * side;
        float scale = thing == SHIELD ? HeldItemTransform.SHIELD.scale() : PLAYER * Minecraft.getInstance().getItemRenderer()
                .getModel(stack, entity.level(), entity, entity.getId()).getTransforms()
                .getTransform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND).scale.x();
        // Its picture looks at whoever stands there and looks that way; the top leans on, away from him.
        return new Matrix4f().translation((float) (x - Mth.lerp(partial, entity.xOld, entity.getX())),
                        (float) (y - Mth.lerp(partial, entity.yOld, entity.getY())), (float) (z - Mth.lerp(partial, entity.zOld, entity.getZ())))
                .rotateY((float) Math.toRadians(180 - Direction.from2DDataValue(way).toYRot()))
                .rotateX((float) Math.toRadians(-place.lean()))
                .rotateZ((float) Math.toRadians(-place.roll()))
                .scale(scale);
    }

    /** A thing it cannot have reached (it dresses on another tile) does not fly there. */
    private static boolean tooFar(Matrix4f a, Matrix4f b) {
        return a.getTranslation(new Vector3f()).distance(b.getTranslation(new Vector3f())) > 1.4f;
    }

    private static Matrix4f between(Matrix4f from, Matrix4f to, float u) {
        u = u * u * (3 - 2 * u);
        return new Matrix4f().translationRotateScale(
                from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()), u),
                from.getUnnormalizedRotation(new Quaternionf()).slerp(to.getUnnormalizedRotation(new Quaternionf()), u),
                from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()), u));
    }
}
