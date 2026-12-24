package com.alex.test.village.visitors;

import com.alex.test.Tr;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import com.alex.test.util.Legacy;

/**
 * "He wants these next time" (docs/features/visitors/2026-12-19-merchant-rug-prices.plan.md part D): as a merchant sets
 * off he names {@link #COUNT} goods the village could make; the next merchant pays {@link #BONUS} times today's price for
 * them during his whole visit (never above the price table's ceiling), shows them starred on his "He buys" tab and says so
 * when he arrives. The list is kept per village ({@link VisitorSpawnManager}) and handed over (and cleared) when the next
 * merchant's offers are made.
 */
public final class MerchantWishes {

    private MerchantWishes() {}

    public static final int COUNT = 3;
    /** Half again. */
    public static final double BONUS = 1.5;
    /** Players this close hear him (blocks). */
    private static final double HEAR = 48.0;

    /** Goods the village's own trades could bring, picked at random. */
    public static List<String> pick(ServerLevel level, VillageManager village) {
        Set<Profession> professions = MerchantCatalog.professionsIn(village);
        List<String> pool = new ArrayList<>();
        for (Item item : MerchantCatalog.everyCandidate())
            if (MerchantCatalog.sellable(item) && MerchantCatalog.mightAskFor(item, professions))
                pool.add(BuiltInRegistries.ITEM.getKey(item).toString());
        Collections.shuffle(pool, new Random(level.getRandom().nextLong()));
        return List.copyOf(pool.subList(0, Math.min(COUNT, pool.size())));
    }

    /** The profession that could bring {@code item} here, for its line on his list. */
    public static String professionFor(Item item, VillageManager village) {
        for (Profession p : MerchantCatalog.professionsIn(village))
            if (MerchantCatalog.mightAskFor(item, Set.of(p))) return p.displayName();
        return Tr.s("screen.dynamicvillages.merchant.wanted", "Wanted");
    }

    public static Item item(String id) {
        Identifier rl = Identifier.tryParse(id);
        return rl == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(rl);
    }

    /** "wool, iron ingots and bread" as item names. */
    public static Component names(List<String> ids) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) out.append(i == ids.size() - 1 ? Tr.c("chat.dynamicvillages.merchant.wish.and", " and ")
                    : Component.literal(", "));
            out.append(Legacy.itemName(item(ids.get(i))));
        }
        return out;
    }

    /** He calls out what he wants next time, as he sets off. */
    public static void tellSettingOff(ServerLevel level, VisitorEntity merchant, List<String> ids) {
        if (ids.isEmpty()) return;
        tell(level, merchant, Tr.c("chat.dynamicvillages.merchant.wish.leaving",
                "The merchant calls out: \"Next time, I'll pay half again for %s!\"", names(ids)));
    }

    /** He reminds the village what he came for, once he is at the village. */
    public static void tellArrived(ServerLevel level, VisitorEntity merchant, List<String> ids) {
        if (ids.isEmpty()) return;
        tell(level, merchant, Tr.c("chat.dynamicvillages.merchant.wish.arrived",
                "The merchant came for %s: he pays half again for them this visit.", names(ids)));
    }

    private static void tell(ServerLevel level, VisitorEntity merchant, Component line) {
        for (var player : level.players())
            if (player.distanceToSqr(merchant) <= HEAR * HEAR) player.sendSystemMessage(line);
    }
}
