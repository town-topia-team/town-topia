package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.shelter.ShelterWatch;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import com.alex.test.village.walk.OwnNavigation;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Risen of one Toller: how many, where they climb out, who fights whom, and their end. Like {@link TollerThief} it alone knows
 * them: it is saved with the Toller's raid and its creatures never with their chunks, so none can be there twice. The raid asks
 * {@link #tick} every tick; after {@link #collapse}, {@link #leave} or {@link #putAway} each sees to its own end.
 */
public final class RisenBand {

    /** So long after he has come out of the ground (ticks) the first one stirs, and so much later each next one. */
    private static final int FIRST = 20, NEXT = 7, NEXT_MORE = 9;
    /** No place found for one: tried again, further off, for so long. */
    private static final int TRIES_FOR = 200;
    private static final int LOOK_TICKS = 10, AWAKE_TICKS = 20, COMES_BACK_WITHIN = 60 * 20;
    /** A defender at him is busy: they would rather take another. Who has just hit one of them is taken first. */
    private static final double RING_DEAR = 6, STRUCK_ME = -6, PLAYER_DEAR = -2;
    /** On a village's first raid they have come for the defenders: a player only when nobody else is about, or who hits them. */
    private static final double PLAYER_DEAR_FIRST = 9;
    private static final double BELL_NEAR = 4.5;
    private static final double STRIKES_FROM = 2.6;
    private static final int STRIKES_EVERY = 25;
    private static final float STRIKES = 5;

    private final ServerLevel level;
    private final VillageManager village;
    private final List<Risen> bodies = new ArrayList<>();
    /** Those whose land sleeps or who were saved, and how long each has been waited for. */
    private final List<CompoundTag> waits = new ArrayList<>();
    private final Map<CompoundTag, Integer> waited = new HashMap<>();
    /** How many are still to come, the number of the next one, the ticks until it does, and how long no place was found for it. */
    private int toCome, next, comesIn = FIRST, noPlace;
    /** Every band begins with another skin, walk and move. */
    private int mix;
    private boolean over;
    @Nullable private Toller toller;
    private Vec3 hisAt = Vec3.ZERO;
    private double pace = 0.05;

    /** For a raid that begins now. */
    public RisenBand(ServerLevel level, VillageManager village, int count) {
        this.level = level;
        this.village = village;
        this.toCome = Math.max(0, count);
        this.mix = level.random.nextInt(1 << 12);
    }

    /** By the size of the village; {@code marching}: cursed villagers who come with him from the last raid. */
    public static int count(VillageManager village, boolean badOmen, int marching) {
        return RisenRules.count(TollerTaken.grownAtHome(village), badOmen, marching);
    }

    /** For a village's first raid: something to do for the defenders who are not at him ({@link RisenRules#onFirstVisit}). */
    public static int countOnFirstVisit(VillageManager village) {
        int defenders = 0;
        for (var model : village.getVillagers()) {
            if (model.brain() != null && model.brain().profession().isDefender() && !village.raids().tollerHeld().isAway(model.npcId)) defenders++;
        }
        return RisenRules.onFirstVisit(defenders);
    }

    VillageManager village() {
        return village;
    }

    // -------------------------------------------------------------------------
    // Saving
    // -------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("toCome", over ? 0 : toCome);
        tag.putInt("next", next);
        tag.putInt("comesIn", comesIn);
        tag.putInt("mix", mix);
        ListTag all = new ListTag();
        if (!over) {
            for (Risen one : bodies) if (one.isAlive()) all.add(one.saveForBand());
            for (CompoundTag one : waits) all.add(one.copy());
        }
        tag.put("all", all);
        return tag;
    }

    /** As it was saved; an empty tag (a raid saved before there were any): nobody. */
    public static RisenBand load(ServerLevel level, VillageManager village, CompoundTag tag) {
        RisenBand band = new RisenBand(level, village, tag.getInt("toCome"));
        band.next = tag.getInt("next");
        band.comesIn = tag.getInt("comesIn");
        band.mix = tag.getInt("mix");
        for (Tag one : tag.getList("all", Tag.TAG_COMPOUND)) band.waits.add(((CompoundTag) one).copy());
        return band;
    }

    // -------------------------------------------------------------------------
    // The raid's side
    // -------------------------------------------------------------------------

    /** Every tick while the Toller is in the world. */
    public void tick(Toller toller) {
        if (over) return;
        if (toller != this.toller) hisAt = toller.position();
        this.toller = toller;
        double went = toller.position().subtract(hisAt).horizontalDistance();
        hisAt = toller.position();
        if (went < 1) pace += (went - pace) * 0.1;
        toller.guards().withRisen(!bodies.isEmpty());
        // In a peaceful world none come, and Minecraft has taken those that were there.
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            toCome = 0;
            waits.clear();
            return;
        }
        long now = level.getGameTime();
        for (CompoundTag one : List.copyOf(waits)) comesBack(one);
        if (now % AWAKE_TICKS == 0) for (Risen one : bodies) TollerRaid.keepAwake(level, one.chunkPosition());
        if (toCome > 0 && !toller.clip().isInGround() && --comesIn <= 0) comes(toller);
        if (now % LOOK_TICKS == 0) looksRound(toller);
    }

    /** Those in the world and those whose land sleeps. */
    public int size() {
        return bodies.size() + waits.size();
    }

    public List<Risen> all() {
        return List.copyOf(bodies);
    }

    /** A perfect CLANG: everyone within {@code radius} of {@code at} goes down. */
    public void thrownDown(Vec3 at, double radius) {
        if (over) return;
        for (Risen one : all()) if (one.position().distanceToSqr(at) <= radius * radius) one.throwDown(at);
    }

    /** The Toller is finished, or the raid called off: they fall to pieces, one a moment after the other. */
    public void collapse() {
        if (over) return;
        ends();
        for (Risen one : all()) one.fallApart(1 + level.random.nextInt(14));
    }

    /** The Toller has won: they walk after him, and sink into the ground when he does. */
    public void leave() {
        if (over) return;
        ends();
        for (Risen one : all()) one.leave(toller, level.random.nextInt(30));
    }

    /** The Toller goes with his land or the world is closed, and this has just been saved: this one lets go of everything. */
    public void putAway() {
        over = true;
        List<Risen> were = all();
        bodies.clear();
        waits.clear();
        // Not at once: a chunk's list of creatures may be being gone through right now.
        for (Risen one : were) level.getServer().tell(new TickTask(level.getServer().getTickCount(), one::discard));
    }

    private void ends() {
        over = true;
        toCome = 0;
        waits.clear();
        if (toller != null) toller.guards().withRisen(false);
    }

    // -------------------------------------------------------------------------
    // What the Risen ask
    // -------------------------------------------------------------------------

    boolean isAlive() {
        return !over;
    }

    /** The Toller is gone from the world and nobody has said how it ended: they sink into the ground. */
    boolean isOrphan() {
        return toller == null || toller.isRemoved();
    }

    @Nullable
    Toller toller() {
        return toller;
    }

    /** Blocks a tick the Toller goes, evened out. */
    double pace() {
        return pace;
    }

    void gone(Risen one) {
        bodies.remove(one);
    }

    void landGone(Risen one) {
        if (bodies.remove(one) && !over) waits.add(one.saveForBand());
    }

    /**
     * Players, golems and the village's own defenders near the Toller; nobody who is indoors, called, cursed, down or a child, nor who cannot
     * help it: frozen by the Hush, or holding a called one (his own blows spare that one too).
     */
    boolean mayFight(LivingEntity one) {
        if (over || !one.isAlive() || one.level() != level || toller == null || one.distanceToSqr(toller) > RisenRules.LEASH * RisenRules.LEASH) return false;
        if (one instanceof Player player) return !player.isCreative() && !player.isSpectator();
        if (one instanceof NpcEntity npc) {
            return npc.getProfession().isDefender() && Toller.mayHurt(npc) && !npc.isHushed() && !toller.guards().isHolding(npc)
                    && village.getModel(npc.getNpcId()) != null && ShelterWatch.shelterAt(village, npc.blockPosition(), true) == null;
        }
        // A copper golem never fights.
        return one instanceof AbstractGolem && !(one instanceof Enemy) && !(one instanceof com.alex.test.village.golem.copper.CopperGolemEntity)
                && ShelterWatch.shelterAt(village, one.blockPosition(), true) == null;
    }

    /** Whether he tolls just now, and {@code player} is near enough to strike the bell: by him, or where he has thrown it. */
    boolean isBellOpenTo(LivingEntity player) {
        return toller != null && toller.clip().isToll() && (player.distanceToSqr(toller) < BELL_NEAR * BELL_NEAR
                || player.position().subtract(toller.bellPlace()).horizontalDistanceSqr() < BELL_NEAR * BELL_NEAR);
    }

    /** A defender at him hits the Risen beside it now and then, as it does a cursed one ({@link CursedBlows}). */
    public static void strikesBack(ServerLevel level, NpcEntity npc) {
        if (npc.getProfession() == Profession.ARCHER || npc.getProfession() == Profession.MAGE || Math.floorMod(level.getGameTime() + npc.getId() * 7L, STRIKES_EVERY) != 0) return;
        Risen best = null;
        for (Risen one : level.getEntitiesOfClass(Risen.class, npc.getBoundingBox().inflate(STRIKES_FROM))) {
            if (one.isAlive() && !one.isUnseen() && npc.hasLineOfSight(one) && npc.distanceToSqr(one) <= STRIKES_FROM * STRIKES_FROM
                    && (best == null || npc.distanceToSqr(one) < npc.distanceToSqr(best))) best = one;
        }
        if (best == null) return;
        GuardCombatRules.face(npc, best.getEyePosition());
        npc.swing(InteractionHand.MAIN_HAND);
        best.hurt(npc.damageSources().mobAttack(npc), STRIKES);
    }

    // -------------------------------------------------------------------------
    // Who fights whom
    // -------------------------------------------------------------------------

    private void looksRound(Toller toller) {
        if (bodies.isEmpty()) return;
        Map<Integer, LivingEntity> there = new HashMap<>();
        List<RisenRules.Foe> foes = new ArrayList<>();
        var ring = toller.guards().all();
        List<LivingEntity> hit = new ArrayList<>();
        double player = toller.raid() != null && !toller.raid().goesFurther() ? PLAYER_DEAR_FIRST : PLAYER_DEAR;
        for (Risen one : bodies) if (one.getLastHurtByMob() != null) hit.add(one.getLastHurtByMob());
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, new AABB(toller.blockPosition()).inflate(RisenRules.LEASH), this::mayFight)) {
            there.put(one.getId(), one);
            double dear = (hit.contains(one) ? STRUCK_ME : 0) + (one instanceof Player ? player : one instanceof NpcEntity npc && ring.contains(npc) ? RING_DEAR : 0);
            foes.add(new RisenRules.Foe(one.getId(), one.getX(), one.getY(), one.getZ(), one instanceof NpcEntity ? RisenRules.ON_DEFENDER : RisenRules.ON_OTHERS, dear));
        }
        List<Risen> able = new ArrayList<>();
        for (Risen one : bodies) if (!one.isUnseen() && one.isAlive()) able.add(one);
        List<RisenRules.One> all = new ArrayList<>();
        for (Risen one : able) all.add(new RisenRules.One(one.getX(), one.getY(), one.getZ(), one.foe() == null ? -1 : one.foe().getId()));
        int[] whom = RisenRules.assign(all, foes, (i, id) -> able.get(i).refuses(id));
        for (int i = 0; i < whom.length; i++) able.get(i).setFoe(there.get(whom[i]));
    }

    // -------------------------------------------------------------------------
    // Coming
    // -------------------------------------------------------------------------

    private void comes(Toller toller) {
        comesIn = NEXT + level.random.nextInt(NEXT_MORE);
        Vec3 at = place(toller, noPlace / 40);
        Risen one = at == null ? null : make(next, RisenRules.isBow(next), next + mix, (next + (mix >> 2)) % 2 == 0);
        if (one != null) {
            // Away from one another, each a little its own way.
            one.climbsOut(at, toller.getYRot() + (level.random.nextFloat() - 0.5F) * 70);
            if (level.addFreshEntity(one)) {
                bodies.add(one);
                next++;
                toCome--;
                noPlace = 0;
                return;
            }
        }
        // Shut in with him in a small yard there is no room: he only passes through.
        Long2IntMap ground = hisGround(toller);
        if (ground.isEmpty() || ground.size() >= YARD) noPlace += comesIn;
        if (noPlace > TRIES_FOR) {
            DynamicVillages.LOGGER.info("[Risen] no ground for {} of them near {}", toCome, toller.blockPosition().toShortString());
            toCome = 0;
        }
    }

    /** It went through the ground: out of it again beside him. */
    void comesUpAgain(Risen one) {
        if (toller == null || toller.clip().isInGround()) return;
        Vec3 at = place(toller, 1);
        if (at != null) one.climbsOut(at, toller.getYRot());
    }

    /** Free ground beside or behind him, out of his way and away from the others; null: none this time. */
    @Nullable
    private Vec3 place(Toller toller, int wider) {
        RandomSource random = level.random;
        TollerGround floors = new TollerGround(level);
        // Not on the other side of a wall or a hedge.
        Long2IntMap ground = hisGround(toller);
        for (int i = 0; i < 16; i++) {
            double way = Math.toRadians(toller.getYRot() + (random.nextBoolean() ? 1 : -1) * (45 + random.nextInt(130)));
            double far = 2.8 + random.nextDouble() * (3 + 2 * wider);
            double x = Math.floor(toller.getX() - Math.sin(way) * far) + 0.5, z = Math.floor(toller.getZ() + Math.cos(way) * far) + 0.5;
            BlockPos near = BlockPos.containing(x, toller.getY(), z);
            if (!level.hasChunkAt(near)) continue;
            double y = floors.floor(x, z, toller.getY(), 3);
            if (Double.isNaN(y)) continue;
            Vec3 at = new Vec3(x, y, z);
            AABB room = new AABB(x - 0.35, y + 0.01, z - 0.35, x + 0.35, y + 1.95, z + 0.35);
            if (!level.noCollision(room) || !level.getEntitiesOfClass(LivingEntity.class, room.inflate(0.7, 0, 0.7)).isEmpty()
                    || ShelterWatch.shelterAt(village, BlockPos.containing(at), true) != null
                    || !ground.isEmpty() && !isNear(tileOf(ground, BlockPos.containing(at.add(0, 0.1, 0)), 1), ground, far)) continue;
            return at;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // The ground on his side
    // -------------------------------------------------------------------------

    /** So many tiles round him are looked at, once a second or when he has gone on so far; fewer than this in all: a yard he only passes through. */
    private static final int LOOKED_AT = 1200, LOOKED_EVERY = 20, YARD = 60;
    private static final double GONE_ON_SQR = 2 * 2;
    private Long2IntMap ground = Long2IntMaps.EMPTY_MAP;
    private long groundAt = Long.MIN_VALUE;
    private Vec3 groundOf = Vec3.ZERO;

    /** The tiles from which they walk to him, with the steps; empty: no map says. */
    private Long2IntMap hisGround(Toller toller) {
        long now = level.getGameTime();
        if (groundAt != Long.MIN_VALUE && now - groundAt < LOOKED_EVERY && toller.position().distanceToSqr(groundOf) < GONE_ON_SQR) return ground;
        groundAt = now;
        groundOf = toller.position();
        NavGraph map = OwnNavigation.mapAt(level, village, toller.blockPosition());
        return ground = map == null ? Long2IntMaps.EMPTY_MAP : AStarPathfinder.stepsTo(map, toller.blockPosition(), RouteRules.OPENS_NOTHING, LOOKED_AT);
    }

    /** The one of those tiles there, not more than so far up or down; null: none. */
    @Nullable
    private static BlockPos tileOf(Long2IntMap ground, BlockPos at, int upOrDown) {
        for (int off = 0; off <= upOrDown; off++) {
            if (ground.containsKey(at.above(off).asLong())) return at.above(off);
            if (ground.containsKey(at.below(off).asLong())) return at.below(off);
        }
        return null;
    }

    /** Not a long way round a wall. */
    private static boolean isNear(@Nullable BlockPos tile, Long2IntMap ground, double far) {
        return tile != null && ground.get(tile.asLong()) <= 2 * far + 3;
    }

    /** Where one is to walk with him, on his side of every wall: its place, else nearer to him on the same side. */
    Vec3 besideHim(Toller toller, double[] place) {
        Vec3 way = Vec3.directionFromRotation(0, toller.getYRot() + (float) place[0]);
        Long2IntMap ground = hisGround(toller);
        if (ground.isEmpty()) return toller.position().add(way.scale(place[1]));
        for (double share : new double[] {1, 0.7, 0.4}) {
            Vec3 at = toller.position().add(way.scale(place[1] * share));
            BlockPos tile = tileOf(ground, BlockPos.containing(at.x, at.y + 0.1, at.z), 3);
            if (isNear(tile, ground, place[1] * share)) return new Vec3(at.x, tile.getY(), at.z);
        }
        return toller.position();
    }

    /** Whether {@code one} stands on ground that joins his; also when no map says. */
    boolean isOnHisGround(Risen one) {
        if (toller == null || toller.isRemoved()) return true;
        Long2IntMap ground = hisGround(toller);
        return ground.isEmpty() || tileOf(ground, one.blockPosition(), 1) != null;
    }

    private void comesBack(CompoundTag was) {
        BlockPos at = BlockPos.containing(was.getDouble("x"), was.getDouble("y"), was.getDouble("z"));
        ChunkPos chunk = new ChunkPos(at);
        int so = waited.merge(was, 1, Integer::sum);
        if (so % AWAKE_TICKS == 1) TollerRaid.keepAwake(level, chunk);
        if (level.isPositionEntityTicking(at) && level.areEntitiesLoaded(chunk.toLong())) {
            Risen one = make(was.getInt("number"), was.getBoolean("bow"), was.getInt("skin"), was.getBoolean("drags"));
            if (one != null) {
                one.goOn(was);
                if (level.addFreshEntity(one)) bodies.add(one);
            }
        } else if (so < COMES_BACK_WITHIN) return;
        else DynamicVillages.LOGGER.warn("[Risen] one could not come back to {}", at.toShortString());
        waits.remove(was);
        waited.remove(was);
    }

    @Nullable
    private Risen make(int number, boolean bow, int skin, boolean drags) {
        Risen one = DynamicVillages.RISEN.get().create(level);
        if (one == null) return null;
        EventHooks.finalizeMobSpawn(one, level, level.getCurrentDifficultyAt(toller == null ? BlockPos.ZERO : toller.blockPosition()), MobSpawnType.EVENT, null);
        one.becomes(this, number, bow, skin, drags);
        one.setPersistenceRequired();
        return one;
    }
}
