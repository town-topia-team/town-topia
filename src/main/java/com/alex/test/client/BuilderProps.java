package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.BuilderMove;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.builder.project.BuildItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

import javax.annotation.Nullable;

/**
 * The block the Builder handles in his own clips (tools/builder): in his hands, through the air, in its cell until the
 * real one stands there; the load in his arms on the way to the site; the plan he reads. The clips move the boxless bone
 * {@code pick_item} along the thing's whole way (its middle, its turn, its scale = size / 16), made for the place in
 * {@link BuilderMove}; {@code pick_item_r}'s height (0 to 16) says how far his hands have let go, and by that much the
 * block is brought over to the real cell, whichever it is. There it stays for a few ticks after the real one was set, which
 * the game only shows once it has redrawn that piece of the world. Render thread only.
 */
final class BuilderProps {
    /** The plan in his hands; in the block atlas, being in a {@code block} folder. */
    private static final ResourceLocation PLAN = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID,
            "block/builder_plan");
    /** From this many clip ticks on, a block that lies in its cell counts as put there. */
    private static final float LANDS_FROM = 16f;
    /** Until then the hands are still empty in every clip, while the bone may lag a tick behind, in the last block's cell. */
    private static final float SHOWS_FROM = 1.5f;
    /** The load in his arms (tools/builder, CarryDesign held and SIZE): its middle in px as he stands straight, its size. */
    private static final float CARRY_UP = 16.4f, CARRY_FORWARD = 8.6f, CARRY_SIZE = 10.5f / 16f;

    /** The Sculptor's clips (tools/sculptor, SculptSet) are made for a block one tile ahead: its middle in px. */
    private static float sculptorUp(VillagerAnimationState clip) {
        return clip == VillagerAnimationState.SCULPT_SET_LOW ? 8f : clip == VillagerAnimationState.SCULPT_SET_MID ? 24f : 40f;
    }

    private static final PoseStack CHAIN = new PoseStack();
    private static final Vector3f MIDDLE = new Vector3f(), CELL = new Vector3f(), ARMS = new Vector3f();
    private static final Quaternionf TURN = new Quaternionf(), SQUARE = new Quaternionf(), CHEST = new Quaternionf();

    /** Minecraft's own size for a bucket in a player's hand (thirdperson_righthand of item/generated). */
    private static final float BUCKET_SIZE = 0.55f;

    private BuilderProps() {}

    /**
     * Draws what he handles, if anything.
     *
     * @param poseStack in {@code thing}'s frame
     * @param thing     the bone pick_item
     * @param letGo     the bone pick_item_r
     */
    static void render(PoseStack poseStack, NpcEntity builder, GeoBone thing, @Nullable GeoBone letGo,
                       MultiBufferSource buffers, float partialTick, int light, int overlay) {
        landed(poseStack, builder, thing, buffers, partialTick, light, overlay);
        // Never moved from its rest: no clip of ours plays (a resource pack with an older animation file).
        if (thing.getScaleY() == 1f && thing.getPosX() == 0f && thing.getPosY() == 0f && thing.getPosZ() == 0f) return;
        VillagerAnimationState animation = builder.getAnimation();
        float grown = 1f, over = 0f;
        BuilderMove move = BuilderMove.of(animation);
        boolean sculptor = animation.isSculptorSetting();
        float madeRight = move == null ? 0f : move.right, madeUp = move == null ? sculptorUp(animation) : move.up,
                madeForward = move == null ? 16f : move.forward;
        BlockState load = builder.getBuildLoad();
        BlockPos cell = null;
        BuilderThrow.Now thrown = null;
        if (move != null || sculptor) {
            // Easing in, the bone still comes from the last block's cell or from its rest: nothing to show yet. Straight
            // from his arms it comes from there, so the block he carried goes along.
            float clip = builder.builderClipTicks(partialTick);
            if (clip < SHOWS_FROM && !builder.builderClipFromCarry()) return;
            thrown = sculptor ? null : BuilderThrow.of(builder, partialTick);
            if (thrown != null && thrown.tool()) {
                tool(poseStack, builder, thing, thrown, buffers, partialTick, light, overlay);
                return;
            }
            if (load == null) return;
            cell = builder.getBuildCell();
            if (thrown != null) {
                if (thrown.out() > 0.95f) builder.noteBuildLanding(load, cell);
            } else if (cell != null) {
                over = letGo == null ? 0f : Mth.clamp(letGo.getPosY() / 16f, 0f, 1f);
                if (clip > LANDS_FROM && over > 0.95f) builder.noteBuildLanding(load, cell);
            }
        } else if (animation == VillagerAnimationState.BUILDER_PLAN) {
            if (builder.builderClipTicks(partialTick) < SHOWS_FROM) return;
        } else {
            grown = builder.builderCarryShown(partialTick);
            if (grown <= 0f || load == null) return;
        }

        poseStack.pushPose();
        toRoot(poseStack, thing);
        CHAIN.setIdentity();
        enter(CHAIN, thing);
        Matrix4f at = CHAIN.last().pose();
        // Geo bones turn about their pivot, which is 0, 0, 0 for this one: its origin is the thing's middle.
        at.getTranslation(MIDDLE);
        at.getNormalizedRotation(TURN);
        float wide = thing.getScaleX() * grown, high = thing.getScaleY() * grown, deep = thing.getScaleZ() * grown;
        if (move == null && !sculptor && animation != VillagerAnimationState.BUILDER_PLAN) {
            float settled = builder.builderCarrySettled(partialTick);
            if (settled < 1f && inArms(thing)) {
                MIDDLE.lerp(ARMS, 1f - settled);
                TURN.slerp(CHEST, 1f - settled);
                high = Mth.lerp(settled, CARRY_SIZE * grown, high);
            }
        }

        if (animation == VillagerAnimationState.BUILDER_PLAN) {
            if (wide > 0.02f || high > 0.02f) {
                poseStack.translate(MIDDLE.x, MIDDLE.y, MIDDLE.z);
                poseStack.mulPose(TURN);
                sheet(poseStack, buffers, wide, high, deep, light, overlay);
            }
            poseStack.popPose();
            return;
        }
        if (high < 0.03f) {
            poseStack.popPose();
            return;
        }

        // The block keeps the way it will stand in the world: turned with him by the nearest quarter while he holds it,
        // and exactly square to the world once it is on its way.
        float yaw = Mth.rotLerp(partialTick, builder.yBodyRotO, builder.yBodyRot);
        float quarter = 90f * Math.round(yaw / 90f);
        TURN.mul(worldToHim(quarter, SQUARE));
        VoxelShape shape = load.getShape(builder.level(), cell == null ? builder.blockPosition() : cell);
        Vec3 heart = shape.isEmpty() ? new Vec3(0.5, 0.5, 0.5) : shape.bounds().getCenter();
        boolean both = bothHalves(load);
        if (both) heart = new Vec3(heart.x, 1.0, heart.z);
        if (thrown != null) {
            if (thrown.inHands()) BuilderThrow.holds(builder, MIDDLE);
            else {
                // Far off: an arc of its own, once head over heels, square again as it goes in.
                over = thrown.out();
                BuilderThrow.at(builder, thrown, heart, partialTick, MIDDLE);
                worldToHim(yaw, SQUARE);
                TURN.slerp(SQUARE, Math.min(1f, over * 2f)).premul(new Quaternionf().rotationX(-Mth.TWO_PI * over));
                high = Mth.lerp(Math.min(1f, over * 3f), high, 1f);
            }
        } else if (over > 0f) {
            Vec3 his = builder.getPosition(partialTick);
            CELL.set((float) (cell.getX() + heart.x - his.x), (float) (cell.getY() + heart.y - his.y),
                    (float) (cell.getZ() + heart.z - his.z));
            worldToHim(yaw, SQUARE).transform(CELL);
            float up = MIDDLE.y + (CELL.y - madeUp / 16f) * over;
            if (madeForward > 0 && Math.abs(CELL.x) < 0.5f && Math.abs(CELL.z) < 0.5f) {
                // Straight above him, from a clip made for a wall ahead: in line with the cell early, so it goes up
                // through the gap in the ceiling, and never swings past it behind his head.
                float in = Math.min(1f, over * 1.6f);
                MIDDLE.set(Mth.lerp(in, MIDDLE.x, CELL.x), up, Mth.lerp(in, MIDDLE.z, CELL.z));
            } else {
                MIDDLE.set(MIDDLE.x + (CELL.x - madeRight / 16f) * over, up,
                        MIDDLE.z + (CELL.z + madeForward / 16f) * over);
            }
            TURN.slerp(SQUARE, over);
        }
        if (over > 0.5f && builder.level().isLoaded(cell)) {        // nearly there: lit as the cell is, not as he is
            light = lightAt(builder.level(), cell);
        }
        // A bucket stays as big as a player holds one, a block grows to its real size on its way.
        put(poseStack, builder, load, heart, Math.min(BuildItems.isWater(load) ? BUCKET_SIZE : 1f, high), both, buffers, light, overlay);
        poseStack.popPose();
    }

    /** His tool, thrown at a block too far to reach: in both hands, end over end to the block, and back to his fist. */
    private static void tool(PoseStack poseStack, NpcEntity builder, GeoBone thing, BuilderThrow.Now thrown,
                             MultiBufferSource buffers, float partialTick, int light, int overlay) {
        if (BuilderThrow.caught(builder)) return;           // in his fist again: HeldItemGeoLayer
        poseStack.pushPose();
        toRoot(poseStack, thing);
        CHAIN.setIdentity();
        enter(CHAIN, thing);
        Matrix4f at = CHAIN.last().pose();
        at.getTranslation(MIDDLE);
        at.getNormalizedRotation(TURN);
        float size = 0.95f;
        if (thrown.inHands()) {
            BuilderThrow.holds(builder, MIDDLE);
            size *= Math.min(1f, thing.getScaleY() * 1.6f);     // it comes up in his hands as the block does
        } else {
            BuilderThrow.at(builder, thrown, new Vec3(0.5, 0.5, 0.5), partialTick, MIDDLE);
            float out = thrown.out(), back = thrown.home();
            // Whole turns, about one in 6 ticks: it meets the block and his fist the same way up as it left.
            float turns = Math.round((thrown.hit() - thrown.release()) / 6f);
            float spin = back > 0f ? Math.max(1, Math.round((thrown.caught() - thrown.back()) / 6f)) * back : -turns * out;
            TURN.slerp(SQUARE.identity(), Math.min(1f, out * 3f)).premul(new Quaternionf().rotationX(spin * Mth.TWO_PI));
            BlockPos lit = BlockPos.containing(new Vec3(new Quaternionf().rotateY((float) Math.toRadians(
                    180f - Mth.rotLerp(partialTick, builder.yBodyRotO, builder.yBodyRot))).transform(new Vector3f(MIDDLE)))
                    .add(builder.getPosition(partialTick)));
            if (builder.level().isLoaded(lit)) light = lightAt(builder.level(), lit);
        }
        if (size > 0.03f) {
            poseStack.translate(MIDDLE.x, MIDDLE.y, MIDDLE.z);
            poseStack.mulPose(TURN);
            poseStack.mulPose(new Quaternionf().rotationY(Mth.HALF_PI));       // its flat side across the way it flies
            poseStack.scale(size, size, size);
            Minecraft.getInstance().getItemRenderer().renderStatic(builder.getMainHandItem(), ItemDisplayContext.FIXED,
                    light, overlay, poseStack, buffers, builder.level(), builder.getId());
        }
        poseStack.popPose();
    }

    /** Where the load sits against his chest as his torso is now, into {@link #ARMS} and {@link #CHEST}. */
    private static boolean inArms(GeoBone thing) {
        if (thing.getParent() == null) return false;
        for (GeoBone bone : thing.getParent().getChildBones()) {
            if (!"hips".equals(bone.getName())) continue;
            CHAIN.setIdentity();
            enter(CHAIN, bone);
            Matrix4f torso = CHAIN.last().pose();
            torso.transformPosition(ARMS.set(0f, CARRY_UP / 16f, -CARRY_FORWARD / 16f));
            torso.getNormalizedRotation(CHEST);
            return true;
        }
        return false;
    }

    /** The block he has just put in its cell, until the game shows the real one: whatever he goes on to do. */
    private static void landed(PoseStack poseStack, NpcEntity builder, GeoBone thing, MultiBufferSource buffers,
                               float partialTick, int light, int overlay) {
        BlockPos cell = builder.landedBuildCell();
        BlockState load = builder.landedBuildLoad();
        if (cell == null || load == null || BuildItems.isWater(load)) return;
        if (builder.getBuildLoad() != null && cell.equals(builder.getBuildCell())) return;      // still drawn as his
        if (!builder.level().isLoaded(cell) || !builder.level().getBlockState(cell).is(load.getBlock())) return;
        poseStack.pushPose();
        toRoot(poseStack, thing);
        boolean both = bothHalves(load);
        Vec3 heart = new Vec3(0.5, both ? 1.0 : 0.5, 0.5), his = builder.getPosition(partialTick);
        MIDDLE.set((float) (cell.getX() + heart.x - his.x), (float) (cell.getY() + heart.y - his.y),
                (float) (cell.getZ() + heart.z - his.z));
        worldToHim(Mth.rotLerp(partialTick, builder.yBodyRotO, builder.yBodyRot), TURN).transform(MIDDLE);
        put(poseStack, builder, load, heart, 1f, both, buffers, lightAt(builder.level(), cell), overlay);
        poseStack.popPose();
    }

    /** The light a block in this cell gets: once the real one is there, the cell itself is dark and the light is around it. */
    private static int lightAt(Level level, BlockPos cell) {
        if (!level.getBlockState(cell).isSolidRender(level, cell)) return LevelRenderer.getLightColor(level, cell);
        int block = 0, sky = 0;
        for (Direction side : Direction.values()) {
            int there = LevelRenderer.getLightColor(level, cell.relative(side));
            block = Math.max(block, LightTexture.block(there));
            sky = Math.max(sky, LightTexture.sky(there));
        }
        return LightTexture.pack(block, sky);
    }

    /** A door or a tall plant goes in with both its halves. */
    private static boolean bothHalves(BlockState load) {
        return load.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && load.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }

    /** Draws the block with its {@code heart} at {@link #MIDDLE}, turned by {@link #TURN}. */
    private static void put(PoseStack poseStack, NpcEntity builder, BlockState load, Vec3 heart, float size, boolean both,
                            MultiBufferSource buffers, int light, int overlay) {
        poseStack.pushPose();
        poseStack.translate(MIDDLE.x, MIDDLE.y, MIDDLE.z);
        poseStack.mulPose(TURN);
        // Nothing on him swells past its real size, and what lies in its cell stays a hair inside it.
        size *= 0.998f;
        poseStack.scale(size, size, size);
        poseStack.translate(-heart.x, -heart.y, -heart.z);
        draw(poseStack, builder, load, buffers, light, overlay);
        if (both) {
            poseStack.translate(0f, 1f, 0f);
            draw(poseStack, builder, load.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), buffers,
                    light, overlay);
        }
        poseStack.popPose();
    }

    private static void draw(PoseStack poseStack, NpcEntity builder, BlockState state, MultiBufferSource buffers,
                             int light, int overlay) {
        if (state.getRenderShape() == RenderShape.INVISIBLE) {      // signs, banners: their item instead; water: its bucket
            ItemStack item = new ItemStack(BuildItems.of(state));
            if (item.isEmpty()) return;
            poseStack.pushPose();
            poseStack.translate(0.5f, 0.5f, 0.5f);
            Minecraft.getInstance().getItemRenderer().renderStatic(item, ItemDisplayContext.FIXED, light, overlay,
                    poseStack, buffers, builder.level(), builder.getId());
            poseStack.popPose();
            return;
        }
        if (state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED
                && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            // Chests and beds are drawn as their item, which always faces south (a bed with its head in this cell, but the
            // foot is the half that is placed): turned and moved to how the real one will stand.
            poseStack.pushPose();
            poseStack.rotateAround(new Quaternionf().rotateY((float) Math.toRadians(
                    -state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot())), 0.5f, 0.5f, 0.5f);
            if (state.hasProperty(BlockStateProperties.BED_PART)
                    && state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) poseStack.translate(0f, 0f, 1f);
            single(poseStack, state, buffers, light, overlay);
            poseStack.popPose();
            return;
        }
        single(poseStack, state, buffers, light, overlay);
    }

    private static void single(PoseStack poseStack, BlockState state, MultiBufferSource buffers, int light, int overlay) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, poseStack, buffers, light, overlay,
                ModelData.EMPTY, null);
    }

    /** From the world's axes to his: his front is -z, his right x (GeoEntityRenderer turns him by 180 - yaw). */
    private static Quaternionf worldToHim(float yaw, Quaternionf out) {
        return out.identity().rotateY((float) Math.toRadians(yaw - 180f));
    }

    /** The plan: a thin box with the drawing on both sides, its middle at the origin. */
    private static void sheet(PoseStack poseStack, MultiBufferSource buffers, float wide, float high, float deep,
                              int light, int overlay) {
        TextureAtlasSprite drawing = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(PLAN);
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float x = wide / 2f, y = high / 2f, z = deep / 2f;
        PoseStack.Pose p = poseStack.last();
        float u0 = drawing.getU0(), u1 = drawing.getU1(), v0 = drawing.getV0(), v1 = drawing.getV1();
        face(out, p, light, overlay, 0, 0, 1, -x, y, z, -x, -y, z, x, -y, z, x, y, z, u0, v0, u1, v1);
        face(out, p, light, overlay, 0, 0, -1, x, y, -z, x, -y, -z, -x, -y, -z, -x, y, -z, u0, v0, u1, v1);
        // The edges take the paper's own edge pixels.
        float e = (u1 - u0) / 16f, f = (v1 - v0) / 16f;
        face(out, p, light, overlay, 1, 0, 0, x, y, z, x, -y, z, x, -y, -z, x, y, -z, u0, v0, u0 + e, v1);
        face(out, p, light, overlay, -1, 0, 0, -x, y, -z, -x, -y, -z, -x, -y, z, -x, y, z, u0, v0, u0 + e, v1);
        face(out, p, light, overlay, 0, 1, 0, -x, y, -z, -x, y, z, x, y, z, x, y, -z, u0, v0, u1, v0 + f);
        face(out, p, light, overlay, 0, -1, 0, -x, -y, z, -x, -y, -z, x, -y, -z, x, -y, z, u0, v0, u1, v0 + f);
    }

    /** One four-cornered face: top left, bottom left, bottom right, top right, seen from outside. */
    private static void face(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                             float dx, float dy, float dz, float u0, float v0, float u1, float v1) {
        corner(out, p, light, overlay, nx, ny, nz, ax, ay, az, u0, v0);
        corner(out, p, light, overlay, nx, ny, nz, bx, by, bz, u0, v1);
        corner(out, p, light, overlay, nx, ny, nz, cx, cy, cz, u1, v1);
        corner(out, p, light, overlay, nx, ny, nz, dx, dy, dz, u1, v0);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float nx, float ny, float nz,
                               float x, float y, float z, float u, float v) {
        out.addVertex(p, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(p, nx, ny, nz);
    }

    /** From {@code bone}'s frame back to his root frame (as CookProps does). */
    private static void toRoot(PoseStack poseStack, GeoBone bone) {
        for (GeoBone b = bone; b != null; b = b.getParent()) {
            RenderUtil.translateToPivotPoint(poseStack, b);
            poseStack.scale(1f / b.getScaleX(), 1f / b.getScaleY(), 1f / b.getScaleZ());
            poseStack.mulPose(new Quaternionf().rotateZ(b.getRotZ()).rotateY(b.getRotY()).rotateX(b.getRotX()).invert());
            RenderUtil.translateAwayFromPivotPoint(poseStack, b);
            poseStack.translate(b.getPosX() / 16f, -b.getPosY() / 16f, -b.getPosZ() / 16f);
        }
    }

    /** From his root frame into {@code bone}'s, parents first, as GeckoLib walks the rig. */
    private static void enter(PoseStack poseStack, GeoBone bone) {
        if (bone.getParent() != null) enter(poseStack, bone.getParent());
        RenderUtil.prepMatrixForBone(poseStack, bone);
    }
}
