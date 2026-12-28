package com.alex.test.village.brain;

import com.alex.test.ModItems;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.alex.test.village.brain.TavernLifeBalance.*;

/**
 * What a tavern guest does while settled there (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md).
 * One per {@link EveningActivity} in TAVERN mode, ticked once the guest has sat down or found its standing spot.
 * A chat or a meal replaces that activity, so this starts afresh after one.
 *
 * <p>Round 1: the tankard. An adult guest holds a wooden tankard, a display-only prop in the main hand
 * ({@link NpcEntity#holdDisplayItem}): never dropped, never in the pack. It is renewed every
 * {@link #RENEW_TICKS} for {@link #HOLD_TICKS}, so it is gone within 2 s once nothing renews it (the guest
 * leaves, goes to a meal; a tavern chat renews it, {@link #renewInChat}). While eating the main hand is not
 * drawn anyway (HeldItemGeoLayer); a dance puts it away at once ({@link #putAway}). Children get none.
 *
 * <p>Rounds 2 and 3: small doings. Every 15-40 s ({@link TavernLifeBalance}) the guest picks one: sip, look at the
 * drink, laugh, tell a story (those two only with someone within 3 blocks), lean back or head in hand (moods of
 * 20-60 s on a chair, then a sit-up clip), yawn, doze (on a chair, late in the stay, a few per tavern). Sociable
 * villagers laugh and tell more, quiet ones look and sit in moods more; children only laugh and yawn. Nothing new
 * starts in the last 10 s before the guest leaves, and a mood ends by then. The first wait is spread by the
 * villager's id, so a room never moves together. The clips play through the gesture controller like a chat
 * gesture (seated or standing variant), only when the guest is doing nothing else ({@link #mayStart}). The
 * swallow and the laugh have a soft sound, softer near a sleeper.
 */
public final class TavernLife {

    /** How often a settled guest's tankard is renewed (staggered by the villager's id). */
    static final int RENEW_TICKS = 20;
    /** How long one renewal keeps it in hand: it is gone this long after the renewals stop. */
    public static final int HOLD_TICKS = 40;

    /** Dozes per tavern tonight: venue id -> {day number, count}. Server thread only; in memory only. */
    private static final Map<UUID, long[]> DOZES = new HashMap<>();

    /** Game time of the next doing; -1 until the guest has settled. */
    private long nextAt = -1;
    /** The last doing this guest picked by itself: never picked twice in a row (12-21 plan R2). */
    @Nullable private VillagerAnimationState lastPick;
    /** The doing under way is a reaction to someone else's (R3): it sets off no reactions itself. */
    private boolean reacting;
    /** The doing under way and when it started, for its sound; null when none. */
    @Nullable private VillagerAnimationState playing;
    private long playStart;
    /** When the mood under way ends (lean back, head in hand). */
    private long moodEndsAt;
    /** R6: the yaw the guest holds while leaning on a counter (the counter on its left). */
    private float leanYaw;
    /** What the guest showed before the doing (CHAIR_SIT is put back after it on a chair). */
    private VillagerAnimationState before = VillagerAnimationState.IDLE;

    void tick(Activity.Context ctx, Building venue) {
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        if (Math.floorMod(now + npc.getUUID().hashCode(), RENEW_TICKS) == 0) holdTankard(npc, now + HOLD_TICKS);
        TavernMoments.tick(ctx, venue);
        tickDoings(ctx, venue, now);
        if (playing == null) {   // R3 (12-21): an arm wrestle close by draws the eyes
            net.minecraft.world.phys.Vec3 bout = TavernMoments.boutNear(npc, now, WATCH_RADIUS);
            if (bout != null && npc.headReaches(bout.x, bout.z)) {
                npc.getLookControl().setLookAt(bout.x, bout.y, bout.z, 30f, 30f);
                npc.showLook();
            }
        }
    }

    /** The evening activity ends (a chat, a meal, leaving): a doing or mood still showing stops now. */
    void stop(NpcEntity npc) {
        if (isTavernDoing(npc.getAnimation())) {
            npc.setAnimation(npc.isChairSeated() && before == VillagerAnimationState.CHAIR_SIT
                    ? VillagerAnimationState.CHAIR_SIT : VillagerAnimationState.IDLE);
        }
        TavernMoments.done(npc);
        npc.stopLooking();
        playing = null;
    }

    private void tickDoings(Activity.Context ctx, Building venue, long now) {
        NpcEntity npc = ctx.npc();
        long untilLeave = untilLeave(ctx);
        if (playing != null) {
            long t = now - playStart;
            if (playing == VillagerAnimationState.TAVERN_SIP && t == SIP_SWALLOW_TICK)
                sound(ctx, SoundEvents.GENERIC_DRINK, SIP_VOLUME, 0.9f + npc.getRandom().nextFloat() * 0.2f);
            if (playing == VillagerAnimationState.TAVERN_LAUGH && t == LAUGH_SOUND_TICK) {
                sound(ctx, SoundEvents.VILLAGER_CELEBRATE, LAUGH_VOLUME, LAUGH_PITCH + npc.getRandom().nextFloat() * 0.15f);
                if (!reacting) TavernReactions.laughed(ctx.level(), npc, now);   // R3: laughter spreads (a reaction's does not)
            }
            if (playing == VillagerAnimationState.TAVERN_STORY && t == STORY_REACT_TICK && !reacting)
                TavernReactions.storyEnds(ctx.level(), npc, now);
            if (playing == VillagerAnimationState.TAVERN_DICE_WIN && t == DICE_CHEER_TICK)
                TavernReactions.diceWin(ctx.level(), npc, now);
            if (playing == VillagerAnimationState.TAVERN_TOAST && t == TOAST_SWALLOW_TICK)
                sound(ctx, SoundEvents.GENERIC_DRINK, SIP_VOLUME, 0.9f + npc.getRandom().nextFloat() * 0.2f);
            if (playing == VillagerAnimationState.TAVERN_TOAST && t == TOAST_RAISE_TICK && ctx.brain() != null
                    && ctx.brain().personality().sociability >= TOAST_CHEER_SOCIABILITY && npc.getRandom().nextInt(TOAST_CHEER_CHANCE) == 0)
                sound(ctx, SoundEvents.VILLAGER_CELEBRATE, TOAST_CHEER_VOLUME, 1.0f + npc.getRandom().nextFloat() * 0.15f);   // a cheer out loud
            if (isCheers(playing) && t == CHEERS_SWALLOW_TICK)
                sound(ctx, SoundEvents.GENERIC_DRINK, SIP_VOLUME, 0.9f + npc.getRandom().nextFloat() * 0.2f);
            if (playing == VillagerAnimationState.TAVERN_CHEERS_STAND && t == CHEERS_CLINK_TICK) TavernMoments.clink(ctx.level(), npc,
                    CLINK_VOLUME * (EveningActivity.sleeperNear(ctx, npc.blockPosition(), EveningActivity.SLEEPER_QUIET_RADIUS) ? NEAR_SLEEPER_VOLUME : 1f));
            if (playing == VillagerAnimationState.TAVERN_COUNTER_LEAN && t >= COUNTER_LOOP_START_TICKS
                    && (t - COUNTER_LOOP_START_TICKS) % COUNTER_LOOP_TICKS == COUNTER_SWALLOW_TICK)
                sound(ctx, SoundEvents.GENERIC_DRINK, SIP_VOLUME, 0.9f + npc.getRandom().nextFloat() * 0.2f);
            if (playing == VillagerAnimationState.TAVERN_WRESTLE_WIN && t == WRESTLE_SLAM_TICK) {   // R7: the loser's hand hits the table
                sound(ctx, SoundEvents.WOOD_HIT, WRESTLE_SLAM_VOLUME, 0.7f + npc.getRandom().nextFloat() * 0.1f);
                TavernReactions.slam(ctx.level(), npc, now);   // R3: the onlookers clap or raise
            }
            if (playing == VillagerAnimationState.TAVERN_WRESTLE_WIN && t == WRESTLE_CHEER_TICK)
                sound(ctx, SoundEvents.VILLAGER_CELEBRATE, WRESTLE_CHEER_VOLUME, 1.0f + npc.getRandom().nextFloat() * 0.15f);
            if (TavernDice.isDice(playing)) TavernDice.sounds(ctx.level(), npc, playing, t,
                    () -> EveningActivity.sleeperNear(ctx, npc.blockPosition(), EveningActivity.SLEEPER_QUIET_RADIUS));
            if (npc.getAnimation() == playing) {
                if (isCheers(playing)) TavernMoments.playing(npc);
                if (playing == VillagerAnimationState.TAVERN_WRESTLE) {   // R7: both guests switch to the ending on one tick
                    if (!TavernMoments.playing(npc.getUUID())) {   // the other one was called away: no win over an empty chair
                        sitBack(npc);
                        return;
                    }
                    VillagerAnimationState end = TavernMoments.wrestleEnd(npc, now);
                    if (end != null) {
                        npc.setAnimation(end);
                        playing = end;
                        playStart = now;
                    }
                    return;
                }
                if (TavernDice.isDice(playing)) {   // R8: the game says what every player does, all on the same ticks
                    VillagerAnimationState next = TavernDice.stateNow(npc, now);
                    if (next == null) {   // over, or a player left: sits back
                        sitBack(npc);
                    } else if (next != playing) {
                        npc.setAnimation(next);
                        playing = next;
                        playStart = now;
                    }
                    return;
                }
                if (playing == VillagerAnimationState.TAVERN_COUNTER_LEAN || playing == VillagerAnimationState.TAVERN_COUNTER_LEAN_END)
                    holdYaw(npc, leanYaw);   // the body rule would turn it off the counter
                VillagerAnimationState end = moodEnd(playing);
                if (end != null && (now >= moodEndsAt || untilLeave < LEAVE_QUIET_TICKS)) {
                    npc.setAnimation(end);   // sits up; its own timer then sets IDLE
                    playing = end;
                    playStart = now;
                }
                return;
            }
            // Done (the clip's timer set IDLE) or cut by something else: put the chair sit back if it was showing.
            if (isCheers(playing) || isWrestle(playing) || TavernDice.isDice(playing)) TavernMoments.done(npc);
            if (npc.getAnimation() == VillagerAnimationState.IDLE && before == VillagerAnimationState.CHAIR_SIT
                    && npc.isChairSeated()) npc.setAnimation(VillagerAnimationState.CHAIR_SIT);
            playing = null;
            nextAt = Math.max(nextAt, now + MOMENT_AFTER_TICKS);   // a short rest before the next doing
        }
        // R4: a toast with a neighbour starts on a shared tick; until then nothing else starts.
        // R5: so does the guest's part in the room's toast or applause when a song ends.
        VillagerAnimationState shared = TavernMoments.due(npc, now);
        if (shared != null) {
            start(npc, shared, now);
            return;
        }
        if (TavernMoments.waiting(npc, now)) return;
        // R3 (12-21): a reaction to something close by (a laugh, a story, a slam, a dice win), if still free for it
        TavernReactions.Cue cue = TavernReactions.due(npc, now);
        if (cue != null && untilLeave >= LEAVE_QUIET_TICKS && mayStart(npc)) {
            if (ctx.level().getEntity(cue.to()) instanceof NpcEntity to) npc.looksTo(to, REACT_LOOK_TICKS);
            if (cue.doing() == null) {
                npc.nod();
            } else {
                start(npc, cue.doing(), now);
                reacting = true;
            }
            nextAt = Math.max(nextAt, now + MOMENT_AFTER_TICKS);
            return;
        }
        if (nextAt < 0) {
            nextAt = now + FIRST_MOMENT_MIN_TICKS + Math.floorMod(npc.getUUID().hashCode(), MOMENT_MAX_TICKS);
            return;
        }
        if (now < nextAt) return;
        nextAt = now + Mth.nextInt(npc.getRandom(), MOMENT_MIN_TICKS, MOMENT_MAX_TICKS);
        if (untilLeave < LEAVE_QUIET_TICKS || !mayStart(npc)) return;
        VillagerAnimationState pick = pick(ctx, venue, now, untilLeave, lastPick);
        if (pick == null) return;
        lastPick = pick;
        reacting = false;
        if (pick == VillagerAnimationState.TAVERN_COUNTER_LEAN) {
            TavernTables.CounterSpot spot = TavernTables.spotAt(ctx.level(), npc.blockPosition());
            if (spot == null) return;
            leanYaw = spot.yaw();
            TavernMoments.settleOnTile(npc, leanYaw);   // side-on, on the tile middle: the forearm lands on the top
        }
        start(npc, pick, now);
        if (pick == VillagerAnimationState.TAVERN_STORY) TavernReactions.storyBegins(ctx.level(), npc);
        if (moodEnd(pick) != null) {
            int len = pick == VillagerAnimationState.TAVERN_COUNTER_LEAN
                    ? Mth.nextInt(npc.getRandom(), COUNTER_MOOD_MIN_TICKS, COUNTER_MOOD_MAX_TICKS)
                    : Mth.nextInt(npc.getRandom(), MOOD_MIN_TICKS, MOOD_MAX_TICKS);
            moodEndsAt = now + Math.min(len, untilLeave - LEAVE_QUIET_TICKS);
        }
        if (pick == VillagerAnimationState.TAVERN_DOZE) countDoze(ctx.level(), venue);
    }

    /** Picks a doing by the weights, or null when none fits. */
    @Nullable
    private static VillagerAnimationState pick(Activity.Context ctx, Building venue, long now, long untilLeave,
                                               @Nullable VillagerAnimationState last) {
        NpcEntity npc = ctx.npc();
        boolean adult = mayHoldTankard(npc);
        boolean seated = npc.isChairSeated();
        boolean company = hasCompany(ctx.level(), npc);
        // sociability runs about 0.70-1.00 (PersonalityTraits): 0 = keeps to themselves, 1 = chatty
        float social = ctx.brain() == null ? 0.5f
                : Mth.clamp((ctx.brain().personality().sociability - 0.7f) / 0.3f, 0f, 1f);
        boolean late = stayShare(ctx, venue, now, untilLeave) >= LATE_STAY;
        boolean moodRoom = untilLeave >= MOOD_MIN_TICKS + LEAVE_QUIET_TICKS;
        VillagerAnimationState[] kinds = {
                VillagerAnimationState.TAVERN_SIP, VillagerAnimationState.TAVERN_LOOK, VillagerAnimationState.TAVERN_LAUGH,
                VillagerAnimationState.TAVERN_STORY, VillagerAnimationState.TAVERN_LEAN_BACK, VillagerAnimationState.TAVERN_CHIN,
                VillagerAnimationState.TAVERN_YAWN, VillagerAnimationState.TAVERN_DOZE, VillagerAnimationState.TAVERN_COUNTER_LEAN };
        int[] w = {
                adult ? WEIGHT_SIP : 0,
                adult ? Math.round(WEIGHT_LOOK * (1.4f - 0.8f * social)) : 0,
                company ? Math.round(WEIGHT_LAUGH * (0.6f + 0.8f * social)) : 0,
                adult && company ? Math.round(WEIGHT_STORY * (0.6f + 0.8f * social)) : 0,
                // legs out and arms forward: never with a table right in front of the chair
                adult && seated && moodRoom && !tableInFront(ctx.level(), npc) ? Math.round(WEIGHT_LEAN_BACK * (1.5f - social)) : 0,
                adult && seated && moodRoom ? Math.round(WEIGHT_CHIN * (1.5f - social)) : 0,
                WEIGHT_YAWN * (late ? YAWN_LATE_FACTOR : 1),
                adult && seated && late && mayDoze(ctx.level(), venue, npc) ? WEIGHT_DOZE : 0,
                // R6: standing beside a bar counter, the lean is most of what an adult does there
                adult && !seated && moodRoom && TavernTables.spotAt(ctx.level(), npc.blockPosition()) != null ? WEIGHT_COUNTER_LEAN : 0 };
        int total = 0;
        for (int x : w) total += x;
        for (int i = 0; i < w.length; i++) {   // not the same as last time, unless nothing else fits
            if (kinds[i] == last && total - w[i] > 0) {
                total -= w[i];
                w[i] = 0;
            }
        }
        if (total <= 0) return null;
        int roll = npc.getRandom().nextInt(total);
        for (int i = 0; i < w.length; i++) {
            if (roll < w[i]) return kinds[i];
            roll -= w[i];
        }
        return null;
    }

    /** Doing nothing else: sitting or standing still, not eating, not mid-gesture, the tankard in hand (adults). */
    static boolean mayStart(NpcEntity npc) {
        VillagerAnimationState now = npc.getAnimation();
        if (now != VillagerAnimationState.IDLE && now != VillagerAnimationState.CHAIR_SIT) return false;
        if (npc.isEating() || npc.isSleeping() || npc.isSittingDown()) return false;
        if (!npc.isChairSeated() && npc.getDeltaMovement().horizontalDistanceSqr() > 1.0e-4) return false;
        return !mayHoldTankard(npc) || isTankard(npc.getMainHandItem());
    }

    private static boolean hasCompany(ServerLevel level, NpcEntity npc) {
        return !level.getEntitiesOfClass(NpcEntity.class, npc.getBoundingBox().inflate(LAUGH_COMPANY_RADIUS),
                n -> n != npc && n.isAlive() && !n.isSleeping()).isEmpty();
    }

    /** Ticks until the guest really leaves (its stay and the clock as they are now, also after /time set); very large when not known. */
    private static long untilLeave(Activity.Context ctx) {
        return ctx.brain() != null && ctx.brain().currentActivity() instanceof EveningActivity e
                ? ctx.brain().ticksUntilEveningMove(ctx.npc(), e) : Long.MAX_VALUE;
    }

    /** How much of tonight's stay here has gone, 0-1 (0 when not known). */
    private static float stayShare(Activity.Context ctx, Building venue, long now, long untilLeave) {
        long arrival = ctx.brain() == null ? Long.MIN_VALUE : ctx.brain().eveningState().arrivalAt(venue.getItemFrameId());
        if (arrival == Long.MIN_VALUE || untilLeave == Long.MAX_VALUE) return 0f;
        float been = Math.max(0, now - arrival), left = Math.max(0, untilLeave);
        return been + left <= 0 ? 1f : been / (been + left);
    }

    /** A table, counter or any block a fist's height or more right in front of the guest's chair. */
    static boolean tableInFront(ServerLevel level, NpcEntity npc) {
        BlockPos chair = npc.seatedChairPos();
        if (chair == null) return false;
        BlockState state = level.getBlockState(chair);
        if (!(state.getBlock() instanceof WoodenChairBlock)) return false;
        Direction front = state.getValue(WoodenChairBlock.FACING);
        BlockPos at = chair.relative(front);
        VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.7;
    }

    private static boolean mayDoze(ServerLevel level, Building venue, NpcEntity npc) {
        long[] d = DOZES.get(venue.getItemFrameId());
        long used = d != null && d[0] == night(level) ? d[1] : 0;
        int guests = level.getEntitiesOfClass(NpcEntity.class, npc.getBoundingBox().inflate(DOZE_COUNT_RADIUS),
                n -> n.isAlive() && isTankard(n.getMainHandItem())).size();
        return used < Math.max(1, guests / GUESTS_PER_DOZE);
    }

    private static void countDoze(ServerLevel level, Building venue) {
        long night = night(level);
        long[] d = DOZES.computeIfAbsent(venue.getItemFrameId(), k -> new long[] { night, 0 });
        if (d[0] != night) { d[0] = night; d[1] = 0; }
        d[1]++;
    }

    /** Tonight's number on the village calendar: one evening keeps one number, and /time set never brings an old one back. */
    static long night(net.minecraft.world.level.Level level) {
        return EveningSchedule.dayIndex(level.getDayTime());
    }

    /** Server stopping: nothing of this world is kept for the next one. */
    static void clear() {
        DOZES.clear();
        PLAYED.clear();
        playedNight = Long.MIN_VALUE;
    }

    /** 12-21 plan R1: how many times a villager started each tavern clip tonight, in the whole world (for /vtest tavern info). */
    private static final java.util.EnumMap<VillagerAnimationState, Integer> PLAYED = new java.util.EnumMap<>(VillagerAnimationState.class);
    private static long playedNight = Long.MIN_VALUE;

    /** {@link NpcEntity#setAnimation}, server side, when the state changes: counts the tavern clips. */
    public static void counted(NpcEntity npc, VillagerAnimationState s) {
        if (!isTavernDoing(s)) return;
        long n = night(npc.level());
        if (n != playedNight) {
            PLAYED.clear();
            playedNight = n;
        }
        PLAYED.merge(s, 1, Integer::sum);
    }

    /** What played tonight, most first, and what did not play at all. */
    static java.util.List<String> played() {
        java.util.List<String> on = new java.util.ArrayList<>(), off = new java.util.ArrayList<>();
        java.util.List<VillagerAnimationState> all = new java.util.ArrayList<>();
        for (VillagerAnimationState s : VillagerAnimationState.values()) if (isTavernDoing(s)) all.add(s);
        all.sort((a, b) -> PLAYED.getOrDefault(b, 0) - PLAYED.getOrDefault(a, 0));
        for (VillagerAnimationState s : all) {
            int c = PLAYED.getOrDefault(s, 0);
            String name = s.name().substring("TAVERN_".length()).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
            if (c > 0) on.add(name + " " + c); else off.add(name);
        }
        return java.util.List.of(
                "Played tonight (all taverns, once per villager): " + (on.isEmpty() ? "nothing yet" : String.join(", ", on)),
                "Not played tonight: " + (off.isEmpty() ? "none, every clip has played" : String.join(", ", off)));
    }

    /** A game broken off for this guest: back to its plain sit. */
    private void sitBack(NpcEntity npc) {
        npc.setAnimation(before == VillagerAnimationState.CHAIR_SIT && npc.isChairSeated()
                ? VillagerAnimationState.CHAIR_SIT : VillagerAnimationState.IDLE);
        playing = null;
    }

    private void start(NpcEntity npc, VillagerAnimationState doing, long now) {
        before = npc.getAnimation();
        npc.setAnimation(doing);
        playing = doing;
        playStart = now;
    }

    /** The sit-up clip that ends a mood, or null when the doing is not a mood. */
    @Nullable
    static VillagerAnimationState moodEnd(VillagerAnimationState doing) {
        return switch (doing) {
            case TAVERN_LEAN_BACK -> VillagerAnimationState.TAVERN_LEAN_BACK_END;
            case TAVERN_CHIN -> VillagerAnimationState.TAVERN_CHIN_END;
            case TAVERN_COUNTER_LEAN -> VillagerAnimationState.TAVERN_COUNTER_LEAN_END;
            default -> null;
        };
    }

    /** One of the tavern guests' clips. */
    public static boolean isTavernDoing(VillagerAnimationState s) {
        return switch (s) {
            case TAVERN_SIP, TAVERN_LOOK, TAVERN_LAUGH, TAVERN_STORY, TAVERN_LEAN_BACK, TAVERN_LEAN_BACK_END,
                 TAVERN_CHIN, TAVERN_CHIN_END, TAVERN_YAWN, TAVERN_DOZE,
                 TAVERN_CHEERS_LEFT, TAVERN_CHEERS_RIGHT, TAVERN_CHEERS_ACROSS, TAVERN_CHEERS_STAND,
                 TAVERN_TOAST, TAVERN_CLAP,
                 TAVERN_COUNTER_LEAN, TAVERN_COUNTER_LEAN_END, TAVERN_RAISE,
                 TAVERN_WRESTLE, TAVERN_WRESTLE_WIN, TAVERN_WRESTLE_LOSE,
                 TAVERN_DICE_IN, TAVERN_DICE_WATCH, TAVERN_DICE_THROW, TAVERN_DICE_WIN, TAVERN_DICE_GROAN -> true;
            default -> false;
        };
    }

    /** One of the R4 toasts (played by two guests together). */
    static boolean isCheers(VillagerAnimationState s) {
        return s == VillagerAnimationState.TAVERN_CHEERS_LEFT || s == VillagerAnimationState.TAVERN_CHEERS_RIGHT
                || s == VillagerAnimationState.TAVERN_CHEERS_ACROSS || s == VillagerAnimationState.TAVERN_CHEERS_STAND;
    }

    /** R7: the arm-wrestling clips (played by two guests together across a table). */
    static boolean isWrestle(VillagerAnimationState s) {
        return s == VillagerAnimationState.TAVERN_WRESTLE || s == VillagerAnimationState.TAVERN_WRESTLE_WIN
                || s == VillagerAnimationState.TAVERN_WRESTLE_LOSE;
    }

    /** Doing something, or chosen for a toast: the evening does not send the guest off to another spot meanwhile. */
    boolean busy(NpcEntity npc) {
        return playing != null || TavernMoments.inPair(npc);
    }

    /** The clips that key the legs and the seat: they only play on a chair. */
    static boolean chairOnly(VillagerAnimationState s) {
        return s == VillagerAnimationState.TAVERN_LEAN_BACK || s == VillagerAnimationState.TAVERN_LEAN_BACK_END
                || s == VillagerAnimationState.TAVERN_CHIN || s == VillagerAnimationState.TAVERN_CHIN_END
                || s == VillagerAnimationState.TAVERN_DOZE || isWrestle(s) || TavernDice.isDice(s);
    }

    /** Keeps the body (and head) on this yaw. */
    private static void holdYaw(NpcEntity npc, float yaw) {
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    /** The clips that key the legs standing: only beside a counter. */
    static boolean standOnly(VillagerAnimationState s) {
        return s == VillagerAnimationState.TAVERN_COUNTER_LEAN || s == VillagerAnimationState.TAVERN_COUNTER_LEAN_END;
    }

    private static void sound(Activity.Context ctx, SoundEvent sound, float volume, float pitch) {
        NpcEntity npc = ctx.npc();
        boolean quiet = EveningActivity.sleeperNear(ctx, npc.blockPosition(), EveningActivity.SLEEPER_QUIET_RADIUS);
        ctx.level().playSound(null, npc.getX(), npc.getY(), npc.getZ(), sound, SoundSource.NEUTRAL,
                volume * (quiet ? NEAR_SLEEPER_VOLUME : 1f), pitch);
    }

    /** {@code /vtest tavern play}: starts a doing now on any villager, seated or standing (no sound: that needs the tavern tick). */
    static void playNow(NpcEntity npc, VillagerAnimationState doing) {
        npc.setAnimation(doing);
    }

    /** A settled tavern guest, or one away from its seat on a chat: it holds the tavern's tankard. */
    public static boolean isGuest(NpcEntity npc) {
        return isTankard(npc.getMainHandItem());
    }

    /** A tavern chat keeps the guest's tankard in hand (the evening activity that renews it is paused). */
    public static void renewInChat(NpcEntity npc, long now) {
        if (Math.floorMod(now + npc.getUUID().hashCode(), RENEW_TICKS) == 0 && isTankard(npc.getMainHandItem()))
            holdTankard(npc, now + HOLD_TICKS);
    }

    /** Adults only: children at the tavern get no tankard. */
    public static boolean mayHoldTankard(NpcEntity npc) {
        return npc.getProfession() != Profession.CHILD;
    }

    /** Puts a tankard in the main hand until {@code untilGameTime}, or keeps the one there that long. Server side. */
    public static void holdTankard(NpcEntity npc, long untilGameTime) {
        if (npc.level().isClientSide || !mayHoldTankard(npc)) return;
        if (isTankard(npc.getMainHandItem())) npc.extendDisplayItem(untilGameTime);
        else if (!npc.isSittingDown()) npc.holdDisplayItem(new ItemStack(ModItems.TANKARD.get()), untilGameTime);
    }

    /** The display tankard, not a real item someone gave the villager. */
    public static boolean isTankard(ItemStack stack) {
        return NpcEntity.isDisplayOnly(stack) && stack.is(ModItems.TANKARD.get());
    }

    /** Puts the tankard away now (a dance needs both hands); anything else in hand is left alone. */
    public static void putAway(NpcEntity npc) {
        if (isTankard(npc.getMainHandItem())) npc.clearDisplayItem();
    }
}
