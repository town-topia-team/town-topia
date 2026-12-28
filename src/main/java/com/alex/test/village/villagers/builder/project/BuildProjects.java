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
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
        /** Whoever ordered it has heard that it is finished. */
        public boolean told = true;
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

        /** Where this cell of the blueprint is in the world (X fastest, then Z, then Y). */
        public BlockPos pos(int cell) {
            return origin.offset(cell % sizeX, cell / (sizeX * sizeZ), cell / sizeX % sizeZ);
        }

        /** Why this cell was put off; {@link PutOff#NONE} too when it was not. */
        public PutOff reason(int cell) {
            return PutOff.of(putOff.getOrDefault(cell, (byte) 0));
        }

        /** The cell is this order's business ({@link #only}). */
        public boolean within(int cell) {
            return only.isEmpty() || only.contains(cell);
        }

        /** The cells that wait for a player, lowest first. */
        public int[] askedCells() {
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

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putUUID("village", villageId);
            tag.putString("dimension", dimension);
            tag.putString("name", name);
            tag.putString("file", fileHash);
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
            tag.putBoolean("wallsleft", wallsLeft);
            ListTag before = new ListTag();
            for (UUID building : older) before.add(NbtUtils.createUUID(building));
            tag.put("older", before);
            if (missed.length > 0) tag.putIntArray("missed", missed);
            if (!only.isEmpty()) tag.putIntArray("only", only.toIntArray());
            if (!told) tag.putBoolean("untold", true);
            return tag;
        }

        @Nullable
        static Project load(CompoundTag tag) {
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
        for (Project project : projects) out.add(project.fileHash);
        for (Project project : finished) out.add(project.fileHash);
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
        project.missed = missed;
        project.told = told;
        project.only.clear();
        project.shortOf.clear();
        project.outOf = false;
        project.leftovers = true;
        project.progress = missed.length == 0 ? 100 : Math.min(99, project.progress);
        project.status = BuildStatus.of(BuildStatus.Kind.DONE, missed.length);
        finished.add(project);
        trim(project.villageId);
        setDirty();
    }

    /** Some of the blocks left out are there now (a player put them in). */
    public void missing(Project project, int[] missed) {
        project.missed = missed;
        project.putOff.keySet().retainAll(new IntOpenHashSet(missed));
        project.status = BuildStatus.of(BuildStatus.Kind.DONE, missed.length);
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
        project.told = true;
        project.status = BuildStatus.WAITING;
        // As after a restart in the middle of the leftovers: he looks the site over, then goes to what is wrong.
        project.phase = Project.REST;
        project.cursor = project.sizeX * project.sizeY * project.sizeZ;
        project.back = -1;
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
                return projects.remove(i);
            }
        }
        return null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Project project : projects) list.add(project.save());
        tag.put("projects", list);
        ListTag done = new ListTag();
        for (Project project : finished) done.add(project.save());
        tag.put("finished", done);
        return tag;
    }

    private static BuildProjects load(CompoundTag tag, HolderLookup.Provider registries) {
        BuildProjects data = new BuildProjects();
        ListTag list = tag.getList("projects", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Project project = Project.load(list.getCompound(i));
            if (project != null) data.projects.add(project);
        }
        for (Tag each : tag.getList("finished", Tag.TAG_COMPOUND)) {
            Project project = Project.load((CompoundTag) each);
            if (project != null) data.finished.add(project);
        }
        data.fromSave = true;
        return data;
    }
}
