package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.SophisticatedCompat;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.raid.RaidLoot;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.villagers.archer.behavior.FieldPickup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The goods the Toller holds of one village: taken out of its storage rooms after a lost raid, given back when he is
 * beaten. They are kept as they are saved, so reading and writing the village needs no list of items, and a thing whose mod
 * is gone just stays held until it is back. Server thread only.
 *
 * <p>After {@link #take} and after every {@link #giveBack} the caller runs {@link #writeNow}.
 */
public final class TollerLoot {

    private static final String TAG_GOODS = "goods", TAG_FROM = "from", TAG_COUNT = "n", TAG_ITEM = "item", TAG_CARRIED = "carried";
    /** One call of {@link #giveBack} works about so long (nanoseconds) and drops at most so many stacks. */
    private static final long WORKS = 15_000_000L;
    private static final int DROPS = 40;
    /** The server waits at most so long (ms) for the disk, so that nothing else is saved in between. */
    private static final long WAITS = 250;

    /** One kind of thing (saved with a count of 1) and the chest it came out of. */
    private record Kind(long from, CompoundTag item) {}

    /** {@code whole}: all of its room is loaded; the room's own rules may only be asked then, they look at every chest of it. */
    private record Chest(StorageBuilding room, boolean whole, BlockPos pos, StorageInventory inventory) {}

    /** A pile he may take from, and as which of the kinds it is priced. */
    private record Pile(Chest chest, int slot, int kind) {}

    /**
     * @param worth  what he took, in emeralds
     * @param things how many things that were
     * @param unseen chests left alone because their land was not loaded
     */
    public record Taken(double worth, long things, int unseen) {}

    /**
     * @param stored  things put into storage by this call
     * @param dropped things that lie on the ground now
     * @param done    false: he still holds some, call again next tick
     */
    public record Given(long stored, long dropped, boolean done) {}

    private final Map<Kind, Integer> held = new LinkedHashMap<>();
    /** What of it the cursed carried to him in the raid that is on. {@code backOnly}: just that goes back, nobody has won. */
    private final Map<Kind, Integer> carried = new HashMap<>();
    private boolean backOnly, stuck;
    /** Chunks whose chests were changed and not written since. */
    private final Set<ChunkPos> takenFrom = new LinkedHashSet<>(), givenTo = new LinkedHashSet<>();

    public boolean isEmpty() {
        return held.isEmpty();
    }

    /** Whether any of it can go back: what a mod made that is gone stays with him. */
    public boolean canGiveBack(ServerLevel level) {
        for (Kind kind : held.keySet()) if (read(kind.item(), level.registryAccess()) != null) return true;
        return false;
    }

    /** The thief's bag comes to what he holds. It came out of no chest he knows of, so it goes back wherever there is room. */
    public void add(List<ItemStack> goods, ServerLevel level, BlockPos from) {
        for (ItemStack stack : goods) {
            CompoundTag item = write(stack, level.registryAccess());
            if (item != null) held.merge(new Kind(from.asLong(), item), stack.getCount(), Integer::sum);
        }
    }

    /** The raid is decided: what was carried is like the rest. */
    public void carriedSettled() {
        carried.clear();
        backOnly = false;
    }

    /** {@link #giveBack} gives only what was carried in this raid. False: that is nothing. */
    public boolean onlyCarried() {
        backOnly = !carried.isEmpty();
        return backOnly;
    }

    /** The last call of {@link #giveBack} moved nothing. */
    public boolean isStuck() {
        return stuck;
    }

    /** How many things he holds. */
    public long things() {
        long sum = 0;
        for (int count : held.values()) sum += count;
        return sum;
    }

    /** What he holds, in emeralds. */
    public double worth(ServerLevel level) {
        double sum = 0;
        for (Map.Entry<Kind, Integer> entry : held.entrySet()) {
            ItemStack one = read(entry.getKey().item(), level.registryAccess());
            if (one != null) sum += RaidLoot.value(one) * entry.getValue();
        }
        return sum;
    }

    // =========================================================================
    // What the cursed carry to him
    // =========================================================================

    /** What one of them has in its arms. It counts as his from the moment it leaves the chest, so a world closed on the way loses nothing. */
    public record Burden(ItemStack stack, BlockPos from, double worth) {}

    /** The nearest chest of the storage rooms he may take something out of, at most so many blocks from {@code at}. */
    @Nullable
    public static BlockPos chestNear(VillageManager village, ServerLevel level, BlockPos at, double far) {
        BlockPos best = null;
        for (Pile pile : Storage.of(village, level).piles) {
            BlockPos pos = pile.chest().pos();
            if (pos.distSqr(at) <= far * far && (best == null || pos.distSqr(at) < best.distSqr(at))) best = pos;
        }
        return best;
    }

    /** Takes the dearest pile of that chest, at most {@code most} things and so much worth; null: nothing there for him any more. */
    @Nullable
    public Burden carry(VillageManager village, ServerLevel level, BlockPos chest, int most, double worthMost) {
        Storage storage = Storage.of(village, level);
        Pile best = null;
        double dear = 0;
        int many = 0;
        for (Pile pile : storage.piles) {
            if (!pile.chest().pos().equals(chest)) continue;
            int may = (int) Math.min(Math.min(most, pile.chest().inventory().peek(pile.slot()).getCount()), storage.there[pile.kind()]);
            double each = storage.price[pile.kind()];
            if (each > 0) may = (int) Math.min(may, worthMost / each);
            if (may <= 0 || may * storage.price[pile.kind()] <= dear) continue;
            best = pile;
            dear = may * storage.price[pile.kind()];
            many = may;
        }
        if (best == null) return null;
        ItemStack shown = best.chest().inventory().peek(best.slot()).copy();
        Map<Kind, Integer> before = new HashMap<>(held);
        int got = takeOut(level, best.chest(), best.slot(), many);
        if (got <= 0) return null;
        held.forEach((kind, count) -> {
            int more = count - before.getOrDefault(kind, 0);
            if (more > 0) carried.merge(kind, more, Integer::sum);
        });
        changed(village, level, Set.of(best.chest().room()));
        return new Burden(shown.copyWithCount(got), best.chest().pos(), dear * got / many);
    }

    /** That one lets its burden fall: he has it no more. Returns what there was of it. */
    public ItemStack letsFall(ServerLevel level, Burden burden) {
        CompoundTag item = write(burden.stack(), level.registryAccess());
        Kind kind = item == null ? null : new Kind(burden.from().asLong(), item);
        int there = kind == null ? 0 : Math.min(held.getOrDefault(kind, 0), burden.stack().getCount());
        if (there <= 0) return ItemStack.EMPTY;
        if (held.merge(kind, -there, Integer::sum) <= 0) held.remove(kind);
        if (carried.containsKey(kind) && carried.merge(kind, -there, Integer::sum) <= 0) carried.remove(kind);
        return burden.stack().copyWithCount(there);
    }

    // =========================================================================
    // Taking
    // =========================================================================

    /** What there is for him to take now, in emeralds: loaded chests of the storage rooms, without what he never takes. */
    public static double worthInStorage(VillageManager village, ServerLevel level) {
        return Storage.of(village, level).worth();
    }

    /**
     * A lost raid: takes his share of every kind of thing in storage, all in this tick.
     *
     * @param villagers grown villagers, the Cursed among them
     * @param first     the village's very first raid of his
     * @param thiefHas  what the thief got away with, in emeralds; it is part of the share
     */
    public Taken take(VillageManager village, ServerLevel level, int villagers, int cursed, boolean first, double thiefHas) {
        Storage storage = Storage.of(village, level);
        double worth = LootRules.left(storage.worth(), thiefHas, LootRules.share(villagers, cursed, first));
        carriedSettled();
        long[] still = LootRules.amounts(storage.there, storage.price, worth);
        double gone = 0;
        long things = 0;
        Set<StorageBuilding> rooms = new HashSet<>();
        try {
            for (Pile pile : storage.piles) {
                int want = (int) Math.min(still[pile.kind()], Integer.MAX_VALUE);
                if (want <= 0) continue;
                Chest chest = pile.chest();
                ItemStack there = chest.inventory().peek(pile.slot());
                if (!mayTake(there)) continue;
                int got = takeOut(level, chest, pile.slot(), Math.min(want, there.getCount()));
                if (got <= 0) continue;
                still[pile.kind()] -= got;
                gone += got * storage.price[pile.kind()];
                things += got;
                rooms.add(chest.room());
            }
        } finally {
            changed(village, level, rooms);
        }
        return new Taken(gone, things, storage.unseen);
    }

    /** Moves up to {@code want} out of the slot to him; returns how many really came out. */
    private int takeOut(ServerLevel level, Chest chest, int slot, int want) {
        CompoundTag item = write(chest.inventory().peek(slot), level.registryAccess());
        // A thing that cannot be saved would be gone: it stays.
        if (item == null) return 0;
        ItemStack got = chest.inventory().take(slot, want);
        if (got.isEmpty()) return 0;
        touch(takenFrom, level, chest.pos());
        // Another mod's chest may hand out something else than it showed.
        CompoundTag out = write(got, level.registryAccess());
        held.merge(new Kind(chest.pos().asLong(), out != null ? out : item), got.getCount(), Integer::sum);
        return got.getCount();
    }

    /** Never tokens, named or enchanted things, full boxes, or what has no price ({@link RaidLoot#stealable}). */
    private static boolean mayTake(ItemStack stack) {
        return RaidLoot.stealable(stack, false) && !stack.has(DataComponents.STORED_ENCHANTMENTS);
    }

    /** One look through the storage rooms: every pile he may take from, and how much of each kind that is. */
    private static final class Storage {
        /** Things of one item and stack size have one price. */
        private record Priced(Item item, int most) {}

        private final List<Pile> piles = new ArrayList<>();
        private long[] there = new long[0];
        private double[] price = new double[0];
        private int unseen;

        double worth() {
            return LootRules.worth(there, price);
        }

        static Storage of(VillageManager village, ServerLevel level) {
            Storage storage = new Storage();
            StockReserves reserves = StockReserves.get(level.getServer());
            Map<Priced, Integer> kinds = new HashMap<>();
            Map<Item, Integer> kept = new HashMap<>();
            List<Long> there = new ArrayList<>();
            List<Double> price = new ArrayList<>();
            List<Chest> chests = new ArrayList<>();
            storage.unseen = chests(village, level, chests);
            for (Chest chest : chests) {
                for (int slot = 0; slot < chest.inventory().size(); slot++) {
                    ItemStack stack = chest.inventory().peek(slot);
                    if (!mayTake(stack)) continue;
                    int kind = kinds.computeIfAbsent(new Priced(stack.getItem(), stack.getMaxStackSize()), key -> kinds.size());
                    if (kind == there.size()) {
                        there.add(0L);
                        price.add(RaidLoot.value(stack) / stack.getCount());
                    }
                    // What the player ordered is put aside first.
                    int aside = kept.computeIfAbsent(stack.getItem(), item -> reserves.lockedAmount(village.getVillageId(), item));
                    long spare = LootRules.spare(stack.getCount(), aside);
                    kept.put(stack.getItem(), (int) (aside - (stack.getCount() - spare)));
                    there.set(kind, there.get(kind) + spare);
                    storage.piles.add(new Pile(chest, slot, kind));
                }
            }
            storage.there = there.stream().mapToLong(Long::longValue).toArray();
            storage.price = price.stream().mapToDouble(Double::doubleValue).toArray();
            return storage;
        }
    }

    // =========================================================================
    // Giving back
    // =========================================================================

    /**
     * He is beaten: what he holds goes back into the chest it came from, else into any other of the storage rooms; only what
     * fits nowhere drops at {@code dropAt}, for the village's archers or a player to pick up. Mostly done in one call; a very
     * full storage needs a few.
     */
    public Given giveBack(VillageManager village, ServerLevel level, Vec3 dropAt) {
        if (held.isEmpty()) {
            carriedSettled();
            return new Given(0, 0, true);
        }
        long stored = 0, dropped = 0;
        int drops = 0;
        boolean done = true, late = false, canDrop = chunk(level, BlockPos.containing(dropAt)) != null;
        List<Chest> chests = new ArrayList<>();
        // Part of the storage is out of sight: there may be room in it, so nothing is thrown on the ground yet.
        if (chests(village, level, chests) > 0) canDrop = false;
        Map<Long, Chest> byPos = new HashMap<>();
        for (Chest chest : chests) byPos.put(chest.pos().asLong(), chest);
        // Counted from here: however long the look round took, every call gets on.
        long until = System.nanoTime() + WORKS;
        Set<StorageBuilding> rooms = new HashSet<>();
        try {
            for (Iterator<Map.Entry<Kind, Integer>> all = held.entrySet().iterator(); all.hasNext(); ) {
                Map.Entry<Kind, Integer> entry = all.next();
                ItemStack one = read(entry.getKey().item(), level.registryAccess());
                // Its mod is gone: he keeps it, and it is no reason to call again.
                if (one == null) continue;
                Chest home = byPos.get(entry.getKey().from());
                int goes = backOnly ? Math.min(entry.getValue(), carried.getOrDefault(entry.getKey(), 0)) : entry.getValue();
                if (goes <= 0) continue;
                for (int size : LootRules.stacks(goes, one.getMaxStackSize())) {
                    late = System.nanoTime() > until || drops >= DROPS;
                    if (late) break;
                    // Counted off first: if a chest of another mod fails halfway, nothing is given twice.
                    entry.setValue(entry.getValue() - size);
                    if (backOnly) carried.merge(entry.getKey(), -size, Integer::sum);
                    ItemStack rest = store(level, one.copyWithCount(size), home, chests, rooms);
                    int left = rest.getCount();
                    stored += size - left;
                    if (left == 0) continue;
                    if (canDrop && drop(village, level, dropAt, rest)) {
                        dropped += left;
                        drops++;
                        continue;
                    }
                    // Nowhere to put it now: he holds it on, and the next kind may still fit.
                    entry.setValue(entry.getValue() + left);
                    if (backOnly) carried.merge(entry.getKey(), left, Integer::sum);
                    done = false;
                    break;
                }
                if (entry.getValue() <= 0) all.remove();
                if (late) break;
            }
        } finally {
            held.values().removeIf(count -> count <= 0);
            changed(village, level, rooms);
        }
        stuck = stored + dropped == 0 && !done && !late;
        if (done && !late) carriedSettled();
        return new Given(stored, dropped, done && !late);
    }

    /** Puts {@code stack} away and returns what fits nowhere. */
    private ItemStack store(ServerLevel level, ItemStack stack, @Nullable Chest home, List<Chest> chests, Set<StorageBuilding> rooms) {
        ItemStack rest = stack;
        if (home != null) rest = put(level, home, rest, rooms);
        // First where the player wants such things, then wherever there is room.
        for (int round = 0; round < 2 && !rest.isEmpty(); round++) {
            for (Chest chest : chests) {
                if (rest.isEmpty()) break;
                if (chest == home || chest.inventory().accepts(rest) <= 0) continue;
                if (round == 0 && !(chest.whole() && chest.room().chestCanAccept(level, chest.pos(), rest))) continue;
                rest = put(level, chest, rest, rooms);
            }
        }
        return rest;
    }

    private ItemStack put(ServerLevel level, Chest chest, ItemStack stack, Set<StorageBuilding> rooms) {
        // An upgrade that melts or deletes what goes in.
        if (SophisticatedCompat.transformsItems(level.getBlockEntity(chest.pos()))) return stack;
        ItemStack rest = chest.inventory().insert(stack, false);
        if (rest.getCount() < stack.getCount()) {
            touch(givenTo, level, chest.pos());
            rooms.add(chest.room());
        }
        return rest;
    }

    /** On the ground, for as long as it takes, and the village's own people may fetch it. */
    static boolean drop(VillageManager village, ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack);
        item.setUnlimitedLifetime();
        item.setInvulnerable(true);
        FieldPickup.mark(item, village.getVillageId());
        return level.addFreshEntity(item);
    }

    // =========================================================================
    // The village's chests
    // =========================================================================

    /** Adds every chest of the storage rooms that may be opened now, each once; returns how many are out of sight. */
    private static int chests(VillageManager village, ServerLevel level, List<Chest> into) {
        int unseen = 0;
        Set<Object> seen = new HashSet<>();
        ItemStack ours = new ItemStack(Items.PAPER);
        VillageTokenBinding.bind(ours, village);
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding room) || !room.isValid()) continue;
            boolean whole = true;
            for (BlockPos pos : room.getFunctionalBlocks()) whole &= isLoaded(level, pos);
            for (BlockPos pos : room.getFunctionalBlocks()) {
                if (!isLoaded(level, pos)) {
                    unseen++;
                    continue;
                }
                StorageInventory inventory = StorageContainers.inventory(level, pos);
                BlockEntity entity = level.getBlockEntity(pos);
                if (inventory == null || entity == null || !VillageTokenBinding.canUseChest(entity, ours)) continue;
                if (seen.add(inventory.key())) into.add(new Chest(room, whole, pos.immutable(), inventory));
            }
        }
        return unseen;
    }

    /** The block and those beside it (the other half of a chest) can be looked at without loading anything. */
    private static boolean isLoaded(ServerLevel level, BlockPos pos) {
        return chunk(level, pos.offset(-1, 0, -1)) != null && chunk(level, pos.offset(1, 0, 1)) != null
                && chunk(level, pos.offset(-1, 0, 1)) != null && chunk(level, pos.offset(1, 0, -1)) != null;
    }

    @Nullable
    private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static void touch(Set<ChunkPos> chunks, ServerLevel level, BlockPos pos) {
        chunks.add(new ChunkPos(pos));
        BlockPos other = StorageContainers.pairedChestPos(level, pos);
        if (other != null) chunks.add(new ChunkPos(other));
    }

    private static void changed(VillageManager village, ServerLevel level, Set<StorageBuilding> rooms) {
        for (StorageBuilding room : rooms) room.invalidateContentIndex();
        StockReserves.get(level.getServer()).forgetCounts();
        village.markPersistentDataDirty();
    }

    // =========================================================================
    // Writing to disk
    // =========================================================================

    /**
     * Run right after goods moved, in the same tick. Chests are saved with their chunks and his goods with the village, in two
     * files, so a crash between the two can never be ruled out. The side the goods LEAVE is written first and the other as soon
     * as that is on disk: a crash in between loses goods, it does not double them.
     *
     * <p>The server waits for the first file ({@link #WAITS} at most), so no ordinary save gets between. Only a slower
     * disk leaves a moment in which one could, and goods be doubled by a crash just then.
     */
    public void writeNow(VillageManager village, ServerLevel level) {
        write(village, level, WAITS);
    }

    /** The same in the same order, but the server waits for nothing: for the few things a cursed one carries, in the middle of the fight. */
    public void writeSoon(VillageManager village, ServerLevel level) {
        write(village, level, 0);
    }

    /** Somebody else took something out of that chest for him ({@code out}), or put it back: written with the next. */
    public void moved(ServerLevel level, BlockPos chest, boolean out) {
        touch(out ? takenFrom : givenTo, level, chest);
    }

    private void write(VillageManager village, ServerLevel level, long waits) {
        MinecraftServer server = level.getServer();
        Set<ChunkPos> from = new LinkedHashSet<>(takenFrom), to = new LinkedHashSet<>(givenTo);
        takenFrom.clear();
        givenTo.clear();
        // "save-off": somebody is copying the world. The ordinary save comes later.
        if (level.noSave() || from.isEmpty() && to.isEmpty()) return;
        village.markPersistentDataDirty();
        if (!from.isEmpty()) then(server, writeChunks(level, from), () -> writeVillage(server), waits);
        if (!to.isEmpty()) then(server, writeVillage(server), () -> writeChunks(level, to), waits);
    }

    /** {@code next} once {@code first} is done: at once if the disk is quick, else on the server thread as soon as it is. */
    private static void then(MinecraftServer server, CompletableFuture<Void> first, java.util.function.Supplier<CompletableFuture<Void>> next, long waits) {
        try {
            first.get(waits, TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            first.thenRunAsync(next::get, server).exceptionally(TollerLoot::failed);
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | RuntimeException e) {
            // The other side is not hurried either: on disk everything is still as it was before.
            failed(e);
            return;
        }
        // The second file too: a server killed while it was written lost the whole share (12-29).
        try {
            next.get().get(waits, TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            // it is on its way
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | RuntimeException e) {
            failed(e);
        }
    }

    @Nullable
    private static Void failed(Throwable e) {
        DynamicVillages.LOGGER.warn("[Toller] Could not write the goods right away, the next save does it: {}", e.toString());
        return null;
    }

    /** As the game saves a chunk (ChunkMap.save), without its pause of ten seconds. The chunk stays marked for the next save. */
    private static CompletableFuture<Void> writeChunks(ServerLevel level, Set<ChunkPos> chunks) {
        List<CompletableFuture<Void>> all = new ArrayList<>();
        for (ChunkPos pos : chunks) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            // Unloaded since: it was saved then.
            if (chunk == null) continue;
            CompoundTag tag = ChunkSerializer.write(level, chunk);
            NeoForge.EVENT_BUS.post(new ChunkDataEvent.Save(chunk, level, tag));
            all.add(level.getChunkSource().chunkMap.write(pos, tag));
        }
        return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
    }

    /** The villages' file, with whatever else of the world's own data waits to be saved. */
    private static CompletableFuture<Void> writeVillage(MinecraftServer server) {
        server.overworld().getDataStorage().save();
        CompletableFuture<Void> written = new CompletableFuture<>();
        // These run one after another, so this one comes after the file.
        IOUtilities.withIOWorker(() -> written.complete(null));
        return written;
    }

    // =========================================================================
    // Saving with the village
    // =========================================================================

    /** What he holds, for the village's data. Needs no registries: goods are kept the way they are saved. */
    public CompoundTag save() {
        ListTag goods = new ListTag();
        held.forEach((kind, count) -> {
            CompoundTag one = new CompoundTag();
            one.putLong(TAG_FROM, kind.from());
            one.putInt(TAG_COUNT, count);
            one.put(TAG_ITEM, kind.item().copy());
            if (carried.getOrDefault(kind, 0) > 0) one.putInt(TAG_CARRIED, carried.get(kind));
            goods.add(one);
        });
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_GOODS, goods);
        tag.putBoolean("backOnly", backOnly);
        return tag;
    }

    public void load(CompoundTag tag) {
        held.clear();
        carried.clear();
        backOnly = tag.getBoolean("backOnly");
        ListTag goods = tag.getList(TAG_GOODS, Tag.TAG_COMPOUND);
        for (int i = 0; i < goods.size(); i++) {
            CompoundTag one = goods.getCompound(i);
            int count = one.getInt(TAG_COUNT);
            CompoundTag item = one.getCompound(TAG_ITEM);
            if (count > 0 && !item.isEmpty()) {
                Kind kind = new Kind(one.getLong(TAG_FROM), item.copy());
                held.merge(kind, count, Integer::sum);
                if (one.getInt(TAG_CARRIED) > 0) carried.merge(kind, Math.min(count, one.getInt(TAG_CARRIED)), Integer::sum);
            }
        }
    }

    /** One of {@code stack} as it is saved, or null when it cannot be. */
    @Nullable
    private static CompoundTag write(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) return null;
        try {
            return stack.copyWithCount(1).save(registries) instanceof CompoundTag tag ? tag : null;
        } catch (RuntimeException e) {
            DynamicVillages.LOGGER.warn("[Toller] {} cannot be saved and stays where it is: {}", stack, e.toString());
            return null;
        }
    }

    /** The thing whole, or null: one read only in part would have lost what was special about it. */
    @Nullable
    private static ItemStack read(CompoundTag item, HolderLookup.Provider registries) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item).result()
                .filter(stack -> !stack.isEmpty()).orElse(null);
    }
}
