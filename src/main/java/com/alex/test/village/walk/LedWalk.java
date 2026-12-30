package com.alex.test.village.walk;

import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.walk.WalkMind.State;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The same front door for a body whose own mind walks it, tick by tick: the Toller between two tolls, a thief, a guard who closes in. It is not the
 * body's {@code getNavigation()}: that one goes on being Minecraft's and stands still. Not ticked it simply waits, and the way is kept.
 *
 * <p>{@link State#GOING}: nothing else to do this tick, also while it waits for a map or a way. {@link State#THERE}: as near as the map goes;
 * the last bit is whoever's who asked. {@link State#NO_WAY}: none, looked for again after a rest.
 */
public final class LedWalk extends OwnNavigation {

    /** Somebody who walks about is asked after this often. */
    private static final int LOOKS_AFTER = 4;
    /** Without a map where it stands (land that has only just been loaded) it waits so long before it says there is no way. */
    private static final int WAITS_FOR_MAP = 200;
    private static final double PUSHED_SQR = 1.5 * 1.5;
    /** In a hole or on a hedge it tries so long to get back onto the map, and after that there is no way for so long. */
    private static final int HOPS_FOR = 100, RESTS = 40;

    /** Where it may walk: only over the village's map, or outside on one of the ground there too. */
    private final boolean outside;
    @Nullable private BlockPos asked;
    private long askedAt;
    private int waited;
    private long restsUntil;
    /** The way is not the whole one: as near as it gets. */
    private boolean partly;
    /** The village's map when this way began. */
    @Nullable private WeakReference<NavGraph> home;
    /** Where it stood at the end of its last way. */
    @Nullable private Vec3 endedAt;

    public LedWalk(PathfinderMob body, Supplier<VillageManager> village, Function<OwnNavigation, WalkRules> rules, boolean outside) {
        super(body, body.level(), village, rules);
        this.outside = outside;
    }

    @Override protected boolean goesOutside() { return outside; }
    @Override protected int triesToGetBack() { return HOPS_FOR; }

    /**
     * One tick on towards there.
     *
     * @param moving somebody who walks about: it goes on by the old way until the new one is there
     */
    public State tick(BlockPos to, double speed, boolean moving) {
        // Sent straight on, for there was no way: that first, then another look from where it has got to.
        if (isWading() && (asked == null || asked.equals(to))) {
            super.tick();
            asked = isWading() ? to.immutable() : null;
            return State.GOING;
        }
        long now = level.getGameTime();
        boolean other = asked == null || !asked.equals(to);
        // It stands there: nothing to look for, unless it was pushed away.
        if (endedAt != null && !other && body.position().distanceToSqr(endedAt) < PUSHED_SQR) return State.THERE;
        endedAt = null;
        if (now < restsUntil && !other) return State.NO_WAY;
        // The village has made its whole map anew: the old one is told of no change any more.
        boolean newMap = end() != null && !isAStage() && home != null && villageGraph() != null && home.get() != villageGraph();
        if (other && !(moving && end() != null && now - askedAt < LOOKS_AFTER) || end() == null && straight() == null || newMap) {
            asked = to.immutable();
            askedAt = now;
            home = new WeakReference<>(villageGraph());
            NavGraph graph = graph(to);
            if (graph == null && end() == null) {
                // The ground here is only being read.
                super.tick();
                return ++waited > WAITS_FOR_MAP ? State.NO_WAY : State.GOING;
            }
            net.minecraft.world.level.pathfinder.Path path = pathTowards(to);
            if (path == null && end() == null && awaitsField() && ++waited <= WAITS_FOR_MAP) return State.GOING;
            waited = 0;
            partly = path != null && !path.canReach();
            if (path != null) begin(path, speed, moving);
            else if (!moving || end() == null) {
                if (end() != null) stop();
                asked = to.immutable();
                super.tick();
                return State.NO_WAY;
            }
        }
        boolean stage = isAStage();
        speedModifier = speed;
        super.tick();
        if (end() != null || straight() != null || stage && !isStuck()) return State.GOING;
        if (isStuck()) {
            // Getting nowhere has stopped it, and that forgets where to.
            asked = to.immutable();
            restsUntil = now + RESTS;
            return State.NO_WAY;
        }
        endedAt = body.position();
        return State.THERE;
    }

    /** Whether it walks on a way; false while the first one is still being looked for, and at the end of one. */
    public boolean isOnAWay() { return walker.isWalking(); }

    /** The way it walks on, to tell a new one from the last. */
    @Nullable public Object way() { return walker.walk(); }

    /** How long that way still is, in blocks; 0: none. */
    public double left() { return walker.walk() instanceof com.alex.test.village.FollowWalk way ? way.followRemaining() : 0; }

    /** Whether the way it walks on does not get there: found out by the search. */
    public boolean endsShort() { return walker.isPartly(); }

    /** Whether the way it is on ends only as near as it gets. */
    public boolean isPartly() { return partly; }

    /** From here another way than the one it has just tried. */
    public void goesRound() {
        walker.goesRound();
        restsUntil = 0;
        endedAt = null;
        forgetsNoWay();
    }

    /** The next way is looked for at once. */
    public void planNow() {
        walker.planNow();
        restsUntil = 0;
        endedAt = null;
        forgetsNoWay();
    }

    /** What this body may walk on there now. */
    public com.alex.test.village.RouteRules mayWalkOn(NavGraph graph) { return walker.mayWalkOn(graph); }

    /** Where it stands beside the map, or in the water, it steers by itself. */
    public Vec3 heading() { return straight() != null ? straight() : end() == null ? body.position() : Vec3.atBottomCenterOf(end()); }

    @Override
    public void stop() {
        super.stop();
        asked = null;
        restsUntil = 0;
        waited = 0;
        partly = false;
        endedAt = null;
    }

    /** In a line, for a log or a test. */
    @Override public String toString() { return (end() == null ? "no end" : "to " + end().toShortString()) + (straight() == null ? "" : " straight") + " " + walker; }
}
