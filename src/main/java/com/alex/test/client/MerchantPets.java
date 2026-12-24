package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantPetSettings;
import com.alex.test.entity.merchant.StallDisplayEntity;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.mixin.CatLieAccessor;
import com.alex.test.mixin.FoxSleepInvoker;
import com.alex.test.util.Legacy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.feline.CatVariants;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.EntityTypes;

/**
 * The merchants' pets (docs/features/visitors/2026-12-19-merchant-coin-flip-pets.plan.md B): the Mini's tabby cat, the
 * Mid's parrot, the Large's fox. Drawn with Minecraft's own models from a client-only animal that is never added to
 * the world nor ticked by it: nothing to feed, lose, push or leave behind; it comes and goes with him. Its place and
 * pose are worked out here once a client tick; {@code /merchantpets on|off} (a client command) hides them.
 * 26.3: Minecraft makes a picture of the animal as it is now (its render state) and hands that on to be drawn.
 *
 * <p>At his stall its spot is taken from his stall (his goods' display: where it stands and its facing), never from
 * his own facing, so it stays put while he turns to the door and back. In a guest bed it lies on the floor beside it.
 */
public final class MerchantPets {

    private MerchantPets() {}

    /** A player this near the stall wakes the cat to look up (blocks). */
    static final double NOTICE = 3.5;
    /** Client ticks without a drawing after which the pet is placed afresh (off screen, switched off). */
    private static final int SKIPPED_TICKS = 3;
    /** Client ticks the parrot keeps off his barrel after somebody was in it, so it does not flutter between two moves. */
    private static final int BARREL_REST = 20;
    /** His evening clips in which he sits or lies: only these put his pet down for the night (not his hand-warming). */
    private static final Set<String> RESTING = Set.of("night_lie", "night_sit_down", "night_sleep_sit");
    /** Frame tiles (right, forward) the fox may sleep on at his stall, first free one: beside him, behind him, further out. */
    private static final int[][] FOX_TILES = {{-1, 0}, {1, 0}, {0, -1}, {-2, 0}, {2, 0}};

    private enum Mode { FOLLOW, STALL, NIGHT }

    /** Emptied by {@link KeptAnimals} when the world goes: each pet points at the world it was made in. */
    private static final Map<VisitorEntity, Pet> PETS = new WeakHashMap<>();
    private static boolean failed;

    /** Lets every kept pet go; each merchant still drawn gets a new one. */
    static void forget() { PETS.clear(); }

    /**
     * From {@link VisitorMerchantRenderer#postRenderPass}, after him: his pet, where it is. {@code light},
     * {@code outline}: the merchant's own, as his pet was drawn into his buffers on 1.21.1 (lit as he is, and inside
     * his outline while he glows).
     */
    public static void render(VisitorEntity m, float pt, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera,
                              int light, int outline) {
        if (!MerchantPetSettings.enabled || failed || m.isInvisible() || !m.hasMerchantKind() || !m.isAlive()) return;
        Pet pet = PETS.computeIfAbsent(m, Pet::create);
        if (pet == null) return;
        try {
            if (m.tickCount != pet.lastTick) {
                // not drawn for a while (off screen, pets switched off): placed afresh, no slide or flap from back then
                if (pet.lastTick != Integer.MIN_VALUE && (m.tickCount - pet.lastTick > SKIPPED_TICKS || m.tickCount < pet.lastTick))
                    pet.reset();
                pet.lastTick = m.tickCount;
                pet.tick(m);
            }
            double ox = Mth.lerp(pt, pet.oox, pet.ox), oy = Mth.lerp(pt, pet.ooy, pet.oy), oz = Mth.lerp(pt, pet.ooz, pet.oz);
            Vec3 at = m.getPosition(pt);
            LivingEntity b = pet.body;
            b.setPos(at.x + ox, at.y + oy, at.z + oz);
            b.xo = b.xOld = b.getX();
            b.yo = b.yOld = b.getY();
            b.zo = b.zOld = b.getZ();
            float yaw = Mth.rotLerp(pt, pet.oyaw, pet.yaw);
            b.setYRot(yaw);
            b.yRotO = yaw;
            b.yBodyRot = b.yBodyRotO = yaw;
            b.yHeadRot = b.yHeadRotO = Mth.rotLerp(pt, pet.oheadYaw, pet.headYaw);
            // Minecraft's own drawing of the animal (1.21.1: the dispatcher's render): its shadow is part of the state
            // PORT-CHECK: no animal that is not in the world was drawn on 26.3 before; check that cat, parrot and fox
            // show with their shadow, lit as the merchant is, and move as on 1.21.1.
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderState state = dispatcher.extractEntity(b, pt);
            state.lightCoords = light;
            state.outlineColor = outline;
            dispatcher.submit(state, camera, ox, oy, oz, pose, out);
        } catch (RuntimeException e) {
            failed = true;                                       // never take the game down for a pet
            DynamicVillages.LOGGER.warn("[MerchantPets] drawing a pet failed; pets are off until restart", e);
        }
    }

    /** One merchant's pet. */
    private static final class Pet {
        final LivingEntity body;
        final MerchantKind kind;
        int lastTick = Integer.MIN_VALUE;
        /** Offset from his feet now and last tick, and its yaw. */
        double ox, oy, oz, oox, ooy, ooz;
        float yaw, oyaw, headYaw, oheadYaw;
        /** Parrot wing beat (Minecraft's own private one, copied). */
        float flapping = 1f;
        int flapTicks;
        String lastWares;
        /** The barrel top the parrot sits on at his stall (world), looked for now and then; null: none. */
        Vec3 barrelTop;
        int barrelCheck;
        /** Ticks until the parrot trusts the barrel again. */
        int barrelRest;
        boolean placed;
        /** His goods' display (his stall's place and facing), looked for now and then; null: none (yet). */
        StallDisplayEntity display;
        int displayCheck;
        /** His stall's place and facing as he stood when the pet first settled there, for a stall with no display. */
        Vec3 frozenAt;
        float frozenYaw;
        /** The fox's tile at his stall (frame right, forward), picked once a second; null: not picked yet. */
        int[] foxTile;
        /** Where the pet lies by his guest bed (world) and which way, for the bed at {@link #bedAt}. */
        BlockPos bedAt;
        Vec3 bedSpot;
        float bedYaw;

        private Pet(LivingEntity body, MerchantKind kind) {
            this.body = body;
            this.kind = kind;
        }

        static Pet create(VisitorEntity m) {
            var level = m.level();
            MerchantKind kind = m.kind();
            LivingEntity body = switch (kind) {
                case MINI -> {
                    Cat cat = Legacy.create(EntityTypes.CAT, level);
                    // 26.3: an animal's look is set through its component (its own setter is private now)
                    if (cat != null) level.registryAccess().lookupOrThrow(Registries.CAT_VARIANT)
                            .get(CatVariants.TABBY).ifPresent(tabby -> cat.setComponent(DataComponents.CAT_VARIANT, tabby));
                    yield cat;
                }
                case MID -> {
                    Parrot p = Legacy.create(EntityTypes.PARROT, level);
                    if (p != null) p.setComponent(DataComponents.PARROT_VARIANT,
                            Parrot.Variant.byId(Math.floorMod(m.getUUID().hashCode(), 5)));
                    yield p;
                }
                case LARGE -> {
                    Fox f = Legacy.create(EntityTypes.FOX, level);
                    if (f != null) f.setComponent(DataComponents.FOX_VARIANT, Fox.Variant.RED);
                    yield f;
                }
            };
            if (body == null) return null;
            body.setSilent(true);
            body.noPhysics = true;
            return new Pet(body, kind);
        }

        /** Forgets where it was: the next tick puts it straight on its spot. */
        void reset() {
            placed = false;
            lastWares = null;
            flapTicks = 0;
            barrelTop = null;
            barrelCheck = 0;
            display = null;
            displayCheck = 0;
            frozenAt = null;
            foxTile = null;
            bedAt = null;
        }

        void tick(VisitorEntity m) {
            if (!placed) yaw = oyaw = headYaw = oheadYaw = m.yBodyRot;
            oox = ox;
            ooy = oy;
            ooz = oz;
            oyaw = yaw;
            oheadYaw = headYaw;
            body.tickCount++;
            StallRoutine.Phase ph = m.phase();
            boolean moving = Math.abs(m.getX() - m.xo) + Math.abs(m.getZ() - m.zo) > 0.004;
            boolean settled = !moving && (ph == StallRoutine.Phase.UNPACK || ph == StallRoutine.Phase.TRADING
                    || ph == StallRoutine.Phase.PACK_UP || ph == StallRoutine.Phase.RISE || ph == StallRoutine.Phase.CLOSING);
            String rest = m.restClip();
            Mode mode = rest != null && RESTING.contains(rest) ? Mode.NIGHT : settled ? Mode.STALL : Mode.FOLLOW;
            if (mode != Mode.STALL) {                            // nothing kept from his last stall
                barrelTop = null;
                barrelCheck = 0;
                display = null;
                displayCheck = 0;
                frozenAt = null;
                foxTile = null;
            }
            boolean inBed = mode == Mode.NIGHT && m.isSleeping() && bedSpot(m);
            if (!inBed) bedAt = null;

            float b = m.yBodyRot * Mth.DEG_TO_RAD;
            double fx = -Mth.sin(b), fz = Mth.cos(b);           // his forward
            double rx = -Mth.cos(b), rz = -Mth.sin(b);          // his right hand
            // his stall's place and facing (STALL only): his goods' display, else where he stood as the pet settled
            Vec3 stallAt = null;
            float stallYaw = m.yBodyRot;
            if (mode == Mode.STALL) {
                StallDisplayEntity d = display(m);
                if (d != null) {
                    stallAt = d.position();
                    stallYaw = d.getYRot();
                } else {
                    if (frozenAt == null) {
                        frozenAt = m.position();
                        frozenYaw = m.yBodyRot;
                    }
                    stallAt = frozenAt;
                    stallYaw = frozenYaw;
                }
            }
            double tx, ty = 0, tz;
            float wantYaw = mode == Mode.STALL ? stallYaw : m.yBodyRot;
            boolean snap = false, asleep = false;
            Player near = settled ? m.level().getNearestPlayer(m, NOTICE) : null;

            switch (kind) {
                case MINI -> {                                   // cat: at his heels, curled on his rug, up when you come
                    Cat cat = (Cat) body;
                    if (mode == Mode.STALL) {
                        Vec3 w = onFrame(stallAt, stallYaw, 0.85, 0.35);
                        tx = w.x - m.getX();
                        ty = w.y - m.getY();
                        tz = w.z - m.getZ();
                    } else if (mode == Mode.FOLLOW) {
                        tx = -fx * 0.8 + rx * 0.45;
                        tz = -fz * 0.8 + rz * 0.45;
                    } else {
                        tx = rx * 0.85 + fx * 0.35;
                        tz = rz * 0.85 + fz * 0.35;
                    }
                    boolean lie = mode == Mode.NIGHT || (mode == Mode.STALL && near == null);
                    cat.setLying(lie);
                    cat.setInSittingPose(mode == Mode.STALL && near != null);
                    lieDown(cat, lie);
                    asleep = lie;
                }
                case MID -> {                                    // parrot: on his shoulder, on his barrel while he trades
                    Parrot p = (Parrot) body;
                    StallLayout layout = m.layout();
                    boolean barrelFree = layout == null || !layout.needsBarrel();      // his goods sit on it otherwise
                    boolean wiping = MerchantKind.TIDY_WIPE.equals(bodyBeat(m));      // he wipes the barrel top: off it
                    Vec3 barrel = mode == Mode.STALL && barrelFree && !wiping ? barrel(m) : null;
                    if (wiping) barrelRest = BARREL_REST;             // he stops wiping for a Tradesman: not back on it just before his dive
                    if (barrel != null && barrelInUse(m.level(), barrel)) barrel = null;
                    if (barrel != null) {
                        tx = barrel.x - m.getX();
                        ty = barrel.y - m.getY();
                        tz = barrel.z - m.getZ();
                    } else if (mode == Mode.NIGHT) {
                        tx = rx * 0.7;
                        tz = rz * 0.7;
                    } else {                                     // his left shoulder
                        tx = -rx * MerchantPetSettings.parrotSide - fx * 0.05;
                        ty = MerchantPetSettings.parrotY;
                        tz = -rz * MerchantPetSettings.parrotSide - fz * 0.05;
                        snap = placed && Math.abs(oy - MerchantPetSettings.parrotY) < 0.05;
                        wantYaw = m.yBodyRot;                    // on him it turns with him
                    }
                    p.setInSittingPose(true);
                    String wares = String.join(",", m.wareIds());
                    if (lastWares != null && !lastWares.equals(wares)) flapTicks = 30;      // someone bought: a happy flap
                    lastWares = wares;
                    if (flapTicks > 0) flapTicks--;
                    double gap = Math.sqrt(sq(tx - ox) + sq(ty - oy) + sq(tz - oz));
                    boolean flying = flapTicks > 0 || (placed && gap > 0.15 && !snap);
                    if (flying) p.setInSittingPose(false);
                    p.setOnGround(!flying);
                    flap(p, flying);
                }
                default -> {                                     // fox: trots beside him, sleeps by his chests
                    Fox f = (Fox) body;
                    if (mode == Mode.STALL) {
                        if (foxTile == null || m.tickCount % 20 == 0) foxTile = foxTile(m, stallAt, stallYaw);
                        // beside him a little forward, as before; behind him close to his back
                        Vec3 w = onFrame(stallAt, stallYaw, foxTile[0], foxTile[1] == 0 ? 0.2 : foxTile[1] * 0.9);
                        tx = w.x - m.getX();
                        ty = w.y - m.getY();
                        tz = w.z - m.getZ();
                    } else if (mode == Mode.FOLLOW) {
                        tx = -rx * 0.85;
                        tz = -rz * 0.85;
                    } else {
                        tx = -rx * 1.0 + fx * 0.2;
                        tz = -rz * 1.0 + fz * 0.2;
                    }
                    boolean awake = mode == Mode.FOLLOW || ph == StallRoutine.Phase.PACK_UP || ph == StallRoutine.Phase.RISE
                            || ph == StallRoutine.Phase.CLOSING;
                    ((FoxSleepInvoker) f).towntopia$setSleeping(!awake);
                    f.setSitting(mode == Mode.STALL && awake);
                    asleep = !awake;
                }
            }
            if (inBed) {                                         // on the floor beside his guest bed, along it
                tx = bedSpot.x - m.getX();
                ty = bedSpot.y - m.getY();
                tz = bedSpot.z - m.getZ();
                wantYaw = bedYaw;
            }

            if (!placed || snap) {
                ox = tx;
                oy = ty;
                oz = tz;
                if (!placed) {
                    oox = ox;
                    ooy = oy;
                    ooz = oz;
                    yaw = oyaw = headYaw = oheadYaw = wantYaw;
                }
                placed = true;
            } else {
                double k = kind == MerchantKind.MID ? 0.3 : 0.2;
                ox += (tx - ox) * k;
                oy += (ty - oy) * k;
                oz += (tz - oz) * k;
            }
            // its own steps: his walk plus how its place beside him moved
            double sx = (m.getX() - m.xo) + (ox - oox), sz = (m.getZ() - m.zo) + (oz - ooz);
            double speed = Math.sqrt(sx * sx + sz * sz);
            boolean onFoot = kind != MerchantKind.MID && !asleep;     // lying or asleep: no steps, no turning to them
            body.walkAnimation.update(onFoot ? (float) Math.min(1.0, speed * 4.0) : 0f, 0.4f, 1.0f);   // 1: a grown animal's stride
            if (speed > 0.02 && onFoot) wantYaw = (float) (Mth.atan2(sz, sx) * Mth.RAD_TO_DEG) - 90f;
            yaw = yaw + Mth.clamp(Mth.wrapDegrees(wantYaw - yaw), -25f, 25f);
            float wantHead = yaw;
            if (near != null && !asleep) {
                double dx = near.getX() - (m.getX() + ox), dz = near.getZ() - (m.getZ() + oz);
                wantHead = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
                wantHead = yaw + Mth.clamp(Mth.wrapDegrees(wantHead - yaw), -60f, 60f);
            }
            headYaw = headYaw + Mth.clamp(Mth.wrapDegrees(wantHead - headYaw), -20f, 20f);
        }

        /** A point on his stall's frame: {@code r} blocks to the stall's right, {@code f} forward, from {@code at}. */
        private static Vec3 onFrame(Vec3 at, float yawDeg, double r, double f) {
            float y = yawDeg * Mth.DEG_TO_RAD;
            double fx = -Mth.sin(y), fz = Mth.cos(y), rx = -Mth.cos(y), rz = -Mth.sin(y);
            return new Vec3(at.x + rx * r + fx * f, at.y, at.z + rz * r + fz * f);
        }

        /** The fox's tile at his stall: the first of {@link #FOX_TILES} his layout leaves free and no block fills. */
        private static int[] foxTile(VisitorEntity m, Vec3 at, float yawDeg) {
            StallLayout layout = m.layout();
            for (int[] t : FOX_TILES) {
                if (layout != null && layout.has(t[0], t[1])) continue;          // a chest or rug of his there
                Vec3 w = onFrame(at, yawDeg, t[0], t[1]);
                if (open(m.level(), BlockPos.containing(w.x, at.y + 0.1, w.z))) return t;
            }
            return new int[] {0, -1};                             // nowhere free: close behind him
        }

        /** A block a small animal can lie in: no collision (air, carpet's top is below its middle anyway). */
        private static boolean open(Level level, BlockPos p) {
            VoxelShape s = level.getBlockState(p).getCollisionShape(level, p);
            return s.isEmpty() || s.max(Direction.Axis.Y) <= 0.0625;
        }

        /** The floor under {@code p}'s column from {@code p} down (top of the first solid block), or {@code p}'s y. */
        private static double floorAt(Level level, BlockPos p) {
            for (int i = 1; i <= 3; i++) {
                BlockPos q = p.below(i);
                VoxelShape s = level.getBlockState(q).getCollisionShape(level, q);
                if (!s.isEmpty()) return q.getY() + s.max(Direction.Axis.Y);
            }
            return p.getY();
        }

        /**
         * Where the pet lies by his guest bed: on the floor beside it (either side, whichever is open), along it; at
         * its foot on top when both sides are closed. False: no bed known (the pet stays by him).
         */
        private boolean bedSpot(VisitorEntity m) {
            BlockPos head = m.getSleepingPos().orElse(null);
            Direction facing = head == null ? null : m.getBedOrientation();
            if (head == null || facing == null) return false;
            if (head.equals(bedAt) && bedSpot != null) return true;
            bedAt = head;
            bedYaw = facing.toYRot();
            Level level = m.level();
            Direction back = facing.getOpposite();
            for (Direction side : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()}) {
                BlockPos byHead = head.relative(side), byFoot = byHead.relative(back);
                if (!open(level, byHead) || !open(level, byFoot)) continue;
                double x = head.getX() + 0.5 + side.getStepX() * 0.95 + back.getStepX() * 0.5;
                double z = head.getZ() + 0.5 + side.getStepZ() * 0.95 + back.getStepZ() * 0.5;
                bedSpot = new Vec3(x, floorAt(level, byHead.above()), z);
                return true;
            }
            BlockPos foot = head.relative(back);
            bedSpot = new Vec3(foot.getX() + 0.5, foot.getY() + 0.5625, foot.getZ() + 0.5);
            return true;
        }

        /** His goods' display, looked for once a second. */
        private StallDisplayEntity display(VisitorEntity m) {
            if (display != null && (display.isRemoved() || display.ownerHere() != m)) display = null;
            if (display != null || --displayCheck > 0) return display;
            displayCheck = 20;
            for (StallDisplayEntity d : m.level().getEntitiesOfClass(StallDisplayEntity.class, m.getBoundingBox().inflate(3),
                    d -> d.ownerHere() == m)) {
                display = d;
                break;
            }
            return display;
        }

        /** The top of his barrel, one block before his goods' display, if it is a real barrel; looked for once a second. */
        private Vec3 barrel(VisitorEntity m) {
            if (--barrelCheck > 0) return barrelTop;
            barrelCheck = 20;
            barrelTop = null;
            StallDisplayEntity d = display(m);
            if (d != null) {
                float y = d.getYRot() * Mth.DEG_TO_RAD;
                BlockPos at = BlockPos.containing(d.getX() - Mth.sin(y), d.getY() + 0.5, d.getZ() + Mth.cos(y));
                if (m.level().getBlockState(at).is(Blocks.BARREL)) barrelTop = Vec3.atBottomCenterOf(at.above());
            }
            return barrelTop;
        }

        /** Somebody is in the barrel with this top or was just now: its lid is up, or a Tradesman beside it has a move there. */
        private boolean barrelInUse(Level level, Vec3 top) {
            BlockPos at = BlockPos.containing(top).below();
            BlockState state = level.getBlockState(at);
            if (state.is(Blocks.BARREL) && state.getValue(BarrelBlock.OPEN)
                    || !level.getEntitiesOfClass(NpcEntity.class, new AABB(at).inflate(2), Pet::atABarrel).isEmpty()) {
                barrelRest = BARREL_REST;
                return true;
            }
            return barrelRest > 0 && barrelRest-- > 0;
        }

        private static boolean atABarrel(NpcEntity n) {
            return switch (n.getAnimation()) {
                case TRADE_RUMMAGE, TRADE_RUMMAGE_LOW, TRADE_PAYIN, TRADE_PAYIN_LOW -> true;
                default -> false;
            };
        }

        /** The clip a trade beat or game plays on his body now (client), or null. */
        private static String bodyBeat(VisitorEntity m) {
            var manager = m.getAnimatableInstanceCache().getManagerForId(m.getId());
            return manager == null ? null : MerchantAnimator.playingBeat(manager.getAnimationControllers().get(MerchantAnimator.BODY));
        }

        /** Minecraft's parrot wing beat (its own tick would do this). */
        private void flap(Parrot p, boolean flying) {
            p.oFlap = p.flap;
            p.oFlapSpeed = p.flapSpeed;
            p.flapSpeed = Mth.clamp(p.flapSpeed + (flying ? 4 : -1) * 0.3F, 0f, 1f);
            if (flying && flapping < 1f) flapping = 1f;
            flapping *= 0.9F;
            p.flap += flapping * 2.0F;
        }

        /** Minecraft's cat lie-down blend (its own tick would do this). */
        private static void lieDown(Cat cat, boolean lying) {
            CatLieAccessor a = (CatLieAccessor) cat;
            a.towntopia$setLieO(a.towntopia$lie());
            a.towntopia$setLieOTail(a.towntopia$lieTail());
            a.towntopia$setLie(lying ? Math.min(1f, a.towntopia$lie() + 0.15f) : Math.max(0f, a.towntopia$lie() - 0.22f));
            a.towntopia$setLieTail(lying ? Math.min(1f, a.towntopia$lieTail() + 0.08f) : Math.max(0f, a.towntopia$lieTail() - 0.13f));
        }

        private static double sq(double v) { return v * v; }
    }
}
