package com.alex.test.village.villagers.relichunter;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxPlayable;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What a {@link FindTable.Kind} turns into: the item, picked with the
 * world's random. Sherds come from vanilla's own sherd tag, so a sherd a
 * data pack adds is found too; every kind is equally likely.
 */
public final class RelicFinds {

    private RelicFinds() {}

    /**
     * Discs a dig might turn up: the old records and Relic, the disc
     * archaeology itself gives. Not Pigstep, Otherside or 5 (other homes).
     */
    private static final List<Item> DISCS = List.of(
            Items.MUSIC_DISC_13, Items.MUSIC_DISC_CAT, Items.MUSIC_DISC_BLOCKS, Items.MUSIC_DISC_CHIRP,
            Items.MUSIC_DISC_FAR, Items.MUSIC_DISC_MALL, Items.MUSIC_DISC_MELLOHI, Items.MUSIC_DISC_STAL,
            Items.MUSIC_DISC_STRAD, Items.MUSIC_DISC_WARD, Items.MUSIC_DISC_WAIT, Items.MUSIC_DISC_RELIC);

    /**
     * The item a find gives, or EMPTY for NONE.
     *
     * @param stone found in stone: no seed lies there, so bones for the ordinary seeds and an
     *              amethyst shard for the rare ones
     */
    public static ItemStack item(FindTable.Kind kind, RandomSource random, boolean stone) {
        if (stone && kind == FindTable.Kind.SEED) return new ItemStack(Items.BONE);
        if (stone && kind == FindTable.Kind.RARE_SEED) return new ItemStack(Items.AMETHYST_SHARD);
        return switch (kind) {
            case NONE -> ItemStack.EMPTY;
            case SEED -> new ItemStack(switch (FindTable.seed(random.nextDouble())) {
                case WHEAT -> Items.WHEAT_SEEDS;
                case BEETROOT -> Items.BEETROOT_SEEDS;
                case MELON -> Items.MELON_SEEDS;
                case PUMPKIN -> Items.PUMPKIN_SEEDS;
                case CARROT -> Items.CARROT;
                case POTATO -> Items.POTATO;
            });
            case RAW_ORE -> new ItemStack(switch (FindTable.rawOre(random.nextDouble())) {
                case COPPER -> Items.RAW_COPPER;
                case IRON -> Items.RAW_IRON;
                case GOLD -> Items.RAW_GOLD;
            });
            case SHERD -> {
                List<Item> sherds = sherds();
                yield sherds.isEmpty() ? new ItemStack(Items.BRICK)
                        : new ItemStack(sherds.get(random.nextInt(sherds.size())));
            }
            case RARE_SEED -> new ItemStack(switch (FindTable.rareSeed(random.nextDouble())) {
                case TORCHFLOWER -> Items.TORCHFLOWER_SEEDS;
                case PITCHER_POD -> Items.PITCHER_POD;
            });
            case DISC -> new ItemStack(DISCS.get(random.nextInt(DISCS.size())));
            case EMERALD -> new ItemStack(Items.EMERALD);
            case DIAMOND -> new ItemStack(Items.DIAMOND);
        };
    }

    /** Every pottery sherd the game knows. */
    public static List<Item> sherds() {
        List<Item> all = new ArrayList<>();
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.DECORATED_POT_SHERDS)) {
            all.add(holder.value());
        }
        return all;
    }

    /** Finds worth a line in chat (when "Telling Rare Finds" is on). */
    public static boolean isRare(FindTable.Kind kind) {
        return kind == FindTable.Kind.DISC || kind == FindTable.Kind.EMERALD || kind == FindTable.Kind.DIAMOND;
    }

    /** Whether a disc is one a dig gives (the merchant's price list names them all). */
    public static List<Item> discs() {
        return DISCS;
    }

    /** The Collection page's third group: the finds that are neither sherd nor disc and not everyday. */
    private static final List<Item> TREASURES = List.of(Items.TORCHFLOWER_SEEDS, Items.PITCHER_POD,
            Items.AMETHYST_SHARD, Items.EMERALD, Items.DIAMOND);

    public static List<Item> treasures() {
        return TREASURES;
    }

    /** Everything the Collection page has a place for: sherds, discs, treasures. */
    public static List<Item> collection() {
        List<Item> all = sherds();
        all.addAll(DISCS);
        all.addAll(TREASURES);
        return all;
    }

    /** What the village has of {@link #collection}, in its order. */
    public static List<DigSiteBook.First> collected(DigSiteBook book) {
        List<DigSiteBook.First> found = new ArrayList<>();
        for (Item item : collection()) {
            DigSiteBook.First first = book.first(BuiltInRegistries.ITEM.getKey(item).toString());
            if (first != null) found.add(first);
        }
        return found;
    }

    /** The song on a disc ("C418 - cat"); null for anything else. Every disc is just "Music Disc" by name. */
    @Nullable
    public static Component song(ItemStack stack, HolderLookup.Provider registries) {
        JukeboxPlayable playable = stack.get(DataComponents.JUKEBOX_PLAYABLE);
        return playable == null ? null
                : playable.song().value().description();
    }

    /** A find's name for chat, a disc with its song. */
    public static Component name(ItemStack stack, HolderLookup.Provider registries) {
        Component song = song(stack, registries);
        return song == null ? stack.getHoverName()
                : Component.empty().append(stack.getHoverName()).append(" (").append(song).append(")");
    }
}
