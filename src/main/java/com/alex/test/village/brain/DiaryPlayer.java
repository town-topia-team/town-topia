package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * What a player did for or to a villager, in its book: {@code PLAYER kind name [args]}
 * (docs/features/village-life/2026-12-28-honest-diary.plan.md round 3). Always written the moment it happens; the page tells
 * at most two of them ({@code ui/screen/DiaryPlayerLines}). It changes nothing in the game. Server thread only.
 */
public final class DiaryPlayer {

    /** BrainData key: the page on which each thing was last written, by kind and player. */
    private static final String TAG = "DiaryPlayer";
    /** BrainData key: a bed a player gave it and in which it has not slept yet (n = who, b = where, o = it had another one). */
    private static final String TAG_BED = "DiaryGivenBed";
    /** What was written longer ago than this many pages is forgotten. */
    private static final int REMEMBERS = 7;
    /** Food out of a player's hands: who feeds the village every day is not on every page. */
    private static final int FOOD_EVERY = 4;

    private DiaryPlayer() {}

    /** Got it away from the kidnappers. */
    public static void freed(@Nullable NpcEntity npc, ServerPlayer player) {
        once(npc, player.getGameProfile().getName(), "FREED", 1);
    }

    public static void hit(NpcEntity npc, UUID player, ServerLevel level) {
        ServerPlayer who = level.getServer().getPlayerList().getPlayer(player);
        if (who != null) once(npc, who.getGameProfile().getName(), "HIT", 1);
    }

    public static void rinsed(NpcEntity npc, Player player) {
        once(npc, player.getGameProfile().getName(), "RINSED", 1);
    }

    /** Every one is written: the page tells the last. */
    public static void named(NpcEntity npc, Player player, String now, String before) {
        if (npc.level() instanceof ServerLevel level) {
            VillageManager village = npc.resolveVillageManager(level);
            if (village != null) DiaryBook.renamed(village, before, now);
        }
        write(npc, player.getGameProfile().getName(), "NAMED", now, before);
    }

    /** Every one is written: the page tells the last. */
    public static void hired(NpcEntity npc, Player player, Profession job) {
        if (job != Profession.NONE) write(npc, player.getGameProfile().getName(), "HIRED", job.name());
    }

    /** Blocks for an order, from a player's hand into the Builder's. */
    public static void blocks(NpcEntity builder, Player player, Item item) {
        once(builder, player.getGameProfile().getName(), "BLOCKS", 1, id(item));
    }

    /** It took from storage what this player had put there ({@link PlayerGifts}). {@code hungry}: then food is always told. */
    static void gift(NpcEntity npc, String name, Item item, boolean food, boolean hungry) {
        once(npc, name, food ? "GIFT.FOOD" : "GIFT." + id(item), food && !hungry ? FOOD_EVERY : 1, id(item), food ? "FOOD" : "GEAR");
    }

    /** They met again; the last time the player was near it was {@code days} days ago. */
    static void back(NpcEntity npc, ServerPlayer player, long days) {
        if (days >= Acquaintances.LONG) once(npc, player.getGameProfile().getName(), "BACK", 1, Long.toString(days));
    }

    /** It greeted or talked to this player: on the day they become old friends that is worth a line, once. */
    static void met(NpcEntity npc, ServerPlayer player) {
        Acquaintances.Days days = npc.acquaintances().all().get(player.getUUID());
        if (days != null && days.count() == Acquaintances.FRIEND) once(npc, player.getGameProfile().getName(), "KNOWN", REMEMBERS);
    }

    // ---------------------------------------------------------------------
    // A bed: told once it sleeps in it, so giving one and taking it back is nothing
    // ---------------------------------------------------------------------

    /** A player gave it the bed it has now; {@code had} = the one it had before. */
    public static void bedGiven(VillageManager village, UUID villager, Player player,
                                @Nullable VillageManager.SavedBedAssignment had) {
        NpcEntity npc = bodyOf(village, villager);
        VillageManager.SavedBedAssignment has = village.bedClaimOf(villager);
        if (npc == null || has == null || had != null && had.bedPos().equals(has.bedPos())) return;
        CompoundTag bed = new CompoundTag();
        bed.putString("n", player.getGameProfile().getName());
        bed.putLong("b", has.bedPos().asLong());
        // Given twice before it slept in one: it still had none of its own before the first.
        CompoundTag first = npc.getBrainData().getCompound(TAG_BED);
        // One taken away a moment ago, to give it this one, was a bed all the same.
        bed.putBoolean("o", first.isEmpty() ? had != null || DiaryBook.sleptInBed(npc) : first.getBoolean("o"));
        npc.getBrainData().put(TAG_BED, bed);
    }

    public static void bedTaken(VillageManager village, UUID villager) {
        NpcEntity npc = bodyOf(village, villager);
        if (npc != null) npc.getBrainData().remove(TAG_BED);
    }

    /** It lies in its own bed. Asked every tick it sleeps. */
    static void liesInBed(NpcEntity npc, VillageManager village) {
        CompoundTag data = npc.getBrainData();
        if (!data.contains(TAG_BED)) return;
        CompoundTag bed = data.getCompound(TAG_BED);
        data.remove(TAG_BED);
        VillageManager.SavedBedAssignment has = village.bedClaimOf(npc.getNpcId());
        // Another bed by now, and not by this player.
        if (has == null || has.bedPos().asLong() != bed.getLong("b")) return;
        once(npc, bed.getString("n"), "BED", 1, bed.getBoolean("o") ? "OTHER" : "NEW");
    }

    // ---------------------------------------------------------------------

    @Nullable
    private static NpcEntity bodyOf(VillageManager village, UUID villager) {
        VillagerModel model = village.getModel(villager);
        return model == null ? null : model.puppet();
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** Written unless the same was written less than {@code pages} pages ago. What follows a dot in {@code kind} only tells them apart. */
    private static void once(@Nullable NpcEntity npc, String name, String kind, int pages, String... args) {
        if (!keepsBook(npc)) return;
        long page = DiaryBook.pageOf(npc, npc.level().getDayTime());
        CompoundTag told = npc.getBrainData().getCompound(TAG);
        String key = kind + "/" + name;
        long ago = told.contains(key) ? page - told.getLong(key) : Long.MAX_VALUE;
        if (ago >= 0 && ago < pages) return;
        for (String old : List.copyOf(told.getAllKeys())) {
            long since = page - told.getLong(old);
            if (since < 0 || since > REMEMBERS) told.remove(old);
        }
        told.putLong(key, page);
        npc.getBrainData().put(TAG, told);
        int dot = kind.indexOf('.');
        write(npc, name, dot < 0 ? kind : kind.substring(0, dot), args);
    }

    private static void write(@Nullable NpcEntity npc, String name, String kind, String... args) {
        if (!keepsBook(npc) || name == null || name.isBlank()) return;
        String[] all = new String[args.length + 2];
        all[0] = kind;
        all[1] = name;
        System.arraycopy(args, 0, all, 2, args.length);
        DiaryBook.add(npc, npc.level().getDayTime(), "PLAYER", all);
    }

    /** The Mayor and travellers have no Diary tab. */
    private static boolean keepsBook(@Nullable NpcEntity npc) {
        return npc != null && !npc.level().isClientSide && !(npc instanceof MayorEntity) && !(npc instanceof AbstractTravelerEntity);
    }
}
