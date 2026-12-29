package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.EveningSchedule;
import com.alex.test.village.brain.FleeActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.raid.RaidKidnap;
import com.alex.test.village.raid.toller.CallRules;
import com.alex.test.village.raid.toller.CurseRules;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.rescue.RescueRules;
import com.alex.test.village.villagers.guard.behavior.GuardActivity;
import com.alex.test.village.villagers.guard.behavior.GuardThreatEvents;
import com.alex.test.village.villagers.guard.alert.GuardThreatRules;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Knocked down, not dead: a villager a monster has just killed lies on the
 * ground for a while when a cleric could get to him, once a day each. The
 * cleric gets him up ({@link RescueMove}), guards stand over him, or his time
 * runs out and he dies of the blow that felled him, with the usual message,
 * loot and count. A cleric needs nobody: with a bottle left it drinks it and
 * gets up by itself. All numbers and choices are {@link RescueRules}.
 *
 * <p>Whom the Toller strikes down ({@link Toller}) always falls, however often and with no cleric about, and never dies of it: his time over,
 * he gets up by himself, weak.
 *
 * <p>It hangs on the villager ({@link NpcEntity#knockedDown()}) and is saved
 * with him: a world closed in those seconds opens with him still lying there
 * and the clock running on. His brain stands still meanwhile
 * ({@link VillagerModel#isBrainSuspended()}).
 */
public final class KnockedDown {

    private enum Phase { FALLING, LYING, TENDED, RISING }

    /** The day he last fell, on him. */
    /** Whoever lands this long after his blow at the latest was thrown by it. */
    private static final int THROWN_TICKS = 100;
    private static final String TAG_DAY = "ClericFellDay", TAG_TIME = "ClericFellAt";
    /** Whether he can be got at is looked at this often, and after no way was found to him that cleric leaves him for so long. */
    private static final int OPEN_LOOK_TICKS = 5, NO_WAY_TICKS = 100;
    private static final int FALL_TICKS = ClericMoves.whole(VillagerAnimationState.IDLE, VillagerAnimationState.DOWN_FALL);
    /** A cleric that has not been at work on him for this long is gone. */
    private static final int LET_GO_TICKS = 3;
    /** A cleric on its way to him keeps the others off for this long. */
    private static final int CLAIM_TICKS = 40;
    private static final int LOOK_TICKS = 10;
    private static final int ALONE_TICKS = 20 * 10;
    /** Guards farther off than this are not called to stand over him. */
    private static final double GUARD_CALL = 24.0;
    /** A monster this near to the one it is after is fighting him, an archer among them from farther; and a guard this near to the fallen stands over him. */
    private static final double BUSY_REACH = 3.5, BUSY_SHOT = 16.0, IN_PLACE = RescueRules.STAND_OUT + 1.5;
    /** Behind him, seen from the cleric: 14.5 and 2 of 16 pixels to a block (tools/cleric/CLAUDE.md). */
    private static final double AHEAD = 14.5 / 16.0, ASIDE = 2.0 / 16.0;
    private static final float TURN_SHARE = 0.25f;

    /** Everybody lying on the ground now, by body. Server thread. */
    private static final Map<UUID, KnockedDown> ALL = new HashMap<>();
    /** Dying for good right now: not caught again. */
    @Nullable private static NpcEntity lettingGo;

    private final NpcEntity body;
    private Phase phase = Phase.FALLING;
    private int ticks;
    /** How long his getting up takes: a little longer from lying there alone than out of a cleric's hands. */
    private int riseTicks;
    private int left = RescueRules.GROUND_TICKS;
    private float yaw;
    /** What felled him; null after a reload. */
    @Nullable private DamageSource blow;
    private long hitAt = Long.MIN_VALUE;
    private boolean leftAlone;
    /** A cleric with a bottle: gets up without help; and how long it has lain there. */
    private boolean byItself;
    /** The Toller struck him down, or he is cursed: he does not die of it. */
    private boolean spared;
    /** A player helping him up. */
    private final CallRules.Hold help = new CallRules.Hold(CurseRules.HELP_TICKS);
    private int lay;
    /** Ticks his village has been asleep around him. */
    private int alone;
    @Nullable private UUID claimedBy;
    /** Whether a cleric could kneel down beside him, as of {@code openAt}; and who found no way to him, until when. */
    private boolean open;
    private long openAt = Long.MIN_VALUE;
    private final Map<UUID, Long> noWay = new HashMap<>();
    private long claimedUntil, tendedAt;
    private final List<UUID> guards = new ArrayList<>();

    private KnockedDown(NpcEntity body, float yaw) {
        this.body = body;
        this.yaw = yaw;
    }

    // =========================================================================
    // Falling
    // =========================================================================

    /** After {@link GuardianAngel}, before the village forgets the dead. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onVillagerDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof NpcEntity npc) || npc == lettingGo || npc.knockedDown() != null) return;
        if (!(npc.level() instanceof ServerLevel level) || level.getServer() == null) return;
        if (npc instanceof MayorEntity || npc instanceof AbstractTravelerEntity || ClericCare.isPreview(npc) || RaidKidnap.isCaptive(npc)) return;
        DamageSource source = event.getSource();
        // The curse lets go of nobody that way: only a player who may hurt the village's people ends it for good.
        if (npc.isCursed() && !(source.getEntity() instanceof net.minecraft.world.entity.player.Player) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            cursedFalls(event, npc, level, source);
            return;
        }
        if (Toller.isBlowOfHis(source) || source.is(DamageTypeTags.IS_FALL) && wasThrownByToller(npc)) {
            struckDownByToller(event, npc, level, source);
            return;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !GuardThreatEvents.isBlowOfMonster(source)
                || npc.isInWaterOrBubble() || npc.isInLava() || !hasGround(level, npc)) return;
        VillageManager manager = GuardianAngel.residentManager(npc, level);
        VillagerModel model = manager == null ? null : manager.getModel(npc.getNpcId());
        if (model == null || model.brain() == null || !model.brain().mayBeHealedByCleric()) return;
        if (fellToday(npc)) return;
        NpcEntity cleric = clericFor(manager, npc);
        boolean byItself = helpsItself(npc, model.brain());
        if (cleric == null && !byItself) return;

        event.setCanceled(true);
        CompoundTag data = npc.getBrainData();
        data.putLong(TAG_DAY, EveningSchedule.dayIndex(level.getDayTime()));
        data.putLong(TAG_TIME, level.getGameTime());
        fall(level, manager, model, npc, source, byItself, false);
        model.brain().diary().log(VillagerDiary.ts(level) + " KNOCKED DOWN by " + source.getMsgId()
                + (cleric == null ? " (no other cleric; it has a bottle left)"
                : " (" + ClericCare.nameOf(cleric) + " is " + Math.round(cleric.distanceTo(npc)) + " blocks off)"));
        VillageDamageAlerts.announceKnockedDown(manager, level, npc, cleric == null);
    }

    /** The Toller throws it back now. */
    public static void thrownByToller(NpcEntity npc) {
        npc.thrownByTollerAt = npc.level().getGameTime();
    }

    private static boolean wasThrownByToller(NpcEntity npc) {
        return npc.level().getGameTime() - npc.thrownByTollerAt < THROWN_TICKS;
    }

    /** Nobody dies of the Toller's blow, and the one fall a day a cleric can save him from is not used up by it. Where nobody can lie he is left standing, barely. */
    private static void struckDownByToller(LivingDeathEvent event, NpcEntity npc, ServerLevel level, DamageSource source) {
        event.setCanceled(true);
        VillageManager manager = GuardianAngel.residentManager(npc, level);
        VillagerModel model = manager == null ? null : manager.getModel(npc.getNpcId());
        if (model == null || model.brain() == null || npc.isInWaterOrBubble() || npc.isInLava() || !hasGround(level, npc)) {
            npc.setHealth(1f);
            return;
        }
        fall(level, manager, model, npc, source, helpsItself(npc, model.brain()), true);
        model.brain().diary().log(VillagerDiary.ts(level) + " KNOCKED DOWN by the Toller");
        VillageDamageAlerts.announceStruckByToller(manager, level, npc, source.getEntity() instanceof com.alex.test.village.raid.toller.Risen);
    }

    /** A cursed one lies for a while and gets up as cursed as before. Nobody is told: it is no loss. */
    private static void cursedFalls(LivingDeathEvent event, NpcEntity npc, ServerLevel level, DamageSource source) {
        event.setCanceled(true);
        VillageManager manager = GuardianAngel.residentManager(npc, level);
        VillagerModel model = manager == null ? null : manager.getModel(npc.getNpcId());
        if (manager != null) com.alex.test.village.raid.TollerRaid.dropsBurden(manager, npc);
        // In lava or deep water it would stand at its last half heart for good: up on the bank with it.
        if (npc.isInWaterOrBubble() || npc.isInLava() || !hasGround(level, npc)) {
            BlockPos bank = null;
            for (BlockPos at : BlockPos.betweenClosed(npc.blockPosition().offset(-8, -3, -8), npc.blockPosition().offset(8, 6, 8))) {
                if ((bank == null || at.distSqr(npc.blockPosition()) < bank.distSqr(npc.blockPosition())) && com.alex.test.village.raid.RaidSpawner.standsFree(level, at)) bank = at.immutable();
            }
            if (bank != null) npc.moveTo(bank.getX() + 0.5, bank.getY(), bank.getZ() + 0.5, npc.getYRot(), 0f);
            npc.clearFire();
        }
        if (model == null || model.brain() == null || npc.isInWaterOrBubble() || npc.isInLava() || !hasGround(level, npc)) {
            npc.setHealth(1f);
            return;
        }
        fall(level, manager, model, npc, source, false, true);
        npc.knockedDown().left = CurseRules.DOWN_TICKS;
        com.alex.test.DynamicVillages.LOGGER.info("[Toller] cursed {} is struck down by {}", npc.getName().getString(), source.getEntity() == null ? source.getMsgId() : source.getEntity().getName().getString());
    }

    /** A player's mouse button is down on him. Only whom the Toller struck down gets up by it: his own blow was no deadly wound. */
    public void helpedBy(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.InteractionHand hand) {
        if (!spared || body.isCursed() || phase == Phase.RISING || phase == Phase.FALLING || !(body.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        boolean goingOn = help.isHeld(now), enough = help.press(player.getUUID(), now);
        if (!goingOn) player.displayClientMessage(com.alex.test.Tr.c("chat.dynamicvillages.toller.help_up", "Keep holding to help %s up.", body.getName()), true);
        if (!goingOn || now % 6 == 0) player.swing(hand, true);
        if (enough) rise(level, null);
    }

    private static void fall(ServerLevel level, VillageManager manager, VillagerModel model, NpcEntity npc, DamageSource source, boolean byItself, boolean spared) {
        KnockedDown down = new KnockedDown(npc, npc.getYRot());
        down.blow = source;
        down.byItself = byItself;
        down.spared = spared;
        npc.setHealth(1f);
        npc.clearFire();
        npc.removeEffect(MobEffects.WITHER);
        npc.stopRiding();
        npc.resetFallDistance();
        // Everything it was doing ends as when its chunk unloads; it lies there without a will of its own.
        model.brain().knockedDown(manager, level, npc);
        model.stopMoving();
        npc.setRunning(false);
        npc.setShieldRaised(false);
        npc.setKnockedDown(down);
        ALL.put(npc.getUUID(), down);
        down.yaw = down.wayToLie(level);
        down.show(VillagerAnimationState.DOWN_FALL);
        down.showSeconds();
        down.turnMonstersAway(level);
    }

    /** The nearest cleric that would come and could be here in time; null for none. */
    @Nullable
    private static NpcEntity clericFor(VillageManager manager, NpcEntity fallen) {
        NpcEntity best = null;
        double nearest = Double.MAX_VALUE;
        for (VillagerModel model : manager.getVillagers()) {
            NpcEntity cleric = model.puppet();
            if (cleric == null || cleric == fallen || !cleric.isAlive() || !mayRescue(cleric)) continue;
            double dist = cleric.distanceTo(fallen), counts = dist + (cleric.isSleeping() ? RescueRules.ASLEEP_FARTHER : 0);
            if (counts < nearest && RescueRules.isNearEnough(dist, cleric.isSleeping())) {
                nearest = counts;
                best = cleric;
            }
        }
        return best;
    }

    /** A cleric needs no other one: it has the bottles on it. */
    private static boolean helpsItself(NpcEntity fallen, VillagerBrain brain) {
        return ClericCallOut.fieldMedic(fallen)
                && ClericCare.settings(fallen).getBool(com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema.RESCUE_FALLEN)
                && ClericBottles.left(fallen, brain.clericSkillLevel()) > 0;
    }

    /** Drinks and gets up, once nothing free to strike it is near. */
    private boolean getsUpByItself(ServerLevel level, VillageManager manager) {
        if (!byItself || phase != Phase.LYING || lay++ < RescueRules.BY_ITSELF_TICKS || Math.floorMod(lay, 5) != 0 || !mayGoIn(level, manager)) return false;
        VillagerBrain brain = ClericCare.brainOf(manager, body);
        if (brain == null || !ClericBottles.take(body, brain.clericSkillLevel(), ClericBottles.isPotionNext(body, brain.clericSkillLevel(), true))) return false;
        level.playSound(null, body.getX(), body.getY(), body.getZ(), net.minecraft.sounds.SoundEvents.GENERIC_DRINK, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1f);
        rise(level, null);
        brain.diary().log(VillagerDiary.ts(level) + " KNOCKED DOWN: drank a bottle of its own and got up");
        VillageDamageAlerts.announceGotUp(manager, level, body);
        return true;
    }

    /** Whether he fell today and was got up again: he stays in a sick bed until the next morning ({@link SickBeds}). */
    public static boolean fellToday(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        long now = npc.level().getGameTime();
        return data.contains(TAG_DAY) && RescueRules.isSameDay(data.getLong(TAG_DAY), EveningSchedule.dayIndex(npc.level().getDayTime()),
                data.contains(TAG_TIME) ? data.getLong(TAG_TIME) : now, now);
    }

    /** A cleric that goes out to somebody on the ground: allowed to, not on the ground itself, and fit. Asleep it is woken ({@link #clericFor}). */
    static boolean mayRescue(NpcEntity cleric) {
        return ClericCallOut.fieldMedic(cleric)
                && ClericCare.settings(cleric).getBool(com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema.RESCUE_FALLEN)
                && cleric.knockedDown() == null && !RaidKidnap.isCaptive(cleric) && ClericCallOut.healthy(cleric, false);
    }

    private static boolean hasGround(ServerLevel level, NpcEntity npc) {
        return npc.onGround() || !level.noBlockCollision(npc, npc.getBoundingBox().expandTowards(0, -4, 0));
    }

    /** The way he turns as he falls: so that the cleric has room to kneel behind him, and he himself to lie; as little as possible. */
    private float wayToLie(ServerLevel level) {
        float now = body.getYRot();
        Float kneelOnly = null;
        for (int i = 0; i < 16; i++) {
            float to = now + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 22.5f;
            if (placeBehind(level, to) == null) continue;
            if (kneelOnly == null) kneelOnly = to;
            Vec3 along = Vec3.directionFromRotation(0, to + 90).scale(0.9);
            AABB flat = AABB.ofSize(body.position().add(0, 0.3, 0), 0.5, 0.4, 0.5);
            if (level.noBlockCollision(body, flat.move(along)) && level.noBlockCollision(body, flat.move(along.scale(-1)))) return to;
        }
        return kneelOnly == null ? now : kneelOnly;
    }

    /** Where the cleric kneels when he lies turned {@code to}; null when there is no room. */
    @Nullable
    private Vec3 placeBehind(ServerLevel level, float to) {
        Vec3 ahead = Vec3.directionFromRotation(0, to), right = Vec3.directionFromRotation(0, to + 90);
        Vec3 at = body.position().subtract(ahead.scale(AHEAD)).subtract(right.scale(ASIDE));
        // A step up or down beside him will do: stairs, a slab, a path.
        for (double up : new double[]{0, 0.0625, -0.0625, 0.5, -0.5}) {
            Vec3 there = at.add(0, up, 0);
            if (canStandAt(level, body, there, body.position())) return there;
        }
        return null;
    }

    /** Room for somebody on his feet at {@code at}, floor under him, and nothing between him and the one on the ground. */
    public static boolean canStandAt(ServerLevel level, NpcEntity who, Vec3 at, Vec3 fallen) {
        // Not by who's own box: lying, it is a low one.
        AABB stands = AABB.ofSize(at.add(0, 0.975, 0), 0.6, 1.95, 0.6).deflate(0.01);
        return level.noBlockCollision(who, stands) && !level.noBlockCollision(who, stands.move(0, -0.12, 0))
                && level.getFluidState(BlockPos.containing(at)).isEmpty() && Tending.isOpenBetween(level, who, at, fallen);
    }

    // =========================================================================
    // On the ground
    // =========================================================================

    /** Every tick of his body. */
    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        ALL.put(body.getUUID(), this);
        // A burning zombie and a wither skeleton add theirs after the blow that felled him: it would hurt him when he is up again.
        if (phase == Phase.FALLING || phase == Phase.RISING) {
            body.clearFire();
            body.removeEffect(MobEffects.WITHER);
        }
        hold();
        ticks++;
        if (phase == Phase.RISING) {
            if (ticks >= riseTicks) onHisFeet();
            return;
        }
        VillageManager manager = GuardianAngel.residentManager(body, level);
        // His village is still waking up (a world just opened), or everybody has left: its cleric and guards stand
        // still, so his clock does too. Nobody dies in a village nobody is in: after a while he gets up by himself.
        if (manager == null || manager.isDormantOrReconciling() && !manager.raids().inProgress()) {
            if (++alone > ALONE_TICKS) rise(level, null);
            return;
        }
        alone = 0;
        if (phase == Phase.FALLING && ticks >= FALL_TICKS) next(Phase.LYING, VillagerAnimationState.DOWN_HOLD);
        if (phase == Phase.TENDED && now - tendedAt > LET_GO_TICKS) next(Phase.LYING, VillagerAnimationState.DOWN_HOLD);
        if (getsUpByItself(level, manager)) return;
        if ((phase != Phase.TENDED || !RescueRules.CLOCK_STOPS_FOR_CLERIC) && !help.isHeld(now)) left--;
        if (left <= 0) {
            if (spared) {
                boolean was = body.isCursed();
                if (!was) com.alex.test.village.raid.TollerRaid.leftLying(manager, body);
                rise(level, null);
                body.setHealth(body.isCursed() ? body.getMaxHealth() : Math.min(body.getMaxHealth(), RescueRules.SPARED_HEALTH));
            } else die(level);
            return;
        }
        showSeconds();
        if (Math.floorMod(now + body.getId(), LOOK_TICKS) == 0) {
            turnMonstersAway(level);
            placeGuards(level, manager);
            // The ground may have changed since he fell (a creeper beside him): then he comes to lie another way.
            if (phase != Phase.TENDED && placeBehind(level, yaw) == null) yaw = wayToLie(level);
        }
    }

    private void hold() {
        body.holdStillForAnimation();
        body.getMoveControl().setWantedPosition(body.getX(), body.getY(), body.getZ(), 0);
        body.setTarget(null);
        if (phase != Phase.RISING && body.getHealth() != 1f) body.setHealth(1f);
        float off = Mth.wrapDegrees(yaw - body.getYRot());
        float turned = Math.abs(off) < 0.5f ? yaw : body.getYRot() + off * TURN_SHARE;
        body.setYRot(turned);
        body.setYBodyRot(turned);
        body.setYHeadRot(turned);
        // Whatever else sets a pose: he lies there.
        if (body.getAnimation() != shown()) body.startWorkAnimation(shown(), 1f);
    }

    private VillagerAnimationState shown() {
        return switch (phase) {
            case FALLING -> VillagerAnimationState.DOWN_FALL;
            case LYING -> VillagerAnimationState.DOWN_HOLD;
            case TENDED -> VillagerAnimationState.DOWN_TENDED;
            case RISING -> VillagerAnimationState.DOWN_UP;
        };
    }

    private void next(Phase to, VillagerAnimationState state) {
        phase = to;
        ticks = 0;
        show(state);
    }

    private void show(VillagerAnimationState state) {
        body.startWorkAnimation(state, 1f);
    }

    private void showSeconds() {
        body.showDownSeconds(phase == Phase.RISING ? -1 : Math.max(1, Mth.ceil(left / 20f)));
    }

    /** Nothing hurts him down here: a monster's blow takes some of his time instead. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof NpcEntity npc) || npc.level().isClientSide) return;
        KnockedDown down = npc.knockedDown();
        if (down == null) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            // /kill or the void: gone for good.
            down.forget();
            return;
        }
        event.setCanceled(true);
        // A player's sword goes past him: it was meant for the one standing over him.
        // Nor do fire, wither, a wall he lies in: each tick of them counted as a blow, and half his time was gone (12-28).
        if (down.phase == Phase.RISING || !GuardThreatEvents.isBlowOfMonster(source)) return;
        down.hit(source);
    }

    private void hit(DamageSource source) {
        long now = body.level().getGameTime();
        if (hitAt != Long.MIN_VALUE && now - hitAt < RescueRules.HIT_PAUSE_TICKS) return;
        hitAt = now;
        left = RescueRules.afterHit(left);
        body.level().broadcastDamageEvent(body, source);
        blow = source;
    }

    /** His time is up: dead of the blow that felled him, for everybody as if it had just fallen. */
    private void die(ServerLevel level) {
        DamageSource of = blow == null ? body.damageSources().generic() : blow;
        VillageManager manager = GuardianAngel.residentManager(body, level);
        VillagerBrain brain = manager == null ? null : ClericCare.brainOf(manager, body);
        if (brain != null) brain.diary().log(VillagerDiary.ts(level) + " KNOCKED DOWN: nobody came in time");
        forget();
        body.getCombatTracker().recordDamage(of, 1f);
        body.setHealth(0f);
        lettingGo = body;
        try {
            body.die(of);
        } finally {
            lettingGo = null;
        }
        // A master cleric's save at the last moment (GuardianAngel): he is alive and on his feet.
        if (body.isAlive()) body.setAnimation(VillagerAnimationState.IDLE);
    }

    private void forget() {
        ALL.remove(body.getUUID(), this);
        body.setKnockedDown(null);
    }

    // =========================================================================
    // The cleric
    // =========================================================================

    /** The one of the fallen {@code cleric} should go to now, or null. */
    @Nullable
    static KnockedDown callFor(NpcEntity cleric, VillageManager manager) {
        if (ALL.isEmpty() || !mayRescue(cleric)) return null;
        long now = cleric.level().getGameTime();
        List<KnockedDown> can = new ArrayList<>();
        for (KnockedDown one : lying(cleric.level())) {
            if (one.body == cleric || one.body.isCursed() || one.phase == Phase.RISING || manager.getModel(one.body.getNpcId()) == null) continue;
            if (one.claimedBy != null && !one.claimedBy.equals(cleric.getUUID()) && now < one.claimedUntil) continue;
            if (now < one.noWay.getOrDefault(cleric.getUUID(), Long.MIN_VALUE)) continue;
            // Only the one that is nearest gets out of its bed for him, and not from the far end of the town.
            if (cleric.isSleeping() && clericFor(manager, one.body) != cleric) continue;
            can.add(one);
        }
        if (can.isEmpty()) return null;
        // With one alone it waits near by for the way to him; of several it takes one it can get at.
        List<RescueRules.Fallen> as = new ArrayList<>();
        for (KnockedDown one : can) {
            as.add(new RescueRules.Fallen(one.left, RescueRules.routeTicks(cleric.distanceTo(one.body)),
                    can.size() == 1 || one.isOpen((ServerLevel) cleric.level(), manager)));
        }
        int i = RescueRules.pickFallen(as);
        return i < 0 ? null : can.get(i);
    }

    /** Whether a cleric of {@code manager}'s village is wanted by somebody on the ground. */
    static boolean anybodyDown(VillageManager manager, ServerLevel level) {
        if (ALL.isEmpty()) return false;
        for (KnockedDown one : lying(level)) if (!one.body.isCursed() && manager.getModel(one.body.getNpcId()) != null) return true;
        return false;
    }

    private boolean isOpen(ServerLevel level, VillageManager manager) {
        long now = level.getGameTime();
        if (openAt == Long.MIN_VALUE || now < openAt || now - openAt >= OPEN_LOOK_TICKS) {
            openAt = now;
            open = mayGoIn(level, manager) && kneelPlace(level) != null;
        }
        return open;
    }

    /** It could not walk to him: it does something else for a while, instead of setting out every second. */
    void foundNoWay(NpcEntity cleric) {
        noWay.put(cleric.getUUID(), cleric.level().getGameTime() + NO_WAY_TICKS);
    }

    /** It gives up on him or is done: another cleric may come. */
    void release(NpcEntity cleric) {
        if (cleric.getUUID().equals(claimedBy)) claimedBy = null;
    }

    void claim(NpcEntity cleric) {
        claimedBy = cleric.getUUID();
        claimedUntil = cleric.level().getGameTime() + CLAIM_TICKS;
    }

    NpcEntity body() { return body; }

    /** Still on the ground, and not on his way up. */
    boolean isWaiting() { return body.knockedDown() == this && body.isAlive() && !body.isRemoved() && phase != Phase.RISING; }

    boolean hasFallen() { return phase != Phase.FALLING; }

    /** Where the cleric kneels, facing {@link #kneelYaw()}; null while there is no room. */
    @Nullable
    Vec3 kneelPlace(ServerLevel level) { return placeBehind(level, yaw); }

    float kneelYaw() { return yaw; }

    /** Whether the cleric may kneel down beside him now ({@link RescueRules#mayGoIn}). */
    boolean mayGoIn(ServerLevel level, VillageManager manager) {
        double nearest = Double.MAX_VALUE, busy = Double.MAX_VALUE;
        for (Mob mob : monstersNear(level, manager, RescueRules.CLEAR + 1)) {
            double dist = mob.distanceTo(body);
            if (isBusyWithAnother(mob)) busy = Math.min(busy, dist);
            else nearest = Math.min(nearest, dist);
        }
        return RescueRules.mayGoIn(nearest, busy, isGuarded(level));
    }

    /** In a fight, hand to hand or shooting, with somebody other than him and his cleric. */
    private boolean isBusyWithAnother(Mob mob) {
        LivingEntity target = mob.getTarget();
        double reach = mob instanceof net.minecraft.world.entity.monster.RangedAttackMob ? BUSY_SHOT : BUSY_REACH;
        return target != null && target.isAlive() && target != body && !target.getUUID().equals(claimedBy)
                && !(target instanceof NpcEntity npc && (npc.knockedDown() != null || npc.getProfession() == com.alex.test.village.villagers.core.Profession.CLERIC))
                && target.distanceToSqr(mob) < reach * reach;
    }

    /** He is being worked on; asked every tick by the cleric that does it. */
    void tend(NpcEntity cleric) {
        tendedAt = body.level().getGameTime();
        claim(cleric);
        if (phase == Phase.LYING) next(Phase.TENDED, VillagerAnimationState.DOWN_TENDED);
    }

    /** Pulled up by {@code cleric}, or getting up by himself. Safe from here on. */
    void rise(ServerLevel level, @Nullable NpcEntity cleric) {
        riseTicks = ClericMoves.whole(shown(), VillagerAnimationState.DOWN_UP);
        next(Phase.RISING, VillagerAnimationState.DOWN_UP);
        guards.clear();
        body.setHealth(Math.min(body.getMaxHealth(), RescueRules.UP_HEALTH));
        showSeconds();
        if (cleric == null) return;
        VillageManager manager = GuardianAngel.residentManager(body, level);
        VillagerBrain brain = manager == null ? null : ClericCare.brainOf(manager, body);
        if (brain != null) {
            brain.rememberAndShow(MemoryTopic.CARED_FOR, ThoughtIcon.EMOTE_RELIEF, 60, level);
            brain.useStarvingHeal("rescued by " + ClericCare.nameOf(cleric), level);
            brain.diary().log(VillagerDiary.ts(level) + " KNOCKED DOWN: " + ClericCare.nameOf(cleric) + " got it up again");
        }
        if (manager != null) VillageDamageAlerts.announceRescued(manager, level, cleric, body);
    }

    private void onHisFeet() {
        forget();
        body.setAnimation(VillagerAnimationState.IDLE);
        if (body.getProfession().isDefender() || !(body.level() instanceof ServerLevel level)) return;
        // Indoors, before it is caught again; a defender goes to be bandaged by itself (GuardActivity).
        Mob near = ClericCallOut.nearestMonster(level, body, 24.0);
        VillageManager manager = GuardianAngel.residentManager(body, level);
        VillagerBrain brain = manager == null ? null : ClericCare.brainOf(manager, body);
        if (near != null && brain != null) brain.forceActivity(FleeActivity.toShelter(near, ClericBalance.RUN_SPEED));
    }

    // =========================================================================
    // Monsters and guards around him
    // =========================================================================

    /** Whether a monster may go for {@code target}: one on the ground only while nobody stands near him. */
    public static boolean mayBeAttacked(@Nullable LivingEntity target) {
        return !(target instanceof NpcEntity npc) || !npc.isCursed() && (npc.knockedDown() == null || !npc.knockedDown().isLeftAlone());
    }

    /** Monsters pass him by, as if he were dead: he is on his way up, or there is somebody on his feet near. */
    public boolean isLeftAlone() { return leftAlone || phase == Phase.RISING; }

    /** Seen by the monster or not: behind a corner there is one more house, and they finished him off there while five stood around it (measured 12-26). */
    private boolean somebodyStandsNear() {
        double r = RescueRules.TURN_AWAY;
        return !body.level().getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(r, 6, r),
                who -> who != body && who.isAlive() && who.distanceToSqr(body) < r * r
                        && (who instanceof NpcEntity npc && npc.knockedDown() == null && !npc.isSleeping() && !(npc instanceof MayorEntity)
                                || who instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()
                                || who instanceof IronGolem || com.alex.test.village.golem.VillageSnowGolem.isOurs(who))).isEmpty();
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (ALL.isEmpty() || event.getEntity().level().isClientSide
                || mayBeAttacked(event.getNewAboutToBeSetTarget())) return;
        event.setNewAboutToBeSetTarget(null);
        // The goal that picked him would hold on to him, and no other goal would get to look for somebody else.
        if (event.getEntity() instanceof Mob mob) stopLooking(mob);
    }

    private static void stopLooking(Mob mob) {
        for (WrappedGoal goal : mob.targetSelector.getAvailableGoals()) if (goal.isRunning()) goal.stop();
    }

    /** Those still after him go for somebody on his feet, if there is one near. */
    private void turnMonstersAway(ServerLevel level) {
        leftAlone = somebodyStandsNear();
        if (!isLeftAlone()) return;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(24, 8, 24), m -> m.isAlive() && m.getTarget() == body)) {
            stopLooking(mob);
            mob.setTarget(null);
        }
    }

    private List<Mob> monstersNear(ServerLevel level, VillageManager manager, double radius) {
        return level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(radius, 4, radius),
                m -> m.isAlive() && m.distanceToSqr(body) < radius * radius && GuardThreatRules.isHostileMonster(manager, m)
                        && !ClericCare.isOnAnotherFloor(m, body));
    }

    /** Who stands over him: enough of them, the ones that can be spared, and another one for whoever has had enough. */
    private void placeGuards(ServerLevel level, VillageManager manager) {
        int up = 0, elsewhere = 0;
        List<NpcEntity> free = new ArrayList<>();
        List<RescueRules.Guard> as = new ArrayList<>();
        Map<UUID, LivingEntity> foes = new HashMap<>();
        for (VillagerModel model : manager.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !npc.getProfession().isDefender() || npc.knockedDown() != null || npc.isSleeping()) continue;
            up++;
            KnockedDown over = guardedBy(npc);
            if (over != null && over != this) elsewhere++;
            GuardActivity work = model.brain().currentActivity() instanceof GuardActivity g ? g : null;
            boolean fit = work != null && !work.isFallingBack() && !Tending.isPatient(npc);
            if (over == this && (!fit || npc.getHealth() < npc.getMaxHealth() * RescueRules.RELIEVED_AT)) guards.remove(npc.getUUID());
            if (work != null && work.foe() != null) foes.put(npc.getUUID(), work.foe());
            if (over == null && fit && npc.distanceToSqr(body) < GUARD_CALL * GUARD_CALL) free.add(npc);
        }
        guards.removeIf(id -> !(level.getEntity(id) instanceof NpcEntity npc) || !npc.isAlive() || npc.knockedDown() != null);
        int wanted = RescueRules.standersWanted(monstersNear(level, manager, RescueRules.NEAR).size(), up, elsewhere);
        while (guards.size() > wanted) guards.remove(guards.size() - 1);
        while (guards.size() < wanted && !free.isEmpty()) {
            as.clear();
            for (NpcEntity npc : free) {
                LivingEntity foe = foes.get(npc.getUUID());
                boolean another = foe == null;
                for (Map.Entry<UUID, LivingEntity> e : foes.entrySet()) another |= e.getValue() == foe && !e.getKey().equals(npc.getUUID());
                as.add(new RescueRules.Guard(npc.distanceTo(body), npc.getHealth() / npc.getMaxHealth(), another));
            }
            int i = RescueRules.pickStander(as);
            if (i < 0) break;
            NpcEntity guard = free.remove(i);
            guards.add(guard.getUUID());
            VillagerBrain brain = ClericCare.brainOf(manager, guard);
            if (brain != null) brain.diary().log(VillagerDiary.ts(level) + " GUARD stands over " + ClericCare.nameOf(body));
        }
    }

    /** Somebody stands in his place over him. */
    boolean isGuarded(ServerLevel level) {
        for (UUID id : guards) if (level.getEntity(id) instanceof NpcEntity npc && npc.isAlive() && npc.distanceToSqr(body) < IN_PLACE * IN_PLACE) return true;
        return false;
    }

    /** The one {@code guard} stands over, or null. */
    @Nullable
    public static KnockedDown guardedBy(NpcEntity guard) {
        if (ALL.isEmpty()) return null;
        for (KnockedDown one : lying(guard.level())) if (one.guards.contains(guard.getUUID())) return one;
        return null;
    }

    /** For the guard over him: the nearest monster to him, or null. */
    @Nullable
    public LivingEntity nearestMonster(ServerLevel level, VillageManager manager, double radius) {
        LivingEntity best = null;
        double least = Double.MAX_VALUE;
        for (Mob mob : monstersNear(level, manager, radius)) {
            double dist = mob.distanceToSqr(body);
            if (dist < least) {
                least = dist;
                best = mob;
            }
        }
        return best;
    }

    public Vec3 position() { return body.position(); }

    /** {@code shooter} aims at somebody on the ground, at the cleric on its way to him, or at a guard over him. */
    public static boolean isAimedThere(Mob shooter) {
        LivingEntity target = ALL.isEmpty() ? null : shooter.getTarget();
        if (target == null) return false;
        UUID id = target.getUUID();
        for (KnockedDown one : lying(shooter.level())) {
            if (one.body == target || id.equals(one.claimedBy) || one.guards.contains(id)) return true;
        }
        return false;
    }

    /** A monster near somebody on the ground: guards see to it first ({@code GuardAlertSystem}). */
    public static boolean isNearFallen(LivingEntity monster) {
        if (ALL.isEmpty()) return false;
        for (KnockedDown one : lying(monster.level())) {
            if (one.phase != Phase.RISING && one.body.distanceToSqr(monster) < RescueRules.NEAR * RescueRules.NEAR) return true;
        }
        return false;
    }

    /** Everybody on the ground in {@code level}, without those whose bodies have gone (unloaded, removed). */
    private static List<KnockedDown> lying(net.minecraft.world.level.Level level) {
        List<KnockedDown> here = new ArrayList<>();
        for (Iterator<KnockedDown> it = ALL.values().iterator(); it.hasNext(); ) {
            KnockedDown one = it.next();
            if (one.body.isRemoved() || one.body.knockedDown() != one) it.remove();
            else if (one.body.level() == level) here.add(one);
        }
        return here;
    }

    /** The server stops: the next world starts with nobody. */
    public static void clearAll() {
        ALL.clear();
    }

    // =========================================================================
    // Saving
    // =========================================================================

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Left", left);
        tag.putFloat("Yaw", yaw);
        tag.putBoolean("Rising", phase == Phase.RISING);
        tag.putBoolean("ByItself", byItself);
        tag.putBoolean("Spared", spared);
        tag.putLong("At", body.level().getGameTime());
        return tag;
    }

    /** Saved this long ago, somebody has got him up: nobody comes back days later to one who still has seconds to live. */
    private static final int LONG_AGO_TICKS = 1200;

    /** From a saved body; one who was on his way up is up, and so is one from {@link #LONG_AGO_TICKS} ago (his chunk was away). */
    @Nullable
    public static KnockedDown load(NpcEntity body, CompoundTag tag) {
        if (tag.getBoolean("Rising")) return null;
        if (tag.contains("At") && body.level().getGameTime() - tag.getLong("At") > LONG_AGO_TICKS) {
            body.setHealth(Math.min(body.getMaxHealth(), RescueRules.UP_HEALTH));
            return null;
        }
        KnockedDown down = new KnockedDown(body, tag.getFloat("Yaw"));
        down.left = Mth.clamp(tag.getInt("Left"), 1, RescueRules.GROUND_TICKS);
        down.phase = Phase.LYING;
        down.byItself = tag.getBoolean("ByItself");
        down.spared = tag.getBoolean("Spared");
        return down;
    }
}
