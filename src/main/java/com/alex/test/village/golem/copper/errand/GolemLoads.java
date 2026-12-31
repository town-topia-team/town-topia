package com.alex.test.village.golem.copper.errand;

import com.alex.test.LegacyModId;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * What the copper golems carry: the only truth of it ({@link LoadLog}); the golem in the world just shows it. Its own file, written each time a
 * golem's hands set out for a chest or a villager. The chest and the villager keep the number of the last step done to them among their own saved
 * data, so it reaches the disk together with their things.
 */
public final class GolemLoads extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_NAME = LegacyModId.SAVE_PREFIX + "_golem_loads", MARKS = LegacyModId.SAVE_PREFIX + ":copper_steps";
    private static final Factory<GolemLoads> FACTORY = new Factory<>(GolemLoads::new, GolemLoads::load, null);
    private static final int LOOKS_EVERY = 40;

    /** A kind of thing, damage and enchantments and all. */
    public record Thing(ItemStack one) {
        public static Thing of(ItemStack stack) { return new Thing(stack.copyWithCount(1)); }
        public ItemStack many(int count) { return one.copyWithCount(count); }
        @Override public boolean equals(Object o) { return o instanceof Thing t && ItemStack.isSameItemSameComponents(one, t.one); }
        @Override public int hashCode() { return ItemStack.hashItemAndComponents(one); }
    }

    /** A chest, or a villager by {@code getNpcId}. */
    public record Place(ResourceKey<Level> dimension, BlockPos pos, @Nullable UUID villager) {
        public static Place chest(ServerLevel level, StorageBuilding room, BlockPos pos) {
            return new Place(level.dimension(), room.primaryContainerPos(level, pos).immutable(), null);
        }
        public static Place villager(NpcEntity npc) { return villager(npc, BlockPos.ZERO); }
        /** ... with the chest where goods taken from him go when the golem cannot bring them on. */
        public static Place villager(NpcEntity npc, BlockPos chest) { return new Place(npc.level().dimension(), chest.immutable(), npc.getNpcId()); }

        /** A villager is the same one whatever chest goes with him. */
        @Override public boolean equals(Object o) {
            return o instanceof Place other && dimension.equals(other.dimension) && Objects.equals(villager, other.villager) && (villager != null || pos.equals(other.pos));
        }
        @Override public int hashCode() { return Objects.hash(dimension, villager, villager == null ? pos : null); }
    }

    private final LoadLog<Thing, Place> log = new LoadLog<>();
    /** Marks up to here are of no interest any more: the world was saved with what they stand for. */
    private long settled;
    private MinecraftServer server;
    private long savedAt;
    private static final long SAVES_APART = 20_000_000_000L;

    public static GolemLoads get(MinecraftServer server) {
        GolemLoads loads = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        loads.server = server;
        return loads;
    }

    // ---- what a golem does ----------------------------------------------------------------------------------------

    public ItemStack carried(UUID golem) {
        LoadLog.Load<Thing, Place> load = log.carried(golem);
        return load == null ? ItemStack.EMPTY : load.thing().many(load.count());
    }

    @Nullable
    public Place origin(UUID golem) {
        LoadLog.Load<Thing, Place> load = log.carried(golem);
        return load == null ? null : load.origin();
    }

    /** Its hands set out: written down now, done with {@link #take}, {@link #put} or {@link #give} when they get there. */
    public void plan(UUID golem, LoadLog.Kind kind, Place place, ItemStack what) {
        log.plan(golem, kind, place, Thing.of(what), what.getCount());
        writeNow();
    }

    public void cancel(UUID golem) {
        log.cancel(golem);
        setDirty();
    }

    /** The planned things out of the chest into its hands; how many there really were. */
    public int take(UUID golem, ServerLevel level, StorageBuilding room, @Nullable UUID forVillager) {
        LoadLog.Step<Thing, Place> step = planned(golem, LoadLog.Kind.TAKE);
        if (step == null) return 0;
        int got = room.takeExact(level, step.place().pos(), step.thing().many(step.count()), forVillager);
        return finish(golem, step, got);
    }

    /**
     * The planned things out of a villager's pack; {@code gives} takes them out and answers how many there were. Written down at once: the field they
     * came from is saved long before he is, so for a while nothing but this file knows of them.
     */
    public int receive(UUID golem, ToIntFunction<ItemStack> gives) {
        LoadLog.Step<Thing, Place> step = planned(golem, LoadLog.Kind.TAKE);
        if (step == null || step.place().villager() == null) return 0;
        int got = finish(golem, step, gives.applyAsInt(step.thing().many(step.count())));
        if (got > 0) writeNow();
        return got;
    }

    /** What it carries into the chest; how many went in. {@code back}: where it came from, whatever the chest is meant for. */
    public int put(UUID golem, ServerLevel level, StorageBuilding room, boolean back) {
        LoadLog.Step<Thing, Place> step = planned(golem, LoadLog.Kind.PUT);
        if (step == null) return 0;
        ItemStack stack = step.thing().many(step.count());
        if (back) room.returnToChest(level, step.place().pos(), stack);
        else room.putExact(level, step.place().pos(), stack);
        return finish(golem, step, step.count() - stack.getCount());
    }

    /** What it carries to the villager; {@code accepts} puts it in his pack and answers how many he took. */
    public int give(UUID golem, ToIntFunction<ItemStack> accepts) {
        LoadLog.Step<Thing, Place> step = planned(golem, LoadLog.Kind.GIVE);
        return step == null ? 0 : finish(golem, step, accepts.applyAsInt(step.thing().many(step.count())));
    }

    @Nullable
    private LoadLog.Step<Thing, Place> planned(UUID golem, LoadLog.Kind kind) {
        LoadLog.Step<Thing, Place> step = log.planned(golem);
        return step != null && step.kind() == kind ? step : null;
    }

    private int finish(UUID golem, LoadLog.Step<Thing, Place> step, int count) {
        if (count > 0) world.leaveMark(step.place(), golem, step.number(), count);
        log.done(golem, count);
        setDirty();
        return count;
    }

    // ---- a golem that cannot bring it any more ----------------------------------------------------------------------

    /** Straight back: into the chest it came from, else another of the village; {@code false} while there is no room for it. */
    public boolean bringBack(UUID golem) {
        log.cancel(golem);
        LoadLog.Load<Thing, Place> load = log.carried(golem);
        if (load == null) return true;
        ServerLevel level = server.getLevel(load.origin().dimension());
        if (level == null || !level.isLoaded(load.origin().pos())) return false;
        VillageManagerRegistry villages = VillageManagerRegistry.get(server);
        VillageManager village = villages.findVillageAt(level, load.origin().pos());
        // Paused, or asleep since the world was loaded and not drawn yet: its storage only looks as if it were gone.
        if (village == null ? villages.findPausedVillageAt(level, load.origin().pos()) != null : !isInSight(village, level)) return false;
        List<StorageBuilding> rooms = new ArrayList<>();
        // One with a broken door, or one too far away to be seen: later.
        boolean later = village != null && village.isStorageBroken();
        if (village != null) for (Building building : village.getBuildings())
            if (building instanceof StorageBuilding room) {
                if (room.isValid() && MainStorage.isLoaded(level, room)) rooms.add(room);
                else later = true;
            }
        // A deleted village's goods are nobody's in the next one: no room there takes them.
        rooms.removeIf(room -> !room.mayUse(level, load.thing().one()));
        for (StorageBuilding room : rooms)
            if (room.getFunctionalBlocks().contains(load.origin().pos()) && !room.changesThings(load.origin().pos()) && hasRoom(level, load) && putAway(golem, village, level, room, load.origin().pos(), true)) return true;
        StorageBuilding main = village == null ? null : MainStorage.of(village, level);
        if (main != null && rooms.remove(main)) rooms.addFirst(main);
        for (StorageBuilding room : rooms)
            for (int tries = 0; tries < 4; tries++) {
                LoadLog.Load<Thing, Place> left = log.carried(golem);
                if (left == null) return true;
                BlockPos chest = room.bestChestFor(level, left.thing().many(left.count()), pos -> true);
                if (chest == null) break;
                if (putAway(golem, village, level, room, chest, false)) return true;
            }
        if (later || !rooms.isEmpty()) return false;
        // No storage left in the whole village.
        LoadLog.Load<Thing, Place> left = log.carried(golem);
        BlockPos at = load.origin().pos().above();
        Containers.dropItemStack(level, at.getX(), at.getY(), at.getZ(), left.thing().many(left.count()));
        log.forget(golem);
        writeNow();
        return true;
    }

    /** Whether the village's storage rooms are all back after loading. */
    static boolean isInSight(VillageManager village, ServerLevel level) {
        return village.getGraph() != null && village.storageInSight(level) != null;
    }

    /** Asked first: each try is written to the disk. */
    private static boolean hasRoom(ServerLevel level, LoadLog.Load<Thing, Place> load) {
        BlockPos chest = load.origin().pos(), other = StorageContainers.pairedChestPos(level, chest);
        for (BlockPos pos : other == null ? List.of(chest) : List.of(chest, other))
            if (StorageContainers.inventory(level, pos) instanceof StorageInventory one && one.accepts(load.thing().one()) > 0) return true;
        return false;
    }

    private boolean putAway(UUID golem, VillageManager village, ServerLevel level, StorageBuilding room, BlockPos chest, boolean back) {
        ItemStack load = carried(golem);
        Place from = origin(golem);
        plan(golem, LoadLog.Kind.PUT, Place.chest(level, room, chest), load);
        int in = put(golem, level, room, back);
        // A worker's own goods, only brought in another way.
        if (in > 0 && from != null && from.villager() != null) GolemCollect.banked(village, level, from.villager(), load.getItem(), in);
        return log.carried(golem) == null;
    }

    /** From the server's tick: loads whose golem fell or is no more, or whose village was deleted. */
    public void look() {
        if (server.getTickCount() % LOOKS_EVERY != 0) return;
        GolemBook book = GolemBook.get(server);
        for (UUID golem : log.settledLoads()) {
            UUID village = book.villageOf(golem);
            if (book.mayStillCarry(golem) && (village != null && VillageManagerRegistry.get(server).exists(village) || cameFromAVillage(golem))) continue;
            if (!bringBack(golem)) continue;
            for (ServerLevel level : server.getAllLevels()) if (level.getEntity(golem) instanceof CopperGolemEntity one) one.showLoad();
        }
    }

    /** Golems outlive their village and live in the next one, though the book still has them under the old. */
    private boolean cameFromAVillage(UUID golem) {
        LoadLog.Load<Thing, Place> load = log.carried(golem);
        ServerLevel level = load == null ? null : server.getLevel(load.origin().dimension());
        return level != null && VillageManagerRegistry.get(server).findVillageAt(level, load.origin().pos()) != null;
    }

    // ---- after a crash ----------------------------------------------------------------------------------------------

    private final Marked world = new Marked();

    private final class Marked implements LoadLog.World<Thing, Place> {
        @Nullable private NpcEntity back;

        @Nullable
        private BlockEntity chest(Place place) {
            ServerLevel level = server.getLevel(place.dimension());
            return level == null ? null : level.getBlockEntity(place.pos());
        }

        @Nullable
        private NpcEntity villager(Place place) {
            if (back != null && back.getNpcId().equals(place.villager())) return back;
            ServerLevel level = server.getLevel(place.dimension());
            if (level == null) return null;
            for (NpcEntity npc : level.getEntities(EntityTypeTest.forClass(NpcEntity.class), npc -> place.villager().equals(npc.getNpcId()))) return npc;
            return null;
        }

        @Override public State state(Place place) {
            if (place.villager() != null) return villager(place) == null ? State.LATER : State.HERE;
            ServerLevel level = server.getLevel(place.dimension());
            return level != null && StorageContainers.inventory(level, place.pos()) != null && chest(place) != null ? State.HERE : State.GONE;
        }

        @Nullable
        private CompoundTag data(Place place) {
            if (place.villager() != null) return villager(place) instanceof NpcEntity npc ? npc.getPersistentData() : null;
            return chest(place) instanceof BlockEntity chest ? chest.getPersistentData() : null;
        }

        private long[] read(Place place, UUID golem) {
            CompoundTag data = data(place);
            long[] mark = data == null ? new long[0] : data.getCompound(MARKS).getLongArray(golem.toString());
            return mark.length == 2 ? mark : new long[2];
        }

        @Override public long mark(Place place, UUID golem) { return read(place, golem)[0]; }
        @Override public int marked(Place place, UUID golem) { return (int) read(place, golem)[1]; }

        void leaveMark(Place place, UUID golem, long number, int count) {
            CompoundTag data = data(place);
            if (data == null) return;
            CompoundTag marks = data.getCompound(MARKS);
            for (String old : List.copyOf(marks.getAllKeys())) if (marks.getLongArray(old).length != 2 || marks.getLongArray(old)[0] <= settled) marks.remove(old);
            marks.putLongArray(golem.toString(), new long[]{number, count});
            data.put(MARKS, marks);
            if (place.villager() == null && chest(place) instanceof BlockEntity chest) chest.setChanged();
        }

        /** Both halves of a double chest, the one with the mark first. */
        private List<StorageInventory> halves(Place place) {
            ServerLevel level = server.getLevel(place.dimension());
            BlockPos other = StorageContainers.pairedChestPos(level, place.pos());
            StorageInventory one = StorageContainers.inventory(level, place.pos()), two = other == null ? null : StorageContainers.inventory(level, other);
            List<StorageInventory> out = new ArrayList<>();
            if (one != null) out.add(one);
            if (two != null && (one == null || !two.key().equals(one.key()))) out.add(two);
            return out;
        }

        @Override public int take(Place place, Thing thing, int count, UUID golem, long number) {
            int got = 0;
            if (place.villager() != null) {
                NpcEntity npc = villager(place);
                if (npc != null) for (int slot = 0; slot < InventoryManager.SIZE && got < count; slot++) {
                    ItemStack stack = npc.getInventory().getSlot(slot);
                    if (!ItemStack.isSameItemSameComponents(stack, thing.one())) continue;
                    int some = Math.min(count - got, stack.getCount());
                    if (npc.getInventory().reduceSlot(slot, some)) got += some;
                }
            } else for (StorageInventory chest : halves(place)) for (int slot = 0; slot < chest.size() && got < count; slot++)
                if (ItemStack.isSameItemSameComponents(chest.peek(slot), thing.one())) got += chest.take(slot, Math.min(count - got, chest.peek(slot).getCount())).getCount();
            leaveMark(place, golem, number, got);
            LOGGER.info("[GolemLoads] The server had stopped without saving: {}x {} taken again at {}.", got, thing.one().getItem(), place);
            return got;
        }

        @Override public int put(Place place, Thing thing, int count, UUID golem, long number) {
            int in;
            if (place.villager() != null) {
                NpcEntity npc = villager(place);
                in = npc == null ? 0 : Math.min(count, npc.getInventory().capacityFor(thing.many(count)));
                if (in > 0 && !npc.getInventory().addItem(thing.many(in))) in = 0;
            } else {
                ItemStack left = thing.many(count);
                for (StorageInventory chest : halves(place)) if (!left.isEmpty()) left = chest.insert(left, false);
                in = count - left.getCount();
            }
            leaveMark(place, golem, number, in);
            LOGGER.info("[GolemLoads] The server had stopped without saving: {}x {} put again at {}.", in, thing.one().getItem(), place);
            return in;
        }

        @Override public boolean isSomebody(Place place) { return place.villager() != null; }

        @Override public void stow(Thing thing, int count, Place origin) {
            // Taken from him: to the chest it was meant for. Else to where he is.
            log.strand(thing, count, origin.villager() != null && back != null && origin.pos().equals(BlockPos.ZERO) ? new Place(origin.dimension(), back.blockPosition(), null) : origin);
        }
    }

    /** Once, before any golem moves. */
    public void afterCrash() {
        log.replay(world);
        setDirty();
    }

    public void cameBack(NpcEntity npc) {
        if (log.owed().isEmpty()) return;
        world.back = npc;
        try {
            if (log.cameBack(Place.villager(npc), world)) setDirty();
        } finally {
            world.back = null;
        }
    }

    // ---- the file -----------------------------------------------------------------------------------------------------

    private void writeNow() {
        setDirty();
        super.save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(DATA_NAME + ".dat").toFile(), server.registryAccess());
        // Written again with the world, then without what the world has saved itself.
        setDirty();
    }

    /** The world is being saved, chests and villagers with it. Two saves right after each other count as one: Minecraft leaves out what it has just saved. */
    public void worldSaved() {
        long now = System.nanoTime();
        if (savedAt != 0 && now - savedAt < SAVES_APART) return;
        savedAt = now;
        settled = log.worldSaved();
        setDirty();
    }

    private static CompoundTag write(Place place) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dim", place.dimension().location().toString());
        tag.putLong("Pos", place.pos().asLong());
        if (place.villager() != null) tag.putUUID("Villager", place.villager());
        return tag;
    }

    private static Place readPlace(CompoundTag tag) {
        return new Place(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("Dim"))), BlockPos.of(tag.getLong("Pos")), tag.hasUUID("Villager") ? tag.getUUID("Villager") : null);
    }

    private static CompoundTag write(UUID golem, Thing thing, int count, @Nullable Place place, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Golem", golem);
        tag.put("Thing", thing.one().save(registries));
        tag.putInt("Count", count);
        if (place != null) tag.put("Place", write(place));
        return tag;
    }

    private static CompoundTag write(UUID golem, LoadLog.Step<Thing, Place> step, HolderLookup.Provider registries) {
        CompoundTag one = write(golem, step.thing(), step.count(), step.place(), registries);
        one.putLong("Number", step.number());
        one.putString("Kind", step.kind().name());
        one.putBoolean("Done", step.done());
        return one;
    }

    private static void readSteps(ListTag from, HolderLookup.Provider registries, java.util.function.BiConsumer<UUID, LoadLog.Step<Thing, Place>> to) {
        for (Tag each : from) {
            CompoundTag one = (CompoundTag) each;
            orLeaveOut(one, () -> ItemStack.parse(registries, one.getCompound("Thing")).ifPresent(stack -> to.accept(one.getUUID("Golem"), new LoadLog.Step<>(one.getLong("Number"),
                    LoadLog.Kind.valueOf(one.getString("Kind")), readPlace(one.getCompound("Place")), new Thing(stack), one.getInt("Count"), one.getBoolean("Done")))));
        }
    }

    /** One broken line in the file must not cost all the others. */
    private static void orLeaveOut(CompoundTag one, Runnable read) {
        try {
            read.run();
        } catch (RuntimeException broken) {
            LOGGER.warn("[GolemLoads] Left out a load that could not be read: {} ({})", one, broken.toString());
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("Last", log.last);
        tag.putLong("Settled", settled);
        ListTag loads = new ListTag(), steps = new ListTag();
        for (Map.Entry<UUID, LoadLog.Own<Thing, Place>> entry : log.golems.entrySet()) {
            LoadLog.Load<Thing, Place> base = entry.getValue().base;
            if (base != null) loads.add(write(entry.getKey(), base.thing(), base.count(), base.origin(), registries));
            for (LoadLog.Step<Thing, Place> step : entry.getValue().steps) steps.add(write(entry.getKey(), step, registries));
        }
        for (LoadLog.Owed<Thing, Place> one : log.limbo) steps.add(write(one.golem(), one.step(), registries));
        ListTag owed = new ListTag();
        for (LoadLog.Owed<Thing, Place> one : log.kept) {
            CompoundTag line = write(one.golem(), one.step(), registries);
            line.putInt("Held", one.held());
            owed.add(line);
        }
        tag.put("Owed", owed);
        tag.put("Loads", loads);
        tag.put("Steps", steps);
        return tag;
    }

    private static GolemLoads load(CompoundTag tag, HolderLookup.Provider registries) {
        GolemLoads out = new GolemLoads();
        out.log.last = tag.getLong("Last");
        out.settled = tag.getLong("Settled");
        for (Tag each : tag.getList("Loads", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            // A mod taken away takes its things with it.
            orLeaveOut(one, () -> ItemStack.parse(registries, one.getCompound("Thing")).ifPresent(stack ->
                    out.log.had(one.getUUID("Golem"), new LoadLog.Load<>(new Thing(stack), one.getInt("Count"), readPlace(one.getCompound("Place"))))));
        }
        readSteps(tag.getList("Steps", Tag.TAG_COMPOUND), registries, out.log::did);
        for (Tag each : tag.getList("Owed", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            ListTag line = new ListTag();
            line.add(one);
            // Without it: from a version before 12-31.
            readSteps(line, registries, (golem, step) -> out.log.owes(one.contains("Held") ? new LoadLog.Owed<>(golem, step, one.getInt("Held")) : new LoadLog.Owed<>(golem, step)));
        }
        return out;
    }
}
