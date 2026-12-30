package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerGround;
import com.alex.test.village.raid.toller.TollerWave;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the Wave looks like: the ground's own blocks hop up in a ring as it goes by, earth flies, and dust trickles down the walls
 * it runs into. Only drawn: no block of the world is touched.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerWaveSight {

    /** A block is up and down again in so many ticks. */
    private static final double HOP = 7;
    /** The front goes up at once and sinks slowly behind; so long (share of the hop) it is coloured, and it is the row to jump over. */
    private static final double FRONT = 0.24, TINTED = 0.34;
    private static final ResourceLocation LIGHT = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/toller_wave.png");
    private static final int WAYS = 220;

    private record Cell(BlockPos floor, double at) {}

    private static final class Ring {
        final ClientLevel level;
        final Vec3 from;
        final List<Cell> ground = new ArrayList<>(), walls = new ArrayList<>();
        int age;

        Ring(ClientLevel level, Vec3 from) {
            this.level = level;
            this.from = from;
        }
    }

    private static final List<Ring> RINGS = new ArrayList<>();

    private TollerWaveSight() {}

    /** {@code age}: ticks since it really began. */
    static void begin(Toller toller, int age) {
        if (!(toller.level() instanceof ClientLevel level)) return;
        Ring ring = new Ring(level, toller.position());
        ring.age = age;
        TollerGround ground = new TollerGround(level);
        Map<BlockPos, Boolean> seen = new HashMap<>();
        for (int i = 0; i < WAYS; i++) {
            double turn = Math.PI * 2 * i / WAYS;
            double[] last = {ring.from.y};
            TollerWave.run(ground, ring.from.x, ring.from.y, ring.from.z, Math.cos(turn), Math.sin(turn), TollerWave.FAR, (far, x, z, high) -> {
                boolean wall = Double.isNaN(high);
                BlockPos at = BlockPos.containing(x, wall ? last[0] + 0.5 : high - 0.01, z);
                if (seen.putIfAbsent(at, wall) == null) {
                    double off = Math.hypot(at.getX() + 0.5 - ring.from.x, at.getZ() + 0.5 - ring.from.z);
                    (wall ? ring.walls : ring.ground).add(new Cell(at, (Math.max(TollerWave.STARTS, off) - TollerWave.STARTS) / TollerWave.SPEED));
                }
                if (!wall) last[0] = high;
            });
        }
        RINGS.add(ring);
    }

    /** How far the youngest ring on this screen is (blocks), less than 0: none. For the test games. */
    public static double farthest() {
        return RINGS.isEmpty() ? -1 : TollerWave.radius(RINGS.get(RINGS.size() - 1).age);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (RINGS.isEmpty() || mc.isPaused()) return;
        RINGS.removeIf(ring -> ring.level != mc.level || ring.age > TollerWave.TICKS + HOP);
        for (Ring ring : RINGS) {
            RandomSource random = ring.level.random;
            for (Cell cell : ring.ground) if (comesBy(cell, ring.age) && random.nextInt(5) < 3) {
                BlockPos at = cell.floor;
                fly(ring.level, at, at.getX() + random.nextDouble(), at.getY() + 1.1, at.getZ() + random.nextDouble(), random.nextGaussian() * 0.05, 0.16 + random.nextDouble() * 0.1);
            }
            for (Cell cell : ring.walls) if (comesBy(cell, ring.age)) {
                for (int i = 0; i < 5; i++) {
                    BlockPos at = cell.floor.above(random.nextInt(3));
                    Vec3 out = ring.from.subtract(Vec3.atCenterOf(at)).multiply(1, 0, 1).normalize().scale(0.75);
                    fly(ring.level, at, at.getX() + 0.5 + out.x + (random.nextDouble() - 0.5) * 0.8, at.getY() + random.nextDouble(), at.getZ() + 0.5 + out.z + (random.nextDouble() - 0.5) * 0.8, 0, 0);
                }
            }
            ring.age++;
        }
    }

    private static boolean comesBy(Cell cell, int age) {
        return cell.at >= age && cell.at < age + 1;
    }

    private static void fly(ClientLevel level, BlockPos of, double x, double y, double z, double side, double up) {
        BlockState state = level.getBlockState(of);
        if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) return;
        level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, y, z, side, up, side);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || RINGS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        for (Ring ring : RINGS) {
            if (ring.level != mc.level) continue;
            // The ring's age goes up at the end of a tick: what is drawn lies between the tick before and this one.
            double now = ring.age - 1 + event.getPartialTick().getGameTimeDeltaPartialTick(true);
            // All the light first, then all the ground: by turns every single block was a draw of its own.
            for (boolean lights : new boolean[] {true, false}) for (Cell cell : ring.ground) {
                double share = (now - cell.at) / HOP;
                if (share <= 0 || share >= (lights ? TINTED : 1) || !event.getFrustum().isVisible(new AABB(cell.floor).expandTowards(0, 1, 0))) continue;
                double up = (share < FRONT ? Math.sin(Math.PI / 2 * share / FRONT) : Math.pow(1 - (share - FRONT) / (1 - FRONT), 1.6)) * 0.72;
                if (lights) light(cell.floor, up, share, eye, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(LIGHT)));
                else hop(mc.getBlockRenderer(), ring.level, cell.floor, up, eye, pose, buffers);
            }
        }
        buffers.endBatch();
    }

    /** The light in the cracks of the front row ({@code tools/toller/WaveArt.java}): on its top and its sides, just outside the block. */
    private static void light(BlockPos at, double up, double share, Vec3 eye, PoseStack pose, VertexConsumer to) {
        // In steps, like everything else in the game.
        int strength = share < TINTED / 2 ? 255 : 170;
        float a = -0.01F, b = 1.01F, high = (float) up + 1.01F, low = 1.0F, h = (float) up;
        pose.pushPose();
        pose.translate(at.getX() - eye.x, at.getY() - eye.y, at.getZ() - eye.z);
        Matrix4f m = pose.last().pose();
        quad(m, to, strength, 0, 1, a, high, a, a, high, b, b, high, b, b, high, a);
        // Hardly up yet: its sides would only be a thin line.
        if (up < 0.1) {
            pose.popPose();
            return;
        }
        quad(m, to, strength, 0.5F, h, a, high, a, a, low, a, b, low, a, b, high, a);
        quad(m, to, strength, 0.5F, h, a, high, b, a, low, b, b, low, b, b, high, b);
        quad(m, to, strength, 0.5F, h, a, high, a, a, low, a, a, low, b, a, high, b);
        quad(m, to, strength, 0.5F, h, b, high, a, b, low, a, b, low, b, b, high, b);
        pose.popPose();
    }

    /** {@code left}: which half of the picture; {@code deep}: how much of its height. Corners: upper left, lower left, lower right, upper right. */
    private static void quad(Matrix4f m, VertexConsumer to, int strength, float left, float deep, float... at) {
        for (int i = 0; i < 4; i++) {
            to.addVertex(m, at[i * 3], at[i * 3 + 1], at[i * 3 + 2]).setColor(strength, strength, strength, 255).setUv(i < 2 ? left : left + 0.5F, i == 0 || i == 3 ? 0 : deep)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        }
    }

    private static void hop(BlockRenderDispatcher blocks, ClientLevel level, BlockPos at, double up, Vec3 eye, PoseStack pose, MultiBufferSource buffers) {
        BlockState state = level.getBlockState(at);
        if (state.getRenderShape() != RenderShape.MODEL) return;
        BakedModel model = blocks.getBlockModel(state);
        long seed = state.getSeed(at);
        pose.pushPose();
        pose.translate(at.getX() - eye.x, at.getY() - eye.y + up, at.getZ() - eye.z);
        for (var type : model.getRenderTypes(state, RandomSource.create(seed), ModelData.EMPTY)) {
            // Lit and coloured like the spot above it: its own is dark in the ground.
            blocks.getModelRenderer().tesselateBlock(level, model, state, at.above(), pose, buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(type)),
                    false, RandomSource.create(), seed, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
        }
        pose.popPose();
    }
}
