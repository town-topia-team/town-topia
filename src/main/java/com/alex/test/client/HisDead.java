package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.village.raid.toller.HisDeadRules;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerGround;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * His Dead, in act three: for each toll of his that rang one pale villager of his old village stands round the bell and watches. Only
 * drawn, on this screen alone: all of it follows from {@link Toller#tolls} and the move he shows. The sums are in {@link HisDeadRules},
 * the people in {@link HisDeadBody}, their pictures in {@link HisDeadLook}.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class HisDead {

    /** Further off than this nothing is drawn (blocks). */
    private static final double SEEN = 72;
    /** A Toller this young (ticks) on this screen was there before the player: his dead stand there already. */
    private static final int JUST_SEEN = 10;
    /** So many ticks he stands and faces the same way before the bell is looked for: his place comes over the line in steps. */
    private static final int STILL = 5;
    /** The village's bell from him when he tolls it (blocks ahead and to his left; TollerWalk has the same). */
    private static final double BELL_AHEAD = 18.0 / 16, BELL_LEFT = 6.0 / 16;
    /** Where on the bell they look, and on him when he is on his knees (blocks up). */
    private static final double BELL_UP = 0.7, HIM_UP = 1.3;
    /** A neck turns so far; for a glance at the player nobody turns round. Degrees a tick, for a glance and else. */
    private static final float NECK = 62, GLANCE_FAR = 78, SLOW = 2.6F, QUICK = 4;
    private static final double GLANCES_AT = 24;
    /** At their thickest one still sees a little through them. */
    private static final double THICK = 0.84;
    /** In the dark they are as light as this many levels of a torch make them, no more. */
    private static final int LEAST_LIGHT = 7;

    /** Only how near they are, no colour: then the colour goes on the nearest faces alone, and no legs show through the robe. */
    private static final Function<ResourceLocation, RenderType> DEPTH = Util.memoize(skin -> RenderType.create("towntopia_his_dead_depth",
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(skin, false, false))
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setWriteMaskState(RenderStateShard.DEPTH_WRITE)
                    .createCompositeState(false)));

    private static final class Dead {
        final int who;
        /** On the ground; null: nowhere to stand (yet). */
        @Nullable Vec3 at;
        AABB box;
        /** Ticks since it began to rise (below 0: about to), and since it was taken away again (-1: not). */
        int age, taken = -1;
        boolean sought;
        /** Which way body and head are turned and how far it looks down, now and a tick ago. */
        float body, head, down, bodyWas, headWas, downWas;

        Dead(int who, int age) {
            this.who = who;
            this.age = age;
        }
    }

    /** All round one bell. */
    private static final class Ring {
        final Toller toller;
        final ClientLevel level;
        final long seed;
        final int[] people;
        final Dead[] dead = new Dead[HisDeadRules.COUNT];
        /** So many stood there before this player came. */
        final int stood;
        @Nullable Vec3 bell;
        /** Where he stood when it was found. */
        Vec3 his = Vec3.ZERO;
        double x, z;
        float yaw;
        int still, tolls;
        boolean knelt, won;
        /** Ticks since they began to bow, to sink with him, or only to fade; -1: not. One of them, once, and it goes on by itself. */
        int bows = -1, sinks = -1, fades = -1;

        Ring(Toller toller, ClientLevel level) {
            this.toller = toller;
            this.level = level;
            seed = toller.getUUID().getMostSignificantBits() ^ toller.getUUID().getLeastSignificantBits();
            people = HisDeadRules.people(seed, HisDeadBody.CHILD);
            stood = toller.tickCount <= JUST_SEEN ? toller.tolls() : 0;
        }

        boolean ends() {
            return bows >= 0 || sinks >= 0 || fades >= 0;
        }

        boolean isOver() {
            return bows > HisDeadRules.GONE || sinks > HisDeadRules.SINKS || fades > HisDeadRules.FADES;
        }
    }

    private static final List<Ring> RINGS = new ArrayList<>();
    /** Whom to draw, the furthest first. Used again every frame. */
    private static final Dead[] ORDER = new Dead[4 * HisDeadRules.COUNT];
    private static final Ring[] ORDER_OF = new Ring[ORDER.length];
    private static final double[] HOW_FAR = new double[ORDER.length];

    private HisDead() {}

    // -------------------------------------------------------------------------
    // What he does
    // -------------------------------------------------------------------------

    /** Once a tick for each Toller on this screen. */
    static void follow(Toller toller) {
        if (RINGS.isEmpty() && toller.tolls() == 0) return;
        TollerClip clip = toller.show().clip();
        double time = toller.show().clipTime(toller.tickCount);
        boolean here = clip.act() == TollerAct.THREE, under = clip == TollerClip.THIRD_SINK;
        Ring ring = null;
        for (Ring one : RINGS) if (one.toller == toller && !one.ends()) ring = one;
        if (ring == null) {
            // None for one who is on his way out or into the ground. In act two the tolls may be set already, for the next.
            if (!here || under || clip == TollerClip.THIRD_SHATTER && time >= TollerClip.BURSTS || toller.tolls() == 0 || !(toller.level() instanceof ClientLevel level)) return;
            RINGS.add(ring = new Ring(toller, level));
        }
        ring.tolls = toller.tolls();
        ring.knelt = clip.isKnelt();
        if (clip == TollerClip.THIRD_WON && time >= clip.wonRings()) ring.won = true;
        if (!here) ring.fades = 0;
        else if (under) {
            // Called off, or on to another bell: there they rise again.
            if (!ring.won) ring.fades = 0;
            else if (time >= HisDeadRules.SINKS_FROM) ring.sinks = 0;
        } else if (clip == TollerClip.THIRD_SHATTER && time >= TollerClip.BURSTS) ring.bows = 0;
        else if (ring.bell == null) findBell(ring);
        // Carried off without having sunk before this screen: the ring there is not his any more.
        else if (toller.position().distanceToSqr(ring.his) > 9) ring.fades = 0;
    }

    /** The bell he stands at, once he stands still. Later he may turn as he likes. */
    private static void findBell(Ring ring) {
        Toller toller = ring.toller;
        boolean same = Math.abs(toller.getX() - ring.x) + Math.abs(toller.getZ() - ring.z) < 0.01 && Math.abs(HisDeadRules.between(ring.yaw, toller.getYRot())) < 0.5F;
        ring.still = same ? ring.still + 1 : 0;
        ring.x = toller.getX();
        ring.z = toller.getZ();
        ring.yaw = toller.getYRot();
        if (ring.still < STILL) return;
        Vec3 found = null;
        // The one he faces before any other.
        int faces = Math.round(ring.yaw / 90);
        for (int turn = 0; turn < 4 && found == null; turn++) found = realBell(ring.level, before(toller, (faces + turn) * 90));
        // No bell beside him: the place before him, as soon as he does what he does facing it.
        if (found == null && facesBell(toller.show().clip())) found = before(toller, toller.getYRot());
        if (found == null) return;
        ring.bell = found;
        ring.his = toller.position();
    }

    private static boolean facesBell(TollerClip clip) {
        return clip.isToll() || clip.isKnelt() || clip == TollerClip.THIRD_RISE || clip == TollerClip.THIRD_IDLE || clip == TollerClip.THIRD_WON;
    }

    private static Vec3 before(Toller toller, float yaw) {
        Vec3 way = Vec3.directionFromRotation(0, yaw);
        return toller.position().add(way.x * BELL_AHEAD + way.z * BELL_LEFT, 0, way.z * BELL_AHEAD - way.x * BELL_LEFT);
    }

    @Nullable
    private static Vec3 realBell(ClientLevel level, Vec3 at) {
        for (int up = 0; up <= 6; up++) {
            BlockPos there = BlockPos.containing(at.x, at.y + 0.01 + (up % 2 == 0 ? -up / 2 : (up + 1) / 2), at.z);
            if (level.getBlockState(there).getBlock() instanceof BellBlock) return Vec3.atBottomCenterOf(there);
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Every tick
    // -------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (RINGS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        for (int i = RINGS.size() - 1; i >= 0; i--) {
            Ring ring = RINGS.get(i);
            if (ring.level != mc.level || ring.isOver()) RINGS.remove(i);
            else tick(ring, mc);
        }
    }

    private static void tick(Ring ring, Minecraft mc) {
        if (!ring.ends() && ring.toller.isRemoved()) ring.fades = 0;
        if (ring.bows >= 0) ring.bows++;
        if (ring.sinks >= 0) ring.sinks++;
        if (ring.fades >= 0) ring.fades++;
        if (ring.bell == null) return;
        if (!ring.ends()) comeAndGo(ring);
        long now = ring.level.getGameTime();
        int glances = ring.knelt || ring.won || ring.ends() ? -1 : HisDeadRules.glances(ring.seed, now, ring.tolls);
        boolean made = false;
        for (int i = 0; i < ring.dead.length; i++) {
            Dead one = ring.dead[i];
            if (one == null) continue;
            // One picture a tick: it means reading three files.
            if (!made && HisDeadLook.picture(one.who) == null) {
                HisDeadLook.make(one.who);
                made = true;
            }
            if (one.taken >= 0) one.taken++;
            if (one.age < 0) {
                one.age++;
                continue;
            }
            if (one.at == null && !ring.ends() && (!one.sought || now % 20 == 0)) {
                one.sought = true;
                boolean rises = one.age < HisDeadRules.RISES;
                place(ring, i, one);
                if (one.at != null && rises) {
                    ring.level.playLocalSound(one.at.x, one.at.y + 0.5, one.at.z, ModSounds.TOLLER_BREATH.get(), SoundSource.HOSTILE, 0.5F, 0.52F + ring.level.random.nextFloat() * 0.06F, false);
                }
            }
            if (one.at == null) {
                // It rises when there is room for it, not half up already.
                if (one.age == 0) one.age = 1;
                continue;
            }
            one.age++;
            looks(ring, one, i == glances ? mc.player : null);
        }
    }

    /** As many as tolls that rang. */
    private static void comeAndGo(Ring ring) {
        int late = HisDeadRules.LATE;
        for (int i = 0; i < ring.dead.length; i++) {
            Dead one = ring.dead[i];
            if (i < ring.tolls) {
                if (one != null && one.taken < 0) continue;
                ring.dead[i] = new Dead(ring.people[i], i < ring.stood ? 2 * HisDeadRules.RISES : -late);
                late += HisDeadRules.APART;
            } else if (one != null) {
                if (one.taken < 0) one.taken = 0;
                else if (one.taken > HisDeadRules.FADES) ring.dead[i] = null;
            }
        }
    }

    /** Its own place, or one beside it. First on ground as high as the bell's, then up to three blocks off. */
    private static void place(Ring ring, int i, Dead one) {
        HisDeadBody.Person is = HisDeadBody.PEOPLE[one.who];
        TollerGround ground = new TollerGround(ring.level);
        Vec3 bell = ring.bell;
        double from = ring.his.y, high = is.size() * 1.95;
        for (int reach = 1; reach <= 3; reach += 2) for (int tried = 0; tried < HisDeadRules.tries(); tried++) {
            double turn = Math.toRadians(HisDeadRules.angle(ring.seed, i, tried)), far = HisDeadRules.radius(ring.seed, i, tried);
            double x = bell.x + Math.cos(turn) * far, z = bell.z + Math.sin(turn) * far, y = ground.floor(x, z, from, reach);
            if (Double.isNaN(y) || !ring.level.noBlockCollision(null, new AABB(x - 0.28, y + 0.05, z - 0.28, x + 0.28, y + high, z + 0.28))) continue;
            one.at = new Vec3(x, y, z);
            one.box = new AABB(x - 0.9, y - 0.1, z - 0.9, x + 0.9, y + 3.2, z + 0.9);
            one.body = one.bodyWas = one.head = one.headWas = towards(one.at, bell) + is.turn();
            return;
        }
    }

    private static float towards(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90;
    }

    /** At the bell; at him once he kneels; at the nearest player when he has won. Now and then one of them at whoever sits here. */
    private static void looks(Ring ring, Dead one, @Nullable Player glances) {
        one.bodyWas = one.body;
        one.headWas = one.head;
        one.downWas = one.down;
        // The bow is to the bell, all at once: nobody looks round any more.
        Vec3 bell = ring.bell.add(0, BELL_UP, 0), at = bell;
        float stands = towards(one.at, bell) + HisDeadBody.PEOPLE[one.who].turn();
        boolean turns = false;
        if (ring.won) {
            Player near = ring.level.getNearestPlayer(one.at.x, one.at.y, one.at.z, 64, false);
            if (near != null) at = near.getEyePosition();
            turns = true;
        } else if (ring.knelt && ring.bows < 0) {
            at = ring.toller.position().add(0, HIM_UP, 0);
            turns = true;
        } else if (glances != null && glances.getEyePosition().distanceToSqr(one.at) < GLANCES_AT * GLANCES_AT
                && Math.abs(HisDeadRules.between(stands, towards(one.at, glances.getEyePosition()))) < GLANCE_FAR) at = glances.getEyePosition();
        float wants = towards(one.at, at), more = HisDeadRules.over(HisDeadRules.between(stands, wants), NECK);
        one.body = HisDeadRules.turn(one.body, turns ? stands + more : stands, SLOW);
        one.head = HisDeadRules.turn(one.head, wants, at == bell ? SLOW : QUICK);
        double eyes = one.at.y + 1.55 * HisDeadBody.PEOPLE[one.who].size(), flat = Math.sqrt(Mth.square(at.x - one.at.x) + Mth.square(at.z - one.at.z));
        float down = Mth.clamp((float) (Mth.atan2(eyes - at.y, flat) * Mth.RAD_TO_DEG), -40, 40);
        one.down = HisDeadRules.turn(one.down, down, SLOW);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RINGS.clear();
        HisDeadLook.free();
    }

    /** How many stand there or are rising. For the test games. */
    public static int count() {
        int count = 0;
        for (Ring ring : RINGS) if (!ring.ends()) for (Dead one : ring.dead) if (one != null && one.at != null && one.taken < 0) count++;
        return count;
    }

    // -------------------------------------------------------------------------
    // Drawing
    // -------------------------------------------------------------------------

    /** After the bells and chests: those are to be seen through them. */
    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || RINGS.isEmpty()) return;
        Vec3 eye = event.getCamera().getPosition();
        int count = 0;
        for (int r = 0; r < RINGS.size(); r++) {
            Ring ring = RINGS.get(r);
            if (ring.level != Minecraft.getInstance().level || ring.isOver()) continue;
            for (Dead one : ring.dead) {
                if (one == null || one.at == null || one.age <= 0 || count == ORDER.length || HisDeadLook.picture(one.who) == null) continue;
                double far = one.at.distanceToSqr(eye);
                if (far > SEEN * SEEN || !event.getFrustum().isVisible(one.box)) continue;
                int at = count++;
                for (; at > 0 && HOW_FAR[at - 1] < far; at--) {
                    ORDER[at] = ORDER[at - 1];
                    ORDER_OF[at] = ORDER_OF[at - 1];
                    HOW_FAR[at] = HOW_FAR[at - 1];
                }
                ORDER[at] = one;
                ORDER_OF[at] = ring;
                HOW_FAR[at] = far;
            }
        }
        if (count == 0) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        // What is behind them has to be there before them.
        buffers.endBatch();
        // The ages go up at the end of a tick: what is drawn lies between the tick before and this one.
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (int i = 0; i < count; i++) {
            draw(ORDER_OF[i], ORDER[i], part, event.getPoseStack(), buffers, eye);
            ORDER[i] = null;
            ORDER_OF[i] = null;
        }
    }

    /** In a film shot nobody stands before the camera: how much is left of one who does (0 to 1). */
    private static double clears(Ring ring, Dead one, Vec3 eye) {
        Vec3 to = ring.his.add(0, HIM_UP, 0).subtract(eye), its = one.at.add(0, HIM_UP, 0).subtract(eye);
        double along = Mth.clamp(its.dot(to) / Math.max(0.01, to.lengthSqr()), 0, 0.8);
        return Mth.clamp((its.subtract(to.scale(along)).length() - 0.7) / 0.8, 0, 1);
    }

    private static void draw(Ring ring, Dead one, float part, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 eye) {
        double age = one.age + part - 1, up = -HisDeadRules.under(age), thick = THICK * HisDeadRules.comes(age);
        float bow = 0;
        if (one.taken >= 0) thick *= HisDeadRules.fades(Math.max(0, one.taken + part - 1));
        if (ring.bows >= 0) {
            double since = Math.max(0, ring.bows + part - 1);
            bow = (float) HisDeadRules.bow(since);
            up += HisDeadRules.lift(since);
            thick *= HisDeadRules.stays(since);
        } else if (ring.sinks >= 0) up -= HisDeadRules.sunk(Math.max(0, ring.sinks + part - 1));
        else if (ring.fades >= 0) thick *= HisDeadRules.fades(Math.max(0, ring.fades + part - 1));
        if (CameraShot.isOn()) thick *= clears(ring, one, eye);
        int alpha = (int) (255 * thick);
        if (alpha < 3) return;
        double time = Math.floorMod(ring.level.getGameTime(), 1_000_000L) + part;
        float body = Mth.lerp(part, one.bodyWas, one.body), head = HisDeadRules.between(body, Mth.lerp(part, one.headWas, one.head));
        HisDeadBody model = HisDeadLook.body();
        model.pose(one.who, time, Mth.clamp(head, -GLANCE_FAR, GLANCE_FAR), Mth.lerp(part, one.downWas, one.down), (float) HisDeadRules.hangs(age), bow);
        int there = LevelRenderer.getLightColor(ring.level, BlockPos.containing(one.at.x, one.at.y + 1, one.at.z));
        int light = LightTexture.pack(Math.max(LEAST_LIGHT, LightTexture.block(there)), LightTexture.sky(there));
        ResourceLocation skin = HisDeadLook.picture(one.who);
        pose.pushPose();
        pose.translate(one.at.x - eye.x, one.at.y + up - eye.y, one.at.z - eye.z);
        HisDeadBody.place(pose, one.who, time, body);
        RenderType depth = DEPTH.apply(skin), colour = RenderType.entityTranslucent(skin);
        model.draw(pose, buffers.getBuffer(depth), light, -1);
        buffers.endBatch(depth);
        model.draw(pose, buffers.getBuffer(colour), light, alpha << 24 | 0xFFFFFF);
        buffers.endBatch(colour);
        pose.popPose();
    }
}
