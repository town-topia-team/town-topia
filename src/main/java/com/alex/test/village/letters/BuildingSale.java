package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManager.SavedBuilding;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.BuildingRequirements;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The one place that says whether the Mayor sells a building in a village. Eleven come with the person who asks for them
 * ({@link Newcomer#brings}): once they wrote, are invited or are known there. Only selling waits. A token that is there
 * already always works, and a building that stands is on sale for good.
 */
public final class BuildingSale {

    /** Whether buildings wait at all. False sells every one from the start, and changes nothing about the jobs. */
    public static final boolean WAITS = true;

    private BuildingSale() {}

    /** Whom this building comes with while it is not on sale here; null when it is. */
    @Nullable
    public static Newcomer waitsFor(@Nullable VillageManager village, @Nullable TokenType building) {
        Newcomer who = building == null ? null : Newcomer.bringing(building.name());
        if (!WAITS || who == null || village == null || !(village.getLevel() instanceof ServerLevel level)) return null;
        return lookAround(village, level).sells(who) ? null : who;
    }

    /** Whether the board has to say that this person brings a building the Mayor does not sell here yet. */
    static boolean brings(VillageManager village, ServerLevel level, Newcomer who) {
        return WAITS && !lookAround(village, level).sells(who);
    }

    /** Whose buildings are not on sale here right now. */
    static Set<Newcomer> notSold(VillageManager village, ServerLevel level) {
        Set<Newcomer> out = EnumSet.noneOf(Newcomer.class);
        if (!WAITS) return out;
        VillageLetters letters = lookAround(village, level);
        for (Newcomer who : Newcomer.values()) if (!letters.sells(who)) out.add(who);
        return out;
    }

    /** Tells the village that the Mayor sells this person's building from now on. Ask {@link #brings} before the change. */
    static void tellNew(VillageManager village, ServerLevel level, Newcomer who) {
        if (who.brings() == null) return;
        LettersClock.tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.building",
                "The Mayor sells a new building now: %s.", buildingName(who))));
    }

    /** Its name in each player's own language; only for somebody who brings one. */
    public static Component buildingName(Newcomer who) {
        return BuildingRequirements.name(TokenType.valueOf(who.brings()));
    }

    /**
     * What the shop writes on a building that is on sale.
     *
     * @param fresh this player has not seen it there yet
     * @param asker who waits for it to be built, as the village calls them; empty for nobody
     */
    public record Mark(boolean fresh, String asker) {
        static final Mark NONE = new Mark(false, "");
    }

    public static Mark mark(@Nullable VillageManager village, @Nullable TokenType building, @Nullable Player player) {
        Newcomer who = building == null ? null : Newcomer.bringing(building.name());
        if (!WAITS || who == null || village == null || !(village.getLevel() instanceof ServerLevel level)) return Mark.NONE;
        VillageLetters letters = lookAround(village, level);
        boolean asks = !letters.hasMet(who) && (letters.letters.contains(who) || letters.invited.containsKey(who))
                && !stands(village.getSavedBuildings(), who);
        return new Mark(player != null && letters.newOnSale(player.getUUID()).contains(who), asks ? who.callName() : "");
    }

    /** This player saw these buildings in the shop, by item id: they are not new to them any more. */
    public static void seen(VillageManager village, Player player, List<String> items) {
        if (!(village.getLevel() instanceof ServerLevel level)) return;
        Set<Newcomer> seen = EnumSet.noneOf(Newcomer.class);
        for (Newcomer who : Newcomer.values()) {
            if (who.brings() != null && items.contains(BuiltInRegistries.ITEM.getKey(token(who).getItem()).toString())) seen.add(who);
        }
        LettersData data = LettersData.get(level.getServer());
        if (data.of(village).sawOnSale(player.getUUID(), seen)) data.setDirty();
    }

    private static ItemStack token(Newcomer who) {
        return new ItemStack(ItemFrameTokenRegistry.item(TokenType.valueOf(who.brings())));
    }

    /**
     * An old save is being read: what it says stands there goes on sale before anything looks whether it still does (a
     * token frame that is gone takes its building off the list for good).
     */
    public static void remember(MinecraftServer server, VillageManager village, List<SavedBuilding> saved) {
        LettersData data = LettersData.get(server);
        for (Newcomer who : Newcomer.values()) {
            if (who.brings() != null && stands(saved, who) && data.of(village).bring(who, false)) data.setDirty();
        }
    }

    /**
     * Puts on sale what this village has without anybody having written: a building that stands here or in another town of
     * the realm (from the save, so nothing has to be loaded), what another town already sells, and the buildings of people
     * its owner met elsewhere. Silently: none of it is news.
     */
    static VillageLetters lookAround(VillageManager village, ServerLevel level) {
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        if (letters.sellsEverything()) return letters;
        Set<Newcomer> known = data.knownTo(village);
        List<VillageManager> towns = new ArrayList<>(VillageManagerRegistry.get(level.getServer()).realmTowns(village.realmId()));
        if (!towns.contains(village)) towns.add(village);
        for (VillageManager town : towns) {
            VillageLetters theirs = data.of(town);
            List<SavedBuilding> standing = town.getSavedBuildings();
            for (Newcomer who : Newcomer.values()) {
                if (letters.sells(who)) continue;
                if ((known.contains(who) || theirs.sells(who) || stands(standing, who)) && letters.bring(who, false)) data.setDirty();
            }
        }
        return letters;
    }

    private static boolean stands(List<SavedBuilding> standing, Newcomer who) {
        ItemStack token = token(who);
        for (SavedBuilding each : standing) if (ItemFrameTokenRegistry.savedTypeMatches(each.type(), token)) return true;
        return false;
    }
}
