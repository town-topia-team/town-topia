package com.alex.test.village.golem.upgrade;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.GoHomeActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.sculptor.Workshops;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.GolemProject;
import com.alex.test.village.golem.GolemRecord;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.MendPlace;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.golem.waking.GolemWaking;
import com.alex.test.village.golem.waking.WakingClock;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One day's work on an upgrade ({@link GolemProject}): the golem stands on the workshop's plinth and the Sculptor and the
 * villagers whose jobs it takes work on it together, by one clock. He fetches the goods while it walks in; the others are
 * only asked over when both are ready, so nobody stands about. It is paid and counted in the one tick in which it is done:
 * broken off before that, nothing was used up and the day's work is tried again.
 *
 * <p>In memory only, like a waking: a reload ends it.
 */
public final class GolemFitting {

    public enum Stage { PREPARE, GATHER, WORK, FINISH, OVER }

    /** Hours of the day, ticks, in which one may begin, and when it has to be over. The night watch is up from about 9600. */
    private static final int FROM = 300, LAST_START = 10200, CLOSES = 11900;
    private static final int PREPARE_TICKS = 3000, GATHER_TICKS = 1500, GATHER_RING_TICKS = 2400, ASKS_EVERY = 20, RETRY = 1200, RETRY_CALLED_AWAY = 300;
    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS, START_DELAY = 3;
    /** The work itself, and when in it the day's piece is on. */
    static final int WORK_TICKS = 300, PIECE_ON = 170;
    /** The end of the last day: they step back, the golem tries it out. */
    private static final int STEP_BACK = 24, STEP_BACK_FAR = 40, FINISH_TICKS = 130;
    /** The shield is swung out before it: whoever stands nearer than this to its middle would be in the way. */
    private static final double SWINGS = 2.3;
    /** How far from the golem's middle its iron is, before it, behind it and beside its arms, plus the reach of a working villager. Blocks. */
    private static final double FRONT = 14 / 16.0, BACK = 13 / 16.0, SIDE = 21 / 16.0;

    /** The ceremony: the magic lands on this tick of the waking clips, the ring goes on this long after it, and the golem's own move ends. */
    private static final int MAGIC_LANDS = WakingClock.SWAP, RING_GOES_ON = 62, CEREMONY_ENDS = GolemMove.GROW.reached() + 14;
    /** The ring of eight round it, the front first, then to its right hand. */
    private static final int[][] RING = {{0, 3}, {2, 2}, {3, 0}, {2, -2}, {0, -3}, {-2, -2}, {-3, 0}, {-2, 2}};

    /** One who works on it. */
    static final class Role {
        /** Which place it is. */
        final int at;
        final boolean leads, magic;
        /** Whoever has a job nobody else here has; {@link #job} is set when somebody was found. */
        final boolean any;
        /** Null for the Sculptor, and for {@link #any} while nobody was found. */
        @Nullable Profession job;
        final Direction side;
        @Nullable NpcEntity who;
        boolean there;

        private Role(int at, @Nullable Profession job, boolean leads, boolean magic, boolean any, Direction side) {
            this.at = at;
            this.job = job;
            this.leads = leads;
            this.magic = magic;
            this.any = any;
            this.side = side;
        }
    }

    /** By village. */
    private static final Map<UUID, GolemFitting> ACTIVE = new HashMap<>();
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    /** Villages in which nowhere is room for a ceremony or the plinth is not free, and places a golem could not get to. */
    private static final Set<UUID> NO_ROOM = new HashSet<>();
    private static final Map<UUID, Set<BlockPos>> NO_WAY = new HashMap<>();

    final UUID id = UUID.randomUUID();
    private final ServerLevel level;
    private final VillageManager village;
    private final GolemProject project;
    private final IronGolem golem;
    private final MendPlace place;
    private final List<Role> roles = new ArrayList<>();
    /** It was a Colossus before it fell. */
    private final boolean again;
    private final List<UpgradeWork.Cost> costs;
    private Stage stage = Stage.PREPARE;
    private boolean goodsReady;
    private long stageSince, startAt = -1, lastTick;
    private String endReason = "";
    private boolean done;
    /** How often one of the ring could not get to its tile; after that many another place is looked for. */
    private static final int MOST_FAIL = 6;
    private int failedToCome;

    private GolemFitting(ServerLevel level, VillageManager village, GolemProject project, IronGolem golem, MendPlace place, NpcEntity sculptor) {
        this.level = level;
        this.village = village;
        this.project = project;
        this.golem = golem;
        this.place = place;
        stageSince = lastTick = level.getGameTime();
        Direction front = place.front();
        GolemRecord record = GolemBook.get(level.getServer()).record(village.getVillageId(), project.golem());
        again = record != null && record.wasColossus();
        costs = UpgradeWork.cost(project, again);
        if (project.isCeremony()) {
            // The magic comes from before it, the Sculptor stands beside that.
            roles.add(new Role(1, null, true, false, false, front));
            roles.add(new Role(0, null, false, true, true, front));
            for (int i = 2; i < RING.length; i++) roles.add(new Role(i, null, false, false, true, front));
        } else {
            roles.add(new Role(0, null, true, false, false, front));
            Direction[] sides = {front.getCounterClockWise(), front.getClockWise(), front.getOpposite()};
            List<Profession> jobs = UpgradeWork.jobs(project.upgrade());
            boolean any = project.upgrade() == GolemUpgrade.COLOSSUS;
            for (int i = 0; i < (any ? UpgradeWork.COLOSSUS_HELPERS : jobs.size()); i++) roles.add(new Role(i + 1, any ? null : jobs.get(i), false, false, any, sides[i % sides.length]));
        }
        roles.getFirst().who = sculptor;
    }

    // =========================================================================
    // Beginning
    // =========================================================================

    /** Has the village's upgrade worked on, when it is time and all is there, in the first of these workshops that has the room: this Sculptor's own errand ends here. */
    public static boolean tryBegin(Activity.Context ctx, List<Workshops.Bench> benches) {
        ServerLevel level = ctx.level();
        UUID village = ctx.mgr().getVillageId();
        GolemProject project = GolemBook.get(level.getServer()).project(village);
        if (project == null || ACTIVE.containsKey(village) || level.getGameTime() < NEXT.getOrDefault(village, Long.MIN_VALUE)) return false;
        if (!isTime(level, project) || GuardAlertSystem.isVillageAlarmed(ctx.mgr(), level)) return false;
        IronGolem golem = golemOf(level, ctx.mgr(), project);
        if (golem == null || !isFit(golem)) return false;
        // It first comes out by the door on its own; the way to the ring begins outside.
        if (project.isCeremony() && VillageGolem.of(golem).isStillIndoors(level)) return false;
        // No room last time: look again, somebody may have cleared the ground.
        Trouble trouble = trouble(ctx.mgr(), level, project, ctx.npc(), ctx.brain().sculptorSkillLevel());
        if (trouble != Trouble.NONE && trouble != Trouble.ROOM) return false;
        if (!enoughAreUp(ctx.mgr(), level, project)) return false;
        MendPlace place = null;
        BlockPos waitsAt = null;
        for (Workshops.Bench one : benches) {
            place = project.isCeremony() ? MendPlace.forCeremony(level, ctx.mgr(), one.workshop(), golem, RING, NO_WAY.getOrDefault(village, Set.of())) : MendPlace.forFitting(level, ctx.mgr(), one.workshop(), golem);
            waitsAt = one.stand();
            if (place != null) break;
        }
        if (place == null) NO_ROOM.add(village);
        else NO_ROOM.remove(village);
        if (place == null) {
            // Looking for one goes over a good part of the map: not every time he has nothing to do.
            if (project.isCeremony()) {
                NEXT.put(village, level.getGameTime() + RETRY);
                NO_WAY.remove(village);
            }
            return false;
        }
        GolemFitting fitting = new GolemFitting(level, ctx.mgr(), project, golem, place, ctx.npc());
        ACTIVE.put(village, fitting);
        ctx.brain().forceActivity(new GolemFittingActivity(fitting, fitting.roles.getFirst(), waitsAt));
        return true;
    }

    private static boolean isTime(ServerLevel level, GolemProject project) {
        long hour = Math.floorMod(level.getDayTime(), 24000L);
        return hour >= FROM && hour <= LAST_START && (project.isCeremony() || VillageDays.dayIndex(level.getDayTime()) != project.lastDay());
    }

    /** Hurt it is mended first; with an enemy, on a lead or in a boat it does not come. */
    private static boolean isFit(IronGolem golem) {
        return golem.isAlive() && golem.getTarget() == null && !golem.isLeashed() && !golem.isPassenger() && VillageGolem.of(golem).move() == null
                && golem.getHealth() >= golem.getMaxHealth() * SculptorBalance.GOES_HOME_BELOW;
    }

    @Nullable
    private static IronGolem golemOf(ServerLevel level, VillageManager village, GolemProject project) {
        return level.getEntity(project.golem()) instanceof IronGolem golem && golem.isAlive() && VillageGolem.isIronGolem(golem)
                && VillageGolem.of(golem).village() == village ? golem : null;
    }

    /** What keeps an upgrade waiting, for the Sculptor and the window. */
    public enum Trouble { NONE, FELL, LEVEL, JOB, GOODS, ROOM }

    public static Trouble trouble(VillageManager village, ServerLevel level, GolemProject project, @Nullable NpcEntity sculptor, int sculptorLevel) {
        GolemRecord record = GolemBook.get(level.getServer()).record(village.getVillageId(), project.golem());
        if (record == null || record.state() != GolemRecord.State.ALIVE) return Trouble.FELL;
        if (sculptorLevel < project.upgrade().levelFor(record.upgrades())) return Trouble.LEVEL;
        if (missing(village, project.upgrade()) != 0) return Trouble.JOB;
        for (UpgradeWork.Cost cost : UpgradeWork.cost(project, record.wasColossus())) if (UpgradeWork.payWith(cost, village, level, sculptor) == null) return Trouble.GOODS;
        return NO_ROOM.contains(village.getVillageId()) ? Trouble.ROOM : Trouble.NONE;
    }

    /** Set in {@link #missing} for a Colossus when nobody here has the magic for it. */
    public static final int NO_MAGIC = 8;

    /** Who does not live here: a bit for each of its jobs; for a Colossus how many jobs are too few, and {@link #NO_MAGIC}. */
    public static int missing(VillageManager village, GolemUpgrade upgrade) {
        if (upgrade == GolemUpgrade.COLOSSUS) {
            Set<Profession> jobs = EnumSet.noneOf(Profession.class);
            for (VillagerModel model : village.getVillagers()) jobs.add(model.brain().profession());
            jobs.removeIf(job -> !UpgradeWork.canLendAHand(job));
            return Math.max(0, UpgradeWork.COLOSSUS_RING - jobs.size()) | (jobs.stream().anyMatch(UpgradeWork::hasMagic) ? 0 : NO_MAGIC);
        }
        int missing = 0, bit = 1;
        for (Profession job : UpgradeWork.jobs(upgrade)) {
            if (!livesHere(village, job)) missing |= bit;
            bit <<= 1;
        }
        return missing;
    }

    /** For the Sculptor to say when nothing comes of it today. */
    public static WorkReason whyWaiting(Activity.Context ctx) {
        GolemProject project = GolemBook.get(ctx.level().getServer()).project(ctx.mgr().getVillageId());
        // While they are at it, what it costs is in the pack of the one who fits it: that is nothing missing.
        if (project == null || isOn(ctx.mgr().getVillageId()) || !isTime(ctx.level(), project)) return WorkReason.NONE;
        // Counted as the window counts it: another Sculptor may have the iron in his pack.
        return trouble(ctx.mgr(), ctx.level(), project, null, bestSculptor(ctx.mgr())) == Trouble.NONE ? WorkReason.NONE : WorkReason.GOLEM_UPGRADE_WAITS;
    }

    /** The level of the village's best Sculptor: what one of them can do is no trouble. */
    public static int bestSculptor(VillageManager village) {
        int best = 0;
        for (VillagerModel model : village.getVillagers()) if (model.brain().profession() == Profession.SCULPTOR) best = Math.max(best, model.brain().sculptorSkillLevel());
        return best;
    }

    /** A golem is expected there for its upgrade: until it stands on it, nobody sees that the place is taken. */
    public static boolean isWantedAt(UUID village, BlockPos plinth) {
        GolemFitting fitting = ACTIVE.get(village);
        return fitting != null && !fitting.project.isCeremony() && fitting.place.seat().equals(plinth);
    }

    public static boolean livesHere(VillageManager village, Profession job) {
        for (VillagerModel model : village.getVillagers()) if (model.brain().profession() == job) return true;
        return false;
    }

    /** Somebody of every job it takes is up and about: who keeps watch at night sleeps by day, and the others would stand there waiting. */
    private static boolean enoughAreUp(VillageManager village, ServerLevel level, GolemProject project) {
        Set<Profession> up = EnumSet.noneOf(Profession.class);
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level) continue;
            if (!npc.isSleeping() && !(model.brain().currentActivity() instanceof GoHomeActivity) || GolemWaking.hasAMoment(village, level, model)) up.add(model.brain().profession());
        }
        if (project.upgrade() != GolemUpgrade.COLOSSUS) return up.containsAll(UpgradeWork.jobs(project.upgrade()));
        up.removeIf(job -> !UpgradeWork.canLendAHand(job));
        return up.size() >= (project.isCeremony() ? UpgradeWork.COLOSSUS_RING : UpgradeWork.COLOSSUS_HELPERS) && (!project.isCeremony() || up.stream().anyMatch(UpgradeWork::hasMagic));
    }

    /** Why the village may not begin this upgrade on this golem, or null when it may. */
    public static boolean mayBegin(GolemBook book, UUID village, UUID golem, GolemUpgrade upgrade) {
        GolemRecord record = book.record(village, golem);
        return book.project(village) == null && record != null && record.state() == GolemRecord.State.ALIVE
                && record.kind() == com.alex.test.village.golem.GolemKind.IRON && upgrade.fits(record.upgrades())
                && (upgrade != GolemUpgrade.COLOSSUS || !hasColossus(book, village));
    }

    /** One in a village. */
    public static boolean hasColossus(GolemBook book, UUID village) {
        for (GolemRecord one : book.records(village)) if (one.state() == GolemRecord.State.ALIVE && (one.upgrades() & GolemUpgrade.COLOSSUS.bit()) != 0) return true;
        return false;
    }

    /** The one this golem is wanted at or stands in, or null. */
    @Nullable
    public static GolemFitting of(IronGolem golem) {
        for (GolemFitting fitting : ACTIVE.values()) if (fitting.golem == golem) return fitting;
        return null;
    }

    /** The one this villager works at, or null. */
    @Nullable
    public static GolemFitting of(NpcEntity npc) {
        for (GolemFitting fitting : ACTIVE.values()) for (Role role : fitting.roles) if (role.who == npc) return fitting;
        return null;
    }

    public static void endForgotten() {
        for (GolemFitting fitting : List.copyOf(ACTIVE.values())) if (fitting.level.getGameTime() - fitting.lastTick > 100) fitting.end("nobody is there any more", RETRY);
    }

    public static void forgetAll() {
        ACTIVE.clear();
        NEXT.clear();
        NO_ROOM.clear();
        NO_WAY.clear();
    }

    /** They are at it this moment, or on their way. */
    public static boolean isOn(UUID village) {
        return ACTIVE.containsKey(village);
    }

    /** The player thought better of it. */
    public static void cancel(UUID village) {
        NO_ROOM.remove(village);
        GolemFitting fitting = ACTIVE.get(village);
        if (fitting != null && fitting.stage != Stage.FINISH) fitting.end("the player stopped it", 0);
    }

    // =========================================================================
    // While it lasts
    // =========================================================================

    public Stage stage() { return stage; }
    public MendPlace place() { return place; }
    String endReason() { return endReason; }
    boolean isDone() { return done; }
    GolemProject project() { return project; }
    List<UpgradeWork.Cost> costs() { return costs; }
    List<Role> roles() { return roles; }
    ServerLevel level() { return level; }
    IronGolem golem() { return golem; }

    /** Still wanted on the plinth. The try-out at the end is a move of its own. */
    public boolean holdsGolem() {
        return stage != Stage.OVER;
    }

    /** It is trying its new part out: nothing else plays on it now. */
    public boolean isTryingOut() {
        return stage == Stage.FINISH && clock() >= stepBack();
    }

    /** Ticks into this stage's clock: into the work, or into its end. */
    int clock() {
        return startAt < 0 ? -1 : (int) (level.getGameTime() - startAt);
    }

    /** The tile he walks to. */
    BlockPos tileOf(Role role) {
        return project.isCeremony() ? ringTile(place.seat(), place.front(), RING[role.at]) : place.seat().relative(role.side);
    }

    /** {@code step}: to its right hand and ahead. */
    public static BlockPos ringTile(BlockPos middle, Direction front, int[] step) {
        return middle.relative(front, step[1]).relative(front.getClockWise(), step[0]);
    }

    /** The way he looks: at the golem. */
    float yawOf(Role role) {
        if (!project.isCeremony()) return role.side.getOpposite().toYRot();
        BlockPos from = tileOf(role), to = place.seat();
        return (float) (Mth.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()) * Mth.RAD_TO_DEG) - 90f;
    }

    /** In the ceremony nobody lets go the moment it begins to grow: the magic's own move runs to its end, the ring holds on until it stands up. */
    boolean keepsAtIt(Role role) {
        return project.isCeremony() && clock() < (role.magic ? VillagerAnimationState.cycleTicks(VillagerAnimationState.DRUID_WAKING) - MAGIC_LANDS : RING_GOES_ON);
    }

    /** Exactly where his hands meet the iron. */
    Vec3 spotOf(Role role) {
        if (project.isCeremony()) return Vec3.atBottomCenterOf(tileOf(role));
        double far = role.side == place.front() ? FRONT : role.side == place.front().getOpposite() ? BACK : SIDE;
        if (stage == Stage.FINISH) far += project.upgrade() == GolemUpgrade.SHIELD ? 1.75 : 0.9;
        Vec3 seat = Vec3.atBottomCenterOf(place.seat());
        return seat.add(role.side.getStepX() * far, 0, role.side.getStepZ() * far);
    }

    /** Where his hands are. */
    Vec3 ironAt(Role role) {
        double far = (role.side == place.front() ? FRONT : role.side == place.front().getOpposite() ? BACK : SIDE) - 0.45;
        return Vec3.atBottomCenterOf(place.seat()).add(role.side.getStepX() * far, 1.4, role.side.getStepZ() * far);
    }

    boolean isRolling() {
        return stage == Stage.WORK && startAt >= 0 && level.getGameTime() >= startAt - BLEND;
    }

    void goodsReady() {
        goodsReady = true;
    }

    /** The golem stands ready on its plinth. */
    boolean isGolemThere() {
        return VillageGolem.of(golem).move() == GolemMove.FITTED;
    }

    private void next(Stage now) {
        stage = now;
        stageSince = level.getGameTime();
        startAt = -1;
    }

    /** From everybody in it every tick; done once. */
    void tick() {
        long now = level.getGameTime();
        if (stage == Stage.OVER || now == lastTick) return;
        lastTick = now;
        for (Role role : roles) StandClaims.claim(level, tileOf(role), id);
        if (!golem.isAlive() || golem.isRemoved()) {
            end("the golem is gone", RETRY);
            return;
        }
        if (now % 10 == 0 && stage != Stage.FINISH) {
            if (GuardAlertSystem.isVillageAlarmed(village, level) || golem.getTarget() != null) {
                end("alarm", RETRY_CALLED_AWAY);
                return;
            }
            GolemProject there = GolemBook.get(level.getServer()).project(village.getVillageId());
            if (VillageManagerRegistry.get(level.getServer()).get(village.getVillageId()) != village || !project.equals(there)) {
                end("it is not wanted any more", 0);
                return;
            }
            if (Math.floorMod(level.getDayTime(), 24000L) > CLOSES) {
                end("too late in the day", RETRY);
                return;
            }
        }
        long since = now - stageSince;
        switch (stage) {
            case PREPARE -> {
                if (goodsReady && isGolemThere()) {
                    VillageGolem.of(golem).showFitting(project.upgrade(), project.isCeremony() ? 3 : project.stageBefore());
                    next(Stage.GATHER);
                }
                else if (since > PREPARE_TICKS) {
                    if (goodsReady && project.isCeremony()) noWay();
                    end(goodsReady ? "the golem never came" : "the goods never came", RETRY);
                }
            }
            case GATHER -> {
                if (!isGolemThere()) end("the golem went off", RETRY_CALLED_AWAY);
                else if (roles.stream().allMatch(role -> role.who != null && role.there)) {
                    next(Stage.WORK);
                    startAt = now + START_DELAY + BLEND;
                } else if (since > (project.isCeremony() ? GATHER_RING_TICKS : GATHER_TICKS)) end("somebody never came: " + missingOnes(), RETRY);
                else if (since % ASKS_EVERY == 0) askOver();
            }
            case WORK -> {
                if (!isGolemThere()) {
                    end("the golem went off", RETRY_CALLED_AWAY);
                    return;
                }
                if (project.isCeremony()) {
                    ColossusRite.tick(this, clock());
                    if (clock() >= MAGIC_LANDS) dayDone();
                    return;
                }
                if (clock() == PIECE_ON) {
                    VillageGolem.of(golem).showFitting(project.upgrade(), project.stage());
                    UpgradeShow.pieceOn(level, golem, project.upgrade());
                }
                if (clock() >= WORK_TICKS) dayDone();
            }
            case FINISH -> {
                if (project.isCeremony()) {
                    ColossusRite.grows(this, clock());
                    if (clock() >= CEREMONY_ENDS) end("done", 0);
                    return;
                }
                if (clock() == stepBack()) {
                    GolemMove move = tryOut(project.upgrade());
                    // In a narrow workshop there is no room to swing a shield: it only looks at it.
                    if (move == GolemMove.BASH && !level.getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(2), npc -> Math.hypot(npc.getX() - golem.getX(), npc.getZ() - golem.getZ()) < SWINGS).isEmpty())
                        move = GolemMove.ADMIRE;
                    VillageGolem.of(golem).play(move);
                    UpgradeShow.tryOut(level, golem, project.upgrade());
                }
                if (clock() >= FINISH_TICKS) end("done", 0);
            }
            default -> { }
        }
    }

    /** How long they take to step back. */
    int stepBack() {
        return project.upgrade() == GolemUpgrade.SHIELD ? STEP_BACK_FAR : STEP_BACK;
    }

    /** What it does with its new part. */
    static GolemMove tryOut(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> GolemMove.RING;
            case SHIELD -> GolemMove.BASH;
            default -> GolemMove.ADMIRE;
        };
    }

    private String missingOnes() {
        StringBuilder out = new StringBuilder();
        for (Role role : roles) if (role.who == null || !role.there) out.append(role.job == null ? "place " + role.at : role.job.displayName()).append(role.who == null ? " (nobody free) " : " (on the way) ");
        return out.toString().trim();
    }

    /** Whoever of a missing job is nearest and has a moment. */
    private void askOver() {
        for (Role role : roles) {
            if (role.who != null && role.who.isAlive() && role.who.level() == level) continue;
            role.there = false;
            role.who = null;
            if (role.any) role.job = null;
            VillagerModel best = null;
            for (VillagerModel model : village.getVillagers()) {
                if (!suits(role, model.brain().profession()) || !GolemWaking.hasAMoment(village, level, model)) continue;
                if (best == null || model.puppet().distanceToSqr(golem) < best.puppet().distanceToSqr(golem)) best = model;
            }
            if (best == null) continue;
            role.who = best.puppet();
            role.job = best.brain().profession();
            best.brain().forceActivity(new GolemFittingActivity(this, role, null));
        }
    }

    private boolean suits(Role role, Profession job) {
        if (!role.any) return job == role.job;
        if (!UpgradeWork.canLendAHand(job) || role.magic && !UpgradeWork.hasMagic(job)) return false;
        for (Role other : roles) {
            if (other != role && other.job == job) return false;
            // The only one with magic is not asked to stand in the ring.
            if (other.magic && other.job == null && other != role && UpgradeWork.hasMagic(job)) return false;
        }
        return true;
    }

    /** Paid and counted, all in this call; or neither. */
    private void dayDone() {
        NpcEntity sculptor = roles.getFirst().who;
        if (!pays(sculptor, false)) {
            end("the goods are gone", RETRY);
            return;
        }
        pays(sculptor, true);
        GolemBook book = GolemBook.get(level.getServer());
        GolemProject now = project.workedOn(VillageDays.dayIndex(level.getDayTime()));
        done = true;
        if (!now.isDone()) {
            book.setProject(village.getVillageId(), now);
            end("done for today", 0);
            return;
        }
        book.setProject(village.getVillageId(), null);
        GolemRecord record = book.record(village.getVillageId(), project.golem());
        if (record != null) record.addUpgrade(project.upgrade());
        VillageGolem own = VillageGolem.of(golem);
        if (project.isCeremony()) own.growsSlowly();
        own.setUpgrades(record != null ? record.upgrades() : own.upgrades() | project.upgrade().bit());
        own.showFitting(null, 0);
        if (project.isCeremony()) {
            own.play(GolemMove.GROW);
            // All of the new strength is there at once, also what it lacked before.
            own.mend(golem.getMaxHealth());
        } else own.release();
        next(Stage.FINISH);
        startAt = level.getGameTime();
    }

    /** Whether he carries the day's goods; {@code really}: takes them out of his pack. */
    boolean pays(NpcEntity sculptor, boolean really) {
        for (UpgradeWork.Cost cost : costs) {
            Item with = carriedFor(cost, sculptor);
            if (with == null) return false;
            if (!really) continue;
            int left = cost.need(with);
            InventoryManager pack = sculptor.getInventory();
            for (int slot = 0; slot < InventoryManager.SIZE && left > 0; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (!stack.is(with) || !pack.mayUse(stack)) continue;
                int some = Math.min(left, stack.getCount());
                if (pack.reduceSlot(slot, some)) left -= some;
            }
        }
        return true;
    }

    /** The sort of it he has enough of in his pack, or null. */
    @Nullable
    static Item carriedFor(UpgradeWork.Cost cost, NpcEntity sculptor) {
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack stack = sculptor.getInventory().getSlot(slot);
            if (!stack.isEmpty() && cost.counts().test(stack) && SculptorSupplies.carried(sculptor, stack.getItem()) >= cost.need(stack.getItem())) return stack.getItem();
        }
        return null;
    }

    private void noWay() { NO_WAY.computeIfAbsent(village.getVillageId(), id -> new HashSet<>()).add(place.seat()); }

    /** One of the ring did not get to its tile: with eight of them that is no reason to send all home. Somebody is asked again, a few times. */
    boolean managesWithout(Role role, String why) {
        if (role.leads || !project.isCeremony() || stage != Stage.GATHER) return false;
        if (++failedToCome > MOST_FAIL) {
            noWay();
            return false;
        }
        role.there = false;
        role.who = null;
        return true;
    }

    /** One of them had to go: danger, food. Before the work begins somebody else of the job can still come. */
    void calledAway(Role role) {
        if (stage == Stage.OVER || stage == Stage.FINISH) return;
        role.there = false;
        if (!role.leads && stage == Stage.GATHER) role.who = null;
        else end((role.leads ? "the Sculptor" : role.job.displayName()) + " was called away", RETRY_CALLED_AWAY);
    }

    void end(String reason, int retry) {
        if (stage == Stage.OVER) return;
        stage = Stage.OVER;
        endReason = reason;
        ACTIVE.remove(village.getVillageId(), this);
        if (retry > 0) NEXT.put(village.getVillageId(), level.getGameTime() + retry);
        for (Role role : roles) StandClaims.release(level, tileOf(role), id);
        if (golem.isAlive()) VillageGolem.of(golem).showFitting(null, 0);
    }

    void diary(Activity.Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(level) + " FITTING " + line);
    }
}
