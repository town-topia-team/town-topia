package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.HealingBottleEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.farawake.FarExtras;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.PatientPace;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * One healing bottle: off the belt, wind up, thrown ({@link ClericMoves#THROW_RELEASE}
 * into the clip), follow through. The cleric stands facing the patient and
 * watches how he moves all the while, which is what the throw is aimed by.
 *
 * <p>A villager with nothing pressing is asked to wait for it. A guard in a
 * fight, or anyone fleeing or sheltering, is not: the bottle comes down where
 * he will be ({@link com.alex.test.village.villagers.cleric.BottleThrow}).
 * Healed by somebody else before the bottle has left the hand, it stays on the belt.
 */
final class ThrowBottle implements ClericMove {

    /** He may have run on during the wind-up; the bottle still goes if he is this near. */
    private static final double RELEASE_RANGE = ClericBalance.THROW_RANGE * 1.4;
    /** Held this much longer than the throw: the longest flight and a bit. */
    private static final int HOLD_AFTER = 40;

    private static final double SHOULDER_UP = 1.75;

    private final UUID patientId;
    private final String patientName;
    private final int level, startAt;
    private final VillagerAnimationState clip;
    private final int releaseAt, endAt;
    /** A healing potion, not a herb bottle. */
    private final boolean strong;
    private final HealingBottleEntity.Potion potion;
    private final Predicate<LivingEntity> who;
    private final PatientPace pace = new PatientPace();
    @Nullable private VillagerBrain heldBrain;
    private int ticks;
    private boolean released, kept;
    /** It flew, so whoever waits for it is let go when it breaks. */
    private boolean bottleOut;

    ThrowBottle(Activity.Context ctx, LivingEntity patient, int level, ProfessionSettings settings, ClericMoves.Deck deck) {
        NpcEntity cleric = ctx.npc();
        this.patientId = patient.getUUID();
        this.patientName = ClericCare.nameOf(patient);
        this.level = level;
        this.startAt = ClericCare.startHealing(cleric, settings);
        this.clip = deck.next(cleric.getRandom()::nextInt);
        int blend = ClericMoves.blend(cleric.getAnimation(), clip);
        this.releaseAt = blend + ClericMoves.THROW_RELEASE;
        this.endAt = blend + ClericMoves.ticks(clip);
        // The good ones for a fight and for somebody under half his health.
        this.strong = ClericBottles.isPotionNext(cleric, level, patient.getHealth() <= patient.getMaxHealth() * 0.5f
                || ClericCallOut.nearestMonster(ctx.level(), patient, ClericCare.DANGER_RADIUS) != null);
        this.potion = ClericCare.potion(level, strong);
        this.who = ClericCare.splashWho(ctx.mgr(), settings);
        ctx.model().stopMoving();
        cleric.setRunning(false);
        cleric.startWorkAnimation(clip, 1f);
        NpcUiInteractionHandler.faceEntity(cleric, patient, true);
        pace.see(patient.getX(), patient.getZ());
        if (patient instanceof NpcEntity npc) {
            VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), npc);
            if (brain != null && brain.requestCareHold(cleric, endAt + HOLD_AFTER)) heldBrain = brain;
        }
        ClericCare.claim(cleric, patient, ctx.level().getGameTime());
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        ticks++;
        NpcEntity cleric = ctx.npc();
        // Stopped by a player's screen: the clip is gone, and the bottle stays on the belt.
        if (cleric.getAnimation() != clip) return true;
        cleric.holdStillForAnimation();
        if (released) return ticks >= endAt;
        LivingEntity patient = ClericCare.resolve(ctx, patientId);
        if (patient == null || !ClericCare.needsHealing(ctx, patient, startAt, level)) return true;
        NpcUiInteractionHandler.faceEntity(cleric, patient, true);
        ClericCare.claim(cleric, patient, ctx.level().getGameTime());
        pace.see(patient.getX(), patient.getZ());
        if (ticks < releaseAt) return false;
        released = true;
        if (cleric.distanceToSqr(patient) > RELEASE_RANGE * RELEASE_RANGE) return true;
        // Where the hand is; with something in its way there, from over the shoulder. Neither: a door has shut or he went
        // behind a wall, and the bottle stays on the belt.
        Vec3 from = hand(cleric, clip), shoulder = cleric.position().add(0, SHOULDER_UP, 0);
        if (!HealingBottleEntity.isFree(ctx.level(), cleric, shoulder, from) || !HealingBottleEntity.isClear(ctx.level(), cleric, from, patient)) from = shoulder;
        boolean blocked = from == shoulder && !HealingBottleEntity.isClear(ctx.level(), cleric, from, patient);
        // The question it was begun with: in a tight corner the clip's own hand said no and this one yes, throw after throw.
        if (blocked && ClericCare.couldThrow(cleric, patient)) {
            from = ClericCare.handToward(cleric.position(), patient);
            blocked = false;
        }
        if (blocked && !ClericCare.isAtArmsLength(cleric, patient)) {
            kept = true;
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC keeps the bottle for " + patientName + ": something is in the way now");
            return true;
        }
        if (!ClericBottles.take(cleric, level, strong)) return true;
        HealingBottleEntity bottle = HealingBottleEntity.throwAt(ctx.level(), cleric, from, patient, pace, potion, who,
                landing -> onLanded(ctx, landing));
        FarExtras.trackShot(bottle, cleric);        // flies on past the simulation distance
        bottleOut = true;
        return false;
    }

    /** Whether it swung its arm for nothing: something was in the way at the end. The same again may end the same way. */
    boolean kept() { return kept; }

    boolean threw() { return bottleOut; }

    UUID patientId() { return patientId; }

    String patientName() { return patientName; }

    @Override
    public void stop(Activity.Context ctx) {
        if (!bottleOut) releaseHold(ctx.npc());
        if (ctx.npc().getAnimation() == clip) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    private void releaseHold(NpcEntity cleric) {
        if (heldBrain != null) heldBrain.releaseCareHold(cleric);
        heldBrain = null;
    }

    /** Where each clip shows the bottle last before it is gone (cleric_props, picture 18): right, up, ahead, in blocks. */
    static Vec3 hand(NpcEntity cleric, VillagerAnimationState clip) {
        return switch (clip) {
            case CLERIC_THROW_TOSS -> hand(cleric, 0.17, 1.05, 0.67);
            case CLERIC_THROW_HOP -> hand(cleric, 0.08, 2.06, 0.77);
            case CLERIC_THROW_HARD -> hand(cleric, 0.05, 1.37, 0.67);
            default -> hand(cleric, -0.02, 1.59, 0.62);
        };
    }

    private static Vec3 hand(NpcEntity cleric, double right, double up, double ahead) {
        double yaw = Math.toRadians(cleric.yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return cleric.position().add(fx * ahead - fz * right, up, fz * ahead + fx * right);
    }

    /** It broke: pay the cleric, thank it, and let the patient go on. */
    private void onLanded(Activity.Context ctx, HealingBottleEntity.Landing landing) {
        NpcEntity cleric = ctx.npc();
        releaseHold(cleric);
        String name = ClericCare.nameOf(cleric);
        // A starving villager it reached uses one of its three heals, cleric alive or not.
        for (HealingBottleEntity.Healed one : landing.reached()) {
            ClericCare.countHeal(ctx.mgr(), one.who(), "cleric bottle from " + name, ctx.level());
            if (one.health() > 0f && one.who() instanceof NpcEntity npc) VillageDamageAlerts.noteHelped(ctx.mgr(), npc);
        }
        if (!cleric.isAlive()) return;
        LivingEntity patient = landing.patient();
        boolean hit = false;
        for (HealingBottleEntity.Healed one : landing.reached()) {
            if (one.who() == patient) hit = true;
            if (one.health() > 0f) noteForDiary(ctx, one.who());
        }
        float points = landing.health() / 2f * ClericBalance.POINTS_PER_HEART;
        // Curing somebody with no health to give back still counts for a little.
        if (points < 0.5f && potion.cleanse() && !landing.reached().isEmpty()) points = 0.5f;
        if (points > 0f) {
            ctx.brain().onClericCare(ctx, points, String.format("bottle for %s, %d reached, %.1f hp", patientName,
                    landing.reached().size(), landing.health()));
        }
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + String.format(" CLERIC " + (strong ? "potion" : "bottle") + " for %s %s, %.1f blocks off, he went at %.1f blocks/s (%s, %d left)",
                patientName, hit ? "reached him" : "MISSED",
                patient == null ? -1.0 : Math.sqrt(patient.distanceToSqr(landing.at())), 20 * Math.hypot(pace.x(), pace.z()),
                patient == null ? "gone" : String.format("hp %.1f/%.1f", patient.getHealth(), patient.getMaxHealth()),
                ClericBottles.left(cleric, level)));
        if (!hit) return;
        if (patient instanceof NpcEntity npc) {
            thank(ctx, npc);
        } else if (patient instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal(name + " healed you"), true);
        }
    }

    static void thank(Activity.Context ctx, NpcEntity patient) {
        VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), patient);
        if (brain != null) brain.rememberAndShow(MemoryTopic.CARED_FOR, ThoughtIcon.EMOTE_GRATITUDE, 50, ctx.level());
        else patient.showBubble(ThoughtIcon.EMOTE_GRATITUDE, false, 50);
    }

    /** Its diary counts the others it healed today, each once; animals and golems are not people. */
    static void noteForDiary(Activity.Context ctx, LivingEntity patient) {
        if (patient != ctx.npc() && (patient instanceof NpcEntity || patient instanceof ServerPlayer)) {
            com.alex.test.village.brain.DiaryWork.helped(ctx, "HEALED", patient.getUUID());
        }
    }
}
