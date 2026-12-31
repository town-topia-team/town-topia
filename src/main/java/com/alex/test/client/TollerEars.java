package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.Tr;
import com.alex.test.village.raid.toller.EarsShape;
import com.alex.test.village.raid.toller.Toller;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Ringing ears after a blow of the Toller's, as they are seen and heard: two thin rings turn round that player's head and beat with his march, for
 * everybody near; the player's own screen beats green at its edges, and their sound sinks under a high ringing. Who may not stop which toll is
 * the server's ({@code TollerRinging}); here it is only shown. How loud the game is goes through {@link TollerHush}: one hand on that, never two.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerEars {

    private static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/toller_ears.png");
    private static final ResourceLocation EDGES = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    /** Half a ring (blocks), so that one pixel of it is one of Minecraft's own; its hole is wider than a head with a hat. */
    private static final float HALF = EarsShape.RING / 32F;
    /** Its pixels, each a little block of its own as in Minecraft's flat things in a hand: a flat ring seen from the side is a row of dots. x, y, then which sides are free. */
    private static final List<int[]> PIXELS = pixels();
    /** So far above the eyes: round the ears. */
    private static final double UP = 0.08;
    private static final double SEEN = 64;
    /** What the edges of the screen lose of each colour, so that the green of the rings is left. Light added on top was not to be seen: his fog is green, and so is grass. */
    private static final float RED = 0.92F, GREEN = 0.30F, BLUE = 0.88F;

    private static final class Ears {
        final Toller by;
        final int who;
        /** Ticks since the blow, and since the last blow on the bell all the same (less than 0: none). */
        int age, jolt = -1;
        /** It is the toll that is on, not the next. */
        boolean isNow;

        Ears(Toller by, int who) {
            this.by = by;
            this.who = who;
        }

        double beat(double part) {
            int every = by.act().beat();
            long first = by.firstBeat();
            return EarsShape.beat(by.level().getGameTime() + part - first, every);
        }

        double jolt(double part) {
            return jolt < 0 ? 0 : EarsShape.jolt(jolt + part);
        }
    }

    /** By the player's number in the world. */
    private static final Map<Integer, Ears> ALL = new HashMap<>();

    // The own ears' sound, by the real clock, as the Hush: a game that stands still cannot keep it.
    private static boolean on;
    private static long began, ended;
    private static double from = 1;
    @Nullable private static Ringing ringing;

    private TollerEars() {}

    /** The server's word on whose ears ring by him. */
    public static void hear(Toller toller, int[] next, int[] now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int own = mc.player.getId();
        toller.show().rings(contains(now, own));
        for (Iterator<Ears> all = ALL.values().iterator(); all.hasNext(); ) {
            Ears one = all.next();
            if (one.by.getId() != toller.getId() || contains(next, one.who) || contains(now, one.who)) continue;
            all.remove();
            breaks(one);
        }
        for (int who : next) ring(toller, who, false);
        for (int who : now) ring(toller, who, true);
    }

    private static boolean contains(int[] all, int one) {
        for (int each : all) if (each == one) return true;
        return false;
    }

    private static void ring(Toller toller, int who, boolean isNow) {
        Ears one = ALL.get(who);
        if (one != null && one.by == toller) {
            one.isNow = isNow;
            return;
        }
        one = new Ears(toller, who);
        one.isNow = isNow;
        ALL.put(who, one);
        if (isOwn(who)) {
            begins();
            tells(one);
        }
    }

    private static boolean isOwn(int who) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == who;
    }

    private static void tells(Ears own) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.displayClientMessage(own.isNow ? Tr.c("chat.dynamicvillages.toller.ears_ring_now", "Your ears ring. You cannot stop this toll.")
                : Tr.c("chat.dynamicvillages.toller.ears_ring", "Your ears ring. You cannot stop the next toll."), true);
    }

    /** That player has struck the bell: if their ears ring it was for nothing, and it shows. */
    static void struck(int who) {
        Ears one = ALL.get(who);
        if (one == null) return;
        one.jolt = 0;
        if (isOwn(who)) tells(one);
    }

    /** The toll is over: the rings crack. */
    private static void breaks(Ears one) {
        if (isOwn(one.who)) ends();
        if (!(one.by.level().getEntity(one.who) instanceof Player player) || isSeenFromInside(player)) return;
        Vec3 head = head(player, 1);
        RandomSource random = player.getRandom();
        for (int i = 0; i < 9; i++) {
            double turn = Math.PI * 2 * (i + random.nextDouble() * 0.6) / 9, x = Math.cos(turn) * HALF, z = Math.sin(turn) * HALF;
            Particle spark = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.ELECTRIC_SPARK, head.x + x, head.y + 0.1 * random.nextGaussian(), head.z + z, x * 1.6, 0.4 + random.nextDouble() * 0.6, z * 1.6);
            if (spark != null) spark.setColor(0.75F, 1, 0.62F);
        }
        player.level().playLocalSound(head.x, head.y, head.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 0.35F, 1.5F, false);
    }

    // -------------------------------------------------------------------------
    // The own ears
    // -------------------------------------------------------------------------

    private static void begins() {
        on = true;
        began = System.nanoTime();
        if (ringing != null) ringing.end();
        ringing = new Ringing();
        Minecraft.getInstance().getSoundManager().play(ringing);
    }

    private static void ends() {
        if (!on) return;
        from = heard();
        on = false;
        ended = System.nanoTime();
    }

    /** At once, without a sound. */
    private static void stop() {
        ALL.clear();
        on = false;
        from = 1;
        if (ringing != null) ringing.end();
        ringing = null;
    }

    /** The share of the sound this player still hears: 1 when nothing rings. */
    public static float heard() {
        if (on) return (float) EarsShape.heard((System.nanoTime() - began) / 1e9);
        return from >= 1 ? 1 : (float) EarsShape.back(from, (System.nanoTime() - ended) / 1e9);
    }

    /** Whether the player here has them, and how many are shown round heads. For the test games. */
    public static String tell() {
        Minecraft mc = Minecraft.getInstance();
        Ears own = mc.player == null ? null : ALL.get(mc.player.getId());
        return (own == null ? "none" : own.isNow ? "this toll" : "next toll") + ", heard " + Math.round(heard() * 100) + " %, " + ALL.size() + " shown";
    }

    /** The ringing itself, at the player's ear; it sinks with the rest and swells to stay over it. */
    private static final class Ringing extends AbstractTickableSoundInstance {
        private boolean over;

        Ringing() {
            super(ModSounds.TOLLER_EARS.get(), SoundSource.HOSTILE, RandomSource.create());
            looping = true;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 0.9F;
        }

        void end() {
            over = true;
        }

        @Override
        public void tick() {
            if (over || !on) {
                volume = Math.max(0, volume - 0.06F);
                if (volume <= 0.01F) stop();
            } else volume = 0.9F * (float) EarsShape.rings((System.nanoTime() - began) / 1e9);
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (ALL.isEmpty() && !on) return;
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (mc.isPaused()) return;
        for (Iterator<Ears> all = ALL.values().iterator(); all.hasNext(); ) {
            Ears one = all.next();
            // He is gone or out of sight, or this is another world: nothing of his rings on.
            if (one.by.isRemoved() || one.by.level() != mc.level) {
                all.remove();
                if (isOwn(one.who)) ends();
                continue;
            }
            one.age++;
            if (one.jolt >= 0 && ++one.jolt >= EarsShape.JOLTS) one.jolt = -1;
        }
        // A new body has another number: the old one's ears are not its own.
        if (on && !ALL.containsKey(mc.player.getId())) ends();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    // -------------------------------------------------------------------------
    // What is seen
    // -------------------------------------------------------------------------

    private static boolean isSeenFromInside(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == player;
    }

    /** By the numbers its body is drawn with (xOld): {@code getPosition} takes others, and after a correction by the server the rings hung beside the head. */
    private static Vec3 head(Player player, float partialTick) {
        return new Vec3(Mth.lerp(partialTick, player.xOld, player.getX()), Mth.lerp(partialTick, player.yOld, player.getY()) + player.getEyeHeight() + UP, Mth.lerp(partialTick, player.zOld, player.getZ()));
    }

    private static List<int[]> pixels() {
        List<int[]> all = new ArrayList<>();
        for (int y = 0; y < EarsShape.RING; y++) for (int x = 0; x < EarsShape.RING; x++) {
            if (EarsShape.fromCrack(x, y) < 0) continue;
            int free = (EarsShape.fromCrack(x - 1, y) < 0 ? 1 : 0) | (EarsShape.fromCrack(x + 1, y) < 0 ? 2 : 0) | (EarsShape.fromCrack(x, y - 1) < 0 ? 4 : 0) | (EarsShape.fromCrack(x, y + 1) < 0 ? 8 : 0);
            all.add(new int[] {x, y, free});
        }
        return all;
    }

    /** One ring, lying in x and y round the middle; {@code one}: how big a pixel is. */
    private static void ring(VertexConsumer quads, PoseStack.Pose at, float one, int shade) {
        float mid = EarsShape.RING / 2F, thick = one / 2;
        int flat = grey(shade), side = grey(shade * 9 / 10), end = grey(shade * 8 / 10);
        for (int[] pixel : PIXELS) {
            float x = (pixel[0] - mid) * one, y = (pixel[1] - mid) * one, u = (pixel[0] + 0.5F) / EarsShape.RING, v = (pixel[1] + 0.5F) / EarsShape.RING;
            for (float z = -thick; z <= thick; z += one) face(quads, at, u, v, flat, x, y, z, x + one, y, z, x + one, y + one, z, x, y + one, z);
            if ((pixel[2] & 1) != 0) face(quads, at, u, v, side, x, y, -thick, x, y + one, -thick, x, y + one, thick, x, y, thick);
            if ((pixel[2] & 2) != 0) face(quads, at, u, v, side, x + one, y, -thick, x + one, y + one, -thick, x + one, y + one, thick, x + one, y, thick);
            if ((pixel[2] & 4) != 0) face(quads, at, u, v, end, x, y, -thick, x + one, y, -thick, x + one, y, thick, x, y, thick);
            if ((pixel[2] & 8) != 0) face(quads, at, u, v, end, x, y + one, -thick, x + one, y + one, -thick, x + one, y + one, thick, x, y + one, thick);
        }
    }

    private static int grey(int shade) {
        return 0xFF000000 | shade << 16 | shade << 8 | shade;
    }

    private static void face(VertexConsumer quads, PoseStack.Pose at, float u, float v, int colour, float... corners) {
        for (int i = 0; i < 12; i += 3) corner(quads, at, corners[i], corners[i + 1], corners[i + 2], u, v, colour);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ALL.isEmpty() || IrisShadowPass.active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        boolean drawn = false;
        for (Ears one : ALL.values()) {
            if (!(mc.level.getEntity(one.who) instanceof Player player) || player.isInvisible() || player.isSpectator() || isSeenFromInside(player)) continue;
            Vec3 at = head(player, part);
            if (at.distanceToSqr(eye) > SEEN * SEEN || !event.getFrustum().isVisible(AABB.ofSize(at, 4, 2, 4))) continue;
            // The ages go up at the end of a tick: what is drawn lies between the tick before and this one.
            double age = Math.max(0, one.age + part - 1), jolt = one.jolt(part);
            float half = HALF * (float) EarsShape.size(age, one.beat(part), jolt);
            pose.pushPose();
            pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
            for (int i = 0; i < 2; i++) {
                float way = i == 0 ? 1 : -1;
                pose.pushPose();
                pose.translate(0, 0.08 * way, 0);
                pose.mulPose(Axis.YP.rotationDegrees((float) (age * 2.2 * way + 70 * i)));
                // Leaning opposite ways, they cross before and behind the head; a jolt shakes them.
                pose.mulPose(Axis.XP.rotationDegrees((float) (90 + 13 * way + 22 * jolt * Math.sin(age * 2.6 + i))));
                pose.mulPose(Axis.ZP.rotationDegrees((float) (age * 5 * way)));
                VertexConsumer quads = buffers.getBuffer(RenderType.entityCutoutNoCull(RING));
                ring(quads, pose.last(), 2 * half / EarsShape.RING, 255 - (int) (45 * (1 - Math.max(jolt, one.beat(part)))));
                pose.popPose();
            }
            pose.popPose();
            drawn = true;
        }
        if (drawn) buffers.endBatch(RenderType.entityCutoutNoCull(RING));
    }

    /** Lit as if it lay flat, however it turns: only its own pixels are bright. */
    private static void corner(VertexConsumer quads, PoseStack.Pose at, float x, float y, float z, float u, float v, int colour) {
        quads.addVertex(at, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    /** Nobody sees their own head: the edges of the picture beat green instead, under the hotbar and the hearts. */
    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        Ears own = mc.player == null ? null : ALL.get(mc.player.getId());
        if (own == null) return;
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        // Under the Hush the edges are dark, and that is what counts there.
        float green = (float) EarsShape.edges(own.age + part, own.beat(part), own.jolt(part)) * Mth.clamp(1 - TollerHush.share(), 0, 1);
        GuiGraphics graphics = event.getGuiGraphics();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        graphics.setColor(RED * green, GREEN * green, BLUE * green, 1);
        graphics.blit(EDGES, 0, 0, -90, 0, 0, graphics.guiWidth(), graphics.guiHeight(), graphics.guiWidth(), graphics.guiHeight());
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
