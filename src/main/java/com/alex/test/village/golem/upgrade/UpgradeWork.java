package com.alex.test.village.golem.upgrade;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.GolemProject;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Who works on each upgrade, what one day's work of it costs, and how each of them works. All of it from the village's own goods. */
public final class UpgradeWork {

    /**
     * One thing a day's work uses up.
     *
     * @param sample what stands for it in the window
     * @param counts any item it can be paid with; one sort for the whole amount
     * @param sorts  all of those
     */
    public record Cost(Item sample, Predicate<ItemStack> counts, Supplier<List<Item>> sorts, int amount) {
        /** Blocks of iron may also be paid with the ingots they are made of. */
        int need(Item with) {
            return with == Items.IRON_INGOT && sample == Items.IRON_BLOCK ? amount * 9 : amount;
        }

        static Cost of(Item item, int amount) {
            return new Cost(item, stack -> stack.is(item), () -> List.of(item), amount);
        }

        static Cost of(TagKey<Item> tag, Item sample, int amount) {
            return new Cost(sample, stack -> stack.is(tag), () -> {
                List<Item> all = new ArrayList<>();
                for (Holder<Item> one : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) all.add(one.value());
                return all;
            }, amount);
        }
    }

    private UpgradeWork() {}

    /** A Colossus: how many of different jobs, whichever they are, help on each day, and how many stand in the ring with the Sculptor. */
    public static final int COLOSSUS_HELPERS = 3, COLOSSUS_RING = 7;
    /** Iron blocks, and amethyst or lapis as many, for each of its days; for the ceremony alone when one that fell grows again. */
    private static final int[] COLOSSUS_DAYS = {1, 1, 2, 2, 2};
    private static final int COLOSSUS_AGAIN = 4;

    /** Any grown villager with a job can help to make a Colossus; the Sculptor leads it. */
    static boolean canLendAHand(Profession job) {
        return job != Profession.NONE && job != Profession.CHILD && job != Profession.SCULPTOR;
    }

    static boolean hasMagic(Profession job) {
        return job == Profession.DRUID || job == Profession.MAGE;
    }

    /** The ones who work on it beside the Golem Sculptor. */
    public static List<Profession> jobs(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> List.of(Profession.BLACKSMITH, Profession.BARD, Profession.GUARD);
            case SHIELD -> List.of(Profession.BLACKSMITH, Profession.CAPTAIN);
            case RUNES -> List.of(Profession.MAGE, Profession.ENCHANTER, Profession.BLACKSMITH);
            case SEAT -> List.of(Profession.LUMBERJACK, Profession.BLACKSMITH, Profession.ARCHER);
            case STRIDERS -> List.of(Profession.MINER, Profession.BLACKSMITH, Profession.ENCHANTER);
            case GARDEN -> List.of(Profession.DRUID, Profession.FARMER);
            case COLOSSUS -> List.of();
        };
    }

    /** What the next day of it costs. {@code again}: it was a Colossus before it fell. */
    public static List<Cost> cost(GolemProject project, boolean again) {
        if (project.upgrade() != GolemUpgrade.COLOSSUS) return cost(project.upgrade());
        int each = project.sittings() < COLOSSUS_DAYS.length ? COLOSSUS_DAYS[project.sittings()] : again ? COLOSSUS_AGAIN : 0;
        return each == 0 ? List.of() : colossus(each);
    }

    /** All of it together. */
    public static List<Cost> whole(GolemUpgrade upgrade, boolean again) {
        if (upgrade == GolemUpgrade.COLOSSUS) return colossus(again ? COLOSSUS_AGAIN : java.util.Arrays.stream(COLOSSUS_DAYS).sum());
        return cost(upgrade).stream().map(one -> new Cost(one.sample(), one.counts(), one.sorts(), one.amount() * upgrade.sittings())).toList();
    }

    private static List<Cost> colossus(int each) {
        return List.of(new Cost(Items.IRON_BLOCK, stack -> stack.is(Items.IRON_BLOCK) || stack.is(Items.IRON_INGOT), () -> List.of(Items.IRON_BLOCK, Items.IRON_INGOT), each), reagent(each));
    }

    /** One day's work, a third of the whole. Only what villagers bring into storage themselves: they keep logs, not planks, and nobody picks flowers or stores saplings. */
    private static List<Cost> cost(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> List.of(Cost.of(Items.GOLD_INGOT, 3), Cost.of(ItemTags.LOGS, Items.OAK_LOG, 1));
            case SHIELD -> List.of(Cost.of(Items.IRON_INGOT, 4), Cost.of(ItemTags.LOGS, Items.OAK_LOG, 1));
            case RUNES -> List.of(reagent(4), Cost.of(Items.IRON_INGOT, 2));
            case SEAT -> List.of(Cost.of(ItemTags.LOGS, Items.OAK_LOG, 1), Cost.of(Items.LEATHER, 1), Cost.of(Items.IRON_INGOT, 1));
            case STRIDERS -> List.of(Cost.of(Items.IRON_INGOT, 6), Cost.of(Items.LAPIS_LAZULI, 1));
            case GARDEN -> List.of(Cost.of(Items.BONE_MEAL, 3), Cost.of(Items.WHEAT_SEEDS, 4));
            case COLOSSUS -> List.of();
        };
    }

    static Cost reagent(int amount) {
        return new Cost(Items.AMETHYST_SHARD, stack -> stack.is(Items.AMETHYST_SHARD) || stack.is(Items.LAPIS_LAZULI), () -> List.of(Items.AMETHYST_SHARD, Items.LAPIS_LAZULI), amount);
    }

    /** What storage and his pack have most of among the sorts it can be paid with, or null when no sort reaches the amount. */
    @Nullable
    static Item payWith(Cost cost, VillageManager village, ServerLevel level, @Nullable NpcEntity npc) {
        Item best = null;
        int most = 0;
        for (Item item : cost.sorts().get()) {
            int have = SculptorSupplies.toSpare(village, level, item, npc) + (npc == null ? SculptorSupplies.carriedByOne(village, item) : SculptorSupplies.carried(npc, item));
            // In what the cost is counted in, so blocks and ingots compare.
            int worth = have * cost.amount() / cost.need(item);
            if (have >= cost.need(item) && worth > most) {
                best = item;
                most = worth;
            }
        }
        return best;
    }

    /** How many the village has to spare of its best sort, for the window. */
    public static int have(Cost cost, VillageManager village, ServerLevel level) {
        int most = 0;
        for (Item item : cost.sorts().get()) most = Math.max(most, (SculptorSupplies.toSpare(village, level, item, null) + SculptorSupplies.carriedByOne(village, item)) * cost.amount() / cost.need(item));
        return most;
    }

    /** His part in it, looped. */
    static VillagerAnimationState moves(@Nullable Profession job) {
        return switch (job) {
            case null -> VillagerAnimationState.SCULPT_CARVE_MID_A;
            case BLACKSMITH -> VillagerAnimationState.HELP_SMITH;
            case ENCHANTER, MAGE -> VillagerAnimationState.HELP_RUNE;
            case CLERIC, TEACHER -> VillagerAnimationState.HELP_BLESS;
            case BARD -> VillagerAnimationState.HELP_HUM;
            case LUMBERJACK, BUILDER -> VillagerAnimationState.HELP_PEG;
            case DRUID, FARMER, COOK, RANCHER -> VillagerAnimationState.HELP_PLANT;
            default -> VillagerAnimationState.HELP_STRAP;
        };
    }
}
