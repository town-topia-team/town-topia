package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.MerchantPetSettings;
import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.alex.test.util.Legacy;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ParrotRenderer;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EntityTypes;

/**
 * The Night Peddler's crow (docs/features/visitors/2026-12-21-night-peddler-wares-crow-letter.md): Minecraft's parrot in our
 * black skin, drawn from a client-only bird that is never in the world (like {@link MerchantPets}): nothing to feed, lose or
 * hit. It rides his left shoulder, flies down to the blanket's corner by the lantern once he sits, looks about, pecks and
 * hops there, caws when the server says a guard is near ({@link NightPeddlerEntity#cawedAgo}), and is back on his shoulder
 * before he runs. {@code /merchantpets off} hides it too.
 *
 * <p>A render layer, so it can read the shoulder from his posed body: its per-bone draw ({@link #addPerBoneRender}) runs
 * in the frame of his {@code hips} bone (he leans, bobs and crouches with it). The bird itself is placed in the frame of
 * his feet, which his renderer hands over before his body is posed ({@link #noteFeet}; 1.21.1 had that frame in the
 * layer's own draw after his body, which GeckoLib 5 does not hand a layer).
 */
public final class PeddlerCrow extends GeoRenderLayer<NightPeddlerEntity, Void, LivingEntityRenderState> {

    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(DynamicVillages.MODID,
            "textures/entity/peddler_crow.png");

    /** Smaller than a parrot: about 9 px tall beside his 5 px lantern. */
    private static final float SIZE = 0.85F;
    /** The top of his cape on his left shoulder, and its place on the cloth (his model's px, x turned round as GeckoLib draws it). */
    private static final Vector3f SHOULDER = new Vector3f(-6.6F / 16, 24.7F / 16, 0.4F / 16);
    private static final Vector3f PERCH = new Vector3f(-8.4F / 16, 0.5F / 16, -21.5F / 16);
    /** Which way it faces, from his own facing (degrees, plus is toward his right hand): on his shoulder, on the cloth. */
    private static final float RIDING = -10F, PERCHED = 35F;

    /** Client ticks without a drawing after which it is placed afresh (off screen, pets switched off). */
    private static final int SKIPPED_TICKS = 3;
    /** Ticks its flights take: down to the cloth, and back up (he stands for 20 before he runs). */
    private static final int DOWN_TICKS = 14, UP_TICKS = 10;
    private static final int PECK_TICKS = 8, HOP_TICKS = 5;
    /** A player this near is worth watching (blocks). */
    private static final double WATCHES = 7;

    private enum Place { SHOULDER, DOWN, CLOTH, UP }
    private enum Act { NONE, PECK, HOP }

    private final Bird.Renderer drawer;
    /** Emptied by {@link KeptAnimals} when the world goes: each bird points at the world it was made in. */
    private static final Map<NightPeddlerEntity, Bird> BIRDS = new WeakHashMap<>();
    private boolean failed;
    /** The frame of his feet for the draw going on, still in the camera's frame; null once its bird is drawn. */
    private PoseStack.@Nullable Pose feet;

    public PeddlerCrow(GeoRenderer<NightPeddlerEntity, Void, LivingEntityRenderState> renderer, EntityRendererProvider.Context context) {
        super(renderer);
        drawer = new Bird.Renderer(context);
    }

    /** Lets every kept bird go; each peddler still drawn gets a new one. */
    static void forget() { BIRDS.clear(); }

    /** From his renderer, at the start of each draw of him: the frame of his feet, as the game hands it over. */
    void noteFeet(PoseStack pose) {
        feet = pose.last().copy();
    }

    // PORT-CHECK: no precedent for this pair of frames. The hips' frame here and the frame his renderer's submit gets
    // are taken to be in one space (the camera's), so that one leads back into the other. Check in game that the crow
    // sits on his shoulder while he walks, turns and sits down, and flies between shoulder and cloth without a jump.
    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (failed || !renderPassInfo.willRender() || !MerchantPetSettings.enabled) return;
        NightPeddlerEntity p = NightPeddlerRenderer.peddler(renderPassInfo);
        GeoBone hips = GeoCompat.bone(renderPassInfo.model(), "hips");
        if (p == null || hips == null || p.isInvisible() || !p.isAlive()) return;
        consumer.accept(hips, (pass, bone, renderTasks) -> {
            PoseStack.Pose frame = this.feet;
            this.feet = null;                                    // one bird for each draw of him
            if (frame == null) return;
            PoseStack pose = pass.poseStack();
            pose.pushPose();
            bone.translateAwayFromPivotPoint(pose);              // from the pivot, where GeckoLib 5 hands the frame, to the model's origin
            Vector3f shoulderDrawn = pose.last().pose().transformPosition(SHOULDER, new Vector3f());
            pose.popPose();
            try {
                Bird bird = BIRDS.get(p);
                if (bird == null || bird.body.level() != p.level()) {
                    bird = Bird.create(p);
                    if (bird == null) return;
                    BIRDS.put(p, bird);
                }
                new Matrix4f(frame.pose()).invert().transformPosition(shoulderDrawn, bird.shoulder);
                bird.catchUp(p);
                PoseStack own = new PoseStack();                 // its own stack: a failure halfway leaves his untouched
                own.last().set(frame);
                bird.draw(drawer, p, pass.renderState().partialTick, own, renderTasks, pass.cameraState(), pass.packedLight());
            } catch (RuntimeException e) {
                failed = true;                                   // never take the game down for a bird
                DynamicVillages.LOGGER.warn("[PeddlerCrow] drawing the crow failed; it is off until restart", e);
            }
        });
    }

    /** One peddler's crow. Places are offsets from his feet in blocks; turns are measured from his own facing. */
    private static final class Bird {

        /** Minecraft's parrot in the crow's skin. */
        static final class Renderer extends ParrotRenderer {
            Renderer(EntityRendererProvider.Context context) { super(context); }
            @Override public Identifier getTextureLocation(ParrotRenderState state) { return SKIN; }
        }

        final Parrot body;
        final RandomSource random = RandomSource.create();
        /** His shoulder this frame, and where a flight set off from. */
        final Vector3f shoulder = new Vector3f(), from = new Vector3f();

        int lastTick = Integer.MIN_VALUE;
        Place place = Place.SHOULDER;
        /** Ticks in this place. */
        int placeTicks;
        /** Which way its body and head face, now, a tick ago and wanted; {@code nod} is the head up (minus) or down. */
        float turn = RIDING, turnO = RIDING, wantTurn = RIDING;
        float headTurn, headTurnO, wantHead, nod, nodO, wantNod;

        Act act = Act.NONE;
        /** Ticks into this act, pecks left, ticks until the next act. */
        int actTicks, pecksLeft, wait;
        /** Its little steps about its perch (blocks, in his model's frame): the last hop's end and start. */
        float stepX, stepZ, stepFromX, stepFromZ;

        private Bird(Parrot body) { this.body = body; }

        static Bird create(NightPeddlerEntity p) {
            Parrot parrot = Legacy.create(EntityTypes.PARROT, p.level());
            if (parrot == null) return null;
            parrot.setSilent(true);
            parrot.noPhysics = true;
            return new Bird(parrot);
        }

        /** Lives the ticks that passed since the last frame; after a gap it is simply where it belongs. */
        void catchUp(NightPeddlerEntity p) {
            int passed = p.tickCount - lastTick;
            if (passed == 0) return;
            if (lastTick == Integer.MIN_VALUE || passed < 0 || passed > SKIPPED_TICKS) {
                settle(p);
                passed = 1;
            }
            lastTick = p.tickCount;
            for (int i = 0; i < passed; i++) tick(p);
        }

        private void settle(NightPeddlerEntity p) {
            go(p.open() && p.isSeated() ? Place.CLOTH : Place.SHOULDER);
            turn = turnO = wantTurn = place == Place.CLOTH ? PERCHED : RIDING;
            headTurn = headTurnO = wantHead = nod = nodO = wantNod = 0;
            stepX = stepZ = 0;
            body.flap = body.oFlap = body.flapSpeed = body.oFlapSpeed = 0;
        }

        private void go(Place next) {
            place = next;
            placeTicks = 0;
            act = Act.NONE;
            wait = 20 + random.nextInt(30);
            if (next == Place.DOWN || next == Place.UP) look(0, 0);
        }

        private void tick(NightPeddlerEntity p) {
            turnO = turn;
            headTurnO = headTurn;
            nodO = nod;
            body.tickCount++;
            placeTicks++;
            boolean sitting = p.state() == NightPeddlerEntity.State.SITTING;
            float beat = 0;                                      // how hard its wings go: 0 folded, 1 flying
            switch (place) {
                case SHOULDER -> {
                    wantTurn = RIDING;
                    if (p.state() == NightPeddlerEntity.State.LEAVING) {
                        beat = 0.35F;                            // half out, for balance (more would go through his hood)
                        look(0, 0);
                    } else if (placeTicks % 27 == 0) lookAbout(45);
                    if (sitting && p.isSeated()) {
                        from.set(shoulder);
                        stepX = stepZ = 0;
                        go(Place.DOWN);
                    }
                }
                case DOWN -> {
                    beat = 1;
                    wantTurn = PERCHED;
                    if (!sitting) {                              // chased off already: back up from where it is
                        flight(p, 0, from);
                        go(Place.UP);
                    } else if (placeTicks >= DOWN_TICKS) go(Place.CLOTH);
                }
                case CLOTH -> {
                    if (!sitting) {
                        onCloth(p, 0, from);
                        go(Place.UP);
                    } else if (cawing(p, 0)) {
                        beat = 0.5F;
                        act = Act.NONE;
                        wait = 20;
                        look(0, 0);
                    } else {
                        potter(p);
                        if (act == Act.HOP) beat = 0.4F;
                    }
                }
                case UP -> {
                    beat = 1;
                    wantTurn = placeTicks < 6 ? 175 : RIDING;    // toward him, then round on his shoulder
                    if (placeTicks >= UP_TICKS) go(Place.SHOULDER);
                }
            }
            turn = Mth.wrapDegrees(turn + Mth.clamp(Mth.wrapDegrees(wantTurn - turn), -28, 28));
            headTurn += Mth.clamp(wantHead - headTurn, -30, 30);  // quick, bird-like jerks
            nod += Mth.clamp(wantNod - nod, -20, 20);
            body.oFlapSpeed = body.flapSpeed;
            body.flapSpeed += Mth.clamp(beat - body.flapSpeed, -0.2F, 0.4F);
            body.oFlap = body.flap;
            if (body.flapSpeed > 0) body.flap += 1.3F;            // slower and heavier than a parrot's 2
        }

        /** Its doings on the cloth: a look round, a few pecks at the goods, a hop to face another way. */
        private void potter(NightPeddlerEntity p) {
            if (act == Act.HOP) {
                if (++actTicks >= HOP_TICKS) act = Act.NONE;
                return;
            }
            if (act == Act.PECK) {
                if (++actTicks < PECK_TICKS) return;
                actTicks = 0;
                if (--pecksLeft <= 0) act = Act.NONE;
                return;
            }
            Float watched = watch(p);
            if (watched != null && Math.abs(watched) <= 70) look(watched, -12);
            if (--wait > 0) {
                if (watched == null && wait % 22 == 0) lookAbout(60);
                return;
            }
            wait = 30 + random.nextInt(60);
            int pick = random.nextInt(10);
            if (watched != null && Math.abs(watched) > 70) hop(turn + Mth.clamp(watched, -90, 90));     // round to see them
            else if (pick < 5) {
                act = Act.PECK;
                actTicks = 0;
                pecksLeft = 2 + random.nextInt(2);
                look(0, 0);
            } else if (pick < 8) hop(PERCHED - 45 + random.nextInt(90));
            else lookAbout(60);
        }

        private void hop(float facing) {
            act = Act.HOP;
            actTicks = 0;
            wantTurn = facing;
            look(0, 0);
            stepFromX = stepX;
            stepFromZ = stepZ;
            stepX = (random.nextFloat() - 0.5F) * 2.4F / 16;
            stepZ = (random.nextFloat() - 0.5F) * 2.4F / 16;
        }

        private void look(float aside, float down) {
            wantHead = aside;
            wantNod = down;
        }

        /** A new way to look, up to {@code reach} degrees aside. */
        private void lookAbout(int reach) { look(random.nextInt(reach * 2 + 1) - reach, random.nextInt(26) - 10); }

        /** How far aside of its own facing the nearest player is (degrees), or null: nobody near. */
        private Float watch(NightPeddlerEntity p) {
            Player near = p.level().getNearestPlayer(p, WATCHES);
            if (near == null || near.isInvisible()) return null;
            Vector3f at = onCloth(p, 0, new Vector3f());
            double dx = near.getX() - p.getX() - at.x, dz = near.getZ() - p.getZ() - at.z;
            float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
            return Mth.wrapDegrees(yaw - p.yBodyRot - turn);
        }

        private boolean cawing(NightPeddlerEntity p, float pt) {
            return place == Place.CLOTH && p.cawedAgo() + pt < NightPeddlerEntity.CAW_TICKS;
        }

        /** Its place on the cloth, little steps and a hop included. */
        private Vector3f onCloth(NightPeddlerEntity p, float pt, Vector3f out) {
            float x = stepX, up = 0, z = stepZ;
            if (act == Act.HOP) {
                float k = Mth.clamp((actTicks + pt) / HOP_TICKS, 0, 1);
                x = Mth.lerp(k, stepFromX, stepX);
                z = Mth.lerp(k, stepFromZ, stepZ);
                up = Mth.sin(k * Mth.PI) * 2.2F / 16;
            }
            return out.set(PERCH).add(x, up, z).rotateY((180F - p.yBodyRot) * Mth.DEG_TO_RAD);
        }

        /** Its place in a flight: eased from where it set off to where it is going, over a low arc. */
        private Vector3f flight(NightPeddlerEntity p, float pt, Vector3f out) {
            boolean down = place == Place.DOWN;
            float k = Mth.clamp((placeTicks + pt) / (down ? DOWN_TICKS : UP_TICKS), 0, 1);
            Vector3f to = down ? onCloth(p, pt, new Vector3f()) : new Vector3f(shoulder);
            new Vector3f(from).lerp(to, k * k * (3 - 2 * k), out);
            return out.add(0, Mth.sin(k * Mth.PI) * 4F / 16, 0);
        }

        void draw(Renderer drawer, NightPeddlerEntity p, float pt, PoseStack pose, SubmitNodeCollector renderTasks, CameraRenderState camera,
                  int light) {
            Vector3f at = switch (place) {
                case SHOULDER -> shoulder;
                case CLOTH -> onCloth(p, pt, new Vector3f());
                case DOWN, UP -> flight(p, pt, new Vector3f());
            };
            float yaw = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) + Mth.rotLerp(pt, turnO, turn);
            float peck = act == Act.PECK ? Mth.sin(Mth.PI * Mth.clamp((actTicks + pt) / PECK_TICKS, 0, 1)) : 0;
            // each caw: it bows forward with its bill up, then draws back
            float caw = cawing(p, pt) ? Math.max(0, Mth.sin(Mth.PI * 1.5F * ((p.cawedAgo() + pt) % NightPeddlerEntity.CAW_BEAT)
                    / NightPeddlerEntity.CAW_BEAT)) : 0;
            float bow = 22 * peck + 16 * caw;
            float head = Mth.lerp(pt, nodO, nod) + 55 * peck - 30 * caw;

            body.setInSittingPose(place == Place.SHOULDER && body.flapSpeed < 0.05F);
            body.setOnGround(place == Place.SHOULDER || place == Place.CLOTH);
            body.setPos(p.getX() + at.x, p.getY() + at.y, p.getZ() + at.z);
            body.setYRot(yaw);
            body.yRotO = body.yBodyRot = body.yBodyRotO = yaw;
            body.yHeadRot = body.yHeadRotO = yaw + Mth.lerp(pt, headTurnO, headTurn);
            body.setXRot(head);
            body.xRotO = head;

            pose.translate(at.x, at.y, at.z);
            pose.rotate(Axis.YP.rotationDegrees(180 - yaw));     // bowing turns it about its own feet
            pose.rotate(Axis.XP.rotationDegrees(-bow));
            pose.rotate(Axis.YP.rotationDegrees(yaw - 180));
            pose.scale(SIZE, SIZE, SIZE);
            // PORT-CHECK: a vanilla renderer with another skin, drawn by hand, has no precedent in the port: the state is
            // made as the game makes it for any mob, then handed to the renderer itself (the game's own way round would
            // pick the parrot's renderer and skin). Check in game that the crow shows, black, at its size and as lit as he is.
            ParrotRenderState state = drawer.createRenderState(body, pt);
            state.lightCoords = light;                           // his light, as 1.21.1 drew it
            drawer.submit(state, pose, renderTasks, camera);
        }
    }
}
