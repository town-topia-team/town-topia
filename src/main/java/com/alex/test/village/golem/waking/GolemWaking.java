package com.alex.test.village.golem.waking;

import com.alex.test.Tr;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.GoHomeActivity;
import com.alex.test.village.brain.PairDanceActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.GolemCount;
import com.alex.test.village.golem.GolemHelping;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.GolemRecord;
import com.alex.test.village.golem.SnowMove;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.CopperMove;
import com.alex.test.village.golem.VillageSnowGolem;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.GolemStatues;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.BarracksDrills;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One golem being woken: the Sculptor and a Druid or a Mage meet at the statue and go by one clock
 * ({@link WakingClock}). Each has a {@link GolemWakingActivity}; this is what they share. Broken off at any moment there
 * is either still the statue and nothing was paid, or the golem and it was paid once: both happen in one tick.
 *
 * <p>In memory only: a reload ends it and the statue waits for the next time.
 */
public final class GolemWaking {

    public enum Stage { GATHERING, SCENE, OVER }

    /** The caster may have to fetch what the magic costs first. */
    private static final int GATHER_TICKS = 2400;
    /** Both are there: the clock starts this much later, so both see the same tick coming. */
    private static final int START_DELAY = 3;
    /** Their clips blend in before the clock's 0, so they are begun this much earlier. */
    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS;
    /** How long they wait for a player to strike the last blow, and how near one has to be to be asked. */
    private static final int OFFER_TICKS = 160;
    private static final double OFFER_WITHIN = 7;

    /** By statue. */
    private static final Map<UUID, GolemWaking> ACTIVE = new HashMap<>();

    /** When a statue whose waking came to nothing is tried again, and how often it has come to nothing. */
    private record Retry(long at, int failed) {}
    private static final Map<UUID, Retry> RETRIES = new HashMap<>();
    private static final int RETRY_TICKS = 1200, RETRY_CALLED_AWAY = 200;

    final UUID id = UUID.randomUUID();
    private final ServerLevel level;
    private final GolemStatue statue;
    private final GolemWaker waker;
    private final NpcEntity sculptor, caster;
    private final BlockPos sculptorAt, casterAt;
    private final long since;
    private final Set<UUID> arrived = new HashSet<>();
    private Stage stage = Stage.GATHERING;
    private long startAt = -1, lastTick = -1;
    /** Until when a player near by may strike the last blow, or -1 when nobody was asked. */
    private long offerUntil = -1;
    /** The player who struck it. */
    private String striker = "";
    private String endReason = "";
    @Nullable private AbstractGolem golem;

    private GolemWaking(ServerLevel level, GolemStatue statue, GolemWaker waker, NpcEntity sculptor, NpcEntity caster,
                        BlockPos sculptorAt, BlockPos casterAt) {
        this.level = level;
        this.statue = statue;
        this.waker = waker;
        this.sculptor = sculptor;
        this.caster = caster;
        this.sculptorAt = sculptorAt;
        this.casterAt = casterAt;
        since = level.getGameTime();
    }

    // =========================================================================
    // Beginning
    // =========================================================================

    /**
     * Has a finished statue woken, if there is one and somebody free to do it: both get their part and this Sculptor's
     * work ends here.
     *
     * @param by whose magic the player wants, or NONE for either
     */
    public static boolean tryBegin(Activity.Context ctx, GolemWaker by, Set<BlockPos> skip) {
        ServerLevel level = ctx.level();
        List<GolemStatue> ready = new ArrayList<>(GolemBook.get(level.getServer()).statues(ctx.mgr().getVillageId()));
        ready.removeIf(s -> !s.isReady() || !hasRoom(ctx, s) || ACTIVE.containsKey(s.id()) || hasToWait(s.id(), level) || GolemHelping.waitsForHelper(ctx.mgr(), s) || skip.contains(s.base())
                || !s.dimension().equals(level.dimension()) || !s.isLoaded(level));
        if (ready.isEmpty() || GuardAlertSystem.isVillageAlarmed(ctx.mgr(), level)) return false;
        ready.sort(Comparator.comparingDouble(s -> s.base().distSqr(ctx.npc().blockPosition())));
        NavGraph graph = ctx.mgr().getGraph();
        for (GolemStatue statue : ready) {
            BlockPos casterAt = casterSpot(graph, statue), sculptorAt = sculptorSpot(graph, statue);
            if (casterAt == null || sculptorAt == null) continue;
            NpcEntity caster = findCaster(ctx, by, statue.kind());
            if (caster == null) continue;
            GolemWaker waker = caster.getProfession() == Profession.MAGE ? GolemWaker.MAGE : GolemWaker.DRUID;
            GolemWaking waking = new GolemWaking(level, statue, waker, ctx.npc(), caster, sculptorAt, casterAt);
            ACTIVE.put(statue.id(), waking);
            waking.holdTiles();
            ctx.brain().forceActivity(new GolemWakingActivity(waking, false));
            ctx.mgr().getModel(caster.getNpcId()).brain().forceActivity(new GolemWakingActivity(waking, true));
            return true;
        }
        return false;
    }

    /** Whether his Sculptor can look after one more of this kind. The old one from the ground comes on top. */
    private static boolean hasRoom(Activity.Context ctx, GolemStatue statue) {
        if (GolemBook.get(ctx.level().getServer()).isAncient(statue)) return true;
        GolemKind kind = statue.kind();
        return GolemCount.living(ctx.level(), ctx.mgr(), kind) + underWay(ctx.mgr().getVillageId(), kind) < SculptorBalance.golemLimit(ctx.brain().sculptorSkillLevel());
    }

    /** Why a finished statue of this village goes on waiting, for the Sculptor to say; NONE when somebody will come. */
    public static WorkReason whyWaiting(Activity.Context ctx, GolemWaker by) {
        ServerLevel level = ctx.level();
        boolean full = false, waits = false, room = false, helper = false;
        GolemKind cheapest = GolemKind.IRON;
        GolemBook book = GolemBook.get(level.getServer());
        for (GolemStatue statue : book.statues(ctx.mgr().getVillageId())) {
            if (ACTIVE.containsKey(statue.id()) || !statue.dimension().equals(level.dimension()) || !statue.isLoaded(level)
                    || !statue.isReady() && !com.alex.test.village.golem.workshop.GolemWorkshops.isInOne(ctx.mgr(), statue.base())) continue;
            if (!book.isAncient(statue) && GolemCount.living(level, ctx.mgr(), statue.kind()) >= SculptorBalance.golemLimit(ctx.brain().sculptorSkillLevel())) {
                full = true;
                continue;
            }
            if (!statue.isReady()) continue;
            if (GolemHelping.waitsForHelper(ctx.mgr(), statue)) {
                helper = true;
                continue;
            }
            waits = true;
            if (statue.kind() == GolemKind.COPPER) cheapest = GolemKind.COPPER;
            room |= casterSpot(ctx.mgr().getGraph(), statue) != null && sculptorSpot(ctx.mgr().getGraph(), statue) != null;
        }
        if (!waits) return helper ? WorkReason.GOLEM_NEEDS_HELPER : full ? WorkReason.GOLEMS_ENOUGH : WorkReason.NONE;
        if (!room) return WorkReason.GOLEM_NO_ROOM;
        WorkReason why = WorkReason.GOLEM_NEEDS_CASTER;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            Profession job = model.brain().profession();
            boolean mage = job == Profession.MAGE;
            if (!mage && job != Profession.DRUID || by == GolemWaker.MAGE && !mage || by == GolemWaker.DRUID && mage) continue;
            NpcEntity npc = model.puppet();
            if (npc == null || WakingCost.canPay(ctx.mgr(), level, npc, mage, cheapest)) return WorkReason.NONE;
            why = WorkReason.GOLEM_NEEDS_MAGIC;
        }
        return why;
    }

    private static boolean hasToWait(UUID statue, ServerLevel level) {
        Retry retry = RETRIES.get(statue);
        return retry != null && level.getGameTime() < retry.at();
    }

    /** Statues of this village that are being woken and are no golems yet. */
    private static int underWay(UUID village, GolemKind kind) {
        int count = 0;
        for (GolemWaking waking : ACTIVE.values()) if (waking.golem == null && waking.statue.kind() == kind && waking.statue.village().equals(village)
                && !GolemBook.get(waking.level.getServer()).isAncient(waking.statue)) count++;
        return count;
    }

    /** The nearest Druid or Mage with a moment to spare who has, or can fetch, what the magic costs. */
    @Nullable
    private static NpcEntity findCaster(Activity.Context ctx, GolemWaker by, GolemKind kind) {
        NpcEntity best = null;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            Profession job = model.brain().profession();
            boolean mage = job == Profession.MAGE;
            if (!mage && job != Profession.DRUID || by == GolemWaker.MAGE && !mage || by == GolemWaker.DRUID && mage) continue;
            NpcEntity npc = model.puppet();
            if (!hasAMoment(ctx.mgr(), ctx.level(), model)) continue;
            if (!WakingCost.canPay(ctx.mgr(), ctx.level(), npc, mage, kind)) continue;
            if (best == null || npc.distanceToSqr(ctx.npc()) < best.distanceToSqr(ctx.npc())) best = npc;
        }
        return best;
    }

    /** Whether this villager can be asked over to a golem now. */
    public static boolean hasAMoment(VillageManager village, ServerLevel level, VillagerModel model) {
        NpcEntity npc = model.puppet();
        return npc != null && npc.isAlive() && npc.level() == level && of(npc) == null && GolemFitting.of(npc) == null
                && (model.brain().isFreeToChat() || model.brain().profession().isDefender() && isRestingBeforeItsNight(village, level, model, npc))
                && !(model.brain().currentActivity() instanceof PairDanceActivity)
                && !(model.brain().currentActivity() instanceof WorkActivity work && !work.allowsRoutineInterruption());
    }

    /**
     * Mages keep watch at night and rest by day, when the Sculptor works: in the afternoon, when the others of the night
     * shift get up to drill, one gets up for a golem too.
     */
    private static boolean isRestingBeforeItsNight(VillageManager village, ServerLevel level, VillagerModel model, NpcEntity npc) {
        return model.brain().currentActivity() instanceof GoHomeActivity home && home.isDaytimeRest()
                && !npc.isEating() && !npc.hasPendingProfessionChange() && !model.isEscapingWater()
                && BarracksDrills.inWindow(new Activity.Context(model.brain(), model, village, level, npc));
    }

    /** Two steps in front of the statue, or as near to that as there is room. */
    @Nullable
    private static BlockPos casterSpot(NavGraph graph, GolemStatue statue) {
        Direction front = statue.front(), side = front.getClockWise();
        BlockPos two = statue.base().relative(front, 2);
        return firstUsable(graph, two, two.relative(side), two.relative(side, -1), two.relative(front),
                statue.base().relative(side, 2).relative(front), statue.base().relative(side, -2).relative(front));
    }

    /** The tile before the statue's left arm, which his clip is made for; else the one before its right arm. */
    @Nullable
    private static BlockPos sculptorSpot(NavGraph graph, GolemStatue statue) {
        Direction front = statue.front(), side = front.getCounterClockWise();
        BlockPos one = statue.base().relative(front);
        return firstUsable(graph, one.relative(side), one.relative(side, -1));
    }

    @Nullable
    private static BlockPos firstUsable(NavGraph graph, BlockPos... spots) {
        for (BlockPos spot : spots) {
            if (BuildingAccess.isUsableNode(graph.nodeAt(spot.getX(), spot.getY(), spot.getZ()))) return spot;
        }
        return null;
    }

    /** The waking this villager has a part in, or null. */
    @Nullable
    public static GolemWaking of(NpcEntity npc) {
        for (GolemWaking waking : ACTIVE.values()) if (waking.sculptor == npc || waking.caster == npc) return waking;
        return null;
    }

    public static boolean isOn(UUID statue) {
        GolemWaking waking = ACTIVE.get(statue);
        return waking != null && waking.clock() >= 0;
    }

    /** Every two seconds: ends one nobody takes part in any more (both died, or their part never began). */
    public static void endForgotten() {
        for (GolemWaking waking : List.copyOf(ACTIVE.values())) {
            if (waking.level.getGameTime() - Math.max(waking.since, waking.lastTick) > 100) waking.end("nobody is there any more");
        }
    }

    public static void forgetAll() {
        ACTIVE.clear();
        RETRIES.clear();
    }

    // =========================================================================
    // While it lasts
    // =========================================================================

    public Stage stage() { return stage; }
    public GolemWaker waker() { return waker; }
    public GolemStatue statue() { return statue; }
    /** The golem once it is awake. */
    @Nullable public AbstractGolem golem() { return golem; }
    ServerLevel level() { return level; }
    NpcEntity caster() { return caster; }
    NpcEntity sculptor() { return sculptor; }
    String endReason() { return endReason; }

    BlockPos spotOf(boolean isCaster) {
        return isCaster ? casterAt : sculptorAt;
    }

    /** The statue's middle on the ground: what both of them face. */
    Vec3 middle() {
        return Vec3.atBottomCenterOf(statue.base());
    }

    /** Ticks into the scene; below 0 while they gather. */
    public int clock() {
        return startAt < 0 ? -1 : (int) (level.getGameTime() - startAt);
    }

    /** Time for both to begin their clips. */
    boolean isRolling() {
        return startAt >= 0 && level.getGameTime() >= startAt - BLEND;
    }

    void arrive(NpcEntity npc) {
        arrived.add(npc.getUUID());
        if (arrived.size() == 2 && startAt < 0) {
            if (offer()) return;
            begin();
        }
    }

    private void begin() {
        startAt = level.getGameTime() + START_DELAY + BLEND;
        stage = Stage.SCENE;
    }

    /** Asks the players who stand by. False when there are none. */
    private boolean offer() {
        List<ServerPlayer> near = level.getPlayers(p -> !p.isSpectator() && p.position().closerThan(middle(), OFFER_WITHIN));
        if (near.isEmpty()) return false;
        offerUntil = level.getGameTime() + OFFER_TICKS;
        for (ServerPlayer player : near) player.displayClientMessage(
                Tr.c("chat.dynamicvillages.golem.last_blow", "The golem is almost done. Hit the statue to strike the last blow!"), true);
        return true;
    }

    /**
     * A player hit a block. True when it belongs to a statue that is being woken: then nothing breaks. The first hit
     * after the players were asked is the last blow, and the scene begins with it.
     */
    public static boolean isHit(ServerLevel level, BlockPos pos, ServerPlayer player) {
        for (GolemWaking waking : ACTIVE.values()) {
            if (waking.level != level || waking.golem != null || !waking.statue.covers(pos)) continue;
            if (waking.offerUntil >= 0 && waking.startAt < 0) {
                waking.striker = player.getGameProfile().getName();
                WakingShow.lastBlow(waking, pos);
                waking.begin();
            }
            return waking.offerUntil >= 0 || waking.startAt >= 0;
        }
        return false;
    }

    /** From both of them every tick; done once. */
    void tick() {
        long now = level.getGameTime();
        if (stage == Stage.OVER || now == lastTick) return;
        lastTick = now;
        holdTiles();
        if (golem == null && now % 5 == 0) {
            GolemStatue there = GolemBook.get(level.getServer()).statue(statue.id());
            if (there == null || !there.isReady()) {
                end("the statue is gone");
                return;
            }
        }
        if (stage == Stage.GATHERING) {
            VillageManager village = now % 20 == 0 ? VillageManagerRegistry.get(level.getServer()).get(statue.village()) : null;
            GolemStatue there = village == null ? null : GolemBook.get(level.getServer()).statue(statue.id());
            if (there != null && GolemHelping.waitsForHelper(village, there)) {
                end("a helper was asked for");
                RETRIES.remove(statue.id());
                return;
            }
            if (offerUntil >= 0 && now > offerUntil) begin();
            else if (now - since > GATHER_TICKS + OFFER_TICKS) end("somebody never came");
            return;
        }
        int clock = clock();
        if (clock < 0) return;
        if (clock >= WakingClock.SWAP && golem == null && !swap()) return;
        WakingShow.tick(this, clock);
        if (clock >= WakingClock.LENGTH) end("done");
    }

    /** The statue becomes the golem and the caster pays, all in this call; or neither, and it is over. */
    private boolean swap() {
        boolean mage = waker == GolemWaker.MAGE;
        if (!WakingCost.carries(caster, mage, statue.kind())) {
            end("nothing to pay the magic with");
            return false;
        }
        GolemRecord core = statue.core() == null ? null : GolemBook.get(level.getServer()).record(statue.village(), statue.core());
        boolean slept = core != null && core.isUnearthed();
        golem = GolemStatues.wake(level, statue, waker, makers());
        if (golem == null) {
            end("the statue did not wake");
            return false;
        }
        WakingCost.pay(caster, mage, statue.kind());
        if (golem instanceof IronGolem iron) VillageGolem.of(iron).play(slept ? GolemMove.WAKE_ANCIENT : mage ? GolemMove.WAKE_MAGE : GolemMove.WAKE_DRUID);
        else if (golem instanceof SnowGolem snow) VillageSnowGolem.of(snow).play(SnowMove.WAKE);
        else if (golem instanceof CopperGolemEntity copper) copper.play(CopperMove.WAKE);
        return true;
    }

    /** Whoever had a hand in it, for its life story: the player who built it, the Sculptor, the one with the magic. */
    private List<String> makers() {
        List<String> names = new ArrayList<>();
        ServerPlayer builder = statue.madeBy() == null ? null : level.getServer().getPlayerList().getPlayer(statue.madeBy());
        if (builder != null) names.add(builder.getGameProfile().getName());
        if (!striker.isEmpty() && !names.contains(striker)) names.add(striker);
        for (NpcEntity npc : List.of(sculptor, caster)) if (npc.givenName() != null) names.add(npc.givenName());
        return names;
    }

    /** One of them had to go: danger, food, the night. Tried again soon. */
    void calledAway(boolean isCaster) {
        boolean first = stage != Stage.OVER && golem == null;
        end((isCaster ? "the caster" : "the Sculptor") + " was called away");
        if (first) RETRIES.put(statue.id(), new Retry(level.getGameTime() + RETRY_CALLED_AWAY, 0));
    }

    /** Over, for whatever reason. Both parts end on their next tick. */
    void end(String reason) {
        if (stage == Stage.OVER) return;
        stage = Stage.OVER;
        endReason = reason;
        Retry before = RETRIES.remove(statue.id());
        int failed = before == null ? 1 : Math.min(before.failed() + 1, 5);
        if (golem == null) RETRIES.put(statue.id(), new Retry(level.getGameTime() + (long) RETRY_TICKS * failed, failed));
        for (BlockPos tile : List.of(sculptorAt, casterAt)) StandClaims.release(level, tile, id);
        ACTIVE.remove(statue.id(), this);
        WakingShow.over(this);
    }

    /** Nobody else picks these two spots to stand on. */
    private void holdTiles() {
        for (BlockPos tile : List.of(sculptorAt, casterAt)) StandClaims.claim(level, tile, id);
    }

    void diary(Activity.Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(level) + " WAKING " + line);
    }
}
