package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import javax.annotation.Nullable;

/**
 * The grey green fog the Toller brings: over ten seconds it comes in from his side, first only where one looks towards him,
 * and it goes as slowly when he is gone. One always sees more than 40 blocks: it must not hide what a player has to fight.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerFog {

    private static final float TICKS = 200, FROM = 5;
    /** By the kind he brings this time ({@code TollerMemory}): the grey green one, a pale cold one with more wisps, a dusty brown one one sees further in. */
    private static final float[] SEEN = {52, 44, 60}, RED = {0.47F, 0.62F, 0.52F}, GREEN = {0.53F, 0.68F, 0.45F}, BLUE = {0.45F, 0.70F, 0.35F}, THICK_WISPS = {0.22F, 0.34F, 0.12F};
    private static final int WISPS = 12;

    private static float share, before;
    /** Which way he is (from the player, level, length 1), and whether he was seen this tick. */
    private static Vec3 side = new Vec3(0, 0, 1);
    private static boolean here;
    private static int kind;
    @Nullable private static ClientLevel world;

    private TollerFog() {}

    /** Every tick of one who brings it. */
    static void comesFrom(Toller toller) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        here = true;
        kind = Math.min(SEEN.length - 1, toller.fogKind());
        Vec3 to = toller.position().subtract(mc.player.position()).multiply(1, 0, 1);
        // Beside him the side turns fast: it follows slowly.
        if (to.lengthSqr() > 1) side = side.lerp(to.normalize(), 0.05).normalize();
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) {
            world = mc.level;
            share = before = 0;
            here = false;
        }
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        before = share;
        share = Mth.approach(share, here ? 1 : 0, 1 / TICKS);
        here = false;
        if (share > 0 && mc.options.particles().get() != ParticleStatus.MINIMAL) wisps(mc, mc.level);
    }

    /** How thick it is in the way one looks, 0 to 1. */
    private static float thick(Camera camera, float partialTick) {
        float now = Mth.lerp(partialTick, before, share);
        if (now <= 0) return 0;
        double turn = Math.toRadians(camera.getYRot()), towards = -Math.sin(turn) * side.x + Math.cos(turn) * side.z;
        float k = (float) Mth.clamp(now * 2 - (1 - towards) / 2, 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static boolean isOther(Camera camera) {
        return camera.getFluidInCamera() != FogType.NONE || camera.getEntity() instanceof net.minecraft.world.entity.LivingEntity one
                && (one.hasEffect(MobEffects.BLINDNESS) || one.hasEffect(MobEffects.DARKNESS));
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        float thick = share <= 0 && before <= 0 || isOther(event.getCamera()) ? 0 : thick(event.getCamera(), (float) event.getPartialTick());
        if (thick <= 0) return;
        event.setFarPlaneDistance(Mth.lerp(thick, event.getFarPlaneDistance(), Math.min(SEEN[kind], event.getFarPlaneDistance())));
        event.setNearPlaneDistance(Mth.lerp(thick, event.getNearPlaneDistance(), Math.min(FROM, event.getNearPlaneDistance())));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onColour(ViewportEvent.ComputeFogColor event) {
        float thick = share <= 0 && before <= 0 || isOther(event.getCamera()) ? 0 : thick(event.getCamera(), (float) event.getPartialTick());
        if (thick <= 0) return;
        // As light as the sky is: at night it is dark too.
        float light = Mth.clamp(0.3F * event.getRed() + 0.59F * event.getGreen() + 0.11F * event.getBlue(), 0.03F, 0.75F) * 1.35F;
        event.setRed(Mth.lerp(thick, event.getRed(), RED[kind] * light));
        event.setGreen(Mth.lerp(thick, event.getGreen(), GREEN[kind] * light));
        event.setBlue(Mth.lerp(thick, event.getBlue(), BLUE[kind] * light));
    }

    // -------------------------------------------------------------------------

    /** Low wisps drift along the ground, away from him: at first on his side only. */
    private static void wisps(Minecraft mc, ClientLevel level) {
        RandomSource random = level.random;
        if (random.nextFloat() > share * (mc.options.particles().get() == ParticleStatus.DECREASED ? 0.4F : 1)) return;
        Vec3 me = mc.gameRenderer.getMainCamera().getPosition();
        double turn = (random.nextDouble() - 0.5) * Math.PI * 2 * Math.min(1, share * 1.4), far = 4 + random.nextDouble() * 18;
        double cos = Math.cos(turn), sin = Math.sin(turn), x = me.x + (side.x * cos - side.z * sin) * far, z = me.z + (side.x * sin + side.z * cos) * far;
        var at = net.minecraft.core.BlockPos.containing(x, me.y + 1, z);
        // Down to the ground there.
        for (int i = 0; i < 6 && level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty(); i++) at = at.below();
        if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.canSeeSky(at)) return;
        if (!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas sprites)) return;
        mc.particleEngine.add(new Wisp(level, sprites, x, at.getY() + 0.35 + random.nextDouble() * 0.5, z, side.scale(-0.02 - random.nextDouble() * 0.02)));
    }

    private static final class Wisp extends TextureSheetParticle {

        private Wisp(ClientLevel level, TextureAtlas sprites, double x, double y, double z, Vec3 drift) {
            super(level, x, y, z);
            xd = drift.x;
            yd = 0;
            zd = drift.z;
            lifetime = 90 + random.nextInt(70);
            quadSize = 1.1F + random.nextFloat() * 0.9F;
            hasPhysics = false;
            friction = 1;
            // The smoke picture is grey itself: lighter than the fog behind it, or it looks like bushes.
            if (kind == 2) setColor(1, 0.9F, 0.74F);
            else setColor(0.92F, 1, kind == 1 ? 1 : 0.88F);
            alpha = 0;
            setSprite(sprites.getSprite(ResourceLocation.withDefaultNamespace("big_smoke_" + random.nextInt(WISPS))));
        }

        @Override
        public void tick() {
            super.tick();
            alpha = THICK_WISPS[kind] * share * Mth.clamp(Math.min(age, lifetime - age) / 30F, 0, 1);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
