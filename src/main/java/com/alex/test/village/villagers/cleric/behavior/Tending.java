package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.HealingBottleEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bandaging somebody who kneels down for it: no bottle needed. One object for
 * both, driven by the cleric alone; the patient's own work waits meanwhile
 * (a care hold in quiet times, his place at the {@link AidPosts aid post} in a fight).
 *
 * <p>The two sets of clips were made for one distance and one way of facing
 * (tools/cleric): the patient {@link #APART} blocks straight in front of the
 * cleric, his left side to it. Both are slid there in small steps while the
 * cleric beckons, and only then does he kneel.
 *
 * <p>On a house call it looks him over first, face to face, and may give him a
 * bottle to drink instead of the bandage ({@link #onHouseCall}).
 *
 * <p>Whatever takes one of the two away (a blow, a monster close by, the bell,
 * a player's screen) ends it for both. A cleric that is no longer ticked lets
 * go of its patient within {@link #FORGOTTEN_TICKS}: {@link #isPatient}.
 */
public final class Tending implements ClericMove {

    /** Between the middles of the two: 22.3 of 16 pixels to a block (a step across a corner is 1.41). */
    static final double APART = 22.3 / 16.0;
    /** The cleric's beckoning has this much left when the patient goes down. */
    private static final int KNEEL_AT = ClericMoves.whole(VillagerAnimationState.IDLE, VillagerAnimationState.CLERIC_TEND_CALL) - ClericMoves.PAIR_LAG;
    /** Not in place this long after that: left out. */
    private static final int LATEST_KNEEL = KNEEL_AT + 30;
    private static final double FASTEST = 0.12, IN_PLACE = 0.06;
    private static final float TURN_SHARE = 0.35f, FACING = 4f;
    /** The bandage works in small steps. */
    private static final int PULSE_TICKS = 10;
    private static final int MAX_ROUNDS = 6;
    /** A monster this close to either ends it. */
    private static final double BREAK_OFF_DIST = 4.0;
    private static final int LOOK_TICKS = 5;
    private static final int FORGOTTEN_TICKS = 3;

    private static final Map<UUID, Tending> PATIENTS = new HashMap<>();

    /** The server stops: another world must not find them. */
    public static void clearAll() {
        PATIENTS.clear();
    }


    /** Face to face for looking him over: 18 pixels. A bottle is handed over from {@link #APART}. */
    private static final double LOOK_APART = 18.0 / 16.0;
    /** Not face to face after this long: it goes on without. */
    private static final int LATEST_LOOK = 30;

    private enum Step { FACE, LOOK, CALL, KNEEL, BANDAGE, UP, GIVE }

    private final NpcEntity cleric, patient;
    private final Vec3 clericAt, patientAt;
    private final float clericYaw, patientYaw;
    private final int level;
    /** Bandaged until this share of his health. */
    private final float until;
    @Nullable private final VillagerBrain held;
    private final int patientHurtAt, clericHurtAt;
    private HealingBottleEntity.Potion potion;
    /** Where it stands to look him over. */
    private final Vec3 lookAt;
    /** Gives him a bottle instead of bandaging him, and whether it is a healing potion. */
    private boolean bottle, strong;

    private Step step = Step.CALL;
    private int ticks, rounds;
    private boolean press, over;
    private float healed;
    private long lastTick;
    private VillagerAnimationState clericShows, patientShows;
    private String endedBy = "";
    private boolean hadToGo, noPlace;

    /**
     * Begins it. Ask {@link #canKneel} first.
     *
     * @param clericAt  where the cleric will stand
     * @param patientAt where the patient will kneel, {@link #APART} from there
     * @param held      the patient's brain if he is held for it, null at an aid post
     * @param until     the share of his health he is sent off with
     */
    Tending(Activity.Context ctx, NpcEntity patient, Vec3 clericAt, Vec3 patientAt, @Nullable VillagerBrain held, int level, float until) {
        this.cleric = ctx.npc();
        this.patient = patient;
        this.clericAt = clericAt;
        this.patientAt = patientAt;
        this.clericYaw = (float) Math.toDegrees(Mth.atan2(patientAt.z - clericAt.z, patientAt.x - clericAt.x)) - 90f;
        this.patientYaw = clericYaw - 90f;
        this.held = held;
        this.level = level;
        this.until = until;
        this.potion = ClericCare.potion(level, false);
        this.lookAt = patientAt.add(clericAt.subtract(patientAt).scale(LOOK_APART / APART));
        this.patientHurtAt = patient.getLastHurtByMobTimestamp();
        this.clericHurtAt = cleric.getLastHurtByMobTimestamp();
        this.press = cleric.getRandom().nextBoolean();
        this.lastTick = ctx.level().getGameTime();
        PATIENTS.put(patient.getUUID(), this);
        ctx.model().stopMoving();
        cleric.setRunning(false);
        patient.setRunning(false);
        patient.setShieldRaised(false);
        show(VillagerAnimationState.CLERIC_TEND_CALL);
    }

    /**
     * The same on a house call, somebody badly hurt in quiet times: it looks him over first.
     *
     * @param bottle then hands him a bottle rather than bandage him
     */
    static Tending onHouseCall(Activity.Context ctx, NpcEntity patient, Vec3 clericAt, Vec3 patientAt, VillagerBrain held, int level, boolean bottle) {
        Tending call = new Tending(ctx, patient, clericAt, patientAt, held, level, 1f);
        call.bottle = bottle;
        call.next(Step.FACE);
        call.clericShows = VillagerAnimationState.IDLE;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        return call;
    }

    /** Whether {@code npc} is being bandaged now: nobody else may turn, move or animate him. */
    public static boolean isPatient(NpcEntity npc) {
        if (PATIENTS.isEmpty()) return false;
        Tending t = PATIENTS.get(npc.getUUID());
        if (t == null) return false;
        long since = npc.level().getGameTime() - t.lastTick;
        if (t.patient == npc && since >= 0 && since <= FORGOTTEN_TICKS) return true;
        PATIENTS.remove(npc.getUUID());
        return false;
    }

    /** A grown-up on his own two feet: the clips fit no child, and nobody on a chair or in a bed. */
    static boolean canKneel(LivingEntity who) {
        return who instanceof NpcEntity npc && npc.isAlive() && npc.getProfession() != Profession.CHILD && !npc.isSleeping()
                && !npc.isPassenger() && !npc.isInWaterOrBubble() && !npc.onClimbable() && npc.onGround()
                && !ClericCare.isPreview(npc);
    }

    /** Where the cleric can stand to bandage {@code patient} where he is now, the nearest of sixteen ways round; null for none. */
    @Nullable
    static Vec3 placeBeside(ServerLevel level, NpcEntity cleric, NpcEntity patient) {
        int best = -1;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 16; i++) {
            Vec3 at = placeRound(patient, i);
            double way = at.distanceToSqr(cleric.position());
            if (way < least && isFree(level, cleric, at) && isOpenBetween(level, cleric, at, patient.position())) {
                best = i;
                least = way;
            }
        }
        if (best < 0) return null;
        // Within a hair of a bed or a slab it stepped up on its edge and never stood where it should: a little further
        // round then, if there is more room. No farther: in a doorway the next free place is behind him.
        for (int off : new int[]{0, 1, -1, 2, -2}) {
            Vec3 at = placeRound(patient, best + off);
            if (isFree(level, cleric, at, ELBOW_ROOM) && isFree(level, cleric, at) && isOpenBetween(level, cleric, at, patient.position())) return at;
        }
        return placeRound(patient, best);
    }

    private static Vec3 placeRound(NpcEntity patient, int sixteenth) {
        double a = Math.PI * sixteenth / 8;
        return patient.position().add(APART * Math.cos(a), 0, APART * Math.sin(a));
    }

    /** Clear of what stands beside its place by this much, if there is such a place. */
    private static final double ELBOW_ROOM = 0.06;

    /** Room for a villager, with floor right under him. */
    static boolean isFree(ServerLevel level, NpcEntity who, Vec3 at) {
        return isFree(level, who, at, 0);
    }

    private static boolean isFree(ServerLevel level, NpcEntity who, Vec3 at, double around) {
        AABB body = AABB.ofSize(at.add(0, who.getBbHeight() / 2, 0), who.getBbWidth(), who.getBbHeight(), who.getBbWidth())
                .deflate(0.01).inflate(around, 0, around);
        return level.noBlockCollision(who, body) && !level.noBlockCollision(who, body.move(0, -0.12, 0))
                && level.getFluidState(net.minecraft.core.BlockPos.containing(at)).isEmpty();
    }

    /** No fence, pane or corner between the two at the height of the hands. */
    static boolean isOpenBetween(ServerLevel level, NpcEntity cleric, Vec3 a, Vec3 b) {
        for (double up : new double[]{0.3, 0.9}) {
            if (level.clip(new ClipContext(a.add(0, up, 0), b.add(0, up, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cleric))
                    .getType() != HitResult.Type.MISS) return false;
        }
        return true;
    }

    NpcEntity patient() { return patient; }

    /** May be left for somebody on the ground. Not while it hands over a bottle: off its belt and not drunk yet, it would be lost. */
    boolean canWait() { return step != Step.GIVE; }

    @Override
    public boolean tick(Activity.Context ctx) {
        ServerLevel world = ctx.level();
        lastTick = world.getGameTime();
        ticks++;
        endedBy = whatEndsIt(ctx);
        if (!endedBy.isEmpty()) return true;
        ClericCare.claim(cleric, patient, lastTick);
        boolean faces = step == Step.FACE || step == Step.LOOK || step == Step.GIVE;
        Vec3 stands = step == Step.FACE || step == Step.LOOK ? lookAt : clericAt;
        float turned = faces ? clericYaw + 180f : patientYaw;
        place(cleric, stands, clericYaw);
        place(patient, patientAt, turned);
        switch (step) {
            case FACE -> {
                if (!(isInPlace(cleric, stands, clericYaw) && isInPlace(patient, patientAt, turned)) && ticks < LATEST_LOOK) break;
                next(Step.LOOK);
                show(VillagerAnimationState.CLERIC_EXAMINE);
            }
            case LOOK -> {
                if (ticks < ClericMoves.whole(VillagerAnimationState.IDLE, VillagerAnimationState.CLERIC_EXAMINE)) break;
                strong = bottle && ClericBottles.isPotionNext(cleric, level, patient.getHealth() <= patient.getMaxHealth() * 0.5f);
                bottle &= ClericBottles.left(cleric, level) > 0;
                next(bottle ? Step.GIVE : Step.CALL);
                show(bottle ? VillagerAnimationState.CLERIC_GIVE : VillagerAnimationState.CLERIC_TEND_CALL);
                if (bottle) showPatient(VillagerAnimationState.PATIENT_TAKE);      // both from standing: the same blend, one tick
            }
            case GIVE -> {
                int at = ticks - ClericMoves.BLEND;
                if (at == ClericMoves.GIVE_GONE) {
                    if (!ClericBottles.take(cleric, level, strong)) {
                        endedBy = "no bottle is left";
                        return true;
                    }
                    potion = ClericCare.potion(level, strong);
                }
                if (at == ClericMoves.TAKE_GULP) drinkUp(ctx);
                if (at == ClericMoves.ticks(VillagerAnimationState.CLERIC_GIVE)) {
                    clericShows = VillagerAnimationState.IDLE;
                    cleric.setAnimation(clericShows);
                }
                if (at >= ClericMoves.ticks(VillagerAnimationState.PATIENT_TAKE)) {
                    over = true;
                    return true;
                }
            }
            case CALL -> {
                if (ticks < KNEEL_AT) break;
                if (isInPlace(cleric, clericAt, clericYaw) && isInPlace(patient, patientAt, patientYaw)) {
                    next(Step.KNEEL);
                    showPatient(VillagerAnimationState.PATIENT_KNEEL);
                } else if (ticks > LATEST_KNEEL) {
                    endedBy = "they could not get into place";
                    noPlace = true;
                    return true;
                }
            }
            case KNEEL -> {
                if (ticks == ClericMoves.PAIR_LAG) show(VillagerAnimationState.CLERIC_TEND_TAKE);
                if (ticks >= ClericMoves.whole(VillagerAnimationState.IDLE, VillagerAnimationState.PATIENT_KNEEL)) beginRound(world);
            }
            case BANDAGE -> {
                if ((ticks + PULSE_TICKS / 2) % PULSE_TICKS == 0) bandage(ctx);
                if (ticks < ClericMoves.JOIN + ClericMoves.ticks(VillagerAnimationState.PATIENT_HOLD)) break;
                if (rounds < MAX_ROUNDS && patient.getHealth() < target() - 0.01f) {
                    beginRound(world);
                } else {
                    next(Step.UP);
                    show(VillagerAnimationState.CLERIC_TEND_DONE);
                    showPatient(VillagerAnimationState.PATIENT_UP);
                }
            }
            case UP -> {
                if (ticks >= ClericMoves.JOIN + ClericMoves.ticks(VillagerAnimationState.PATIENT_UP)) {
                    over = true;
                    return true;
                }
            }
        }
        return false;
    }

    private float target() { return patient.getMaxHealth() * until; }

    private void next(Step to) {
        step = to;
        ticks = 0;
    }

    private void beginRound(ServerLevel world) {
        next(Step.BANDAGE);
        rounds++;
        press = !press;
        show(press ? VillagerAnimationState.CLERIC_TEND_PRESS : VillagerAnimationState.CLERIC_TEND_WRAP);
        showPatient(VillagerAnimationState.PATIENT_HOLD);
        world.playSound(null, patient.getX(), patient.getY(), patient.getZ(), SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 0.35f, 1.3f);
    }

    /** One small step of the healing; the first one also cures and counts as one heal of a starving villager. */
    private void bandage(Activity.Context ctx) {
        if (rounds == 1 && ticks < PULSE_TICKS) {
            ClericCare.countHeal(ctx.mgr(), patient, "bandaged by " + ClericCare.nameOf(cleric), ctx.level());
            if (potion.cleanse()) HealingBottleEntity.cleanse(patient);
        }
        int pulses = ClericMoves.ticks(VillagerAnimationState.PATIENT_HOLD) / PULSE_TICKS + 1;
        float give = Math.min(ClericBalance.tendShare(level) * patient.getMaxHealth() / pulses, target() - patient.getHealth());
        if (give <= 0f) return;
        float before = patient.getHealth();
        patient.heal(give);
        healed += patient.getHealth() - before;
        ctx.level().sendParticles(ParticleTypes.HEART, patient.getX(), patient.getY(0.8), patient.getZ(), 1, 0.25, 0.15, 0.25, 0.0);
    }

    /** The bottle it gave him takes hold. */
    private void drinkUp(Activity.Context ctx) {
        ClericCare.countHeal(ctx.mgr(), patient, "a bottle from " + ClericCare.nameOf(cleric), ctx.level());
        healed += HealingBottleEntity.give(patient, potion);
        ctx.level().playSound(null, patient.getX(), patient.getY(), patient.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.6f, 1.0f);
        ctx.level().sendParticles(ParticleTypes.HEART, patient.getX(), patient.getY(1.0), patient.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
    }

    /** Why it cannot go on, or "". */
    private String whatEndsIt(Activity.Context ctx) {
        if (!patient.isAlive() || patient.isRemoved()) return "the patient is gone";
        if (patient.level() != cleric.level() || patient.distanceToSqr(cleric) > 9.0) return "they got apart";
        if (struck(patient, patientHurtAt)) return "the patient was hit";
        if (struck(cleric, clericHurtAt)) return "the cleric was hit";
        if (cleric.getAnimation() != clericShows) return "the cleric has something else to do (" + cleric.getAnimation() + ")";
        if (patientShows != null && patient.getAnimation() != patientShows) return "the patient has something else to do (" + patient.getAnimation() + ")";
        // Let go of by its own brain (the bell, a call), it is not asked again.
        if (held != null && !(held.isHeldBy(cleric) && held.requestCareHold(cleric, 20))) {
            hadToGo = true;
            return "the patient has to go";
        }
        if (lastTick % LOOK_TICKS == 0 && (ClericCallOut.nearestMonster(ctx.level(), patient, BREAK_OFF_DIST) != null
                || ClericCallOut.nearestMonster(ctx.level(), cleric, BREAK_OFF_DIST) != null)) return "a monster is on them";
        return "";
    }

    private static boolean struck(NpcEntity who, int before) {
        return who.getLastHurtByMob() != null && who.getLastHurtByMobTimestamp() != before;
    }

    private void show(VillagerAnimationState state) {
        clericShows = state;
        cleric.startWorkAnimation(state, 1f);
    }

    private void showPatient(VillagerAnimationState state) {
        patientShows = state;
        patient.startWorkAnimation(state, 1f);
    }

    /** One small step towards his place and turn; his own walking has no say (as TalkTouches). */
    static void place(NpcEntity npc, Vec3 to, float yaw) {
        Vec3 way = new Vec3(to.x - npc.getX(), 0, to.z - npc.getZ());
        if (way.length() > FASTEST) way = way.normalize().scale(FASTEST);
        if (way.lengthSqr() > 1.0E-6) {
            // The floor takes his fall speed for a move of ours: without it he counts as in the air next tick.
            double fall = npc.getDeltaMovement().y;
            // In a jump it would pull him down again: he never got up a whole block (RescueMove).
            npc.move(MoverType.SELF, new Vec3(way.x, npc.onGround() ? -0.08 : 0, way.z));
            npc.setDeltaMovement(npc.getDeltaMovement().with(Direction.Axis.Y, fall));
        }
        npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0);
        npc.holdStillForAnimation();
        float off = Mth.wrapDegrees(yaw - npc.getYRot());
        float turned = Math.abs(off) < 0.5f ? yaw : npc.getYRot() + off * TURN_SHARE;
        npc.setYRot(turned);
        npc.setYBodyRot(turned);
        npc.setYHeadRot(turned);
    }

    static boolean isInPlace(NpcEntity npc, Vec3 at, float yaw) {
        return Math.hypot(npc.getX() - at.x, npc.getZ() - at.z) <= IN_PLACE && Math.abs(npc.getY() - at.y) < 0.2
                && Math.abs(Mth.wrapDegrees(yaw - npc.getYRot())) <= FACING;
    }

    @Override
    public void stop(Activity.Context ctx) {
        PATIENTS.remove(patient.getUUID(), this);
        if (held != null) held.releaseCareHold(cleric);
        if (cleric.getAnimation() == clericShows) cleric.setAnimation(VillagerAnimationState.IDLE);
        if (patientShows != null && patient.getAnimation() == patientShows) patient.setAnimation(VillagerAnimationState.IDLE);
        String name = ClericCare.nameOf(patient);
        if (healed > 0f && patient instanceof NpcEntity npc) com.alex.test.village.chat.VillageDamageAlerts.noteHelped(ctx.mgr(), npc);
        if (healed > 0f && cleric.isAlive()) {
            // (A bottle brings its own.)
            if (over && !bottle && potion.renewTicks() > 0) {
                patient.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.REGENERATION, potion.renewTicks(), ClericBalance.RENEWAL_POWER));
            }
            ctx.brain().onClericCare(ctx, healed / 2f * ClericBalance.POINTS_PER_HEART, String.format(bottle ? "bottle given to %s, %.1f hp" : "bandaged %s %.1f hp", name, healed));
            ThrowBottle.noteForDiary(ctx, patient);
            if (over) ThrowBottle.thank(ctx, patient);
        }
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + String.format(" CLERIC %s %s: +%.1f hp in %d rounds (%.1f/%.1f)%s",
                bottle ? "gave a bottle to" : "bandaged", name, healed, rounds, patient.getHealth(), patient.getMaxHealth(),
                over ? "" : ", broken off: " + (endedBy.isEmpty() ? "the cleric was called away" : endedBy)));
    }

    /** Whom his own business (an alarm, a call) took away in the middle of it, or null. */
    @javax.annotation.Nullable java.util.UUID calledAway() { return hadToGo || noPlace ? patient.getUUID() : null; }

    /** The two never came to stand as they should: something is in their way there. */
    boolean noPlace() { return noPlace; }

    /** Whether it went to its end. */
    boolean finished() { return over; }
}
