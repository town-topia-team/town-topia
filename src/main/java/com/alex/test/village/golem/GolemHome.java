package com.alex.test.village.golem;

import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavGraph;
import com.alex.test.village.InsideBorder;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The village a golem calls home. A golem adopts a village only by
 * standing inside its border; outside it is put back in at once, as a villager
 * is ({@link InsideBorder}), and it forgets the village only when that is gone.
 * Saved on the golem, so it survives reloads.
 */
public final class GolemHome {

    private static final String TAG = "dynamicvillages_golem_home";
    /** Ticks between looks at which village the golem stands in (5 seconds). */
    private static final int CHECK_TICKS = 100;
    /** With {@link WalkFeel#golemBorder} off, a golem this far from the last spot it stood inside its village forgets it. */
    private static final int FORGET_DISTANCE = 48;
    /** Ticks until it is tried again when the ground inside is not loaded yet. */
    private static final int PUT_BACK_AGAIN = 20;
    private static final double FAR_OFF = 8;

    private final PathfinderMob golem;
    @Nullable private UUID villageId;
    /** The last spot the golem stood inside its home's border; where it walks back to. */
    @Nullable private BlockPos lastInside;
    @Nullable private VillageManager home;
    private int nextCheck, putBackAt;
    /** The enemies it turned away from, for a while: nearer than others they may be, but not to be got at. */
    private final Map<LivingEntity, Left> left = new WeakHashMap<>();
    private static final double CAME_CLOSER = 4, CAME_DOWN = 2;

    private record Left(int from, int until, Vec3 at) {}
    /** So long it lets go at least of one that only walked on (round and round in a pen, say), and so far one has gone who is somewhere else altogether. */
    private static final int LETS_GO = 100;
    private static final double SOMEWHERE_ELSE = 12;
    private boolean looked;

    public GolemHome(PathfinderMob golem) {
        this.golem = golem;
        CompoundTag saved = golem.getPersistentData().getCompound(TAG);
        if (saved.hasUUID("Village")) {
            villageId = saved.getUUID("Village");
            lastInside = NbtUtils.readBlockPos(saved, "LastInside").orElse(null);
            if (lastInside == null) villageId = null;
        }
        com.alex.test.village.golem.walk.GolemNavigation.install(golem, this::current);
    }

    /** The golem's home village (looked up again every 5 seconds), or null for a vanilla golem. */
    @Nullable
    public VillageManager current() {
        if (!looked || golem.tickCount >= nextCheck) {
            // The first time at once (without a home it would walk Minecraft's ways), then spread, so that golems loaded together do not all look on one tick.
            boolean first = !looked;
            nextCheck = golem.tickCount + (first ? 1 + golem.getId() % CHECK_TICKS : CHECK_TICKS);
            looked = true;
            refresh(first);
        }
        return home;
    }

    /** Its pace about town. */
    double pace() {
        return golem instanceof net.minecraft.world.entity.animal.IronGolem iron ? VillageGolem.of(iron).pace() : golem instanceof CopperGolemEntity ? 1 : SculptorBalance.TOWN_PACE;
    }

    /** Where to walk back to; only meaningful while {@link #current()} is not null. */
    @Nullable
    BlockPos lastInside() { return lastInside; }

    private void refresh(boolean first) {
        if (!(golem.level() instanceof ServerLevel level) || level.getServer() == null) return;
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        BlockPos pos = golem.blockPosition();
        VillageManager inside = registry.findVillageAt(level, pos);
        if (inside != null) {
            home = inside;
            // Out in a lake is nowhere to walk back to.
            boolean another = !inside.getVillageId().equals(villageId) || lastInside == null;
            if (another || !pos.equals(lastInside) && golem.onGround() && !golem.isInWater()) {
                villageId = inside.getVillageId();
                lastInside = pos;
                save();
            }
            return;
        }
        if (villageId == null) {
            home = null;
            return;
        }
        VillageManager saved = registry.get(villageId);
        boolean gone = saved == null || saved.getLevel() != level || registry.isVillageInactive(villageId);
        // A golem on a lead keeps its home until it is let go; far away, it then forgets it.
        boolean tooFar = !WalkFeel.golemBorder && !golem.isLeashed()
                && lastInside.distSqr(pos) > (double) FORGET_DISTANCE * FORGET_DISTANCE;
        if (gone || tooFar) {
            // The village may only not be there yet.
            if (first) return;
            forget();
            return;
        }
        home = saved;
    }

    /** Once a tick: outside the border it is put back inside, as a villager is. On a lead or riding it may go anywhere; let go in another village it stays there. */
    public void keepInside() {
        if (!WalkFeel.golemBorder || !(golem.level() instanceof ServerLevel level) || !golem.isAlive()) return;
        VillageManager village = current();
        if (village == null) return;
        BlockPos pos = golem.blockPosition();
        // A portal it comes too near does not take it, as it takes no villager: over there it would be lost to its village. On a lead it goes where it is led.
        if (golem.tickCount % 10 == 0 && !golem.isLeashed() && !golem.isPassenger() && golem.getPortalCooldown() < 20) golem.setPortalCooldown(20);
        if (village.contains(pos)) {
            if ((golem.tickCount + golem.getId()) % 20 == 0) stepOutOfATree(level);
            if (golem instanceof IronGolem && golem.tickCount % 10 == 0 && golem.getTarget() != null && !mayChase(golem.getTarget())) golem.setTarget(null);
            return;
        }
        if (golem.isLeashed() || golem.isPassenger() || golem.tickCount < putBackAt) return;
        if (VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos) != null) {
            refresh(false);
            return;
        }
        putBackAt = golem.tickCount + PUT_BACK_AGAIN;
        NavGraph graph = village.getGraph();
        NavNode tile = graph == null ? null : InsideBorder.nearestInside(graph, level, golem);
        Vec3 to = tile == null ? null : new Vec3(tile.x + 0.5, tile.standY, tile.z + 0.5);
        // Far off, the nearest tile may be any old corner: rather where it last stood.
        if (lastInside != null && village.contains(lastInside) && (to == null || to.distanceToSqr(golem.position()) > FAR_OFF * FAR_OFF)) {
            Vec3 last = Vec3.atBottomCenterOf(lastInside);
            if (level.isLoaded(lastInside) ? InsideBorder.hasRoom(golem, last.x, last.y, last.z) : to == null) to = last;
        }
        if (to == null || !InsideBorder.isReady(golem, to.x, to.z, "golem " + golem.getId())) return;
        golem.getNavigation().stop();
        golem.setDeltaMovement(Vec3.ZERO);
        golem.resetFallDistance();
        golem.teleportTo(to.x, to.y, to.z);
        putBackAt = 0;
    }

    /** A sapling that grew where it stands has shut it into the trunk, where it would choke within a minute: it steps out beside it. */
    private void stepOutOfATree(ServerLevel level) {
        // In a doorway with a frame of logs it is in the wood all the same, and goes on through.
        if (golem instanceof IronGolem iron && VillageGolem.of(iron).isInADoorway()) return;
        if (golem.isPassenger() || level.getBlockStates(golem.getBoundingBox().deflate(0.15)).noneMatch(block -> block.is(net.minecraft.tags.BlockTags.LOGS))) return;
        Vec3 out = null;
        BlockPos at = golem.blockPosition();
        for (BlockPos spot : BlockPos.betweenClosed(at.offset(-4, -1, -4), at.offset(4, 1, 4))) {
            Vec3 stand = Vec3.atBottomCenterOf(spot);
            if (out != null && out.distanceToSqr(golem.position()) <= stand.distanceToSqr(golem.position()) || !level.isLoaded(spot)) continue;
            VillageManager village = current();
            if (village != null && village.contains(spot) && InsideBorder.hasRoom(golem, stand.x, stand.y, stand.z)) out = stand;
        }
        if (out == null) return;
        golem.getNavigation().stop();
        golem.setDeltaMovement(Vec3.ZERO);
        golem.teleportTo(out.x, out.y, out.z);
    }

    void leave(LivingEntity one, int ticks) {
        left.put(one, new Left(golem.tickCount, golem.tickCount + ticks, one.position()));
    }

    /** Not to be gone after now, unless it is near by itself or no longer where it could not be got at. */
    boolean leaves(LivingEntity one) {
        Left then = left.isEmpty() ? null : left.get(one);
        if (then == null) return false;
        // One the golem has within reach at last is fought to the end.
        boolean reached = golem instanceof IronGolem && isInReach(golem, one);
        if (golem.tickCount >= then.until || !one.isAlive() || reached || hasComeDown(golem, one, then.at)
                || golem.tickCount - then.from >= LETS_GO && isElsewhere(golem, one, then.at)) {
            left.remove(one);
            return false;
        }
        return golem instanceof IronGolem || !golem.getSensing().hasLineOfSight(one);
    }

    /** It has left the spot where it could not be got at. Up and down its roof an archer walks the whole time: only one that is down here now counts. */
    static boolean isElsewhere(PathfinderMob golem, LivingEntity one, Vec3 was) {
        Vec3 moved = one.position().subtract(was);
        return moved.horizontalDistanceSqr() > SOMEWHERE_ELSE * SOMEWHERE_ELSE
                || Math.abs(one.getY() - golem.getY()) <= CAME_DOWN && moved.horizontalDistanceSqr() > CAME_CLOSER * CAME_CLOSER;
    }

    /** From the roof to where the golem is, or up to it. */
    static boolean hasComeDown(PathfinderMob golem, LivingEntity one, Vec3 was) {
        return Math.abs(one.getY() - golem.getY()) <= CAME_DOWN && Math.abs(one.getY() - was.y) > CAME_DOWN;
    }

    /** As Minecraft asks before a blow: near enough, and no shut door between them. */
    static boolean isInReach(PathfinderMob golem, LivingEntity one) {
        return golem.isWithinMeleeAttackRange(one) && golem.getSensing().hasLineOfSight(one);
    }

    /** Once a tick: an enemy somebody else has killed is none any more. Minecraft only looks at one its golem found itself, and with an enemy it would do nothing else. */
    void forgetTheDead() {
        LivingEntity enemy = golem.tickCount % 10 == 0 ? golem.getTarget() : null;
        if (enemy != null && (!enemy.isAlive() || enemy.isRemoved() || enemy.level() != golem.level())) golem.setTarget(null);
    }

    /** A golem guards its village: nobody is followed out of it, but whoever stands within its reach over the border is hit. */
    boolean mayChase(LivingEntity one) {
        if (leaves(one) || GolemFightGoal.isTame(one)) return false;
        VillageManager village = WalkFeel.golemBorder ? current() : null;
        return village == null || village.contains(one.blockPosition()) || golem.isWithinMeleeAttackRange(one);
    }

    private void forget() {
        home = null;
        villageId = null;
        lastInside = null;
        golem.getPersistentData().remove(TAG);
    }

    private void save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Village", villageId);
        tag.put("LastInside", NbtUtils.writeBlockPos(lastInside));
        golem.getPersistentData().put(TAG, tag);
    }
}
