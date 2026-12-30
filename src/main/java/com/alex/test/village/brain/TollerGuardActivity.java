package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.api.VillagerAnimations;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.villagers.guard.GuardSwordUtils;
import com.alex.test.village.raid.toller.CalledClips;
import com.alex.test.village.raid.toller.CursedBlows;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerDefence;
import com.alex.test.village.raid.toller.TollerGuards;
import com.alex.test.village.raid.toller.TollerWave;
import com.alex.test.village.villagers.archer.ArcherBowUtils;
import com.alex.test.village.villagers.archer.behavior.ArcherActivity;
import com.alex.test.village.villagers.archer.behavior.WatchtowerDuty;
import com.alex.test.village.villagers.cleric.behavior.ClericActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.GuardSkillEffects;
import com.alex.test.village.villagers.guard.GuardSwordUtils;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import com.alex.test.village.villagers.guard.settings.GuardSettings;
import com.alex.test.village.villagers.mage.MageBalance;
import com.alex.test.village.villagers.mage.MageCastTiming;
import com.alex.test.village.villagers.mage.MageMana;
import com.alex.test.village.villagers.mage.MageReagents;
import com.alex.test.village.villagers.mage.MageSpellPlanner;
import com.alex.test.village.villagers.mage.behavior.MageSpells;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A defender against the Toller. They stand round him, walk with him, and at a toll one of
 * them goes for the open bell ({@link TollerGuards}). Only while he reels from a CLANG do they set about him: else swords do next to nothing. A monster of its own comes first, always.
 */
public final class TollerGuardActivity extends Activity {

    public static final String NAME = "toller_guard";

    /** From so far off (blocks) it comes. */
    private static final double COMES_FROM = 96;
    /** With so much of its health it comes; it goes again under {@link TollerDefence#isFit}. */
    private static final float COMES_WITH = 0.6F;
    /** Not back at once after a monster, or after being hurt (ticks). */
    private static final int REST_AFTER_FIGHT = 60, REST_HURT = 20 * 30;
    /** Nobody has rung the village's bell: after so long they come all the same. */
    private static final int WITHOUT_BELL = 20 * 45;
    private static final int LOOKS_EVERY = 10;

    private static final float RUN = 0.72F;
    /** Nearer than this it goes straight, with its face to him; and sets off only when its place is that far. */
    private static final double STRAIGHT = 3.5, OFF = 0.9, THERE = 0.25;
    /** Blocks a tick: walking with him, and going for the bell. */
    private static final double KEEPS_UP = 0.11, GOES_FOR = 0.27;
    /** From the middle of the bell: where it strikes from, and from how far off it still reaches it. */
    private static final double STRIKES_FROM = 1.35, REACHES = 2.9;
    /** From so near it takes hold of a called one; a new way when that one has gone so far (squared). */
    private static final double REACHES_OUT = 1.3, CHASE = 2;
    private static final int SWING = 15, SWING_BEFORE = 9, AFTER = 8;
    private static final int DRAWS = 24, CASTS = 18;
    private static final double ARROW = 2.4;
    /** Setting about him while he reels: from so far off it still runs in, and it strikes from so near his middle. An arrow costs him this. */
    private static final double COMES_IN = 12, HITS_FROM = 1.7;
    private static final float ARROW_HURTS = 6;
    /** Game time at which its next blow or arrow is there; 0: none is on its way. */
    private long blowAt;

    private final Toller toller;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos goal;
    @Nullable private Vec3 place;
    private boolean going, swung;
    /** The try it swings for: another toll may begin before it is over. */
    @Nullable private TollerGuards.Try swingsFor;
    /** Until then (its own ticks) it goes round what is in its way. */
    private int blockedUntil;
    /** Where it stood when it last got on, and when that was. */
    @Nullable private Vec3 stood;
    private int stoodAt;
    /** Further from him than this (blocks) and on one spot for so long (ticks): it has no way to him. Then it leaves its place to another for a while. */
    private static final double FAR_OFF = 16;
    private static final int GIVES_UP = 200, REST_NO_WAY = 600;
    /** Whom it has hold of now. */
    @Nullable private CalledActivity held;
    private boolean fromBehind;
    /** A mage: how long until its ward leaves the hand, for whom, and when the next may come. */
    private int casting;
    @Nullable private LivingEntity wardFor;
    private long wardsAgain;
    @Nullable private AbstractArrow arrow;

    private TollerGuardActivity(Toller toller) {
        this.toller = toller;
    }

    /** For a defender at its work (or called to it): against him, or null when it is not wanted there. */
    @Nullable
    static TollerGuardActivity take(Context ctx, WorkActivity work) {
        Toller toller = TollerRaid.tollerOf(ctx.mgr());
        NpcEntity npc = ctx.npc();
        if (toller == null || Math.floorMod(ctx.level().getGameTime() + npc.getId(), LOOKS_EVERY) != 0) return null;
        if (toller.level() != ctx.level() || npc.distanceToSqr(toller) > COMES_FROM * COMES_FROM || toller.clip().isInGround()
                || npc.isPassenger() || !work.allowsRoutineInterruption() && !toller.guards().staysOnHim(npc) || npc.getHealth() < npc.getMaxHealth() * COMES_WITH && !toller.guards().stoodRound(npc)
                || !GuardSettings.of(npc).attackHostileMobs() || !toller.guards().hasRoomFor(npc)) return null;
        // The first guard to see him rings the bell before anything else.
        if (ctx.mgr().raids().needsWarningBell() && toller.raid().age(ctx.level()) < WITHOUT_BELL) return null;
        if (WatchtowerDuty.isOnWatch(npc) || GuardAlertSystem.hasMonsterOfItsOwn(ctx)) return null;
        return toller.guards().join(npc) ? new TollerGuardActivity(toller) : null;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        npc.standUpFromChair();
        ctx.model().stopMoving();
        takesUpArms(npc);
    }

    private static void takesUpArms(NpcEntity npc) {
        if (npc.getProfession() == Profession.ARCHER) ArcherBowUtils.equipBow(npc);
        else if (npc.getProfession() != Profession.MAGE) GuardSwordUtils.equipBestAllowedSword(npc, GuardSettings.of(npc).getAllowedSwords());
        npc.setCombatReady(true);
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!toller.isAlive() || toller.raid() == null || toller.raid().isOver() || toller.level() != ctx.level()) return Status.DONE;
        if (GuardAlertSystem.hasMonsterOfItsOwn(ctx)) {
            toller.guards().leave(npc, REST_AFTER_FIGHT);
            return Status.DONE;
        }
        if (!TollerDefence.isFit(npc.getHealth(), npc.getMaxHealth())) {
            toller.guards().leave(npc, REST_HURT);
            return Status.DONE;
        }
        if (hasNoWay(npc)) {
            toller.guards().leave(npc, REST_NO_WAY);
            return Status.DONE;
        }
        shield(ctx);
        NpcEntity one = toller.guards().toHold(npc);
        if (one != null && holds(ctx, one)) return Status.RUNNING;
        TollerGuards.Try mine = toller.guards().tryOf(npc);
        if (npc.getProfession() == Profession.MAGE && wards(ctx)) return Status.RUNNING;
        if (mine != swingsFor) {
            if (swingsFor != null) {
                swung = false;
                dropArrow();
                lowerBow(npc);
            }
            swingsFor = mine;
        }
        if (mine == null || !tries(ctx, mine)) {
            if (mine == null && setsAbout(ctx)) return Status.RUNNING;
            keepsPlace(ctx);
            if (mine == null && !toller.clip().isToll() && !CursedBlows.strikeCursed(ctx.mgr(), ctx.level(), npc)) com.alex.test.village.raid.toller.RisenBand.strikesBack(ctx.level(), npc);
        }
        return Status.RUNNING;
    }

    // -------------------------------------------------------------------------
    // Round him
    // -------------------------------------------------------------------------

    private boolean hasNoWay(NpcEntity npc) {
        // Near him only while it is at its place: behind a fence it stood the whole raid, a few blocks from where it wanted to be.
        boolean isThere = npc.distanceTo(toller) <= FAR_OFF && (place == null || place.subtract(npc.position()).horizontalDistance() <= 2.5 || toller.guards().toHold(npc) != null);
        if (stood == null || isThere || npc.position().distanceToSqr(stood) > 9) {
            stood = npc.position();
            stoodAt = npc.tickCount;
        }
        return npc.tickCount - stoodAt > GIVES_UP;
    }

    private void keepsPlace(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (place == null || Math.floorMod(npc.tickCount, LOOKS_EVERY) == 0) {
            Vec3 at = toller.guards().placeOf(ctx.level(), npc);
            if (at != null) place = at;
        }
        double off = place == null ? 0 : place.subtract(npc.position()).horizontalDistance();
        if (place == null || npc.hurtTime > 0 || !npc.onGround()) {
            faces(npc);
            return;
        }
        // Against a wall the straight line leads nowhere: a way round, for a while.
        if (npc.horizontalCollision && going) blockedUntil = npc.tickCount + 40;
        if (npc.tickCount >= blockedUntil && off < STRAIGHT && Math.abs(place.y - npc.getY()) < 1.3 && ClericActivity.hasFloor(ctx.level(), npc, place)) {
            stopMove(ctx);
            going = off > (going ? THERE : OFF);
            if (going) glides(npc, place, off > 2 ? 2 * KEEPS_UP : KEEPS_UP);
            faces(npc);
            return;
        }
        runsTo(ctx, BlockPos.containing(place.x, place.y + 0.1, place.z), 9);
    }

    /** A new way only when the goal has moved further than that (squared). */
    private void runsTo(Context ctx, BlockPos to, double moved) {
        NpcEntity npc = ctx.npc();
        if (move == null || goal == null || goal.distSqr(to) > moved) {
            if (move != null) move.stop(ctx);
            goal = to;
            // To the very spot: two blocks off, on the other side of a fence, is not there.
            move = new MoveActivity(to, RUN, true);
        }
        npc.setRunning(true);
        if (move.tickOuter(ctx) != Status.RUNNING) {
            stopMove(ctx);
            faces(npc);
        }
    }

    private void faces(NpcEntity npc) {
        GuardCombatRules.face(npc, toller.getEyePosition());
        npc.setYBodyRot(npc.getYRot());
    }

    /** The last steps to somebody, straight; false: too far, or something is in between. Its ways end two blocks before their goal. */
    static boolean goesStraight(Context ctx, Vec3 to, float speed) {
        NpcEntity npc = ctx.npc();
        if (to.subtract(npc.position()).horizontalDistance() > STRAIGHT || Math.abs(to.y - npc.getY()) > 1.1
                || !ClericActivity.isOneStep(ctx.level(), npc, to) || !ClericActivity.hasFloor(ctx.level(), npc, to)
                || !isSafeWay(npc, to.subtract(npc.position()).multiply(1, 0, 1))) return false;
        npc.getNavigation().stop();
        npc.getMoveControl().setWantedPosition(to.x, to.y, to.z, speed);
        if (npc.horizontalCollision && npc.onGround() && npc.tickCount % 6 == 0) npc.jumpFromGround();
        return true;
    }

    /** Straight there without turning away from him. */
    private static void glides(NpcEntity npc, Vec3 to, double speed) {
        npc.getNavigation().stop();
        Vec3 way = to.subtract(npc.position()).multiply(1, 0, 1);
        double far = way.length();
        if (far < 0.02) return;
        way = way.scale(Math.min(speed, far) / far);
        if (!isSafeWay(npc, way)) return;
        npc.setDeltaMovement(way.x, npc.getDeltaMovement().y, way.z);
    }

    /** No edge, lava or fire that way, nor where a wall would turn it aside to: one slid along a wall into lava (12-28). */
    private static boolean isSafeWay(NpcEntity npc, Vec3 way) {
        if (!(npc.level() instanceof ServerLevel level) || way.lengthSqr() < 1.0e-6) return true;
        Vec3 ahead = way.normalize().scale(0.7), at = npc.position();
        return ClericActivity.hasFloor(level, npc, at.add(ahead))
                && (Math.abs(ahead.x) < 0.1 || ClericActivity.hasFloor(level, npc, at.add(Math.signum(ahead.x) * 0.7, 0, 0)))
                && (Math.abs(ahead.z) < 0.1 || ClericActivity.hasFloor(level, npc, at.add(0, 0, Math.signum(ahead.z) * 0.7)));
    }

    private void stopMove(Context ctx) {
        if (move == null) return;
        move.stop(ctx);
        ctx.npc().setRunning(false);
        move = null;
        goal = null;
    }

    /** He means it: its shield goes up, if it has one, until the blow is over. */
    private void shield(Context ctx) {
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        if (toller.means(npc)) {
            if (!npc.isShieldRaised() && GuardSkillEffects.carriesShield(npc)) {
                npc.shieldStance().raise(now);
                npc.setShieldRaised(true);
            }
        } else if (npc.isShieldRaised() && npc.shieldStance().mayLower(now)) npc.setShieldRaised(false);
    }

    // -------------------------------------------------------------------------
    // Somebody he has called
    // -------------------------------------------------------------------------

    /** False: there is nothing (more) to hold, it goes back to its place. */
    private boolean holds(Context ctx, NpcEntity one) {
        NpcEntity npc = ctx.npc();
        var model = ctx.mgr().getModel(one.getNpcId());
        CalledActivity called = !one.isAlive() || model == null || model.brain() == null ? null : model.brain().called();
        if (called == null || !called.isCalledBy(toller) || !called.isOnItsWay() || held != null && !called.isHeldBy(npc)) {
            letGo(npc);
            return false;
        }
        Vec3 behind = behind(one);
        if (held != null) {
            npc.getNavigation().stop();
            if (fromBehind && (!canStandBehind(ctx.level(), npc, one) || Math.abs(one.getY() - npc.getY()) > 1.5)) {
                letGo(npc);
                return false;
            }
            if (fromBehind) {
                // As one body with it, whichever way it turns.
                npc.setDeltaMovement(0, npc.getDeltaMovement().y, 0);
                // On its own height, unless that is inside the step the other one stands on.
                npc.setPos(behind.x, isFree(ctx.level(), npc, behind, npc.getY()) ? npc.getY() : one.getY(), behind.z);
                npc.setYRot(one.getYRot());
                npc.setYBodyRot(one.getYRot());
                npc.setYHeadRot(one.getYRot());
                if (VillagerAnimations.playing(npc) != CalledClips.HOLD) VillagerAnimations.play(npc, CalledClips.HOLD, 1);
            } else GuardCombatRules.face(npc, one.getEyePosition());
            return true;
        }
        double off = one.position().subtract(npc.position()).horizontalDistance();
        if (off > REACHES_OUT || Math.abs(one.getY() - npc.getY()) > 1.2) {
            if (npc.hurtTime != 0) return true;
            if (goesStraight(ctx, one.position(), RUN)) {
                stopMove(ctx);
                npc.setRunning(true);
            } else runsTo(ctx, one.blockPosition(), CHASE);
            return true;
        }
        stopMove(ctx);
        npc.setRunning(false);
        // Not in a doorway, where nobody else would get past the two of them: a step further on.
        if (isByADoor(ctx, one.blockPosition())) return true;
        // Only where nothing is in the way of the step round behind it; else it bars the way from where it is.
        boolean room = canStandBehind(ctx.level(), npc, one) && ClericActivity.hasFloor(ctx.level(), npc, behind);
        if (!called.holdBack(new Context(model.brain(), model, ctx.mgr(), ctx.level(), one), npc, room)) {
            letGo(npc);
            return false;
        }
        held = called;
        fromBehind = room;
        npc.setCombatReady(false);
        if (npc.isShieldRaised()) npc.setShieldRaised(false);
        if (room) {
            npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            VillagerAnimations.play(npc, CalledClips.HOLD, 1);
        }
        return true;
    }

    private static Vec3 behind(NpcEntity one) {
        return one.position().subtract(Vec3.directionFromRotation(0, one.getYRot()).scale(CalledClips.HOLDER_BEHIND));
    }

    /** Room behind it, and ground to stand on there: not beyond an edge. */
    static boolean canStandBehind(ServerLevel level, NpcEntity by, NpcEntity one) {
        Vec3 behind = behind(one);
        return isFree(level, by, behind, one.getY()) && !isFree(level, by, behind, one.getY() - 0.7);
    }

    private static boolean isFree(ServerLevel level, NpcEntity by, Vec3 at, double y) {
        return level.noBlockCollision(by, by.getDimensions(by.getPose()).makeBoundingBox(at.x, y, at.z).deflate(0.05));
    }

    private static boolean isByADoor(Context ctx, BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) if (ctx.level().getBlockState(pos).getBlock() instanceof DoorBlock) return true;
        return false;
    }

    private void letGo(NpcEntity npc) {
        toller.guards().letsGo(npc);
        npc.setRunning(false);
        if (held == null) return;
        held.letGo(npc);
        held = null;
        if (VillagerAnimations.playing(npc) == CalledClips.HOLD) VillagerAnimations.stop(npc);
        takesUpArms(npc);
    }

    // -------------------------------------------------------------------------
    // A mage's ward: whoever has it is spared by the Wave
    // -------------------------------------------------------------------------

    /** True while the spell is under way. */
    private boolean wards(Context ctx) {
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        int level = ctx.brain().defenderSkillLevel();
        if (casting == 0) {
            if (!MageBalance.hasWard(level) || now < wardsAgain || Math.floorMod(npc.tickCount, LOOKS_EVERY) != 0) return false;
            wardFor = whomToWard(ctx);
            if (wardFor == null || !MageReagents.loadMana(npc, level, now).canAfford(MageSpellPlanner.Spell.WARD.mana(), now, level)) return false;
            stopMove(ctx);
            casting = CASTS;
            npc.startWorkAnimation(MageCastTiming.state(MageCastTiming.Clip.WARD), MageCastTiming.clipSpeed(MageCastTiming.Clip.WARD, CASTS));
        }
        npc.getNavigation().stop();
        GuardCombatRules.face(npc, wardFor.getEyePosition());
        if (--casting > 0) return true;
        MageMana mana = MageReagents.loadMana(npc, level, now);
        if (wardFor.isAlive() && mana.trySpend(MageSpellPlanner.Spell.WARD.mana(), now, level)) {
            MageReagents.saveMana(npc, mana);
            MageCastTiming.Hand hand = MageCastTiming.castingHand(MageCastTiming.Clip.WARD);
            Vec3 ahead = Vec3.directionFromRotation(0, npc.getYRot());
            MageSpells.ward(ctx.level(), npc, wardFor, npc.position().add(ahead.x * hand.ahead() - ahead.z * hand.right(), hand.up(), ahead.z * hand.ahead() + ahead.x * hand.right()), level);
        }
        wardsAgain = now + MageBalance.WARD_COOLDOWN_TICKS;
        wardFor = null;
        return true;
    }

    /** Nearest to him of the players and the other defenders whom it sees and who have none. */
    @Nullable
    private LivingEntity whomToWard(Context ctx) {
        NpcEntity npc = ctx.npc();
        List<LivingEntity> all = new ArrayList<>(toller.guards().all());
        ctx.level().players().stream().filter(player -> !player.isCreative() && !player.isSpectator()).forEach(all::add);
        LivingEntity best = null;
        for (LivingEntity one : all) {
            if (one == npc || !one.isAlive() || MageSpells.isWarded(one) || one.distanceToSqr(npc) > MageBalance.WARD_RANGE * MageBalance.WARD_RANGE
                    || one.distanceToSqr(toller) > TollerWave.FAR * TollerWave.FAR || !npc.hasLineOfSight(one)) continue;
            if (best == null || one.distanceToSqr(toller) < best.distanceToSqr(toller)) best = one;
        }
        return best;
    }

    // -------------------------------------------------------------------------
    // Its try at the bell
    // -------------------------------------------------------------------------

    /** He reels: in, and blow after blow until he has himself in hand again. False: he does not, or this one has no weapon for it. */
    private boolean setsAbout(Context ctx) {
        int left = toller.reelsFor();
        NpcEntity npc = ctx.npc();
        if (left <= 0 || npc.getProfession() == Profession.MAGE || Math.abs(toller.getY() - npc.getY()) > 2.5) {
            if (blowAt != 0) {
                blowAt = 0;
                dropArrow();
                lowerBow(npc);
            }
            return false;
        }
        long now = ctx.level().getGameTime();
        if (npc.getProfession() == Profession.ARCHER) return shootsHim(ctx, now, left);
        Vec3 him = toller.position(), from = npc.position().subtract(him).multiply(1, 0, 1);
        double off = from.length();
        if (off > COMES_IN) return false;
        stopMove(ctx);
        if (npc.isShieldRaised()) npc.setShieldRaised(false);
        Vec3 spot = off < 0.1 ? npc.position() : new Vec3(him.x + from.x / off * HITS_FROM, npc.getY(), him.z + from.z / off * HITS_FROM);
        if (off > HITS_FROM + 0.2 && npc.hurtTime == 0 && ClericActivity.hasFloor(ctx.level(), npc, spot)) glides(npc, spot, GOES_FOR);
        faces(npc);
        if (blowAt == 0 && off < HITS_FROM + 1.5) {
            blowAt = now + SWING_BEFORE;
            npc.startAttackAnimation(SWING);
        } else if (blowAt != 0 && now >= blowAt) {
            if (off <= HITS_FROM + 0.8) toller.hurt(npc.damageSources().mobAttack(npc), GuardSwordUtils.attackDamage(npc.getMainHandItem()));
            blowAt = 0;
        }
        return true;
    }

    /** One arrow at him, not at his bell. */
    private boolean shootsHim(Context ctx, long now, int left) {
        NpcEntity npc = ctx.npc();
        Vec3 him = toller.position().add(0, toller.getBbHeight() * 0.6, 0);
        int flies = Math.max(3, (int) Math.round(him.distanceTo(npc.getEyePosition()) / ARROW));
        if (blowAt == 0) {
            if (left < DRAWS + flies || !npc.hasLineOfSight(toller)) return false;
            blowAt = now + DRAWS + flies;
            npc.startWorkAnimation(VillagerAnimationState.AIM, ArcherActivity.drawAnimationSpeed(DRAWS));
        }
        stopMove(ctx);
        npc.getNavigation().stop();
        faces(npc);
        int until = (int) (blowAt - now);
        if (arrow == null && until <= flies && until > 0) looses(ctx, him, until);
        if (until > 0) return true;
        if (arrow != null) {
            dropArrow();
            toller.hurt(npc.damageSources().mobAttack(npc), ARROW_HURTS);
        }
        lowerBow(npc);
        blowAt = 0;
        return true;
    }

    /** False: it is not time yet, it keeps its place. */
    private boolean tries(Context ctx, TollerGuards.Try mine) {
        int left = (int) (mine.at() - ctx.level().getGameTime());
        if (left < -AFTER || left > 0 && !toller.clip().isToll()) {
            // Done, or somebody else was quicker.
            swung = false;
            dropArrow();
            lowerBow(ctx.npc());
            toller.guards().done(ctx.npc());
            return false;
        }
        return ctx.npc().getProfession() == Profession.ARCHER ? shoots(ctx, mine, left) : strikes(ctx, mine, left);
    }

    private boolean strikes(Context ctx, TollerGuards.Try mine, int left) {
        NpcEntity npc = ctx.npc();
        Vec3 bell = toller.bellPlace(), from = npc.position().subtract(bell).multiply(1, 0, 1);
        double off = from.length();
        Vec3 spot = off < 0.1 ? npc.position() : new Vec3(bell.x + from.x / off * STRIKES_FROM, npc.getY(), bell.z + from.z / off * STRIKES_FROM);
        if (left > (off - STRIKES_FROM) / GOES_FOR + 4) return false;
        stopMove(ctx);
        if (npc.isShieldRaised()) npc.setShieldRaised(false);
        if (left > 0 && npc.hurtTime == 0 && ClericActivity.hasFloor(ctx.level(), npc, spot)) glides(npc, spot, GOES_FOR);
        if (left >= 0) faces(npc);
        if (left <= SWING_BEFORE && !swung) {
            swung = true;
            npc.startAttackAnimation(SWING);
        }
        if (left == 0 && off <= REACHES && (toller.clip() == TollerClip.CHAIN_FALL ? Math.abs(bell.y - npc.getY()) < 3 : Math.abs(toller.getY() - npc.getY()) < 2.5)) toller.struckBy(npc, mine.isTrue());
        return true;
    }

    private boolean shoots(Context ctx, TollerGuards.Try mine, int left) {
        NpcEntity npc = ctx.npc();
        Vec3 bell = toller.bellPlace(), eye = npc.getEyePosition();
        int flies = Math.max(3, (int) Math.round(bell.distanceTo(eye) / ARROW));
        if (arrow == null && left > DRAWS + flies) return false;
        stopMove(ctx);
        npc.getNavigation().stop();
        faces(npc);
        if (!swung) {
            swung = true;
            npc.startWorkAnimation(VillagerAnimationState.AIM, ArcherActivity.drawAnimationSpeed(DRAWS));
        }
        if (arrow == null && left <= flies && left > 0) looses(ctx, bell, left);
        if (left == 0 && arrow != null) {
            dropArrow();
            toller.struckBy(npc, mine.isTrue());
        }
        return true;
    }

    /** An arrow off, to be at that place in so many ticks. Without one in the bag nothing flies. */
    private void looses(Context ctx, Vec3 aim, int ticks) {
        NpcEntity npc = ctx.npc();
        int slot = ArcherBowUtils.findPlainArrowSlot(npc.getInventory());
        if (slot < 0) return;
        ItemStack one = npc.getInventory().getSlot(slot).copyWithCount(1);
        arrow = ArcherBowUtils.fullDrawArrow(npc, one, npc.getMainHandItem(), (float) ARROW);
        arrow.setNoGravity(true);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        Vec3 way = aim.subtract(arrow.position());
        arrow.shoot(way.x, way.y, way.z, (float) (way.length() / ticks), 0);
        ctx.level().playSound(null, npc.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1, 1);
        ctx.level().addFreshEntity(arrow);
        npc.getInventory().reduceSlot(slot, 1);
    }

    /** It has no weight and hits nobody: left alone it would hang in the air for good. */
    private void dropArrow() {
        if (arrow != null) arrow.discard();
        arrow = null;
    }

    @Override
    public void stop(Context ctx) {
        NpcEntity npc = ctx.npc();
        letGo(npc);
        dropArrow();
        toller.guards().leave(npc, 0);
        stopMove(ctx);
        npc.setCombatReady(false);
        if (npc.isShieldRaised()) npc.setShieldRaised(false);
        lowerBow(npc);
    }

    private static void lowerBow(NpcEntity npc) {
        if (npc.getAnimation() == VillagerAnimationState.AIM) npc.setAnimation(VillagerAnimationState.IDLE);
    }
}
