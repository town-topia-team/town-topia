package com.alex.test.village.villagers.cook.settings;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.SettingsSchema;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSalePolicy;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The cook settings one village's cooks share: burning wood, the gold left for the player and
 * the Menu. Saved with the village ({@code VillageRules}), so hiring a second cook never means
 * setting everything again. Only "Working" stays on the villager.
 *
 * <p>Up to 12-25 every cook had its own copy, and a Stock number for each dish. The first time
 * all the village's villagers are loaded, their old choices are made into one ({@link #merge});
 * until then each cook goes on with its own.
 */
public final class KitchenRules {

    private static final String TAG_VALUES = "values";
    private static final String TAG_DISHES_MADE = "dishesMade";

    private static final String OLD_STOCK_PREFIX = "stock_";
    private static final String GOLDEN_APPLE = "minecraft:golden_apple";
    /** With somebody's body missing all along, what is there decides after two days. */
    private static final long WAIT_TICKS = 48_000L;

    /** The shared choices, shaped like a villager's settings; null until the old ones were made into one. */
    @Nullable private CompoundTag values;
    /** Every dish the village has made, by id: the first time goes into the Village Log. Null until looked up. */
    @Nullable private CompoundTag dishesMade;
    private long waitingSince = -1L;
    /** Until then: whether everybody is there is looked at this often, and what each cook goes by meanwhile. */
    private static final long LOOK_TICKS = 100L;
    private long nextLook;
    private final Map<UUID, CompoundTag> meanwhile = new HashMap<>();

    // ------------------------------------------------------------- the villagers' settings

    /** Whether {@code settingId} is one all cooks share. */
    public static boolean shares(SettingsSchema schema, String settingId) {
        return schema.profession() == Profession.COOK && !CookSettingsSchema.WORK_ENABLED.equals(settingId);
    }

    /** What {@code cook} goes by, or null when it belongs to no village (then its own settings count). */
    @Nullable
    public static CompoundTag read(NpcEntity cook) {
        VillageManager village = TradesmanSalePolicy.villageOf(cook);
        if (village == null) return null;
        KitchenRules rules = village.rules().kitchen();
        if (rules.values == null) rules.settle(village, cook.level().getGameTime(), false);
        if (rules.values != null) return rules.values;
        return rules.meanwhile.computeIfAbsent(cook.getNpcId(), id -> merge(List.of(oldSettings(cook))));
    }

    /** The shared settings of {@code cook}'s village, to change; null when it belongs to none. */
    @Nullable
    public static CompoundTag write(NpcEntity cook) {
        VillageManager village = TradesmanSalePolicy.villageOf(cook);
        return village == null ? null : write(village, cook.level().getGameTime());
    }

    /** What the cooks of {@code village} go by, to look at, with no cook at hand: never changes anything. */
    public static CompoundTag read(VillageManager village) {
        CompoundTag values = village.rules().kitchen().values;
        return values != null ? values : merge(cooksOf(village));
    }

    /**
     * Whether a change made with no cook at hand keeps what every cook was told before: in an old world the first
     * change settles the shared settings out of the cooks that are there.
     */
    public static boolean mayWrite(VillageManager village) {
        return village.rules().kitchen().values != null || isEveryoneHere(village);
    }

    private static boolean isEveryoneHere(VillageManager village) {
        for (VillagerModel villager : village.getVillagers()) {
            if (villager.puppet() == null && !village.isOnTrip(villager.npcId)) return false;
        }
        return true;
    }

    /** The shared settings of {@code village}, to change; {@code time} is the game time. */
    public static CompoundTag write(VillageManager village, long time) {
        KitchenRules rules = village.rules().kitchen();
        if (rules.values == null) rules.settle(village, time, true);
        village.markPersistentDataDirty();
        return rules.values;
    }

    // ------------------------------------------------------------- old worlds

    private void settle(VillageManager village, long time, boolean now) {
        if (!now && time < nextLook && time >= nextLook - LOOK_TICKS) return;
        nextLook = time + LOOK_TICKS;
        meanwhile.clear();
        if (waitingSince < 0 || waitingSince > time) waitingSince = time;
        if (!now && time - waitingSince < WAIT_TICKS && !isEveryoneHere(village)) return;
        values = merge(cooksOf(village));
        village.markPersistentDataDirty();
    }

    /** The old settings of every cook of {@code village} whose body is there. */
    private static List<CompoundTag> cooksOf(VillageManager village) {
        List<CompoundTag> cooks = new ArrayList<>();
        for (VillagerModel villager : village.getVillagers()) {
            NpcEntity body = villager.puppet();
            if (body != null && body.getProfession() == Profession.COOK) cooks.add(oldSettings(body));
        }
        return cooks;
    }

    private static CompoundTag oldSettings(NpcEntity cook) {
        return cook.getBrainData().getCompound(CookSettingsSchema.SCHEMA.tagName());
    }

    /**
     * One set of choices out of several cooks': wood is left alone when any cook was told so, the
     * most gold any of them left stays left, and a dish is off when every cook had it off or at
     * 0. Golden apples start off, unless somebody asked for them.
     */
    static CompoundTag merge(List<CompoundTag> cooks) {
        CompoundTag merged = new CompoundTag();
        int gold = -1;
        for (CompoundTag cook : cooks) {
            if (cook.contains(CookSettingsSchema.BURN_WOOD) && !cook.getBoolean(CookSettingsSchema.BURN_WOOD)) {
                merged.putBoolean(CookSettingsSchema.BURN_WOOD, false);
            }
            gold = Math.max(gold, cook.contains(CookSettingsSchema.GOLD_RESERVE)
                    ? cook.getInt(CookSettingsSchema.GOLD_RESERVE) : CookSettingsSchema.GOLD_RESERVE_DEFAULT);
        }
        if (gold >= 0) merged.putInt(CookSettingsSchema.GOLD_RESERVE, gold);
        CompoundTag menu = new CompoundTag();
        for (String dish : CookSettingsSchema.dishIds()) {
            boolean offEverywhere = !cooks.isEmpty();
            boolean askedFor = false;
            for (CompoundTag cook : cooks) {
                boolean off = isOff(cook, dish);
                offEverywhere &= off;
                askedFor |= !off && isTouched(cook, dish);
            }
            if (offEverywhere) menu.putBoolean(dish, false);
            else if (dish.equals(GOLDEN_APPLE) && askedFor) menu.putBoolean(dish, true);
        }
        if (!menu.isEmpty()) merged.put(CookSettingsSchema.ALLOWED_RECIPES, menu);
        return merged;
    }

    private static String oldStockKey(String dish) {
        return OLD_STOCK_PREFIX + dish.substring(dish.indexOf(':') + 1);
    }

    private static boolean isOff(CompoundTag cook, String dish) {
        CompoundTag menu = cook.getCompound(CookSettingsSchema.ALLOWED_RECIPES);
        if (menu.contains(dish) && !menu.getBoolean(dish)) return true;
        String stock = oldStockKey(dish);
        return cook.contains(stock) && cook.getInt(stock) <= 0;
    }

    private static boolean isTouched(CompoundTag cook, String dish) {
        return cook.getCompound(CookSettingsSchema.ALLOWED_RECIPES).contains(dish) || cook.contains(oldStockKey(dish));
    }

    // ------------------------------------------------------------- dishes made

    /** The dishes this village has made, by id; null until somebody looked ({@code FirstDishes}). */
    @Nullable
    public CompoundTag dishesMade() {
        return dishesMade;
    }

    public void setDishesMade(CompoundTag dishes) {
        dishesMade = dishes;
    }

    // ------------------------------------------------------------- saving

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (values != null) tag.put(TAG_VALUES, values.copy());
        if (dishesMade != null) tag.put(TAG_DISHES_MADE, dishesMade.copy());
        return tag;
    }

    public void load(CompoundTag tag) {
        values = tag.contains(TAG_VALUES, Tag.TAG_COMPOUND) ? tag.getCompound(TAG_VALUES).copy() : null;
        dishesMade = tag.contains(TAG_DISHES_MADE, Tag.TAG_COMPOUND) ? tag.getCompound(TAG_DISHES_MADE).copy() : null;
        waitingSince = -1L;
        nextLook = 0L;
        meanwhile.clear();
    }
}
