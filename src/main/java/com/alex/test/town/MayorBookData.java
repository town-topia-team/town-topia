package com.alex.test.town;

import com.alex.test.village.VillageManager;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What each player has already seen through the Mayor's Book, and the first steps each village has done, saved with the
 * world (not on the player, so it survives death without copying, as {@code TownAlertPrefs}).
 */
public final class MayorBookData extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_mayor_book";
    private static final SavedData.Factory<MayorBookData> FACTORY =
            new SavedData.Factory<>(MayorBookData::new, MayorBookData::load, null);

    private static final String TAG_PLAYERS = "Players";
    private static final String TAG_TAKEN = "taken";
    private static final String TAG_VILLAGES = "Villages";
    private static final String TAG_SEEN = "seen";
    private static final String TAG_LAST_LOOK = "lastLook";
    private static final String TAG_STEPS_SEEN = "stepsSeen";
    private static final String TAG_GIFTS_TOLD = "giftsTold";
    private static final String TAG_STEPS_HIDDEN = "stepsHidden";
    /** Village -> the first steps it has done, for everyone there. */
    private static final String TAG_STEPS = "Steps";
    /** Past this many problems seen in one village, the oldest are forgotten. */
    private static final int MAX_SEEN = 400;

    /** One player's memory. */
    private static final class Memory {
        boolean taken;
        /** "Hide" on the first steps: this player's choice, in every village. */
        boolean stepsHidden;
        final Map<UUID, VillageMemory> villages = new HashMap<>();
    }

    /** What one player has seen of one village: its problems' keys ({@link VillageProblems}), oldest first. */
    private static final class VillageMemory {
        final Set<String> seen = new LinkedHashSet<>();
        /** The world's day time when they last looked at its Overview; -1 never. */
        long lastLook = -1L;
        /** The {@link FirstStep}s they know are done, as bits; -1 until their first moment in this village. */
        int stepsSeen = -1;
        /** They were told in chat that its Mayor has something for them. */
        boolean giftsTold;
    }

    private final Map<UUID, Memory> players = new HashMap<>();
    /** Village -> its done {@link FirstStep}s as bits; never un-ticked. */
    private final Map<UUID, Integer> steps = new HashMap<>();

    public static MayorBookData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private Memory memory(UUID player) {
        return players.computeIfAbsent(player, id -> new Memory());
    }

    /** This player has taken a Mayor's Book at least once in this world. */
    public boolean hasTaken(ServerPlayer player) {
        Memory memory = players.get(player.getUUID());
        return memory != null && memory.taken;
    }

    public void markTaken(ServerPlayer player) {
        Memory memory = memory(player.getUUID());
        if (memory.taken) return;
        memory.taken = true;
        setDirty();
    }

    @Nullable
    private VillageMemory villageMemory(ServerPlayer player, UUID villageId) {
        Memory memory = players.get(player.getUUID());
        return memory == null ? null : memory.villages.get(villageId);
    }

    private VillageMemory makeVillageMemory(ServerPlayer player, UUID villageId) {
        return memory(player.getUUID()).villages.computeIfAbsent(villageId, id -> new VillageMemory());
    }

    /** Whether this player has already seen every one of these problems. */
    boolean hasSeen(ServerPlayer player, UUID villageId, Collection<String> problems) {
        if (problems.isEmpty()) return true;
        VillageMemory memory = villageMemory(player, villageId);
        return memory != null && memory.seen.containsAll(problems);
    }

    /** Ticks off what this village has done by now and gives all it ever did, as bits. */
    public int tickSteps(VillageManager village) {
        int before = steps.getOrDefault(village.getVillageId(), 0);
        if (before == FirstStep.ALL || village.isAwaitingInitialize()) return before;
        int after = FirstStep.doneIn(village, before);
        if (after != before) {
            steps.put(village.getVillageId(), after);
            setDirty();
        }
        return after;
    }

    /**
     * Of these done steps, the ones finished since this player last read the list. What a village had already done when
     * they first came to it is not news: an old world gets its ticks without a mark for each. What could not be judged
     * at that moment ({@link FirstStep#unsureIn}) counts as already done then.
     */
    public int newSteps(ServerPlayer player, VillageManager village, int done) {
        VillageMemory memory = makeVillageMemory(player, village.getVillageId());
        if (memory.stepsSeen < 0) {
            memory.stepsSeen = done | FirstStep.unsureIn(village);
            setDirty();
        }
        return done & ~memory.stepsSeen;
    }

    /** Whether {@link #newSteps} has already noted what this village had done when the player first came. */
    boolean knowsFirstVisit(ServerPlayer player, UUID villageId) {
        VillageMemory memory = villageMemory(player, villageId);
        return memory != null && memory.stepsSeen >= 0;
    }

    void sawSteps(ServerPlayer player, VillageManager village, int done) {
        if (newSteps(player, village, done) == 0) return;
        makeVillageMemory(player, village.getVillageId()).stepsSeen |= done;
        setDirty();
    }

    public boolean stepsHidden(ServerPlayer player) {
        Memory memory = players.get(player.getUUID());
        return memory != null && memory.stepsHidden;
    }

    void setStepsHidden(ServerPlayer player, boolean hidden) {
        if (stepsHidden(player) == hidden) return;
        memory(player.getUUID()).stepsHidden = hidden;
        setDirty();
    }

    /** The world's day time when this player last looked at this village's Overview; -1 never. */
    public long lastLook(ServerPlayer player, UUID villageId) {
        VillageMemory memory = villageMemory(player, villageId);
        return memory == null ? -1L : memory.lastLook;
    }

    void looked(ServerPlayer player, UUID villageId, long dayTime) {
        VillageMemory memory = makeVillageMemory(player, villageId);
        if (memory.lastLook == dayTime) return;
        memory.lastLook = dayTime;
        setDirty();
    }

    /** Notes that this player is told of this village's gifts; false when they were before. */
    boolean tellGifts(ServerPlayer player, UUID villageId) {
        VillageMemory memory = makeVillageMemory(player, villageId);
        if (memory.giftsTold) return false;
        memory.giftsTold = true;
        setDirty();
        return true;
    }

    void markSeen(ServerPlayer player, UUID villageId, Collection<String> problems) {
        if (hasSeen(player, villageId, problems)) return;
        Set<String> seen = makeVillageMemory(player, villageId).seen;
        // Taken out first, so one that is still there counts as recent and is never the one forgotten.
        seen.removeAll(problems);
        seen.addAll(problems);
        for (Iterator<String> oldest = seen.iterator(); seen.size() > Math.max(MAX_SEEN, problems.size()); ) {
            oldest.next();
            oldest.remove();
        }
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        players.forEach((id, memory) -> {
            CompoundTag one = new CompoundTag();
            one.putBoolean(TAG_TAKEN, memory.taken);
            one.putBoolean(TAG_STEPS_HIDDEN, memory.stepsHidden);
            CompoundTag villages = new CompoundTag();
            memory.villages.forEach((villageId, village) -> {
                CompoundTag entry = new CompoundTag();
                ListTag seen = new ListTag();
                for (String key : village.seen) seen.add(StringTag.valueOf(key));
                entry.put(TAG_SEEN, seen);
                entry.putLong(TAG_LAST_LOOK, village.lastLook);
                if (village.stepsSeen >= 0) entry.put(TAG_STEPS_SEEN, names(village.stepsSeen));
                if (village.giftsTold) entry.putBoolean(TAG_GIFTS_TOLD, true);
                villages.put(villageId.toString(), entry);
            });
            one.put(TAG_VILLAGES, villages);
            all.put(id.toString(), one);
        });
        tag.put(TAG_PLAYERS, all);
        CompoundTag done = new CompoundTag();
        steps.forEach((villageId, bits) -> done.put(villageId.toString(), names(bits)));
        tag.put(TAG_STEPS, done);
        return tag;
    }

    private static MayorBookData load(CompoundTag tag, HolderLookup.Provider registries) {
        MayorBookData data = new MayorBookData();
        CompoundTag all = tag.getCompound(TAG_PLAYERS);
        for (String key : all.getAllKeys()) {
            UUID id = id(key);
            if (id == null) continue; // that player starts with an empty memory
            CompoundTag one = all.getCompound(key);
            Memory memory = data.memory(id);
            memory.taken = one.getBoolean(TAG_TAKEN);
            memory.stepsHidden = one.getBoolean(TAG_STEPS_HIDDEN);
            CompoundTag villages = one.getCompound(TAG_VILLAGES);
            for (String villageKey : villages.getAllKeys()) {
                UUID villageId = id(villageKey);
                if (villageId == null) continue;
                CompoundTag entry = villages.getCompound(villageKey);
                VillageMemory village = new VillageMemory();
                for (Tag seen : entry.getList(TAG_SEEN, Tag.TAG_STRING)) village.seen.add(seen.getAsString());
                if (entry.contains(TAG_LAST_LOOK, Tag.TAG_LONG)) village.lastLook = entry.getLong(TAG_LAST_LOOK);
                if (entry.contains(TAG_STEPS_SEEN, Tag.TAG_LIST)) village.stepsSeen = bits(entry, TAG_STEPS_SEEN);
                village.giftsTold = entry.getBoolean(TAG_GIFTS_TOLD);
                memory.villages.put(villageId, village);
            }
        }
        CompoundTag done = tag.getCompound(TAG_STEPS);
        for (String villageKey : done.getAllKeys()) {
            UUID villageId = id(villageKey);
            if (villageId != null) data.steps.put(villageId, bits(done, villageKey));
        }
        return data;
    }

    /** Steps are saved by name, so the list can change order or grow. */
    private static ListTag names(int bits) {
        ListTag out = new ListTag();
        for (FirstStep step : FirstStep.values()) {
            if ((bits & step.bit()) != 0) out.add(StringTag.valueOf(step.name()));
        }
        return out;
    }

    private static int bits(CompoundTag tag, String key) {
        Set<String> names = new HashSet<>();
        for (Tag each : tag.getList(key, Tag.TAG_STRING)) names.add(each.getAsString());
        int out = 0;
        for (FirstStep step : FirstStep.values()) {
            if (names.contains(step.name())) out |= step.bit();
        }
        return out;
    }

    @Nullable
    private static UUID id(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException broken) {
            return null;
        }
    }
}
