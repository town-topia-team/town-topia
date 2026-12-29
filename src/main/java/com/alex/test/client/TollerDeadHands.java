package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The dead hands the Grave leaves in the ground: two at each place, holding whoever stands there. Only drawn and heard here: who is
 * held, and until when, is said from outside with {@link #rise}, {@link #breaks} and {@link #sinks}. The hands themselves: {@link DeadHandShape}.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerDeadHands {

    /**
     * {@code id}: to speak of it later, any number of its own. {@code at}: on the ground, between the two hands. {@code yaw}: which way (degrees).
     * {@code start}: the world's time ({@code getGameTime}) at which they break out; a time to come is waited for.
     */
    public record Place(int id, Vec3 at, float yaw, long start) {}

    /** Whatever is said or not said: after so long they sink (ticks). */
    private static final int LONGEST = 20 * 30;
    /** Further off than this nothing is drawn (blocks). */
    private static final double SEEN = 64;
    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/toller/dead_hand.png");

    private static final class Hands {
        final Place place;
        final ClientLevel level;
        final BlockState ground;
        /** Ticks since they broke out, since they broke and since they began to sink; less than 0: not yet. */
        int age, broken = -1, sinks = -1;

        Hands(Place place, ClientLevel level) {
            this.place = place;
            this.level = level;
            this.age = (int) (level.getGameTime() - place.start);
            BlockState under = level.getBlockState(BlockPos.containing(place.at.x, place.at.y - 0.2, place.at.z));
            this.ground = under.isAir() || under.getRenderShape() == RenderShape.INVISIBLE || !under.getFluidState().isEmpty() ? Blocks.DIRT.defaultBlockState() : under;
        }

        boolean isOver() {
            return broken >= DeadHandShape.BROKEN || broken < 0 && sinks >= DeadHandShape.SUNK + 2;
        }
    }

    private static final Map<Integer, Hands> ALL = new HashMap<>();

    private TollerDeadHands() {}

    /** Hands at all these places. One already known by its id is left as it is, so the same list may come again. */
    public static void rise(List<Place> places) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Place place : places) {
            Hands old = ALL.get(place.id);
            if (old == null || old.level != level || old.place.start != place.start) ALL.put(place.id, new Hands(place, level));
        }
    }

    /** One pair, as the server has it, every tick. */
    public static void follow(com.alex.test.village.raid.toller.TollerGrip grip) {
        if (grip.began() == 0) return;
        // Its end was shown to the last already, and the server is slow to take it away: not once more.
        if (grip.state() != com.alex.test.village.raid.toller.TollerGrip.COMES && !ALL.containsKey(grip.getId())) return;
        rise(List.of(new Place(grip.getId(), grip.position(), grip.getYRot(), grip.began() + com.alex.test.village.raid.toller.GraveRules.SHAKES)));
        if (grip.state() == com.alex.test.village.raid.toller.TollerGrip.BROKEN) breaks(grip.getId());
        else if (grip.state() == com.alex.test.village.raid.toller.TollerGrip.SINKS) sinks(grip.getId());
    }

    /** Struck: they fly to pieces. */
    public static void breaks(int id) {
        Hands hands = ALL.get(id);
        if (hands == null || hands.broken >= 0) return;
        if (hands.age <= 0) {
            ALL.remove(id);
            return;
        }
        hands.broken = 0;
        sound(hands, ModSounds.TOLLER_HAND_BREAKS.get(), 1.0F);
        bits(hands, Blocks.BONE_BLOCK.defaultBlockState(), 14, 0.7, 0.12);
    }

    /** They let go and are drawn under. */
    public static void sinks(int id) {
        Hands hands = ALL.get(id);
        if (hands == null || hands.broken >= 0 || hands.sinks >= 0) return;
        if (hands.age <= 0) ALL.remove(id);
        else sinks(hands);
    }

    private static void sinks(Hands hands) {
        hands.sinks = 0;
        sound(hands, ModSounds.TOLLER_EARTH.get(), 0.7F);
    }

    /** All that are there sink: he is stopped, or gone. */
    public static void sinkAll() {
        for (Integer id : List.copyOf(ALL.keySet())) sinks(id);
    }

    /** Away at once, without a sound. */
    public static void clear() {
        ALL.clear();
    }

    /** How many places are drawn. For the test games. */
    public static int count() {
        return ALL.size();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static boolean told;

    /** Whoever looks ahead does not see what has them by the feet. */
    private static void tells(Minecraft mc) {
        boolean held = mc.player != null && com.alex.test.village.raid.toller.TollerGrip.isHeld(mc.player);
        if (held && !told) mc.player.displayClientMessage(com.alex.test.Tr.c("chat.dynamicvillages.toller.hands_hold", "Dead hands hold you. Look down and strike them!"), true);
        told = held;
    }

    /** Minecraft narrows the view of whoever is slowed: held fast it would be cut in half, in the middle of a fight. */
    @SubscribeEvent
    public static void onView(net.neoforged.neoforge.client.event.ComputeFovModifierEvent event) {
        if (com.alex.test.village.raid.toller.TollerGrip.isHeld(event.getPlayer())) {
            event.setNewFovModifier((float) net.minecraft.util.Mth.lerp(Minecraft.getInstance().options.fovEffectScale().get(), 1.0, event.getFovModifier() * 2.0));
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        tells(mc);
        if (ALL.isEmpty() || mc.isPaused()) return;
        for (Iterator<Hands> all = ALL.values().iterator(); all.hasNext(); ) {
            Hands hands = all.next();
            if (hands.level != mc.level || hands.isOver()) {
                all.remove();
                continue;
            }
            hands.age++;
            // The warning: the earth stirs where they will come.
            if (hands.age <= 0) bits(hands, hands.ground, 5, 0.05, 0.07);
            if (hands.broken >= 0) hands.broken++;
            if (hands.sinks >= 0) hands.sinks++;
            if (hands.age == 1) {
                sound(hands, ModSounds.TOLLER_HANDS.get(), 1.0F);
                bits(hands, hands.ground, 10, 0.1, 0.1);
            }
            if (hands.age == 2 || hands.age == 4) bits(hands, hands.ground, 16, 0.15, 0.17);
            if (hands.broken < 0 && hands.sinks < 0) {
                // Each hard pull (DeadHandShape.hold) shakes a little earth loose.
                int into = (hands.age - DeadHandShape.OUT) % DeadHandShape.LOOP;
                if (hands.age > DeadHandShape.OUT && (into == 8 || into == 29 || into == 59)) bits(hands, hands.ground, 4, 0.1, 0.05);
                if (hands.age > LONGEST) sinks(hands);
            }
            if (hands.sinks == 7 || hands.sinks == 14) bits(hands, hands.ground, 7, 0.1, 0.05);
        }
    }

    private static void sound(Hands hands, SoundEvent sound, float volume) {
        Vec3 at = hands.place.at;
        hands.level.playLocalSound(at.x, at.y + 0.3, at.z, sound, SoundSource.HOSTILE, volume, 0.94F + hands.level.random.nextFloat() * 0.12F, false);
    }

    private static void bits(Hands hands, BlockState of, int count, double high, double speed) {
        RandomSource random = hands.level.random;
        for (int i = 0; i < count; i++) {
            // On either side, where the arms are.
            Vec3 out = Vec3.directionFromRotation(0, hands.place.yaw).scale((i % 2 == 0 ? 0.85 : -0.85) + random.nextGaussian() * 0.12);
            hands.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, of), hands.place.at.x + out.x + random.nextGaussian() * 0.12, hands.place.at.y + 0.05 + high * random.nextDouble(),
                    hands.place.at.z + out.z + random.nextGaussian() * 0.12, random.nextGaussian() * speed, speed + random.nextDouble() * speed, random.nextGaussian() * speed);
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ALL.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        // The ages go up at the end of a tick: what is drawn lies between the tick before and this one.
        double part = event.getPartialTick().getGameTimeDeltaPartialTick(true) - 1;
        for (Hands hands : ALL.values()) {
            Vec3 at = hands.place.at;
            if (hands.level != mc.level || at.distanceToSqr(eye) > SEEN * SEEN || !event.getFrustum().isVisible(AABB.ofSize(at.add(0, 0.8, 0), 3.4, 3, 3.4))) continue;
            int light = LevelRenderer.getLightColor(hands.level, BlockPos.containing(at.x, at.y + 0.3, at.z));
            TextureAtlasSprite soil = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(hands.ground);
            pose.pushPose();
            pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
            Matrix4f place = new Matrix4f().rotateY((float) Math.toRadians(-hands.place.yaw)).scale(1 / 16F);
            for (int one = 0; one < 2; one++) {
                double late = one * TollerHandPlace.LATE, age = hands.age + part - late, broken = hands.broken < 0 ? -1 : Math.max(0, hands.broken + part), sinks = hands.sinks < 0 ? -1 : Math.max(0, hands.sinks + part - late);
                int nth = hands.place.id * 2 + one;
                Matrix4f on = new Matrix4f(place).mul(TollerHandPlace.of(one));
                VertexConsumer bone = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
                DeadHandShape.draw(age, broken, sinks, nth, on, (x, y, z, u, v, nx, ny, nz) -> corner(bone, pose, x, y, z, u, v, light, nx, ny, nz));
                VertexConsumer earth = buffers.getBuffer(RenderType.entityCutoutNoCull(soil.atlasLocation()));
                DeadHandShape.clods(age, broken, sinks, nth, on, (x, y, z, u, v, nx, ny, nz) -> corner(earth, pose, x, y, z, soil.getU(u), soil.getV(v), light, nx, ny, nz));
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static void corner(VertexConsumer to, PoseStack pose, float x, float y, float z, float u, float v, int light, float nx, float ny, float nz) {
        to.addVertex(pose.last(), x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), nx, ny, nz);
    }
}
