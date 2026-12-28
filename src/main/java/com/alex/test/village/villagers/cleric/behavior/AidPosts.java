package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.guard.behavior.combat.GuardShieldTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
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
import java.util.function.Predicate;

/**
 * The aid posts: where a cleric stands during a fight, and where hurt guards,
 * archers and mages fall back to instead of hiding in a house.
 *
 * <p>A post is one tile a throw behind the fight, well clear of every monster,
 * out of the shooters' sight and beside a wall or a door where there is one
 * ({@link #find}), with one or two <i>places</i> across its corners, where a
 * patient kneels just right for the bandaging clips ({@link Tending#APART}).
 *
 * <p>It is open while its cleric stands on it and says so every tick
 * ({@link #keep}); a cleric that runs, dies or is stopped by a player's screen
 * lets it close by itself. A guard books a place, renews it on the way and
 * there, and hears from {@link #renew} when it has closed.
 */
public final class AidPosts {

    /** A new post is this far from every monster if it can be, and never nearer than the second. */
    static final double CLEAR = 12.0, CLEAR_LEAST = 10.0;
    /** Below this share of its health a defender goes to an open post... */
    public static final float CALL_BACK_SHARE = 0.30f;
    /** ...and from this one it goes back to the fight. */
    public static final float FIT_SHARE = 0.80f;
    /** Farther than this from a post a defender does what it always did. */
    private static final double MAX_RUN = 40.0;
    private static final int MOST_PLACES = 2;
    private static final int LEASE_TICKS = 20;
    /** A defender whose fight is paused (a player's screen) keeps its place this long. */
    private static final int BOOKING_TICKS = 60;

    private static final int WAYS = 12;
    /** The last one is out of a throw's reach: better than none, and the hurt can still come. */
    private static final double[] BEHIND = {12.5, 10.5, 8.5, 17.0};
    private static final double FARTHEST = 19.0, NEAR_ENOUGH = 10.5;
    private static final int CLOSE_LOOKS = 6;
    /** Never on a way that leads this near past a monster. */
    private static final double WAY_CLEAR = 4.0;
    /** A defender this near a post, with half its health or more, is somebody to stand behind. */
    private static final double COVER = 12.0;
    private static final double MONSTERS_AROUND = 32.0;
    private static final int MOST_SHOOTERS = 5;

    /** A tile to kneel on, and who has it. */
    public static final class Place {
        final Post post;
        private final BlockPos tile;
        @Nullable private NpcEntity guest;
        private long guestUntil;
        private boolean there;

        private Place(Post post, BlockPos tile) {
            this.post = post;
            this.tile = tile;
        }

        public BlockPos tile() { return tile; }

        /** Where he kneels: at the clips' distance from the cleric, a finger's breadth off the middle of the tile. */
        public Vec3 spot() {
            Vec3 from = Vec3.atBottomCenterOf(post.tile);
            Vec3 way = new Vec3(tile.getX() - post.tile.getX(), 0, tile.getZ() - post.tile.getZ()).normalize();
            return from.add(way.scale(Tending.APART));
        }

        private boolean isFreeFor(NpcEntity who, long now) {
            return guest == null || guest == who || guestUntil < now || !guest.isAlive() || guest.isRemoved();
        }
    }

    /** One cleric's post. */
    static final class Post {
        final UUID village;
        final NpcEntity cleric;
        final BlockPos tile;
        private final List<Place> places = new ArrayList<>();
        private long until;

        private Post(UUID village, NpcEntity cleric, BlockPos tile) {
            this.village = village;
            this.cleric = cleric;
            this.tile = tile;
        }

        private boolean isOpen(long now) {
            return until >= now && until - now <= LEASE_TICKS && cleric.isAlive() && !cleric.isRemoved();
        }

        /** The worst hurt one who has arrived, is not well enough yet and whom the cleric {@code canTend} now, or null. */
        @Nullable
        NpcEntity waiting(long now, Predicate<NpcEntity> canTend) {
            NpcEntity worst = null;
            for (Place place : places) {
                NpcEntity guest = place.guest;
                if (guest == null || !place.there || place.guestUntil < now || !Tending.canKneel(guest)
                        || share(guest) >= FIT_SHARE || !canTend.test(guest)) continue;
                if (worst == null || share(guest) < share(worst)) worst = guest;
            }
            return worst;
        }

        /** Whether anybody has booked a place, here or on his way. */
        boolean isExpectingSomebody(long now) {
            for (Place place : places) if (place.guest != null && place.guestUntil >= now && place.guest.isAlive()) return true;
            return false;
        }

        @Nullable
        Place placeOf(NpcEntity guest) {
            for (Place place : places) if (place.guest == guest) return place;
            return null;
        }
    }

    /** A post that could be opened: its tile and the tiles to kneel on. */
    record Found(BlockPos tile, List<BlockPos> places, double score) {}

    private static final Map<UUID, Post> POSTS = new HashMap<>();

    /** The server stops: another world must not find them. */
    public static void clearAll() {
        POSTS.clear();
    }

    private AidPosts() {}

    private static float share(LivingEntity who) {
        return who.getHealth() / Math.max(1f, who.getMaxHealth());
    }

    // --- The cleric's side ----------------------------------------------------

    static Post open(Activity.Context ctx, Found found) {
        Post post = new Post(ctx.mgr().getVillageId(), ctx.npc(), found.tile());
        for (BlockPos tile : found.places()) post.places.add(new Place(post, tile));
        POSTS.put(ctx.npc().getUUID(), post);
        keep(post, ctx.level().getGameTime());
        return post;
    }

    /** The cleric still stands on it. */
    static void keep(Post post, long now) {
        post.until = now + LEASE_TICKS;
    }

    static void close(@Nullable Post post) {
        if (post == null) return;
        post.until = Long.MIN_VALUE / 2;
        POSTS.remove(post.cleric.getUUID(), post);
    }

    // --- The defenders' side --------------------------------------------------

    /**
     * Whether this defender should leave the fight now for an open aid post
     * with room: below {@link #CALL_BACK_SHARE} of its health. Its own rule for
     * falling back (12 to 20%, into a house) stays as it is beside this.
     */
    public static boolean callsBack(Activity.Context ctx) {
        // Starving and out of heals: the cleric may do nothing for him, he only took the place.
        if (POSTS.isEmpty() || share(ctx.npc()) >= CALL_BACK_SHARE || !ClericCare.mayHeal(ctx.mgr(), ctx.npc())) return false;
        return nearestFree(ctx) != null;
    }

    /** Books the nearest open place for this defender, or null: into a house then. */
    @Nullable
    public static Place book(Activity.Context ctx) {
        if (POSTS.isEmpty() || !ClericCare.mayHeal(ctx.mgr(), ctx.npc())) return null;
        Place place = nearestFree(ctx);
        if (place == null) return null;
        place.guest = ctx.npc();
        place.there = false;
        place.guestUntil = ctx.level().getGameTime() + BOOKING_TICKS;
        return place;
    }

    /**
     * Every tick by the defender who has {@code place}.
     *
     * @param there he has arrived and waits for the cleric
     * @return false once the post has closed or somebody else has the place
     */
    public static boolean renew(Place place, NpcEntity guest, long now, boolean there) {
        // The post's own cleric looks after it; while he is busy with the bandage nothing closes it.
        if (place.guest != guest || !place.post.isOpen(now)) return false;
        place.guestUntil = now + BOOKING_TICKS;
        place.there = there;
        return true;
    }

    public static void leave(@Nullable Place place, NpcEntity guest) {
        if (place == null || place.guest != guest) return;
        place.guest = null;
        place.there = false;
    }

    @Nullable
    private static Place nearestFree(Activity.Context ctx) {
        NpcEntity me = ctx.npc();
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || graph.isEmpty()) return null;
        long now = ctx.level().getGameTime();
        Place best = null;
        double least = MAX_RUN * MAX_RUN;
        for (Post post : POSTS.values()) {
            if (!post.isOpen(now) || post.cleric == me || post.cleric.level() != me.level()
                    || !post.village.equals(ctx.mgr().getVillageId())) continue;
            for (Place place : post.places) {
                double way = me.position().distanceToSqr(Vec3.atBottomCenterOf(place.tile));
                if (way < least && place.isFreeFor(me, now) && ctx.model().canReach(graph, place.tile)) {
                    best = place;
                    least = way;
                }
            }
        }
        return best;
    }

    // --- Finding one ----------------------------------------------------------

    /** Monsters near {@code around} that a post keeps clear of, seen or not. */
    static List<Mob> monstersNear(ServerLevel level, LivingEntity around) {
        return level.getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(MONSTERS_AROUND, 8.0, MONSTERS_AROUND),
                m -> m instanceof Enemy && m.isAlive() && !(m instanceof RaidThief thief && thief.isUnseen()));
    }

    /**
     * The best post behind {@code fighter}, or null when there is none.
     *
     * @param not a tile it has just been driven from
     */
    @Nullable
    static Found find(Activity.Context ctx, NpcEntity fighter, @Nullable BlockPos not) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || graph.isEmpty()) return null;
        ServerLevel level = ctx.level();
        NpcEntity cleric = ctx.npc();
        List<Mob> monsters = monstersNear(level, fighter);
        List<NpcEntity> cover = defendersNear(ctx, fighter);
        BlockPos feet = NavGraph.feetCell(fighter);
        Set<BlockPos> seen = new HashSet<>();
        List<Found> candidates = new ArrayList<>();
        // Where it stands already, if that will do: a cleric that walks about heals nobody.
        NavNode here = graph.nearestRoutable(NavGraph.feetCell(cleric), 1, 1);
        if (here != null && graph.isInsideBounds(here.feetPos()) && seen.add(here.feetPos())) {
            double score = score(ctx, cleric, fighter, here.feetPos(), monsters, cover, not);
            if (score != Double.NEGATIVE_INFINITY) candidates.add(new Found(here.feetPos(), List.of(), score + 3));
        }
        for (double dist : BEHIND) {
            for (int way = 0; way < WAYS; way++) {
                double a = 2 * Math.PI * way / WAYS;
                NavNode node = graph.nearestRoutable(feet.offset((int) Math.round(dist * Math.cos(a)), 0, (int) Math.round(dist * Math.sin(a))), 2, 4);
                if (node == null) continue;
                BlockPos tile = node.feetPos();
                if (!seen.add(tile) || !graph.isInsideBounds(tile)) continue;
                double score = score(ctx, cleric, fighter, tile, monsters, cover, not);
                if (score == Double.NEGATIVE_INFINITY) continue;
                candidates.add(new Found(tile, List.of(), score));
            }
        }
        candidates.sort(Comparator.comparingDouble(Found::score).reversed());
        // The dear questions (rays, routes) only for the best few.
        Found best = null;
        int looks = 0;
        for (Found one : candidates) {
            if (looks++ >= CLOSE_LOOKS) break;
            if (!ctx.model().canReach(graph, one.tile())) continue;
            List<BlockPos> places = places(level, graph, cleric, one.tile(), monsters);
            if (places.isEmpty()) continue;
            double score = one.score() + places.size() * 1.5 - 5.0 * shootersThatSee(level, one.tile(), monsters)
                    + (ClericCare.couldThrowFrom(cleric, one.tile(), fighter) ? 5 : 0);
            if (best == null || score > best.score()) best = new Found(one.tile(), places, score);
        }
        return best;
    }

    private static double score(Activity.Context ctx, NpcEntity cleric, NpcEntity fighter, BlockPos tile, List<Mob> monsters,
                                List<NpcEntity> cover, @Nullable BlockPos not) {
        Vec3 at = Vec3.atBottomCenterOf(tile);
        double toFighter = Math.sqrt(at.distanceToSqr(fighter.position()));
        if (toFighter > FARTHEST || Math.abs(at.y - fighter.getY()) > ClericCare.THROW_MAX_DY) return Double.NEGATIVE_INFINITY;
        if (not != null && not.distSqr(tile) < 36) return Double.NEGATIVE_INFINITY;
        double nearest = CLEAR + 4;
        double closer = 0;
        for (Mob mob : monsters) {
            nearest = Math.min(nearest, Math.sqrt(at.distanceToSqr(mob.position())));
            // Away from a monster is a good way, towards or past one is not, however near it is now.
            double now = Math.sqrt(mob.distanceToSqr(cleric)), past = distanceToWay(mob.position(), cleric.position(), at);
            if (past < WAY_CLEAR && past < now - 1) return Double.NEGATIVE_INFINITY;
            closer = Math.max(closer, Math.min(8.0, now) - past);
        }
        if (nearest < CLEAR_LEAST) return Double.NEGATIVE_INFINITY;
        double score = Math.min(nearest, CLEAR + 4) * 0.8 + (nearest >= CLEAR ? 4 : 0);
        score -= Math.sqrt(at.distanceToSqr(cleric.position())) * 0.25;
        score -= Math.abs(at.y - fighter.getY()) * 0.5;
        score -= Math.max(0, closer) * 2;
        // Well inside a throw's reach: a guard steps about, and three blocks more were three too many.
        score -= Math.max(0, toFighter - NEAR_ENOUGH) * 1.5;
        int behind = 0;
        for (NpcEntity one : cover) if (one.distanceToSqr(at) < COVER * COVER) behind++;
        score += Math.min(3, behind) * 1.5;
        score += wallsBeside(ctx.level(), tile) + (doorBeside(ctx, tile) ? 2 : 0);
        return score;
    }

    /** The awake defenders round {@code fighter} with half their health or more. */
    private static List<NpcEntity> defendersNear(Activity.Context ctx, NpcEntity fighter) {
        List<NpcEntity> out = new ArrayList<>();
        for (com.alex.test.village.VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive() && !npc.isSleeping() && npc.getProfession().isDefender() && share(npc) >= 0.5f
                    && npc.distanceToSqr(fighter) < MONSTERS_AROUND * MONSTERS_AROUND) out.add(npc);
        }
        return out;
    }

    /**
     * Whether {@code found} is still worth running to: no monster has come within
     * {@code radius} of it, and none stands in the way there.
     */
    static boolean isStillGood(ServerLevel level, LivingEntity cleric, Found found, double radius) {
        Vec3 at = Vec3.atBottomCenterOf(found.tile()), from = cleric.position();
        Vec3 way = at.subtract(from);
        for (Mob mob : monstersNear(level, cleric)) {
            if (mob.distanceToSqr(at) < radius * radius) return false;
            Vec3 to = mob.position().subtract(from);
            boolean ahead = to.x * way.x + to.z * way.z > 0;
            if (ahead && distanceToWay(mob.position(), from, at) < WAY_CLEAR - 1) return false;
        }
        return true;
    }

    /** Distance from {@code p} to the straight way from {@code a} to {@code b}, on the level. */
    private static double distanceToWay(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, len = dx * dx + dz * dz;
        double t = len < 1.0E-6 ? 0 : Math.clamp(((p.x - a.x) * dx + (p.z - a.z) * dz) / len, 0.0, 1.0);
        return Math.hypot(p.x - a.x - t * dx, p.z - a.z - t * dz);
    }

    /** A wall at its back is worth something; a hole between three of them nothing more than one. */
    private static double wallsBeside(ServerLevel level, BlockPos tile) {
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos wall = tile.relative(side);
            if (level.getBlockState(wall).isCollisionShapeFullBlock(level, wall)
                    && level.getBlockState(wall.above()).isCollisionShapeFullBlock(level, wall.above())) return 2;
        }
        return 0;
    }

    private static boolean doorBeside(Activity.Context ctx, BlockPos tile) {
        for (Building building : ctx.mgr().getBuildings()) {
            BlockPos door = building == null ? null : building.getDoorPos();
            if (door != null && building.isValid() && door.distSqr(tile) <= 16) return true;
        }
        return false;
    }

    /** The corner tiles somebody can kneel on: level with the post, open between the two, nobody else's business there. */
    private static List<BlockPos> places(ServerLevel level, NavGraph graph, NpcEntity cleric, BlockPos tile, List<Mob> monsters) {
        NavNode middle = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        if (middle == null) return List.of();
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            NavNode corner = graph.nodeAt(tile.getX() + (i < 2 ? 1 : -1), tile.getY(), tile.getZ() + (i % 2 == 0 ? 1 : -1));
            if (corner == null || !corner.isRoutable() || Math.abs(corner.standY - middle.standY) > 0.1) continue;
            Vec3 a = new Vec3(tile.getX() + 0.5, middle.standY, tile.getZ() + 0.5);
            Vec3 b = new Vec3(corner.feetPos().getX() + 0.5, corner.standY, corner.feetPos().getZ() + 0.5);
            if (!Tending.isFree(level, cleric, a) || !Tending.isFree(level, cleric, b) || !Tending.isOpenBetween(level, cleric, a, b)) continue;
            out.add(corner.feetPos());
        }
        // The ones on the safe side first.
        out.sort(Comparator.comparingDouble(p -> -nearestTo(Vec3.atBottomCenterOf(p), monsters)));
        return List.copyOf(out.subList(0, Math.min(MOST_PLACES, out.size())));
    }

    private static double nearestTo(Vec3 at, List<Mob> monsters) {
        double least = Double.MAX_VALUE;
        for (Mob mob : monsters) least = Math.min(least, at.distanceToSqr(mob.position()));
        return least;
    }

    private static int shootersThatSee(ServerLevel level, BlockPos tile, List<Mob> monsters) {
        int seen = 0, asked = 0;
        Vec3 chest = Vec3.atBottomCenterOf(tile).add(0, 1.2, 0);
        for (Mob mob : monsters) {
            if (!GuardShieldTactics.isShooter(mob)) continue;
            if (asked++ >= MOST_SHOOTERS) break;
            if (level.clip(new ClipContext(mob.getEyePosition(), chest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob))
                    .getType() == HitResult.Type.MISS) seen++;
        }
        return seen;
    }

    /** Whether a monster is within {@code radius} of {@code who}, seen or not. */
    static boolean monsterWithin(ServerLevel level, LivingEntity who, double radius) {
        AABB box = who.getBoundingBox().inflate(radius, 4.0, radius);
        return !level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && m.isAlive()
                && m.distanceToSqr(who) <= radius * radius).isEmpty();
    }
}
