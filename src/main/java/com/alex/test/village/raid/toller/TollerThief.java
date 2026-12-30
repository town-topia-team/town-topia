package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.SophisticatedCompat;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.raid.RaidLoot;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.raid.ThiefMaster;
import com.alex.test.village.raid.ThiefMath;
import com.alex.test.village.raid.TollerRaid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * The Raiding Thief as the Toller's living servant (docs/features/raids/2026-12-27-toller-raid.plan.md, "The thief"). From step 2
 * on he creeps in from the village's edge while everybody looks at the Toller, and takes up to 15% of what storage is worth.
 *
 * <p>This alone knows what he has: the goods are in here, never on the creature ({@link RaidThief} only shows a bag), and here is
 * saved with the Toller's raid. The creature is not saved with its chunk. So neither he nor a stack can be there twice.
 *
 * <p>What he has handed over stays in here too, until the raid is decided: {@link #beaten}, {@link #won} or {@link #calledOff}.
 */
public final class TollerThief implements ThiefMaster {

    /** He comes along from this step on. */
    public static final int FROM_STAGE = 2;
    private static final int LOOK_TICKS = 20;
    /** No good place for him, or nothing to steal: tried again after this. */
    private static final int RETRY_TICKS = 10 * 20;
    /** A room he did not get into: tried again after this. A raid is short. */
    private static final int DOOR_TICKS = 8 * 20;
    /** Without a full bag he stays in the village so long at most, then he runs. */
    private static final int STAYS_MOST = 4 * 60 * 20;
    /** Running, on a known way and not nearer for so long: to the Toller, to the edge. And so long for either way in all. */
    private static final int TO_HIM = 45 * 20, TO_EDGE = 60 * 20, RUNS_MOST = 120 * 20;
    /** The raid is decided: he has so long to get out of sight. */
    private static final int LEAVES_WITHIN = 40 * 20;
    /** The land he was saved on does not come in for so long: he is given up. */
    private static final int COMES_BACK_WITHIN = 60 * 20;
    /** The Toller has gone on by more than this: he runs to where he is now. */
    private static final double MOVED_SQ = 3.0 * 3.0;
    /** Further off than this (blocks) the Toller is no goal for him. */
    private static final double HIM_SQ = 96.0 * 96.0;
    /** The village's edge: so far outside its doors (blocks) at most, looked for in so many directions. */
    private static final int EDGE_OUT = 44, EDGE_STEP = 4, EDGE_WAYS = 24;
    /** Nobody may see him come out of nothing. */
    private static final double UNSEEN_SQ = 32.0 * 32.0;
    private static final int PLACES_TRIED = 4;
    /** On tiptoe this near somebody who could stop him, or the container he is after; the noise hides his steps elsewhere. A little further off he runs again. */
    private static final double TIPTOE = 12, RUNS_AGAIN = 16;
    /** A defender this near the Toller is busy with him; and the thief comes from further off than this, if he can. */
    private static final double BUSY_SQ = 14.0 * 14.0, APART_SQ = 40.0 * 40.0;
    /** With a defender this near the Toller the thief takes his bag to the village edge instead. */
    private static final double GUARDED = 16;

    /** A stack and the container it came from. */
    private record Loot(ItemStack stack, BlockPos from) {}

    private final ServerLevel level;
    private final VillageManager village;
    private final List<Loot> bag = new ArrayList<>(), handed = new ArrayList<>();
    @Nullable private Toller toller;
    /** Him in the world; else, when only his land sleeps or the world was closed, how he was. */
    @Nullable private RaidThief body;
    @Nullable private CompoundTag waits;
    private int waited;
    /** With neither: he comes at this game time. */
    private long comesAt;
    /** How much worth he may take and how many stacks he can carry; both are laid down when he first comes. */
    private double cap = -1;
    private int room = ThiefMath.BAG_STACKS;
    private int trips, stays;
    /** Out on a trip; on his way out of the village; told that he was seen; will not come any more; the raid is decided. */
    private boolean away, leaves, spotted, finished, over;
    private boolean moved;

    // Running: where to, and whether he gets there. Not saved, thought of anew.
    @Nullable private BlockPos edge, him;
    private boolean toHim;
    private long ranAt = Long.MIN_VALUE / 2;
    private int runs, leaving;
    private ThiefMath.Patience patience = new ThiefMath.Patience(TO_EDGE);

    /** For a raid that begins now; ask {@link #FROM_STAGE} first. */
    public TollerThief(ServerLevel level, VillageManager village) {
        this.level = level;
        this.village = village;
        this.comesAt = level.getGameTime() + ThiefMath.setOffTicks(ThreadLocalRandom.current());
    }

    // -------------------------------------------------------------------------
    // The raid's side
    // -------------------------------------------------------------------------

    /** Every tick while the Toller is in the world. */
    public void tick(Toller toller) {
        this.toller = toller;
        if (over || finished) return;
        if (body != null) {
            stays++;
            if (stays > STAYS_MOST) leaves = true;
            if (stays % LOOK_TICKS == 0) {
                TollerRaid.keepAwake(level, body.chunkPosition());
                if (!spotted && body.mood().unseen() && isSeen(body)) noteSpotted(level, body);
            }
        } else if (waits != null) {
            comesBack();
        } else if (level.getGameTime() >= comesAt && !comes()) {
            comesAt = level.getGameTime() + RETRY_TICKS;
        }
    }

    /** Emeralds' worth he has taken so far, in his bag or handed over: part of what the whole raid may take. */
    public double holds() {
        return worth(bag) + worth(handed);
    }

    /** Stacks he has taken so far. */
    public int stacks() {
        return bag.size() + handed.size();
    }

    /** Goods have gone from or to storage since this was last asked: the moment to save village and chests together. */
    public boolean goodsMoved() {
        boolean was = moved;
        moved = false;
        return was;
    }

    /** The Toller is beaten. The bag falls where the thief is and he runs; what he had handed over falls where the Toller is. */
    public void beaten() {
        if (over) return;
        over = true;
        Vec3 at = atHim();
        Vec3 his = body == null ? at : body.position();
        if (body != null && !bag.isEmpty()) {
            tell(true, Tr.c("chat.dynamicvillages.toller.thief_drops", "The Toller's thief dropped the bag and ran!"), body.blockPosition());
        }
        for (Loot one : bag) drop(one.stack, his);
        for (Loot one : handed) drop(one.stack, at);
        emptied();
    }

    /** The Toller has won: all the thief took, his bag too, is the caller's from now on. */
    public List<ItemStack> won() {
        List<ItemStack> all = new ArrayList<>();
        if (over) return all;
        over = true;
        for (Loot one : bag) all.add(one.stack);
        for (Loot one : handed) all.add(one.stack);
        emptied();
        return all;
    }

    /** Neither has won: everything goes back into storage, and what has no room there falls to the ground. */
    public void calledOff() {
        if (over) return;
        over = true;
        Vec3 at = atHim();
        putBack(bag, body == null ? at : body.position());
        putBack(handed, at);
        emptied();
    }

    /**
     * The Toller goes with his land or the world is closed, and this has just been saved ({@link #save}): another one made from
     * that goes on later. This one lets go of everything.
     */
    public void putAway() {
        over = true;
        bag.clear();
        handed.clear();
        RaidThief was = body;
        body = null;
        waits = null;
        // Not at once: a chunk's list of creatures may be being gone through right now.
        if (was != null) level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount(), was::discard));
    }

    /** Where the Toller was last, else the village's bell. */
    private Vec3 atHim() {
        if (toller != null) return toller.position();
        if (village.getBellPos() != null) return Vec3.atBottomCenterOf(village.getBellPos().above());
        return waits == null ? Vec3.atBottomCenterOf(level.getSharedSpawnPos()) : new Vec3(waits.getDouble("x"), waits.getDouble("y"), waits.getDouble("z"));
    }

    private void emptied() {
        bag.clear();
        handed.clear();
        waits = null;
        if (body != null) body.setFullBag(false);
        noteMoved();
    }

    // -------------------------------------------------------------------------
    // Coming
    // -------------------------------------------------------------------------

    private boolean comes() {
        Goods goods = new Goods();
        if (cap < 0) {
            double[] all = goods.all();
            if (all[1] <= 0) return false;
            cap = ThiefMath.TOLLER_SHARE * all[1];
            room = ThiefMath.tollerBag((int) all[0]);
        }
        Building first = null;
        for (Building one : rooms()) if (first == null && best(goods, one, null, where -> false) != null) first = one;
        if (first == null) return false;
        BlockPos at = placeToCome(first.getDoorPos());
        if (at == null) return false;
        RaidThief thief = make();
        if (thief == null) return false;
        thief.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        thief.setOffAt(level.getGameTime());
        if (!level.addFreshEntity(thief)) return false;
        body = thief;
        edge = at;
        stays = 0;
        leaves = false;
        away = false;
        village.markPersistentDataDirty();
        DynamicVillages.LOGGER.info("[TollerThief] comes at {}, may take {} more, room for {} stacks", at.toShortString(), Math.round(left()), room);
        return true;
    }

    private void comesBack() {
        BlockPos at = BlockPos.containing(waits.getDouble("x"), waits.getDouble("y"), waits.getDouble("z"));
        ChunkPos chunk = new ChunkPos(at);
        if (waited++ % LOOK_TICKS == 0) TollerRaid.keepAwake(level, chunk);
        if (level.isPositionEntityTicking(at) && level.areEntitiesLoaded(chunk.toLong())) {
            RaidThief thief = make();
            if (thief != null) {
                thief.goOn(waits);
                thief.setFullBag(!bag.isEmpty());
                if (level.addFreshEntity(thief)) {
                    body = thief;
                    waits = null;
                    waited = 0;
                    return;
                }
            }
        }
        if (waited < COMES_BACK_WITHIN) return;
        DynamicVillages.LOGGER.warn("[TollerThief] could not come back to {}: his bag goes back to storage", at.toShortString());
        waits = null;
        finished = true;
        putBack(bag, toller == null ? Vec3.atBottomCenterOf(at) : toller.position());
    }

    @Nullable
    private RaidThief make() {
        RaidThief thief = DynamicVillages.RAIDING_THIEF.get().create(level);
        if (thief == null) return null;
        thief.serve(this);
        EventHooks.finalizeMobSpawn(thief, level, level.getCurrentDifficultyAt(village.getBellPos() == null ? BlockPos.ZERO : village.getBellPos()), MobSpawnType.EVENT, null);
        thief.setPersistenceRequired();
        return thief;
    }

    /** A place at the village's edge from which a thief gets to {@code door}, away from every player. */
    @Nullable
    private BlockPos placeToCome(BlockPos door) {
        List<BlockPos> places = edges(door);
        places.removeIf(this::isPlayerNear);
        List<BlockPos> apart = places.stream().filter(at -> toller == null || at.distToCenterSqr(toller.position()) > APART_SQ).toList();
        if (!apart.isEmpty()) places = new ArrayList<>(apart);
        // Of the nearer half one by chance: a raid is short, and right across the village takes too long.
        places.sort(Comparator.comparingDouble(at -> at.distSqr(door)));
        places.subList((places.size() + 1) / 2, places.size()).clear();
        Collections.shuffle(places, ThreadLocalRandom.current());
        NavGraph graph = village.getGraph();
        RouteRules rules = graph == null ? null : RouteRules.raider(village, graph, true);
        for (int i = 0; i < Math.min(PLACES_TRIED, places.size()); i++) {
            if (AStarPathfinder.findRoute(graph, places.get(i), door, true, Set.of(), Set.of(), rules) != null) return places.get(i);
        }
        return null;
    }

    private boolean isPlayerNear(BlockPos at) {
        for (Player player : level.players()) {
            if (!player.isSpectator() && player.distanceToSqr(Vec3.atBottomCenterOf(at)) < UNSEEN_SQ) return true;
        }
        return false;
    }

    /** The outermost open ground in each direction that joins {@code from} on the village's map and lies in the running world. */
    private List<BlockPos> edges(BlockPos from) {
        List<BlockPos> found = new ArrayList<>();
        NavGraph graph = village.getGraph();
        Predicate<NavNode> joined = graph == null ? null : NavReachability.reachableFrom(graph, from);
        if (joined == null) return found;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Building one : village.getBuildings()) {
            BlockPos door = one.getDoorPos();
            if (door == null) continue;
            minX = Math.min(minX, door.getX());
            maxX = Math.max(maxX, door.getX());
            minZ = Math.min(minZ, door.getZ());
            maxZ = Math.max(maxZ, door.getZ());
        }
        if (minX > maxX) return found;
        double midX = (minX + maxX) / 2.0, midZ = (minZ + maxZ) / 2.0;
        for (int way = 0; way < EDGE_WAYS; way++) {
            double angle = 2 * Math.PI * way / EDGE_WAYS;
            for (int out = EDGE_OUT; out >= EDGE_STEP; out -= EDGE_STEP) {
                int x = (int) Math.floor(midX + Math.cos(angle) * ((maxX - minX) / 2.0 + out));
                int z = (int) Math.floor(midZ + Math.sin(angle) * ((maxZ - minZ) / 2.0 + out));
                if (!isLoaded(x, z)) continue;
                BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (!level.isPositionEntityTicking(ground)) continue;
                NavNode node = graph.nearestRoutable(ground, 2, 3, one -> !one.portal && !one.climb && joined.test(one)
                        && level.canSeeSky(one.feetPos()) && NavGraph.isDryWalkable(level, one.feetPos()));
                if (node == null) continue;
                found.add(node.feetPos());
                break;
            }
        }
        return found;
    }

    // -------------------------------------------------------------------------
    // Storage
    // -------------------------------------------------------------------------

    /** The storage rooms whose land is awake. Chests anywhere else are never touched. */
    private List<Building> rooms() {
        List<Building> rooms = new ArrayList<>();
        for (Building one : village.getBuildings()) {
            if (one.isValid() && one instanceof StorageBuilding && one.getDoorPos() != null && level.isPositionEntityTicking(one.getDoorPos())) rooms.add(one);
        }
        return rooms;
    }

    /** There right now; asking loads nothing. */
    private boolean isLoaded(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    /** What is in the container at {@code pos}; null: none, or it is not loaded. Its neighbours count: the other half of a chest is looked at too. */
    @Nullable
    private StorageInventory open(BlockPos pos) {
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                if (!isLoaded(pos.getX() + dx, pos.getZ() + dz)) return null;
            }
        }
        return StorageContainers.inventory(level, pos);
    }

    /** Never a named or enchanted thing (a book neither), nor what other looters leave alone. */
    private static boolean mayTake(ItemStack stack) {
        return RaidLoot.stealable(stack, false) && !EnchantmentHelper.hasAnyEnchantments(stack);
    }

    private static double each(ItemStack stack) {
        return RaidLoot.value(stack) / stack.getCount();
    }

    /** One look through the storage: how much of each thing is his for the taking. */
    private final class Goods {
        private final Map<Item, Integer> free = new HashMap<>();
        private final double left = left();

        /** How many of {@code item} are not the player's. What of theirs lies in a chest that sleeps is held back all the same. */
        int free(Item item) {
            return free.computeIfAbsent(item, one -> {
                int locked = StockReserves.get(level.getServer()).lockedAmount(village.getVillageId(), one);
                if (locked <= 0) return Integer.MAX_VALUE;
                int[] there = {0};
                each(stack -> {
                    if (stack.is(one)) there[0] += stack.getCount();
                });
                return Math.max(0, there[0] - locked);
            });
        }

        /** Every stack he may take, each once. */
        void each(java.util.function.Consumer<ItemStack> with) {
            Set<Object> seen = new HashSet<>();
            for (Building one : rooms()) {
                for (BlockPos pos : one.getFunctionalBlocks()) {
                    StorageInventory inventory = open(pos);
                    if (inventory == null || !seen.add(inventory.key())) continue;
                    for (int slot = 0; slot < inventory.size(); slot++) if (mayTake(inventory.peek(slot))) with.accept(inventory.peek(slot));
                }
            }
        }

        /** How many stacks there are to take, and what they are worth. */
        double[] all() {
            double[] all = {0, 0};
            Map<Item, Integer> count = new HashMap<>();
            Map<Item, Double> price = new HashMap<>();
            each(stack -> {
                all[0]++;
                count.merge(stack.getItem(), stack.getCount(), Integer::sum);
                price.put(stack.getItem(), TollerThief.each(stack));
            });
            count.forEach((item, many) -> all[1] += Math.min(many, free(item)) * price.get(item));
            return all;
        }

        /** How many of that stack he would put in his bag now. */
        int share(ItemStack stack) {
            if (!mayTake(stack)) return 0;
            return ThiefMath.fill(Math.min(Math.min(stack.getCount(), stack.getMaxStackSize()), free(stack.getItem())), TollerThief.each(stack), left);
        }

        /** Worth of what he would take from that container. */
        double in(BlockPos pos) {
            StorageInventory inventory = open(pos);
            double worth = 0;
            for (int slot = 0; inventory != null && slot < inventory.size(); slot++) {
                int share = share(inventory.peek(slot));
                if (share > 0) worth += share * TollerThief.each(inventory.peek(slot));
            }
            return worth;
        }
    }

    /** What he may still take. */
    private double left() {
        return Math.max(0, cap - holds());
    }

    private static double worth(List<Loot> goods) {
        double worth = 0;
        for (Loot one : goods) worth += RaidLoot.value(one.stack);
        return worth;
    }

    /** The container of that room with the most for him, else null. */
    @Nullable
    private BlockPos best(Goods goods, Building room, @Nullable BlockPos near, Predicate<BlockPos> skip) {
        BlockPos best = null;
        double most = 0;
        for (BlockPos pos : room.getFunctionalBlocks()) {
            if (skip.test(pos) || !ThiefMaster.canStandBy(room, pos)) continue;
            double worth = goods.in(pos);
            if (worth > most || best != null && worth == most && near != null && pos.distSqr(near) < best.distSqr(near)) {
                most = worth;
                best = pos.immutable();
            }
        }
        return best;
    }

    /** Back into the containers it came from, else any of the storage rooms; the rest falls at {@code at}. */
    private int putBack(List<Loot> goods, Vec3 at) {
        int many = goods.size();
        Set<BlockPos> filled = new LinkedHashSet<>();
        for (Loot one : goods) {
            ItemStack rest = putIn(one.from, one.stack, filled);
            for (Building room : village.getBuildings()) {
                if (rest.isEmpty()) break;
                if (!room.isValid() || !(room instanceof StorageBuilding)) continue;
                for (BlockPos pos : room.getFunctionalBlocks()) {
                    if (rest.isEmpty()) break;
                    rest = putIn(pos, rest, filled);
                }
            }
            drop(rest, at);
        }
        for (BlockPos pos : filled) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
        }
        goods.clear();
        if (many > 0) noteMoved();
        return many;
    }

    private ItemStack putIn(BlockPos pos, ItemStack stack, Set<BlockPos> filled) {
        StorageInventory inventory = open(pos);
        // An upgrade that melts or deletes what goes in.
        if (inventory == null || SophisticatedCompat.transformsItems(level.getBlockEntity(pos))) return stack;
        ItemStack rest = inventory.insert(stack, false);
        if (rest.getCount() < stack.getCount()) {
            filled.add(pos);
            village.raids().tollerLoot().moved(level, pos, false);
        }
        return rest;
    }

    private void drop(ItemStack stack, Vec3 at) {
        if (stack.isEmpty()) return;
        TollerLoot.drop(village, level, at.add(0, 0.5, 0), stack.copy());
    }

    private void noteMoved() {
        moved = true;
        village.markPersistentDataDirty();
    }

    // -------------------------------------------------------------------------
    // The thief's side
    // -------------------------------------------------------------------------

    @Override
    public VillageManager village() {
        return village;
    }

    @Override
    public boolean isRetreating() {
        return over || leaves;
    }

    /** With something in the bag to the Toller, if there is a way; else to the village's edge. */
    @Override
    @Nullable
    public BlockPos homeOf(RaidThief thief) {
        if (toHim && toller != null) {
            BlockPos now = toller.blockPosition();
            if (him == null || him.distSqr(now) > MOVED_SQ) him = now;
            return him;
        }
        return edge;
    }

    @Override
    public boolean hasNoCamp() {
        return true;
    }

    @Override
    public boolean home(ServerLevel level, RaidThief thief) {
        if (body != thief) return true;
        if (away) {
            away = false;
            trips++;
        }
        boolean atHim = toHim;
        if (!bag.isEmpty()) {
            Component what = RaidLoot.describeText(bag.stream().map(Loot::stack).toList());
            tell(false, atHim ? Tr.c("chat.dynamicvillages.toller.thief_brings", "The thief has brought the Toller %s", what)
                    : Tr.c("chat.dynamicvillages.raid.thief_escaped_omen", "A raiding thief got away with %s", what), thief.blockPosition());
            DynamicVillages.LOGGER.info("[TollerThief] {} with {} stacks at {}", atHim ? "is back at the Toller" : "got out of the village", bag.size(), thief.blockPosition().toShortString());
            handed.addAll(bag);
            bag.clear();
            thief.setFullBag(false);
        }
        village.markPersistentDataDirty();
        // Never gone before everybody's eyes at the Toller's side: he runs on to the edge.
        leaves = true;
        if (atHim) runsAnew(thief);
        else slipsAway(thief);
        return true;
    }

    /** Out of the world, for a while or for good. */
    private void slipsAway(RaidThief thief) {
        body = null;
        leaves = false;
        if (trips >= ThiefMath.TRIPS || left() <= 0) finished = true;
        comesAt = level.getGameTime() + ThiefMath.restTicks(ThreadLocalRandom.current());
        village.markPersistentDataDirty();
        thief.discard();
    }

    @Override
    public boolean leaveCamp(RaidThief thief) {
        return false;
    }

    @Override
    public void setsOff(RaidThief thief) {
        away = true;
    }

    @Override
    public boolean isDone(RaidThief thief) {
        return isRetreating();
    }

    /** The richest room, those with nobody inside first; in it the richest container. */
    @Override
    @Nullable
    public Aim pick(ServerLevel level, RaidThief thief, Predicate<BlockPos> skip) {
        if (isRetreating() || left() <= 0) return null;
        record Room(Aim aim, boolean busy, double worth) {}
        List<Room> rooms = new ArrayList<>();
        Goods goods = new Goods();
        for (Building one : rooms()) {
            if (skip.test(one.getDoorPos())) continue;
            BlockPos chest = best(goods, one, thief.blockPosition(), skip);
            if (chest == null) continue;
            boolean busy = !level.getEntitiesOfClass(LivingEntity.class, one.roomBox(), who -> ThiefMaster.couldNotice(who) && !ignores(who)).isEmpty();
            double worth = 0;
            for (BlockPos pos : one.getFunctionalBlocks()) worth += goods.in(pos);
            rooms.add(new Room(new Aim(one, chest), busy, worth));
        }
        return rooms.stream().min(Comparator.comparing(Room::busy).thenComparing(Comparator.comparingDouble(Room::worth).reversed())).map(Room::aim).orElse(null);
    }

    @Override
    @Nullable
    public Aim pickIn(ServerLevel level, RaidThief thief, Building room, Predicate<BlockPos> skip) {
        if (isRetreating() || left() <= 0) return null;
        BlockPos chest = best(new Goods(), room, thief.blockPosition(), skip);
        return chest == null ? null : new Aim(room, chest);
    }

    @Override
    public boolean worthRobbing(ServerLevel level, BlockPos chest) {
        return !isRetreating() && left() > 0 && new Goods().in(chest) > 0;
    }

    /** Whole piles, the dearest first, and more of them at once the bigger his bag is. */
    @Override
    public boolean pocket(ServerLevel level, RaidThief thief, BlockPos chest) {
        StorageInventory inventory = isRetreating() || body != thief ? null : open(chest);
        if (inventory == null) return false;
        boolean took = false;
        for (int grab = ThiefMath.tollerGrab(room); grab > 0 && bag.size() < room; grab--) {
            Goods goods = new Goods();
            int best = -1, share = 0;
            double most = 0;
            for (int slot = 0; slot < inventory.size(); slot++) {
                int many = goods.share(inventory.peek(slot));
                double worth = many == 0 ? 0 : many * each(inventory.peek(slot));
                if (worth <= most) continue;
                most = worth;
                best = slot;
                share = many;
            }
            ItemStack stack = best < 0 ? ItemStack.EMPTY : inventory.take(best, share);
            if (stack.isEmpty()) break;
            bag.add(new Loot(stack, chest.immutable()));
            took = true;
        }
        if (took) {
            village.raids().tollerLoot().moved(level, chest, true);
            noteMoved();
        }
        return took;
    }

    @Override
    public boolean isCarrying(RaidThief thief) {
        return body == thief && !bag.isEmpty();
    }

    @Override
    public boolean isFull(RaidThief thief) {
        return bag.size() >= room;
    }

    @Override
    public void noteSpotted(ServerLevel level, RaidThief thief) {
        if (spotted) return;
        spotted = true;
        tell(false, Tr.c("chat.dynamicvillages.raid.thief_spotted", "A raiding thief was spotted sneaking around!"), thief.blockPosition());
    }

    @Override
    public void noteRuns(ServerLevel level, RaidThief thief) {
        tell(false, Tr.c("chat.dynamicvillages.raid.thief_runs_omen", "A raiding thief is running off with %s! Stop the thief before it gets away.",
                RaidLoot.describeText(bag.stream().map(Loot::stack).toList())), thief.blockPosition());
    }

    /** All but those who can stop him: players, golems and defenders who are not called. The others may see him and cry out, he does not mind. */
    @Override
    public boolean ignores(LivingEntity who) {
        return !(who instanceof Player || who instanceof AbstractGolem
                || who instanceof NpcEntity npc && npc.getProfession().isDefender() && npc.called() == NpcEntity.NOT_CALLED && !npc.isCursed() && !isBusyWithHim(npc));
    }

    /** Whoever stands at the Toller looks at him alone. A thief who is found out or runs with a bag is another matter. */
    private boolean isBusyWithHim(NpcEntity npc) {
        return !over && toller != null && toller.isAlive() && body != null && body.mood().unseen() && npc.distanceToSqr(toller) < BUSY_SQ;
    }

    /** A villager who is not called has him before its eyes. */
    private boolean isSeen(RaidThief thief) {
        return !level.getEntitiesOfClass(NpcEntity.class, thief.getBoundingBox().inflate(ThiefMath.SPOT_RANGE), npc -> ThiefMaster.couldNotice(npc)
                && npc.called() == NpcEntity.NOT_CALLED && npc.hasLineOfSight(thief)).isEmpty();
    }

    /** Mostly a villager stood in the doorway for a moment. */
    @Override
    public int leavesAlone(int usual) {
        return DOOR_TICKS;
    }

    @Override
    public boolean sneaks(RaidThief thief, double toHouses, boolean sneaking) {
        double far = sneaking ? RUNS_AGAIN : TIPTOE;
        BlockPos chest = thief.aimedAt();
        return chest != null && chest.distToCenterSqr(thief.position()) < far * far
                || !level.getEntitiesOfClass(LivingEntity.class, thief.getBoundingBox().inflate(far), who -> ThiefMaster.couldNotice(who) && !ignores(who)).isEmpty();
    }

    @Override
    public boolean givesUp(ServerLevel level, RaidThief thief, boolean onRoute) {
        if (body != thief) return false;
        long now = level.getGameTime();
        // He has only just begun to run, or was stopped on the way.
        if (now - ranAt > 1) runsAnew(thief);
        ranAt = now;
        if (over && ++leaving > LEAVES_WITHIN) {
            slipsAway(thief);
            return true;
        }
        // His master is gone, or he lost what he was to bring him.
        if (toHim && (over || toller == null || !toller.isAlive() || bag.isEmpty() || runs % LOOK_TICKS == 0 && isGuarded())) runsToEdge(thief);
        BlockPos to = homeOf(thief);
        boolean lost = to == null || ++runs > RUNS_MOST || patience.isOut(Math.sqrt(to.distToCenterSqr(thief.position())), onRoute);
        if (!lost) return false;
        if (toHim) {
            runsToEdge(thief);
            return false;
        }
        DynamicVillages.LOGGER.info("[TollerThief] finds no way out from {}", thief.blockPosition().toShortString());
        putBack(bag, thief.position());
        trips = ThiefMath.TRIPS;
        slipsAway(thief);
        return true;
    }

    private void runsAnew(RaidThief thief) {
        if (over || bag.isEmpty() || !isWayToHim(thief)) {
            runsToEdge(thief);
            return;
        }
        toHim = true;
        him = null;
        runs = 0;
        patience = new ThiefMath.Patience(TO_HIM);
    }

    /** The nearest edge with nobody about, else the nearest. */
    private void runsToEdge(RaidThief thief) {
        toHim = false;
        runs = 0;
        patience = new ThiefMath.Patience(TO_EDGE);
        // None found from here: the one he came by.
        edges(thief.blockPosition()).stream().min(Comparator.comparing(this::isPlayerNear)
                .thenComparing(at -> at.distToCenterSqr(thief.position()))).ifPresent(at -> edge = at);
    }

    private boolean isWayToHim(RaidThief thief) {
        NavGraph graph = village.getGraph();
        if (toller == null || !toller.isAlive() || toller.clip().isInGround() || graph == null || thief.distanceToSqr(toller) > HIM_SQ || isGuarded()) return false;
        NavNode near = graph.nearestRoutable(toller.blockPosition(), 2, 3);
        return near != null && NavReachability.canReach(graph, thief.blockPosition(), near.feetPos());
    }

    /** A defender on his feet stands by the Toller: the thief would run right into his sword. */
    private boolean isGuarded() {
        return !level.getEntitiesOfClass(NpcEntity.class, toller.getBoundingBox().inflate(GUARDED), npc -> npc.getProfession().isDefender()
                && ThiefMaster.couldNotice(npc) && npc.called() == NpcEntity.NOT_CALLED).isEmpty();
    }

    @Override
    public void fell(ServerLevel level, RaidThief thief) {
        if (body != thief) return;
        body = null;
        finished = true;
        int back = putBack(bag, thief.position());
        DynamicVillages.LOGGER.info("[TollerThief] killed at {}, {} stacks back in storage", thief.blockPosition().toShortString(), back);
        village.markPersistentDataDirty();
        tell(true, back == 0 ? Tr.c("chat.dynamicvillages.raid.thief_beaten", "A raiding thief was beaten")
                : back == 1 ? Tr.c("chat.dynamicvillages.raid.thief_caught_one", "A raiding thief was caught: %s stack went back to storage", back)
                : Tr.c("chat.dynamicvillages.raid.thief_caught", "A raiding thief was caught: %s stacks went back to storage", back), thief.blockPosition());
    }

    @Override
    public void gone(ServerLevel level, RaidThief thief) {
        if (body != thief) return;
        body = null;
        finished = true;
        putBack(bag, thief.position());
        village.markPersistentDataDirty();
    }

    @Override
    public void landGone(RaidThief thief) {
        if (body != thief) return;
        body = null;
        if (over) return;
        waits = thief.saveForMaster();
        waited = 0;
        village.markPersistentDataDirty();
    }

    private void tell(boolean good, Component text, BlockPos at) {
        ThiefMaster.tell(village, level, good, text, at);
    }

    // -------------------------------------------------------------------------
    // Saved with the Toller's raid
    // -------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("bag", save(bag));
        tag.put("handed", save(handed));
        CompoundTag him = body != null ? body.saveForMaster() : waits;
        if (him != null) tag.put("body", him.copy());
        if (edge != null) tag.putLong("edge", edge.asLong());
        tag.putLong("comesIn", Math.max(0, comesAt - level.getGameTime()));
        tag.putDouble("cap", cap);
        tag.putInt("room", room);
        tag.putInt("trips", trips);
        tag.putInt("stays", stays);
        tag.putBoolean("away", away);
        tag.putBoolean("leaves", leaves);
        tag.putBoolean("spotted", spotted);
        tag.putBoolean("finished", finished);
        return tag;
    }

    /** As he was; null for a raid that was saved without one. */
    @Nullable
    public static TollerThief load(ServerLevel level, VillageManager village, CompoundTag tag) {
        if (tag.isEmpty()) return null;
        TollerThief thief = new TollerThief(level, village);
        thief.load(tag.getList("bag", Tag.TAG_COMPOUND), thief.bag);
        thief.load(tag.getList("handed", Tag.TAG_COMPOUND), thief.handed);
        if (tag.contains("body", Tag.TAG_COMPOUND)) thief.waits = tag.getCompound("body").copy();
        if (tag.contains("edge", Tag.TAG_LONG)) thief.edge = BlockPos.of(tag.getLong("edge"));
        thief.comesAt = level.getGameTime() + tag.getLong("comesIn");
        thief.cap = tag.getDouble("cap");
        thief.room = Math.max(1, tag.getInt("room"));
        thief.trips = tag.getInt("trips");
        thief.stays = tag.getInt("stays");
        thief.away = tag.getBoolean("away");
        thief.leaves = tag.getBoolean("leaves");
        thief.spotted = tag.getBoolean("spotted");
        thief.finished = tag.getBoolean("finished");
        return thief;
    }

    private ListTag save(List<Loot> goods) {
        ListTag list = new ListTag();
        for (Loot one : goods) {
            CompoundTag tag = new CompoundTag();
            tag.put("item", one.stack.save(level.registryAccess()));
            tag.putLong("from", one.from.asLong());
            list.add(tag);
        }
        return list;
    }

    private void load(ListTag list, List<Loot> goods) {
        for (int i = 0; i < list.size(); i++) {
            ItemStack stack = ItemStack.parseOptional(level.registryAccess(), list.getCompound(i).getCompound("item"));
            if (!stack.isEmpty()) goods.add(new Loot(stack, BlockPos.of(list.getCompound(i).getLong("from"))));
        }
    }

    /** For the test command. */
    public String tell() {
        return (body != null ? body.mood() + " at " + body.blockPosition().toShortString() : waits != null ? "waits for his land" : finished ? "gone" : "still to come")
                + ", " + bag.size() + " of " + room + " stacks, " + handed.size() + " handed over, worth " + Math.round(holds()) + " of " + Math.round(Math.max(0, cap)) + ", " + trips + " trips";
    }
}
