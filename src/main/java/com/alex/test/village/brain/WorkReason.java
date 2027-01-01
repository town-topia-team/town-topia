package com.alex.test.village.brain;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/**
 * Why a villager is not working, or what holds it up: the one list every job
 * and the villager screen share. Only the code travels (saved by name, sent by
 * {@link #ordinal}); the words are in the language file, looked up on the
 * client ({@code ui.screen.WorkReasonText}), so every player reads their own
 * language. A new reason: add it at the END (the screen is sent the ordinal),
 * give it a title and a fix in {@code WorkReasonText}, run tools/i18n/UpdateLang.
 */
public enum WorkReason {
    NONE(Tone.DOING, null),

    // From the needs (ThoughtState), worked out every 2 s, never saved.
    STARVING(Tone.STUCK, Items.BREAD),
    NO_FOOD(Tone.STUCK, Items.BREAD),
    FOOD_UNREACHABLE(Tone.STUCK, Items.CHEST),
    HUNGRY(Tone.DOING, Items.BREAD),
    NO_BED(Tone.WAITING, Items.RED_BED),
    UNHAPPY(Tone.WAITING, null),
    TIRED(Tone.DOING, null),
    OFF_DUTY(Tone.DOING, null),
    NO_WORK(Tone.DOING, null),

    // Lumberjack (from LumberjackBigTrees and the thought pass).
    NO_TREES(Tone.DOING, Items.OAK_SAPLING),
    WEAK_AXE(Tone.WAITING, Items.IRON_AXE),
    WEAK_AXE_SWITCHED_OFF(Tone.WAITING, Items.IRON_AXE),

    // Noted by a job (WorkTrouble.note), saved on the villager until the job clears it.
    NEEDS_LEAD(Tone.WAITING, Items.LEAD),
    NEEDS_SWORD(Tone.WAITING, Items.IRON_SWORD),
    NO_RANCH(Tone.WAITING, Items.ITEM_FRAME),
    NO_BUTCHERY(Tone.WAITING, Items.ITEM_FRAME),
    NO_CHOPPING_BLOCK(Tone.WAITING, null),
    BUTCHERY_TOO_FAR(Tone.WAITING, null),
    BUTCHERY_PAUSED(Tone.STUCK, null),
    STORAGE_FULL(Tone.WAITING, Items.CHEST),
    PACK_FULL(Tone.WAITING, Items.CHEST),

    // Shared by every job (round 5): one each, so the words and the fix are written once.
    /** No axe of the kinds it may use, and none it can fetch or make. */
    NEEDS_AXE(Tone.WAITING, Items.STONE_AXE),
    NEEDS_PICKAXE(Tone.WAITING, Items.STONE_PICKAXE),
    NEEDS_HOE(Tone.WAITING, Items.STONE_HOE),
    NEEDS_SHOVEL(Tone.WAITING, Items.STONE_SHOVEL),
    /** The player switched its work off on its settings page: grey, it is the player's own choice. */
    WORK_SWITCHED_OFF(Tone.DOING, Items.COMPARATOR),
    /** Its job needs a room (a token by the door) and there is none. */
    NO_WORKPLACE(Tone.WAITING, Items.ITEM_FRAME),
    /** Work is there, but it cannot walk to any of it. */
    WORK_UNREACHABLE(Tone.STUCK, null),

    // Farmer (round 6).
    /** No farmland by water inside the village for it to work. */
    NO_FARMLAND(Tone.WAITING, Items.WATER_BUCKET),
    /** Empty farmland waits, but there is no seed of a crop it may plant, in its pack or in storage. */
    NEEDS_SEEDS(Tone.WAITING, Items.WHEAT_SEEDS),

    // Farmer round F (docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md).
    /** Grey: the fields are planted and nothing is ripe yet. */
    CROPS_GROWING(Tone.DOING, Items.WHEAT),
    /** Ripe plants wait that only shears can pick (shared with the rancher). */
    NEEDS_SHEARS(Tone.WAITING, Items.SHEARS),
    /** Grey, shared: work waits, but the task for it is switched off on its Settings page. */
    TASK_SWITCHED_OFF(Tone.DOING, Items.COMPARATOR),
    /** A bone-meal-only farmer with no bone meal or bones anywhere. */
    NEEDS_BONE_MEAL(Tone.WAITING, Items.BONE_MEAL),
    /** Grey, shared: all the work waiting is in the hands of others of its job (farmer empty-sessions round 3). */
    WORK_TAKEN(Tone.DOING, null),

    // Rounds 7-17: every other job (set by each job's hasWork through WorkTrouble.because).
    /** Miner: every mine is paused in its window. */
    MINE_PAUSED(Tone.WAITING, Items.STONE_PICKAXE),
    /** Miner: every free mine has nothing left to dig. */
    MINE_DUG_OUT(Tone.WAITING, Items.COBBLESTONE),
    /** Miner, grey: its mines are dug out and the druid is regrowing one. */
    MINE_REGROWING(Tone.DOING, Items.MOSS_BLOCK),
    /** Builder, grey: no build order and no building it may work on. */
    NO_BUILD_ORDERS(Tone.DOING, Items.PAPER),
    /** Cook: dishes are wanted but nothing to make them from. */
    NO_INGREDIENTS(Tone.WAITING, Items.WHEAT),
    /** Rancher: cows to milk, no bucket. */
    NEEDS_BUCKET(Tone.WAITING, Items.BUCKET),
    /** Rancher: pairs ready to breed, no feed for them. */
    NEEDS_ANIMAL_FEED(Tone.WAITING, Items.WHEAT),
    /** Rancher, grey: every kind is at the ranch's limit. */
    RANCH_FULL(Tone.DOING, null),
    /** Enchanter: a library with no enchanting table. */
    NO_ENCHANTING_TABLE(Tone.WAITING, Items.ENCHANTING_TABLE),
    /** Grey, shared: every station it could use is in use by others. */
    STATION_BUSY(Tone.DOING, null),
    /** Enchanter: no blank books and none to make. */
    NEEDS_BOOKS(Tone.WAITING, Items.BOOK),
    /** Enchanter: not enough lapis for the next book. */
    NEEDS_LAPIS(Tone.WAITING, Items.LAPIS_LAZULI),
    /** Enchanter: tools want books stronger than it can write. */
    NEEDS_BOOKSHELVES(Tone.WAITING, Items.BOOKSHELF),
    /** Grey, shared: the day's work is done. */
    DONE_FOR_TODAY(Tone.DOING, null),
    /** Grey, shared: nothing needs doing (every tool covered, everyone well, nothing to grow). */
    ALL_WELL(Tone.DOING, null),
    /** Teacher: every lectern in the schools has a teacher. */
    NO_FREE_LECTERN(Tone.WAITING, Items.LECTERN),
    /** Teacher, grey: no children to teach. */
    NO_PUPILS(Tone.DOING, null),
    /** Tradesman, grey: no merchant in the village to trade with. */
    WAITING_FOR_MERCHANT(Tone.DOING, Items.EMERALD),

    // Relic Hunter (docs/features/relic-hunter).
    /** No brush, and none in storage: the Blacksmith makes them from copper, a feather and a stick. */
    NEEDS_BRUSH(Tone.WAITING, Items.BRUSH),
    /** The pit needs a ladder to get down, and there are no ladders or sticks to make them. */
    NEEDS_LADDERS(Tone.WAITING, Items.LADDER),
    /** Its Dig Site has no soil left to brush (stone, or the dig limit). */
    DIG_SITE_DUG_OUT(Tone.WAITING, Items.DIRT),
    /** Grey: a druid is growing earth back into its Dig Site. */
    DIG_SITE_REFILLING(Tone.DOING, Items.MOSS_BLOCK),
    /** Every place at the Dig Sites is taken (one Relic Hunter per 16 pit tiles). */
    DIG_SITE_FULL(Tone.WAITING, Items.BRUSH),

    // Cartographer (docs/features/cartographer): what the player drew on the village map.
    /** Lumberjack: trees stand, but none in the areas it may cut in. */
    NO_TREES_IN_AREA(Tone.WAITING, Items.FILLED_MAP),

    // Cook (docs/features/food/2026-12-25-food-balance.plan.md, round 1): the one next thing it is missing.
    /** Ingredients are there, but nothing to burn, and no campfire (which needs no fuel). */
    NEEDS_FUEL(Tone.WAITING, Items.COAL),
    /** Ingredients are there, but the kitchen has only a blast furnace, which cooks no food. */
    NO_COOK_STOVE(Tone.WAITING, Items.CAMPFIRE),
    /** The only ingredients in storage are a player's, which it may not cook. */
    PLAYERS_FOOD(Tone.WAITING, Items.WHEAT),

    // Golem Sculptor (docs/features/golems).
    /** Not enough iron for the next golem, past what the player told it to leave in storage; or for the smith's next piece. */
    NEEDS_IRON(Tone.WAITING, Items.IRON_BLOCK),
    /** The iron is there, but no carved pumpkin for the head. */
    NEEDS_PUMPKIN(Tone.WAITING, Items.CARVED_PUMPKIN),
    /** A golem made in this hall could not get out of it by the door. */
    GOLEM_NO_WAY_OUT(Tone.WAITING, Items.OAK_DOOR),
    /** Another block stands where the next golem's legs, body or head go. */
    GOLEM_PLINTH_TAKEN(Tone.WAITING, Items.STONECUTTER),
    /** A statue is done, and no Druid or Mage lives here to wake it (or not the one the player asked for). */
    GOLEM_NEEDS_CASTER(Tone.WAITING, Items.CARVED_PUMPKIN),
    /** A hurt golem sits there and there is not one ingot for it. */
    GOLEM_MEND_NEEDS_IRON(Tone.WAITING, Items.IRON_INGOT),
    /** A copper golem to make, and too little copper. */
    NEEDS_COPPER(Tone.WAITING, Items.COPPER_INGOT),
    /** A hurt copper golem and not one copper ingot. */
    GOLEM_MEND_NEEDS_COPPER(Tone.WAITING, Items.COPPER_INGOT),
    /** A statue stands there, but he looks after as many golems as he can. */
    GOLEMS_ENOUGH(Tone.WAITING, Items.CARVED_PUMPKIN),
    /** A statue is done, but the two who wake it have no floor to stand on. */
    GOLEM_NO_ROOM(Tone.WAITING, Items.CARVED_PUMPKIN),
    /** They live here, but there is not enough of what their magic costs. */
    GOLEM_NEEDS_MAGIC(Tone.WAITING, Items.AMETHYST_SHARD),
    /** A statue is done, but the villager who is to lend a hand with it had no time yet. */
    GOLEM_NEEDS_HELPER(Tone.WAITING, Items.CARVED_PUMPKIN),
    /** Grey: a snow golem is next, and the Mage has yet to conjure the snow. */
    NEEDS_SNOW(Tone.DOING, Items.SNOW_BLOCK),
    /** A snow golem is next, and no Mage lives here to conjure the snow. */
    SNOW_NEEDS_MAGE(Tone.WAITING, Items.SNOW_BLOCK),
    /** A Mage lives here, but storage has nothing it may pay for the snow with. */
    SNOW_NEEDS_MAGIC(Tone.WAITING, Items.AMETHYST_SHARD),
    /** An upgrade is chosen, but it lacks a villager, goods or his level: the workshop window says which. */
    GOLEM_UPGRADE_WAITS(Tone.WAITING, Items.ANVIL),

    // Blacksmith (docs/features/blacksmith/2026-12-27-smith-chooses-better.md).
    /** Something is wanted, but what it is made of ran out; the item says what (iron has {@link #NEEDS_IRON}). */
    NEEDS_MATERIALS(Tone.WAITING, Items.CHEST),
    /** Everybody has their gear, but something the player asked for in the Stock tab cannot be made yet. */
    ORDER_WAITS(Tone.WAITING, Items.CHEST),

    // Builder (docs/features/builder/2026-12-28-builder-fix-and-polish.md, round 10).
    /** Nothing is left to build before more blocks come; the item is one of them. */
    BUILD_NEEDS_BLOCKS(Tone.WAITING, Items.BRICKS),
    /** A chest with something in it, or another building's room, stands where a block goes. */
    BUILD_IN_THE_WAY(Tone.WAITING, Items.CHEST),
    /** Every order is paused on his desk. */
    BUILD_PAUSED(Tone.WAITING, Items.CLOCK),
    /** His pack is full and the village has no storage room. */
    BUILD_NO_STORAGE(Tone.WAITING, Items.CHEST),
    /** The blueprint file of an order is gone or broken. */
    BUILD_NO_FILE(Tone.STUCK, Items.PAPER),
    /** Part of the site is not loaded. */
    BUILD_FAR(Tone.DOING, Items.COMPASS),
    /** The blocks that are left can't go in yet; he tries again by himself. */
    BUILD_LATER(Tone.DOING, Items.CLOCK),

    // Delver (docs/features/relic-hunter/2026-12-29-ladder-spot-message.md).
    /** The rim ground beside the top of its pit's ladder is covered or gone: no ladder can hang, so nothing below may be dug. */
    DIG_SITE_LADDER_BLOCKED(Tone.WAITING, Items.LADDER),

    /** Butcher: animals kept surviving the blows at the Butchery, so it rests until tomorrow; the room is not at fault. */
    BUTCHERY_PAUSED_SURVIVED(Tone.STUCK, null);

    /** How the villager screen colours it: grey all is well, gold waiting on the player, red something is broken. */
    public enum Tone { DOING, WAITING, STUCK }

    private final Tone tone;
    @Nullable private final Item icon;

    WorkReason(Tone tone, @Nullable Item icon) {
        this.tone = tone;
        this.icon = icon;
    }

    public Tone tone() { return tone; }

    /** The item drawn beside the reason, or null for none. */
    @Nullable public Item icon() { return icon; }

    /** The reason with this network id, or NONE for one this game does not know. */
    public static WorkReason byId(int id) {
        WorkReason[] all = values();
        return id >= 0 && id < all.length ? all[id] : NONE;
    }

    /** The reason saved under this name, or NONE (a reason removed since the save). */
    public static WorkReason byName(String name) {
        for (WorkReason reason : values()) {
            if (reason.name().equals(name)) return reason;
        }
        return NONE;
    }
}
