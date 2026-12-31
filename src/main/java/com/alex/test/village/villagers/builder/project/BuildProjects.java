package com.alex.test.village.villagers.builder.project;

import it.unimi.dsi.fastutil.ints.Int2ByteMap;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every ordered build, saved with the world. A project is a blueprint already turned and
 * mirrored, stored by {@link BlueprintStore}, with the spot it goes. The Builder works on the open ones; those that are
 * done move to a list of their own ({@link #finish}), so whoever asks for a village's orders gets the open ones only.
 */
public final class BuildProjects extends SavedData {
    private static final String DATA_NAME = "dynamicvillages_build_projects";
    private static final SavedData.Factory<BuildProjects> FACTORY =
            new SavedData.Factory<>(BuildProjects::new, BuildProjects::load, null);
    /** Projects one village may have waiting. */
    public static final int MAX_PER_VILLAGE = 8;
    /** Finished ones the desk goes on listing; those with blocks left out stay on top of that, until this many in all. */
    private static final int KEEP_FINISHED = 10, MOST_FINISHED = 30;

    /** One ordered build. {@code origin} is the lowest corner; the size is the turned blueprint's. */
    public static final class Project {
        public final UUID id;
        public final UUID villageId;
        public final String dimension;
        public final String name;
        public final String fileHash;
        public final BlockPos origin;
        public final int sizeX, sizeY, sizeZ, blocks;
        // Orders made in Creative were saved "free" until 10-25; that tag in old saves is ignored.
        @Nullable public final UUID orderedBy;
        public final long orderedAt;
        public BuildStatus status = BuildStatus.WAITING;
        // Building progress (round 5), saved so a restart carries on where it was.
        /** {@link #CLEAR}, {@link #SOLID} or {@link #REST}. */
        public int phase;
        /** Next cell of this phase, by the order in {@code BuildSite}. */
        public int cursor;
        /**
         * The cursor's layer, worked from its far end (two Builders, 10-25): its last cell not done yet, or
         * -1 until set. With one Builder it stays at the layer's end; cells past it in that layer are done.
         */
        public int back = -1;
        /** Blocks changed in this pass over every phase, and how often a cell was put off in it. */
        public int changedThisPass, deferred;
        /**
         * Cells (their index in this phase) put off out of turn, before a marker came to them: it goes past them. Not saved:
         * after a restart he only tries them once more. Cleared whenever the markers are set back or the phase changes.
         */
        public final it.unimi.dsi.fastutil.ints.IntOpenHashSet aside = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        /**
         * False: the first pass, over every cell. True once that is through: from then on a pass goes only to
         * the cells that are wrong ({@link SiteTally#gather}).
         */
        public boolean leftovers;
        /**
         * Cells put off and not right yet, by their number in the blueprint: why, and whether something stood there
         * that he was to clear away ({@link PutOff#save}).
         */
        public final Int2ByteOpenHashMap putOff = new Int2ByteOpenHashMap();
        /** Once it is finished: the cells that are not as in the blueprint, lowest first. */
        public int[] missed = {};
        /** Ordered again with "Try again": only these cells are his business, the rest is as the player left it. Empty: all. */
        public final IntOpenHashSet only = new IntOpenHashSet();
        /** The cells he filled himself, and who paid for them. */
        public final PlacedCells placed = new PlacedCells();
        /**
         * He takes it down again: the blocks of {@link #placed} that still stand, and nothing else. An order of its own, that
         * only ever clears ({@link #CLEAR}): the first pass takes what hangs on the walls, those over the leftovers the rest.
         */
        public boolean takeDown;
        /** Whoever ordered it has heard that it is finished. */
        public boolean told = true;
        /** It was finished once, and whoever built it has learned from that; "Try again" teaches nothing twice. */
        public boolean learned;
        /**
         * The file of the building alone, when his own ({@link #fileHash}) has blocks under it for a slope as well: the one to
         * build it from again somewhere else. "" when there is none, and in orders of before 12-29. Ask {@link #plainFile}.
         */
        public String plain = "";
        /** What it will be for the village, and the building token in its slot. */
        public final OrderToken token = new OrderToken();
        /** Its armour stands: those done, and those that are his. */
        public final OrderStands stands = new OrderStands();
        /** Buildings (by item frame) that reached into the site's box when it was ordered: never his to dig into. */
        public final java.util.Set<UUID> older = new java.util.HashSet<>();
        /** The steps there were to do when the site was first counted ({@link SiteTally}); 0 until then. */
        public int toDo;
        /** Passes in a row that changed nothing but put cells off. */
        public int idlePasses;
        /**
         * Blocks there were none of when he came to them, with why: he leaves their cells open, goes on, and comes back
         * when there are some (round 4 of the 12-28 plan).
         */
        public final java.util.Map<Item, ShortWhy> shortOf = new java.util.LinkedHashMap<>();
        /**
         * "Build without these" on the desk: blocks he does not wait for. That is all it says: what there is of them, or comes
         * later, he still puts in. Asked with {@link #goesWithout}, which knows the blocks nobody can get as well.
         */
        public final java.util.Set<Item> without = new java.util.LinkedHashSet<>();
        /** Solid blocks higher up are still to do: he stopped {@code GAP_LAYERS} over the lowest gap in the walls. */
        public boolean wallsLeft;
        /** Not saved: all that is left to do needs blocks there are none of, or a player ({@link PutOff#needsPlayer}). */
        public boolean outOf;
        /** Not saved: game time before which a block that couldn't be fetched or made is not tried again. */
        public final java.util.Map<Item, Long> shortUntil = new java.util.HashMap<>();
        /** Not saved: game time of each Builder's next look whether some of {@link #shortOf} came. */
        public final java.util.Map<UUID, Long> shortLooks = new java.util.HashMap<>();
        /** 0 to 100, for the Projects tab. */
        public int progress;
        /** The player paused it on the Projects tab; nobody works on it until resumed. */
        public boolean paused;
        /** Not saved: game time before which nobody works on it (waiting for blocks, a full chest...). */
        public long waitUntil;
        /**
         * Not saved: one Builder waiting on its own (short of blocks, a chest in its way), by villager, until
         * game time; the other Builder carries on (two Builders round 3, 10-25). Cleared where waitUntil is.
         */
        public final java.util.Map<UUID, Long> builderWaits = new java.util.HashMap<>();
        public static final int CLEAR = 0, SOLID = 1, REST = 2;

        public Project(UUID id, UUID villageId, String dimension, String name, String fileHash, BlockPos origin,
                       int sizeX, int sizeY, int sizeZ, int blocks, @Nullable UUID orderedBy, long orderedAt) {
            this.id = id;
            this.villageId = villageId;
            this.dimension = dimension;
            this.name = name;
            this.fileHash = fileHash;
            this.origin = origin;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.blocks = blocks;
            this.orderedBy = orderedBy;
            this.orderedAt = orderedAt;
        }

        /** Something about the blocks changed (given, free building): whoever waits looks again now. */
        public void lookAgain() {
            if (waitUntil != Long.MAX_VALUE) waitUntil = 0;
            builderWaits.clear();
            shortUntil.clear();
            shortLooks.clear();
        }

        public BlockPos max() {
            return origin.offset(sizeX - 1, sizeY - 1, sizeZ - 1);
        }

        /** The stored file of the building as it was ordered, without what went under it. */
        public String plainFile() {
            return plain.isEmpty() ? fileHash : plain;
        }

        /** Where this cell of the blueprint is in the world (X fastest, then Z, then Y). */
        public BlockPos pos(int cell) {
            return origin.offset(cell % sizeX, cell / (sizeX * sizeZ), cell / sizeX % sizeZ);
        }

        /** Of this block he takes what there is, and never waits for more. */
        public boolean goesWithout(Item item) {
            return without.contains(item) || BuildItems.neverHad(item);
        }

        /** He is out of this block, and the order waits for it. */
        public boolean waitsFor(Item item) {
            return shortOf.containsKey(item) && !goesWithout(item);
        }

        /** "Build without these": he waits no more for any block he is out of now. False: he waited for none. */
        boolean goOnWithout() {
            List<Item> waited = shortOf.keySet().stream().filter(this::waitsFor).toList();
            if (waited.isEmpty()) return false;
            without.addAll(waited);
            outOf = false;
            if (status.waitsForBlocks()) status = BuildStatus.WAITING;
            lookAgain();
            return true;
        }

        /** Why this cell was put off; {@link PutOff#NONE} too when it was not. */
        public PutOff reason(int cell) {
            return PutOff.of(putOff.getOrDefault(cell, (byte) 0));
        }

        /** The cell is this order's business ({@link #only}; for one that is taken down, those he filled). */
        public boolean within(int cell) {
            return (only.isEmpty() || only.contains(cell)) && (!takeDown || placed.has(cell));
        }

        /** The phase whose end is the end of a pass. */
        public int lastPhase() {
            return takeDown ? CLEAR : REST;
        }

        /** An order that takes this one down again, what is noted of it taken over: a new one, so whoever works on this one stops. */
        public Project down(UUID orderedBy, long now) {
            Project down = new Project(UUID.randomUUID(), villageId, dimension, name, fileHash, origin, sizeX, sizeY, sizeZ,
                    placed.size(), orderedBy, now);
            down.takeDown = true;
            down.plain = plain;
            down.placed.copy(placed);
            down.older.addAll(older);
            down.token.hungAt = token.hungAt;
            down.stands.copy(stands);
            return down;
        }

        /** The cells that wait for a player, lowest first. None when it is taken down: what can't go stays, he never waits. */
        public int[] askedCells() {
            if (takeDown) return new int[0];
            return putOff.int2ByteEntrySet().stream().filter(each -> PutOff.of(each.getByteValue()).needsPlayer())
                    .mapToInt(Int2ByteMap.Entry::getIntKey).sorted().toArray();
        }

        /** The two boxes share at least one block. */
        public boolean overlaps(BlockPos min, BlockPos max) {
            BlockPos own = max();
            return min.getX() <= own.getX() && max.getX() >= origin.getX()
                    && min.getY() <= own.getY() && max.getY() >= origin.getY()
                    && min.getZ() <= own.getZ() && max.getZ() >= origin.getZ();
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putUUID("village", villageId);
            tag.putString("dimension", dimension);
            tag.putString("name", name);
            tag.putString("file", fileHash);
            if (!plain.isEmpty()) tag.putString("plain", plain);
            tag.put("origin", NbtUtils.writeBlockPos(origin));
            tag.putInt("sx", sizeX);
            tag.putInt("sy", sizeY);
            tag.putInt("sz", sizeZ);
            tag.putInt("blocks", blocks);
            if (orderedBy != null) tag.putUUID("by", orderedBy);
            tag.putLong("at", orderedAt);
            tag.put("state", status.save());
            tag.putInt("phase", phase);
            tag.putInt("cursor", cursor);
            tag.putInt("back", back);
            tag.putInt("changed", changedThisPass);
            tag.putInt("deferred", deferred);
            tag.putInt("idle", idlePasses);
            tag.putInt("progress", progress);
            tag.putBoolean("paused", paused);
            tag.putBoolean("leftovers", leftovers);
            tag.putInt("todo", toDo);
            int[] off = new int[putOff.size() * 2];
            int i = 0;
            for (Int2ByteMap.Entry each : putOff.int2ByteEntrySet()) {
                off[i++] = each.getIntKey();
                off[i++] = each.getByteValue();
            }
            tag.putIntArray("putoff", off);
            CompoundTag missing = new CompoundTag();
            shortOf.forEach((item, why) -> missing.putString(BuiltInRegistries.ITEM.getKey(item).toString(), why.name()));
            tag.put("short", missing);
            if (!without.isEmpty()) {
                ListTag list = new ListTag();
                for (Item item : without) list.add(net.minecraft.nbt.StringTag.valueOf(BuiltInRegistries.ITEM.getKey(item).toString()));
                tag.put("without", list);
            }
            tag.putBoolean("wallsleft", wallsLeft);
            ListTag before = new ListTag();
            for (UUID building : older) before.add(NbtUtils.createUUID(building));
            tag.put("older", before);
            if (missed.length > 0) tag.putIntArray("missed", missed);
            if (!only.isEmpty()) tag.putIntArray("only", only.toIntArray());
            if (!told) tag.putBoolean("untold", true);
            if (takeDown) tag.putBoolean("takedown", true);
            if (learned) tag.putBoolean("learned", true);
            if (placed.known()) tag.put("placed", placed.save());
            tag.put("token", token.save(registries));
            if (!stands.isEmpty()) tag.put("stands", stands.save());
            return tag;
        }

        @Nullable
        static Project load(CompoundTag tag, HolderLookup.Provider registries) {
            if (!tag.hasUUID("id") || !tag.hasUUID("village")) return null;
            BlockPos origin = NbtUtils.readBlockPos(tag, "origin").orElse(null);
            if (origin == null) return null;
            Project project = new Project(tag.getUUID("id"), tag.getUUID("village"), tag.getString("dimension"),
                    tag.getString("name"), tag.getString("file"), origin, tag.getInt("sx"), tag.getInt("sy"),
                    tag.getInt("sz"), tag.getInt("blocks"), tag.hasUUID("by") ? tag.getUUID("by") : null,
                    tag.getLong("at"));
            // Saves of before 12-28 hold the words themselves: shown as they are until he does something.
            if (tag.contains("state")) project.status = BuildStatus.load(tag.getCompound("state")).away();
            else if (tag.contains("status")) project.status = BuildStatus.old(tag.getString("status"));
            project.phase = tag.getInt("phase");
            project.cursor = tag.getInt("cursor");
            // Saves before 10-25 have none (getInt would say 0, a real cell): set at the next look.
            project.back = tag.contains("back") ? tag.getInt("back") : -1;
            project.changedThisPass = tag.getInt("changed");
            project.deferred = tag.getInt("deferred");
            project.idlePasses = tag.getInt("idle");
            project.progress = tag.getInt("progress");
            project.paused = tag.getBoolean("paused");
            project.token.load(tag.getCompound("token"), registries, project.orderedBy);
            project.stands.load(tag.getCompound("stands"));
            project.takeDown = tag.getBoolean("takedown");
            project.plain = tag.getString("plain");
            project.learned = tag.getBoolean("learned");
            if (tag.contains("placed", Tag.TAG_COMPOUND)) project.placed.load(tag.getCompound("placed"));
            // Begun before it was noted which blocks are his. One he has not begun with yet is noted from here on.
            else if (tag.contains("status") || project.phase > CLEAR || project.cursor > 0 || project.changedThisPass > 0
                    || project.idlePasses > 0 || tag.getBoolean("leftovers")) project.placed.unknown();
            if (!tag.contains("todo")) {
                fromBeforeTally(project);
                return project;
            }
            project.leftovers = tag.getBoolean("leftovers");
            project.toDo = tag.getInt("todo");
            int[] off = tag.getIntArray("putoff");
            for (int i = 0; i + 1 < off.length; i += 2) project.putOff.put(off[i], (byte) off[i + 1]);
            CompoundTag missing = tag.getCompound("short");
            for (String key : missing.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                // A block of a mod taken out since is no item any more.
                if (id != null) {
                    BuiltInRegistries.ITEM.getOptional(id).ifPresent(item ->
                            project.shortOf.put(item, ShortWhy.byName(missing.getString(key))));
                }
            }
            for (Tag each : tag.getList("without", Tag.TAG_STRING)) {
                ResourceLocation id = ResourceLocation.tryParse(each.getAsString());
                if (id != null) BuiltInRegistries.ITEM.getOptional(id).ifPresent(project.without::add);
            }
            project.wallsLeft = tag.getBoolean("wallsleft");
            for (Tag building : tag.getList("older", Tag.TAG_INT_ARRAY)) project.older.add(NbtUtils.loadUUID(building));
            project.missed = tag.getIntArray("missed");
            for (int cell : tag.getIntArray("only")) project.only.add(cell);
            project.told = !tag.getBoolean("untold");
            return project;
        }

        /**
         * An order from before 12-28 doesn't know which cells were put off. When there were any it gets one full pass
         * from the start, as it would have had. Its bar goes by the blueprint's blocks: how many there were to do is gone.
         */
        private static void fromBeforeTally(Project project) {
            if (project.phase > CLEAR || project.cursor > 0 || project.changedThisPass > 0 || project.idlePasses > 0) {
                project.toDo = project.blocks;
            }
            if (project.deferred == 0) return;
            project.phase = CLEAR;
            project.cursor = 0;
            project.back = -1;
            project.deferred = 0;
        }
    }

    private final List<Project> projects = new ArrayList<>();
    /** Done, of every village, the oldest first. */
    private final List<Project> finished = new ArrayList<>();
    /** Building tokens that go back to the player who gave them, once there is room for them ({@link OrderTokens#handOver}). */
    private final Map<UUID, List<ItemStack>> owed = new LinkedHashMap<>();
    /** What players are still to hear of orders they had a part in. */
    final OrderNews news = new OrderNews();
    /** Read from the world's save, not begun empty: nothing was there yet, or it could not be read. */
    private boolean fromSave;

    public static BuildProjects get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public List<Project> all() {
        return List.copyOf(projects);
    }

    public List<Project> forVillage(UUID villageId) {
        List<Project> out = new ArrayList<>();
        for (Project project : projects) {
            if (project.villageId.equals(villageId)) out.add(project);
        }
        return out;
    }

    /** Projects in this world whose box meets this box. */
    @Nullable
    public Project overlapping(String dimension, BlockPos min, BlockPos max) {
        for (Project project : projects) {
            if (project.dimension.equals(dimension) && project.overlaps(min, max)) return project;
        }
        return null;
    }

    @Nullable
    public Project byId(UUID id) {
        for (Project project : projects) {
            if (project.id.equals(id)) return project;
        }
        return null;
    }

    /** True when an open order builds from this stored file. */
    public boolean fileUsed(String fileHash) {
        for (Project project : projects) {
            if (project.fileHash.equals(fileHash)) return true;
        }
        return false;
    }

    /** Every stored file an order uses, open or finished; null when there is no telling (the list was not read from a save). */
    @Nullable
    public Set<String> files() {
        if (!fromSave) return null;
        Set<String> out = new HashSet<>();
        for (List<Project> list : List.of(projects, finished)) {
            for (Project project : list) {
                out.add(project.fileHash);
                out.add(project.plainFile());
            }
        }
        return out;
    }

    // =========================================================================
    // Finished ones (round 6 of the 12-28 plan)
    // =========================================================================

    /**
     * It is done, but for the cells in {@code missed}: off the orders and onto the list of finished ones. It takes none
     * of the village's places any more, and its spot is free for another order. {@code told}: who ordered it heard.
     */
    public void finish(Project project, int[] missed, boolean told) {
        if (!projects.remove(project)) return;
        owe(project);
        project.missed = missed;
        project.told = told;
        project.only.clear();
        project.shortOf.clear();
        project.outOf = false;
        project.leftovers = true;
        project.progress = missed.length == 0 ? 100 : Math.min(99, project.progress);
        project.status = done(project);
        finished.add(project);
        trim(project.villageId);
        setDirty();
    }

    private static BuildStatus done(Project project) {
        return BuildStatus.of(project.takeDown ? BuildStatus.Kind.DOWN_DONE : BuildStatus.Kind.DONE, project.missed.length);
    }

    /** Some of the blocks left out are there now (a player put them in), or of those that were to go, gone. */
    public void missing(Project project, int[] missed) {
        project.missed = missed;
        project.putOff.keySet().retainAll(new IntOpenHashSet(missed));
        project.stands.keepLeft(missed);
        project.status = done(project);
        if (missed.length == 0) project.progress = 100;
        setDirty();
    }

    /** This village's finished ones, the newest first. */
    public List<Project> finishedOf(UUID villageId) {
        List<Project> out = new ArrayList<>();
        for (Project project : finished) if (project.villageId.equals(villageId)) out.add(0, project);
        return out;
    }

    @Nullable
    public Project finishedById(UUID id) {
        for (Project project : finished) if (project.id.equals(id)) return project;
        return null;
    }

    /** "Close" on the desk: off the list. The building stays as it is. */
    public void close(Project project) {
        if (finished.remove(project)) setDirty();
    }

    /**
     * "Try again": back among the orders, as the village's first, for the blocks that were left out and for nothing
     * else: what the player changed in the building since is none of his business.
     */
    public void reopen(Project project) {
        if (!finished.remove(project)) return;
        for (int cell : project.missed) project.only.add(cell);
        project.missed = new int[0];
        project.stands.tryAgain();
        // This time he waits for them: the player means to bring them now, or can send him on once more.
        project.without.clear();
        project.putOff.values().removeIf(why -> PutOff.of(why) == PutOff.NONE_HAD);
        project.told = true;
        project.status = BuildStatus.WAITING;
        // As after a restart in the middle of the leftovers: he looks the site over, then goes to what is wrong.
        project.phase = project.lastPhase();
        project.cursor = project.sizeX * project.sizeY * project.sizeZ;
        project.back = -1;
        project.aside.clear();
        project.changedThisPass = 1;
        project.deferred = 0;
        project.idlePasses = 0;
        project.wallsLeft = false;
        project.paused = false;
        project.waitUntil = 0;
        project.lookAgain();
        projects.add(0, project);
        setDirty();
    }

    /** What was finished while this player was away, the oldest first; from now on it counts as told. */
    public List<Project> tell(UUID player) {
        List<Project> out = new ArrayList<>();
        for (Project project : finished) if (!project.told && player.equals(project.orderedBy)) out.add(project);
        for (Project project : out) project.told = true;
        for (Project project : out) trim(project.villageId);
        if (!out.isEmpty()) setDirty();
        return out;
    }

    /** The oldest go once there are too many; not those with blocks left out, nor what its player has not heard of yet. */
    private void trim(UUID villageId) {
        int all = 0, whole = 0;
        for (int i = finished.size() - 1; i >= 0; i--) {
            Project project = finished.get(i);
            if (!project.villageId.equals(villageId)) continue;
            boolean over = project.told && project.missed.length == 0 && ++whole > KEEP_FINISHED;
            if (over || ++all > MOST_FINISHED) finished.remove(i);
        }
    }

    /** He filled this cell of the order. What a finished one had put there once is not its block any more. */
    public void placed(Project project, int cell, PlacedCells.Payer payer) {
        BlockPos pos = project.pos(cell);
        for (Project done : finished) {
            if (done.placed.isEmpty() || !done.dimension.equals(project.dimension) || !done.overlaps(pos, pos)) continue;
            BlockPos local = pos.subtract(done.origin);
            done.placed.remove(local.getX() + done.sizeX * (local.getZ() + done.sizeZ * local.getY()));
        }
        project.placed.add(cell, payer);
    }

    /**
     * Instead of this order, open or finished, comes the one that takes it down again ({@link Project#down}), as the
     * village's first. A token in its slot goes back.
     */
    public void takeDown(Project project, Project down) {
        if (projects.remove(project)) owe(project);
        else if (!finished.remove(project)) return;
        projects.add(0, down);
        setDirty();
    }

    /**
     * Moves a project one place earlier ({@code dir} -1) or later (+1) among its village's
     * projects; the Builder works on them in this order. False when it is already at the end.
     */
    public boolean move(UUID id, int dir) {
        int from = -1;
        for (int i = 0; i < projects.size(); i++) {
            if (projects.get(i).id.equals(id)) from = i;
        }
        if (from < 0) return false;
        UUID village = projects.get(from).villageId;
        for (int i = from + dir; i >= 0 && i < projects.size(); i += dir) {
            if (!projects.get(i).villageId.equals(village)) continue;
            Project other = projects.get(i);
            projects.set(i, projects.get(from));
            projects.set(from, other);
            setDirty();
            return true;
        }
        return false;
    }

    /** Moves a project to the front of its village's projects. */
    public void moveFirst(UUID id) {
        while (move(id, -1)) { }
    }

    /** A project's progress changed: save it with the world. */
    public void touched() {
        setDirty();
    }

    public void add(Project project) {
        projects.add(project);
        setDirty();
    }

    @Nullable
    public Project remove(UUID id) {
        for (int i = 0; i < projects.size(); i++) {
            if (projects.get(i).id.equals(id)) {
                setDirty();
                owe(projects.get(i));
                return projects.remove(i);
            }
        }
        return null;
    }

    // =========================================================================
    // Building tokens on their way back (round 14 of the 12-28 plan)
    // =========================================================================

    /**
     * The token in this order's slot, if there is one, goes on the list of what its player gets back. Every order that
     * leaves the open ones comes past here, so none takes a token with it.
     */
    public void owe(Project project) {
        if (!project.token.held()) return;
        UUID giver = project.token.giver();
        // Whose it is can't be told (a damaged save): it stays where it is rather than going to nobody.
        if (giver == null) return;
        owed.computeIfAbsent(giver, id -> new ArrayList<>()).add(project.token.take());
        setDirty();
    }

    /** What this player gets back; the list itself, call {@link #settled} after taking from it. */
    List<ItemStack> owedTo(UUID player) {
        return owed.getOrDefault(player, List.of());
    }

    /** Some of what a player had coming was handed over. */
    void settled(UUID player) {
        owed.computeIfPresent(player, (id, left) -> left.isEmpty() ? null : left);
        setDirty();
    }

    /** Somebody has a token coming. */
    boolean owesAny() {
        return !owed.isEmpty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Project project : projects) list.add(project.save(registries));
        tag.put("projects", list);
        ListTag done = new ListTag();
        for (Project project : finished) done.add(project.save(registries));
        tag.put("finished", done);
        ListTag back = new ListTag();
        owed.forEach((player, tokens) -> {
            for (ItemStack token : tokens) {
                CompoundTag one = new CompoundTag();
                one.putUUID("player", player);
                one.put("item", token.save(registries));
                back.add(one);
            }
        });
        tag.put("owed", back);
        tag.put("news", news.save());
        return tag;
    }

    private static BuildProjects load(CompoundTag tag, HolderLookup.Provider registries) {
        BuildProjects data = new BuildProjects();
        ListTag list = tag.getList("projects", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Project project = Project.load(list.getCompound(i), registries);
            if (project != null) data.projects.add(project);
        }
        for (Tag each : tag.getList("finished", Tag.TAG_COMPOUND)) {
            Project project = Project.load((CompoundTag) each, registries);
            if (project != null) data.finished.add(project);
        }
        for (Tag each : tag.getList("owed", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            ItemStack token = ItemStack.parseOptional(registries, one.getCompound("item"));
            if (token.isEmpty() || !one.hasUUID("player")) continue;
            data.owed.computeIfAbsent(one.getUUID("player"), id -> new ArrayList<>()).add(token);
        }
        data.news.load(tag.getList("news", Tag.TAG_COMPOUND));
        data.fromSave = true;
        return data;
    }
}
