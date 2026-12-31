package com.alex.test.village.golem;

import com.alex.test.village.golem.day.GolemCalendar;
import com.alex.test.LegacyModId;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.GolemStatuePayload;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.golem.waking.GolemWaking;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Every village's golem statues and the lives of the golems woken there, saved with the world.
 *
 * <p>The world's blocks are the truth, this book only knows which of them are a statue: whoever asks for a statue gets
 * one whose blocks were just looked at, and one that lost a block is forgotten there and then. Nothing is ever scanned
 * on its own. A statue in a chunk that is not loaded is believed.
 *
 * <p>The entries of a village that is gone are never handed out, so its statues are plain blocks again and its cores
 * lost. They stay in the file: {@code /village delete restore} brings the village back with them, and a village whose
 * dimension has not loaded yet must not lose its own.
 *
 * <p>Minecraft writes blocks to disk every few seconds, but mobs and this book only every few minutes. A server that died
 * in between would have lost a golem just woken: its blocks gone and the golem never written. So the book is written the
 * moment one wakes, with the golems the world has not saved yet, and {@link GolemStatues#afterCrash} makes up for it.
 * The same for every block a Sculptor sets: his pack is saved as late as the golems ({@link GolemLedger}).
 */
public final class GolemBook extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TOLD_WITHIN = 64;
    private static final String DATA_NAME = LegacyModId.SAVE_PREFIX + "_golems";
    private static final Factory<GolemBook> FACTORY = new Factory<>(GolemBook::new, GolemBook::load, null);

    private final Map<UUID, GolemStatue> statues = new LinkedHashMap<>();
    /** Statues that lost a block and had a name or a helper: whoever builds on what is left of one gives them back ({@link #restOf}). */
    private final Map<UUID, GolemStatue> rests = new LinkedHashMap<>();
    /** By village, then by golem. */
    private final Map<UUID, Map<UUID, GolemRecord>> records = new LinkedHashMap<>();
    /** By village: who is to lend a hand with the next golem. No entry: nobody. */
    private final Map<UUID, GolemHelper> nextHelper = new LinkedHashMap<>();
    /** By village: the upgrade its people are working on. No entry: none. */
    private final Map<UUID, GolemProject> projects = new LinkedHashMap<>();
    /** By village: the old golem in its ground, as far as it is dug up. No entry: nobody dug deep yet. */
    private final Map<UUID, AncientGolem> ancients = new LinkedHashMap<>();
    private final Map<UUID, GolemCalendar> calendars = new LinkedHashMap<>();
    /** Players who have seen the popup once; from then on they get one short line. */
    private final Set<UUID> told = new HashSet<>();
    /** Golems woken since the world was last saved, with the statue each one was. */
    private final Map<UUID, GolemStatue> justWoken = new LinkedHashMap<>();

    /** The blocks set since the world was last saved. */
    private final GolemLedger ledger = new GolemLedger();

    private MinecraftServer server;

    public static GolemBook get(MinecraftServer server) {
        GolemBook book = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        book.server = server;
        return book;
    }

    // ---- statues --------------------------------------------------------------------------------------------------

    /** The village's statues, finished and unfinished, with their blocks still there. */
    public List<GolemStatue> statues(UUID village) {
        List<GolemStatue> out = new ArrayList<>();
        for (GolemStatue statue : List.copyOf(statues.values())) {
            if (statue.village().equals(village) && stillStands(statue)) out.add(statue);
        }
        return out;
    }

    /** The statue with this id, or null when it is gone. */
    @Nullable
    public GolemStatue statue(UUID id) {
        GolemStatue statue = statues.get(id);
        return statue != null && stillStands(statue) ? statue : null;
    }

    /** The statue this block belongs to, or null. For an unfinished one also a spot that is still empty. */
    @Nullable
    public GolemStatue statueAt(ServerLevel level, BlockPos pos) {
        for (GolemStatue statue : List.copyOf(statues.values())) {
            if (statue.dimension().equals(level.dimension()) && statue.covers(pos) && stillStands(statue)) return statue;
        }
        return null;
    }

    /** Whether a statue here would need a block of another one. */
    boolean isTaken(GolemStatue wanted) {
        for (GolemStatue statue : List.copyOf(statues.values())) {
            if (!statue.id().equals(wanted.id()) && statue.sharesBlockWith(wanted) && stillStands(statue)) return true;
        }
        return false;
    }

    /** Whether this statue is the old golem a Delver dug up ({@link AncientGolem}): it comes on top of what a Sculptor can look after. */
    public boolean isAncient(GolemStatue statue) {
        GolemRecord core = statue.core() == null ? null : record(statue.village(), statue.core());
        return core != null && core.isAncient();
    }

    /** The old golem, dug up or fallen again, when nobody has begun to put it together. */
    @Nullable
    public GolemRecord ancientToMake(UUID village) {
        for (GolemRecord record : records(village))
            if (record.isAncient() && record.state() == GolemRecord.State.CORE && !isBeingMade(record.golem())) return record;
        return null;
    }

    /** Whether a statue stands that is made from this fallen golem. */
    public boolean isBeingMade(UUID core) {
        for (GolemStatue statue : List.copyOf(statues.values())) if (core.equals(statue.core()) && stillStands(statue)) return true;
        return false;
    }

    /** Remembers a statue, or its newer state under the same id. Ask {@link #isTaken} first. */
    void put(GolemStatue statue) {
        // Only entries of a village that is gone can still be in the way here.
        statues.values().removeIf(old -> !old.id().equals(statue.id()) && old.sharesBlockWith(statue));
        rests.values().removeIf(old -> old.sharesBlockWith(statue));
        statues.put(statue.id(), statue);
        if (statue.finished()) writeNow();
        else setDirty();
    }

    /** The same statue, carved a bit further. Saved with the world, not at once: a crash costs a little carving. */
    void carved(GolemStatue statue) {
        if (statues.replace(statue.id(), statue) != null) setDirty();
    }

    /** What its golem will be called; "" for nothing. */
    public void name(GolemStatue statue, String name) {
        carved(statue.called(name));
    }

    /** Who is to lend a hand with the village's next golem. */
    public GolemHelper nextHelper(UUID village) {
        return nextHelper.getOrDefault(village, GolemHelper.NONE);
    }

    public void setNextHelper(UUID village, GolemHelper helper) {
        if (helper == GolemHelper.NONE ? nextHelper.remove(village) != null : nextHelper.put(village, helper) != helper) setDirty();
    }

    /** The upgrade this village works on, or null. */
    @Nullable
    public GolemProject project(UUID village) {
        return projects.get(village);
    }

    /** Null ends it. Saved with the world, as the packs are that paid for it. */
    public void setProject(UUID village, @Nullable GolemProject project) {
        if (project == null ? projects.remove(village) != null : !project.equals(projects.put(village, project))) setDirty();
    }

    /** Another job is to lend a hand with this one; nothing changes once somebody has. */
    public void askFor(GolemStatue statue, GolemHelper helper) {
        carved(statue.askedFor(helper));
    }

    /** Somebody of the job asked for has lent a hand. Nothing when the statue is gone or somebody else is asked by now. */
    public boolean helped(UUID id, GolemHelper by) {
        GolemStatue now = statue(id);
        if (now == null || by == GolemHelper.NONE || now.helper() != by) return false;
        carved(now.helped());
        return true;
    }

    /** Forgets it; its blocks stay and are plain blocks from now on. */
    public void forgetStatue(UUID id) {
        GolemStatue gone = statues.remove(id);
        if (gone == null) return;
        if (!gone.name().isEmpty() || gone.helper() != GolemHelper.NONE) rests.put(id, gone);
        setDirty();
    }

    /** The statue whose blocks this new one is built on, as it was before it lost one of them; or null. */
    @Nullable
    GolemStatue restOf(ServerLevel level, GolemStatue begun) {
        for (GolemStatue rest : rests.values()) {
            if (rest.village().equals(begun.village()) && rest.dimension().equals(begun.dimension()) && rest.base().equals(begun.base())
                    && rest.kind() == begun.kind() && Objects.equals(rest.core(), begun.core()) && isAnyLeft(level, rest)) return rest;
        }
        return null;
    }

    private static boolean isAnyLeft(ServerLevel level, GolemStatue rest) {
        for (GolemPart part : rest.kind().parts) if (GolemStatue.fits(level, rest.kind(), rest.at(part), part)) return true;
        return false;
    }

    /** Taken down to the last block: the next statue there is another one. */
    void forgetRests() {
        if (rests.values().removeIf(rest -> {
            ServerLevel level = server.getLevel(rest.dimension());
            return level != null && rest.isLoaded(level) && !isAnyLeft(level, rest);
        })) setDirty();
    }

    /** Forgets it at once for a gone block. False also for the statues of a village that is not there now. */
    private boolean stillStands(GolemStatue statue) {
        if (VillageManagerRegistry.get(server).get(statue.village()) == null) return false;
        ServerLevel level = server.getLevel(statue.dimension());
        if (level == null || !statue.isLoaded(level)) return true;
        GolemPart missing = statue.missing(level);
        // An unfinished one only needs its legs: the Sculptor puts back whatever else is gone.
        if (missing == null || !statue.finished() && missing != GolemPart.LEGS) return true;
        forgetStatue(statue.id());
        return false;
    }

    /** Every two seconds: whoever is near a statue hears how far it is carved. One being woken is told of by its waking. */
    void tellPlayers() {
        for (GolemStatue statue : List.copyOf(statues.values())) {
            ServerLevel level = server.getLevel(statue.dimension());
            BlockPos base = statue.base();
            if (level == null || statue.shaped() <= 0 || !statue.isLoaded(level) || GolemWaking.isOn(statue.id())
                    // Spectators count: they look at it too.
                    || level.players().stream().noneMatch(player -> player.distanceToSqr(base.getX(), base.getY(), base.getZ()) < TOLD_WITHIN * TOLD_WITHIN)
                    || !stillStands(statue)) continue;
            PacketDistributor.sendToPlayersNear(level, null, base.getX(), base.getY(), base.getZ(), TOLD_WITHIN, new GolemStatuePayload(
                    base, (byte) statue.front().get2DDataValue(), statue.shaped(), (byte) GolemWaker.NONE.ordinal(), 0, (byte) statue.kind().ordinal()));
        }
    }

    // ---- golems ---------------------------------------------------------------------------------------------------

    /** Every golem woken in the village, the fallen ones (cores) too. */
    public List<GolemRecord> records(UUID village) {
        return List.copyOf(records.getOrDefault(village, Map.of()).values());
    }

    @Nullable
    public GolemRecord record(UUID village, UUID golem) {
        return records.getOrDefault(village, Map.of()).get(golem);
    }

    /** The golem's record in whichever village has it, or null for a golem nobody here woke. */
    @Nullable
    public GolemRecord record(UUID golem) {
        for (Map<UUID, GolemRecord> village : records.values()) {
            GolemRecord record = village.get(golem);
            if (record != null) return record;
        }
        return null;
    }

    /** The village that woke this golem and has it in its book, or null. */
    @Nullable
    public UUID villageOf(UUID golem) {
        for (Map.Entry<UUID, Map<UUID, GolemRecord>> village : records.entrySet()) if (village.getValue().containsKey(golem)) return village.getKey();
        return null;
    }

    public void addRecord(UUID village, GolemRecord record) {
        record.heldBy(this::setDirty);
        records.computeIfAbsent(village, id -> new LinkedHashMap<>()).put(record.golem(), record);
        setDirty();
    }

    public void removeRecord(UUID village, UUID golem) {
        Map<UUID, GolemRecord> own = records.get(village);
        if (own == null || own.remove(golem) == null) return;
        if (own.isEmpty()) records.remove(village);
        setDirty();
    }

    // ---- the old golem in the ground ------------------------------------------------------------------------------

    /** Which pieces of the old golem this village has, a bit for each ({@link AncientFinds#bit}). */
    public int ancientPieces(UUID village) {
        AncientGolem old = ancients.get(village);
        return old == null ? 0 : old.have();
    }

    /**
     * A Delver dug a block deep in the pit. The piece of the old golem that lay in it, or null. It is written down at once, and with the
     * fifth so is the whole golem, as one that fell long ago.
     *
     * @param whether in [0, 1), and {@code which} too
     */
    @Nullable
    public GolemPart digDeep(UUID village, double whether, double which, String who, long day) {
        AncientGolem old = ancients.computeIfAbsent(village, id -> new AncientGolem());
        if (old.isWhole()) return null;
        GolemPart part = old.dig(whether, which, who);
        setDirty();
        if (part == null) return null;
        if (old.isWhole()) addRecord(village, GolemRecord.unearthed(UUID.randomUUID(), old.finders(), day));
        writeNow();
        return part;
    }

    /** Deep blocks dug while the village slept. */
    public void dugDeepAway(UUID village, int blocks) {
        AncientGolem old = ancients.computeIfAbsent(village, id -> new AncientGolem());
        if (old.isWhole()) return;
        old.dugAway(blocks);
        setDirty();
    }

    /** True once a village: from then on everybody knows who puts the old golem together. */
    public boolean firstTellingOfAncient(UUID village) {
        AncientGolem old = ancients.get(village);
        if (old == null || !old.firstTelling()) return false;
        setDirty();
        return true;
    }

    // ---- golem days -----------------------------------------------------------------------------------------------

    /** When this village has its golem days. Whoever changes it calls {@link #setDirty()}. */
    public GolemCalendar calendar(UUID village) {
        return calendars.computeIfAbsent(village, id -> new GolemCalendar());
    }

    // ---- a server that dies ---------------------------------------------------------------------------------------

    /** The statue is a golem now. */
    void woken(GolemStatue statue, UUID golem) {
        statues.remove(statue.id());
        justWoken.put(golem, statue);
        ledger.woken(statue.id());
        writeNow();
    }

    /** The golem left the world, saved with its chunk or dead: nothing to make up for any more. */
    void left(UUID golem) {
        if (justWoken.remove(golem) != null) writeNow();
    }

    /** What a server that died left behind, by golem; empty after a proper stop. Asked once, at the start. */
    Map<UUID, GolemStatue> takeJustWoken() {
        Map<UUID, GolemStatue> out = new LinkedHashMap<>(justWoken);
        justWoken.clear();
        if (!out.isEmpty()) setDirty();
        return out;
    }

    /** A maker set this block and paid for it out of his pack. */
    public void paid(UUID statue, GolemPart part, NpcEntity maker) {
        GolemStatue set = statues.get(statue);
        if (set == null) return;
        ledger.paid(set, part, maker);
        writeNow();
    }

    /** This block was one of the fallen golem's own. */
    void piece(GolemStatue statue, GolemPart part) {
        ledger.piece(statue, part);
        writeNow();
    }

    GolemLedger ledger() {
        return ledger;
    }

    /** A villager was saved on his way out of the world. */
    void makerLeft(UUID maker) {
        if (ledger.saved(maker)) writeNow();
    }

    private void writeNow() {
        setDirty();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(DATA_NAME + ".dat");
        super.save(file.toFile(), server.registryAccess());
        // Written again with the world, then without the golems the world has saved itself.
        setDirty();
    }

    /** Whether only the lists are being written now, without the world: the golems and packs on the disk are still the old ones. */
    private boolean aloneNow;

    /** For whoever writes all saved lists at once without the world ({@code getDataStorage().save()}). */
    public void whileSavedAlone(Runnable save) {
        aloneNow = true;
        try {
            save.run();
        } finally {
            aloneNow = false;
            // Written again with the world, then without the golems the world has saved itself.
            setDirty();
        }
    }

    /** The world is being saved, its golems with it. */
    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (!aloneNow) {
            justWoken.clear();
            ledger.worldSaved();
        }
        super.save(file, registries);
    }

    /** False for a golem that fell, was taken away or was never known: what it carried goes back. One in a chunk that is not loaded still has it. */
    public boolean mayStillCarry(UUID golem) {
        GolemRecord record = record(golem);
        return record != null && record.state() != GolemRecord.State.CORE && !record.isAway();
    }

    // ---- the popup ------------------------------------------------------------------------------------------------

    /** True once per player. */
    boolean firstTimeFor(UUID player) {
        if (!told.add(player)) return false;
        setDirty();
        return true;
    }

    // ---- saving ---------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag stood = new ListTag();
        for (GolemStatue statue : statues.values()) {
            CompoundTag entry = statue.save();
            entry.putUUID("Village", statue.village());
            stood.add(entry);
        }
        tag.put("Statues", stood);
        ListTag broken = new ListTag();
        rests.values().forEach(rest -> {
            CompoundTag entry = rest.save();
            entry.putUUID("Village", rest.village());
            broken.add(entry);
        });
        if (!broken.isEmpty()) tag.put("Rests", broken);
        ListTag lives = new ListTag();
        records.forEach((village, own) -> own.values().forEach(record -> {
            CompoundTag entry = record.save();
            entry.putUUID("Village", village);
            lives.add(entry);
        }));
        tag.put("Golems", lives);
        ListTag asked = new ListTag();
        nextHelper.forEach((village, helper) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Village", village);
            entry.putString("Helper", helper.name());
            asked.add(entry);
        });
        if (!asked.isEmpty()) tag.put("NextHelper", asked);
        ListTag works = new ListTag();
        projects.forEach((village, project) -> {
            CompoundTag entry = project.save();
            entry.putUUID("Village", village);
            works.add(entry);
        });
        if (!works.isEmpty()) tag.put("Projects", works);
        ListTag old = new ListTag();
        ancients.forEach((village, golem) -> {
            CompoundTag entry = golem.save();
            entry.putUUID("Village", village);
            old.add(entry);
        });
        if (!old.isEmpty()) tag.put("Ancient", old);
        ListTag days = new ListTag();
        calendars.forEach((village, calendar) -> {
            if (calendar.next() < 0 && calendar.raid() < 0) return;
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Village", village);
            entry.putLong("Next", calendar.next());
            entry.putLong("Raid", calendar.raid());
            entry.putLong("Announced", calendar.announced());
            entry.putInt("Played", calendar.played());
            entry.putBoolean("NoRoom", calendar.toldNoRoom());
            if (calendar.last() != null) entry.putString("Last", calendar.last().name());
            days.add(entry);
        });
        if (!days.isEmpty()) tag.put("GolemDays", days);
        ListTag players = new ListTag();
        told.forEach(id -> players.add(NbtUtils.createUUID(id)));
        tag.put("Told", players);
        ListTag fresh = new ListTag();
        justWoken.forEach((golem, statue) -> {
            CompoundTag entry = statue.save();
            entry.putUUID("Village", statue.village());
            entry.putUUID("Golem", golem);
            fresh.add(entry);
        });
        if (!fresh.isEmpty()) tag.put("JustWoken", fresh);
        ledger.save(tag);
        return tag;
    }

    private static GolemBook load(CompoundTag tag, HolderLookup.Provider registries) {
        GolemBook book = new GolemBook();
        int[] broken = {0};
        each(tag, "Statues", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            GolemStatue statue = GolemStatue.load(saved.getUUID("Village"), saved);
            book.statues.put(statue.id(), statue);
        });
        each(tag, "Rests", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            GolemStatue rest = GolemStatue.load(saved.getUUID("Village"), saved);
            book.rests.put(rest.id(), rest);
        });
        each(tag, "Golems", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            book.addRecord(saved.getUUID("Village"), GolemRecord.load(saved));
        });
        each(tag, "NextHelper", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            GolemHelper helper = GolemHelper.byName(saved.getString("Helper"));
            if (helper != GolemHelper.NONE) book.nextHelper.put(saved.getUUID("Village"), helper);
        });
        each(tag, "Projects", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            book.projects.put(saved.getUUID("Village"), GolemProject.load(saved));
        });
        each(tag, "Ancient", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            book.ancients.put(saved.getUUID("Village"), AncientGolem.load(saved));
        });
        each(tag, "GolemDays", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            book.calendars.put(saved.getUUID("Village"), new GolemCalendar(saved.getLong("Next"), saved.getLong("Raid"), saved.getLong("Announced"),
                    saved.getInt("Played"), saved.getBoolean("NoRoom"), saved.getString("Last")));
        });
        each(tag, "Told", Tag.TAG_INT_ARRAY, broken, entry -> book.told.add(NbtUtils.loadUUID(entry)));
        each(tag, "JustWoken", Tag.TAG_COMPOUND, broken, entry -> {
            CompoundTag saved = (CompoundTag) entry;
            book.justWoken.put(saved.getUUID("Golem"), GolemStatue.load(saved.getUUID("Village"), saved));
        });
        each(tag, "JustSet", Tag.TAG_COMPOUND, broken, entry -> book.ledger.loadSet((CompoundTag) entry));
        each(tag, "AtMost", Tag.TAG_COMPOUND, broken, entry -> book.ledger.loadAtMost((CompoundTag) entry));
        // Only what changes from here on needs saving, or a file with something broken in it.
        book.setDirty(broken[0] > 0);
        if (broken[0] > 0) LOGGER.warn("[GolemBook] {} entries could not be read and were left out.", broken[0]);
        return book;
    }

    private static void each(CompoundTag tag, String list, byte type, int[] broken, Consumer<Tag> read) {
        // A list of another type reads as empty.
        if (tag.contains(list) && !(tag.get(list) instanceof ListTag saved && (saved.isEmpty() || saved.getElementType() == type))) {
            broken[0]++;
            return;
        }
        for (Tag entry : tag.getList(list, type)) {
            try {
                read.accept(entry);
            } catch (RuntimeException unreadable) {
                broken[0]++;
            }
        }
    }
}
