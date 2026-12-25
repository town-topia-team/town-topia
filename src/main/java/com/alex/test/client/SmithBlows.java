package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client: the clink and a burst of sparks on the tick the smith's hammer lands (at the furnace: the ore falling in, the
 * shovel in the coals, the tongs on the ingot), timed from this client's own clip as the
 * lumberjack's thunks are (LumberSights); the server's clock would be a few ticks early. When and where each blow lands is
 * in the clip's own file ({@link CookPropTracks.Clip#blows}, written by tools/smith). Each job starts its clip afresh
 * (a new work sequence), so the count starts with it. Off screen GeckoLib does not start the new clip: the clinks then go
 * by the tick it came in.
 */
public final class SmithBlows {

    /** The clink: ANVIL_PLACE, quiet and high. */
    private static final float VOLUME = 0.4f, PITCH = 1.35f;
    /** A blow this soft lands on the bare anvil. */
    private static final float TAP = 0.2f;
    private static final int SPARKS = 10;
    /** Not played at all from further than this: Minecraft's own reach for a sound of loudness 1 or less (as TeacherSounds). */
    private static final double REACH = 16.0;
    /** As far as Minecraft draws particles from (LevelRenderer: 32 blocks). */
    private static final double SPARK_RANGE_SQR = 32 * 32;
    private static final ResourceLocation DOT = ResourceLocation.withDefaultNamespace("glow");

    /** Per smith hammering: blows heard, and the clip start they were counted from. */
    private static final Map<NpcEntity, int[]> HEARD = new WeakHashMap<>();

    private SmithBlows() {}

    /** Every client tick of every villager (NpcEntity.tick). */
    public static void tick(NpcEntity smith) {
        VillagerAnimationState state = smith.getAnimation();
        CookPropTracks.Blow[] blows = smith.isAlive() ? blows(state) : NONE;
        if (blows.length == 0) {
            if (!HEARD.isEmpty()) HEARD.remove(smith);
            return;
        }
        int start = smith.smithClipStartTick();
        float clip = (float) ((smith.tickCount - start) * smith.workClipSpeed()) - VillagerAnimationState.WORK_BLEND_TICKS;
        if (state == VillagerAnimationState.SMITH_TEND && clip > 0) clip %= VillagerAnimationState.cycleTicks(state);   // the one that loops
        int landed = blowsBefore(blows, clip);
        int[] heard = HEARD.get(smith);
        // only the blow that has just landed: when he starts, a new clip starts or it jumps (seen again), catch up quietly
        boolean play = heard != null && heard[1] == start && landed == heard[0] + 1;
        if (heard == null) HEARD.put(smith, heard = new int[2]);
        heard[0] = landed;
        heard[1] = start;
        if (play) strike(smith, state, blows[landed - 1]);
    }

    private static final CookPropTracks.Blow[] NONE = {};

    private static CookPropTracks.Blow[] blows(VillagerAnimationState state) {
        CookPropTracks.Clip clip = state.isSmithProps() ? CookPropTracks.of(state) : null;
        return clip == null ? NONE : clip.blows();
    }

    /** Blows landed by this clip time (ticks after the blend in). */
    private static int blowsBefore(CookPropTracks.Blow[] blows, float clip) {
        int n = 0;
        for (CookPropTracks.Blow blow : blows) if (blow.time() * 20f <= clip + 0.01f) n++;
        return n;
    }

    private static void strike(NpcEntity smith, VillagerAnimationState state, CookPropTracks.Blow blow) {
        double yaw = Math.toRadians(smith.yBodyRot);
        double right = blow.x() / 16.0, ahead = -blow.z() / 16.0;
        double x = smith.getX() - Math.sin(yaw) * ahead - Math.cos(yaw) * right;
        double y = smith.getY() + blow.y() / 16.0;
        double z = smith.getZ() + Math.cos(yaw) * ahead - Math.sin(yaw) * right;
        if (state == VillagerAnimationState.SMITH_NETHERITE) {   // pressed on with both hands: no hammer
            sound(smith, x, y, z, SoundEvents.SMITHING_TABLE_USE, 0.7f, 1f);
            sparks(x, y, z, smith.getRandom(), 2.2f);
            return;
        }
        if (state == VillagerAnimationState.SMITH_BOOK) {        // the magic sealed in with his fist
            // as at the enchanter's table; the amethyst's own chime can hardly be heard (volume 0.2 in Minecraft's sounds.json)
            sound(smith, x, y, z, SoundEvents.AMETHYST_BLOCK_HIT, 1f, 1.1f);
            return;
        }
        RandomSource random = smith.getRandom();
        if (atFurnace(smith, state, blow.power(), x, y, z, (random.nextFloat() - 0.5f) * 0.1f)) return;
        boolean last = blow.power() >= 1f;   // the one that finishes the piece: deeper, louder, twice the sparks
        sound(smith, x, y, z, SoundEvents.ANVIL_PLACE,
                VOLUME * (last ? 1.4f : 0.4f + 0.6f * blow.power()),
                (last ? PITCH - 0.25f : PITCH) + (random.nextFloat() - 0.5f) * 0.1f);
        if (blow.power() <= TAP) return;     // the hammer bouncing on the bare anvil while he turns the bar: it rings, no sparks
        sparks(x, y, z, random, last ? 2.2f : blow.power());
    }

    /** His three moves at the furnace: sounds only. About as loud as his lighter clinks (measured from Minecraft's own files). */
    private static boolean atFurnace(NpcEntity smith, VillagerAnimationState state, float power, double x, double y, double z, float pitch) {
        switch (state) {
            case SMITH_STOKE ->      // a piece of ore comes down on the coals
                    sound(smith, x, y, z, SoundEvents.NETHER_ORE_PLACE, 0.7f * power, 1.2f + pitch);
            case SMITH_TEND -> {     // the shovel goes in and the fire flares up; raked back it only scrapes
                boolean in = power >= 0.5f;
                sound(smith, x, y, z, SoundEvents.SHOVEL_FLATTEN,
                        in ? 0.6f + 0.4f * power : 0.5f, (in ? 0.95f : 0.8f) + pitch);
                if (in) sound(smith, x, y, z, SoundEvents.FIRECHARGE_USE, 0.2f * power, 0.65f + pitch);
            }
            case SMITH_TAKE_OUT ->   // the tongs shut on the ingot, and let go of it on his palm
                    sound(smith, x, y, z, SoundEvents.LANTERN_PLACE, 0.7f * power, (power > 0.5f ? 1.3f : 1.6f) + pitch);
            default -> { return false; }
        }
        return true;
    }

    /**
     * One of his sounds, played only for a camera within its reach, as the Teacher's, Library's and Enchanter's: otherwise
     * every smith this client tracks (out to the entity tracking range) would take up sound channels with blows too far off to hear.
     */
    private static void sound(NpcEntity smith, double x, double y, double z, SoundEvent event, float volume, float pitch) {
        double reach = REACH * Math.max(1f, volume);
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > reach * reach) return;
        smith.level().playLocalSound(x, y, z, event, SoundSource.BLOCKS, volume, pitch, false);
    }

    /** A burst off the bar, as the sketch's: half yellow, half orange, fewer on Decreased, none on Minimal. */
    private static void sparks(double x, double y, double z, RandomSource random, float power) {
        Minecraft mc = Minecraft.getInstance();
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.MINIMAL || mc.level == null
                || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > SPARK_RANGE_SQR) return;
        if (!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)) return;
        TextureAtlasSprite dot = atlas.getSprite(DOT);
        int count = Math.round((status == ParticleStatus.DECREASED ? SPARKS / 3 : SPARKS) * power);
        for (int i = 0; i < count; i++) {
            double turn = random.nextDouble() * Math.PI * 2, out = 0.03 + random.nextDouble() * 0.05;
            mc.particleEngine.add(new Spark(mc.level, x, y, z, Math.cos(turn) * out,
                    0.02 + random.nextDouble() * 0.07, Math.sin(turn) * out, dot, i % 2 == 0));
        }
    }

    /**
     * One spark: flies off the bar, falls (and stops on the anvil top), cools from yellow or orange toward red
     * and shrinks, gone within half a second. Always drawn at full light, like the bar.
     */
    private static final class Spark extends TextureSheetParticle {
        private final float green;

        Spark(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
              TextureAtlasSprite dot, boolean yellow) {
            super(level, x, y, z);
            setSprite(dot);
            xd = dx;
            yd = dy;
            zd = dz;
            gravity = 0.6f;
            friction = 0.94f;
            lifetime = 5 + random.nextInt(5);
            quadSize = 0.06f + random.nextFloat() * 0.03f;
            green = yellow ? 0.88f : 0.63f;
            setColor(1f, green, yellow ? 0.44f : 0.13f);
        }

        @Override
        public void tick() {
            super.tick();
            gCol = green * (1f - 0.5f * age / lifetime);
        }

        @Override
        public float getQuadSize(float partialTick) {
            return quadSize * (1f - 0.6f * Math.min(1f, (age + partialTick) / lifetime));
        }

        @Override
        protected int getLightColor(float partialTick) {
            return LightTexture.FULL_BRIGHT;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
        }
    }
}
