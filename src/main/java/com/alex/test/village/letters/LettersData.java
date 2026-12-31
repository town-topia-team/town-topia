package com.alex.test.village.letters;

import com.alex.test.village.VillageManager;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Every village's {@link VillageLetters} and whom each owner has met, saved with the world. People are saved by name, so
 * {@link Newcomer} can change order; a name nobody knows any more is skipped.
 */
public final class LettersData extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_letters";
    private static final SavedData.Factory<LettersData> FACTORY =
            new SavedData.Factory<>(LettersData::new, LettersData::load, null);

    private final Map<UUID, VillageLetters> villages = new HashMap<>();
    /** Owner -> everybody met in any of their villages: a second village asks those only for a workplace and a bed. */
    private final Map<UUID, EnumSet<Newcomer>> known = new HashMap<>();

    public static LettersData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /** Whoever changes it calls {@link #setDirty()}. */
    public VillageLetters of(VillageManager village) {
        return villages.computeIfAbsent(village.getVillageId(), id -> new VillageLetters());
    }

    public Set<Newcomer> knownTo(VillageManager village) {
        UUID owner = village.claim().hasOwner() ? village.claim().ownerId() : null;
        EnumSet<Newcomer> met = owner == null ? null : known.get(owner);
        return met == null ? Set.of() : Set.copyOf(met);
    }

    /** Call after somebody was met there. */
    void rememberFor(VillageManager village, Newcomer who) {
        UUID owner = village.claim().hasOwner() ? village.claim().ownerId() : null;
        if (owner != null) known.computeIfAbsent(owner, id -> EnumSet.noneOf(Newcomer.class)).add(who);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        villages.forEach((id, village) -> all.put(id.toString(), saveOne(village)));
        tag.put("Villages", all);
        CompoundTag owners = new CompoundTag();
        known.forEach((id, met) -> owners.put(id.toString(), names(met)));
        tag.put("Known", owners);
        return tag;
    }

    private static CompoundTag saveOne(VillageLetters village) {
        CompoundTag one = new CompoundTag();
        CompoundTag open = new CompoundTag();
        village.open.forEach((who, why) -> open.putString(who.name(), why.name()));
        one.put("open", open);
        one.put("letters", names(village.letters));
        CompoundTag invited = new CompoundTag();
        village.invited.forEach((who, invitation) -> {
            CompoundTag each = new CompoundTag();
            each.putInt("met", invitation.met);
            each.putLong("comesOn", invitation.comesOn);
            invited.put(who.name(), each);
        });
        one.put("invited", invited);
        CompoundTag quiet = new CompoundTag();
        village.quietUntil.forEach((who, day) -> quiet.putLong(who.name(), day));
        one.put("quiet", quiet);
        one.putLong("nextLetterDay", village.nextLetterDay);
        one.putBoolean("boardTaken", village.boardTaken);
        one.putLongArray("boards", List.copyOf(village.boards));
        ListTag pins = new ListTag();
        for (String job : village.pins) pins.add(StringTag.valueOf(job));
        one.put("pins", pins);
        ListTag posters = new ListTag();
        for (String job : village.posters) posters.add(StringTag.valueOf(job));
        one.put("posters", posters);
        ListTag signed = new ListTag();
        for (UUID nomad : village.signed) signed.add(StringTag.valueOf(nomad.toString()));
        one.put("signed", signed);
        CompoundTag visiting = new CompoundTag();
        village.visiting.forEach((who, entity) -> visiting.putUUID(who.name(), entity));
        one.put("visiting", visiting);
        one.putLong("lastArrivalDay", village.lastArrivalDay);
        one.putString("size", village.size.name());
        one.putBoolean("sizeKnown", village.sizeKnown);
        CompoundTag seen = new CompoundTag();
        village.seen.forEach((player, jobs) -> seen.put(player.toString(), names(jobs)));
        one.put("seen", seen);
        ListTag banners = new ListTag();
        for (BoardPath path : village.bannersTaken) banners.add(StringTag.valueOf(path.name()));
        one.put("banners", banners);
        one.put("onSale", names(village.brought));
        one.put("onSaleQuietly", names(village.broughtQuietly));
        CompoundTag seenOnSale = new CompoundTag();
        village.seenOnSale.forEach((player, buildings) -> seenOnSale.put(player.toString(), names(buildings)));
        one.put("seenOnSale", seenOnSale);
        return one;
    }

    private static LettersData load(CompoundTag tag, HolderLookup.Provider registries) {
        LettersData data = new LettersData();
        CompoundTag all = tag.getCompound("Villages");
        for (String key : all.getAllKeys()) {
            UUID id = id(key);
            if (id != null) data.villages.put(id, loadOne(all.getCompound(key)));
        }
        CompoundTag owners = tag.getCompound("Known");
        for (String key : owners.getAllKeys()) {
            UUID id = id(key);
            if (id == null) continue;
            EnumSet<Newcomer> met = EnumSet.noneOf(Newcomer.class);
            addNames(owners.getList(key, Tag.TAG_STRING), met);
            data.known.put(id, met);
        }
        return data;
    }

    private static VillageLetters loadOne(CompoundTag one) {
        VillageLetters village = new VillageLetters();
        CompoundTag open = one.getCompound("open");
        CompoundTag invited = one.getCompound("invited");
        CompoundTag quiet = one.getCompound("quiet");
        for (Newcomer who : Newcomer.values()) {
            for (VillageLetters.Why why : VillageLetters.Why.values()) {
                if (why.name().equals(open.getString(who.name()))) village.open.put(who, why);
            }
            if (invited.contains(who.name(), Tag.TAG_COMPOUND)) {
                CompoundTag each = invited.getCompound(who.name());
                VillageLetters.Invitation invitation = new VillageLetters.Invitation();
                // Bits past the wishes they have today (a list that got shorter) must not hold them back.
                invitation.met = each.getInt("met") & VillageLetters.all(who);
                invitation.comesOn = each.getLong("comesOn");
                village.invited.put(who, invitation);
            }
            CompoundTag visiting = one.getCompound("visiting");
            if (visiting.hasUUID(who.name())) village.visiting.put(who, visiting.getUUID(who.name()));
            if (quiet.contains(who.name(), Tag.TAG_LONG)) village.quietUntil.put(who, quiet.getLong(who.name()));
        }
        addNames(one.getList("letters", Tag.TAG_STRING), village.letters);
        village.nextLetterDay = one.getLong("nextLetterDay");
        village.boardTaken = one.getBoolean("boardTaken");
        for (long pos : one.getLongArray("boards")) village.boards.add(pos);
        for (Tag job : one.getList("pins", Tag.TAG_STRING)) village.pin(job.getAsString());
        for (Tag job : one.getList("posters", Tag.TAG_STRING)) village.hangPoster(job.getAsString());
        for (Tag nomad : one.getList("signed", Tag.TAG_STRING)) {
            UUID id = id(nomad.getAsString());
            if (id != null) village.signed.add(id);
        }
        village.lastArrivalDay = one.contains("lastArrivalDay", Tag.TAG_LONG) ? one.getLong("lastArrivalDay") : -1L;
        for (VillageSize size : VillageSize.values()) if (size.name().equals(one.getString("size"))) village.size = size;
        village.sizeKnown = one.getBoolean("sizeKnown");
        CompoundTag seen = one.getCompound("seen");
        for (String key : seen.getAllKeys()) {
            UUID player = id(key);
            if (player == null) continue;
            EnumSet<Newcomer> jobs = EnumSet.noneOf(Newcomer.class);
            addNames(seen.getList(key, Tag.TAG_STRING), jobs);
            village.seen.put(player, jobs);
        }
        for (Tag name : one.getList("banners", Tag.TAG_STRING)) {
            BoardPath path = BoardPath.byName(name.getAsString());
            if (path != null) village.bannersTaken.add(path);
        }
        addNames(one.getList("onSale", Tag.TAG_STRING), village.brought);
        addNames(one.getList("onSaleQuietly", Tag.TAG_STRING), village.broughtQuietly);
        CompoundTag seenOnSale = one.getCompound("seenOnSale");
        for (String key : seenOnSale.getAllKeys()) {
            UUID player = id(key);
            if (player == null) continue;
            EnumSet<Newcomer> buildings = EnumSet.noneOf(Newcomer.class);
            addNames(seenOnSale.getList(key, Tag.TAG_STRING), buildings);
            village.seenOnSale.put(player, buildings);
        }
        village.bringFromBefore();
        return village;
    }

    private static ListTag names(Set<Newcomer> people) {
        ListTag out = new ListTag();
        for (Newcomer who : people) out.add(StringTag.valueOf(who.name()));
        return out;
    }

    private static void addNames(ListTag names, Set<Newcomer> into) {
        for (Tag name : names) {
            Newcomer who = Newcomer.forJob(name.getAsString());
            if (who != null) into.add(who);
        }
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
