package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.brain.VillagerPause;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The iron a village's smiths save up: whether it still grows ({@link IronWatch}, saved, one for all its smiths), and
 * how much of it is spoken for. A hold has an end time and is renewed at each planning, so it ends by itself when the
 * smith dies, changes job or stops wanting it. {@code StockReserves} keeps it from everybody but the smiths.
 */
public final class ForgeSavings extends SavedData {
    private static final String DATA_NAME = "dynamicvillages_forge_savings";
    private static final SavedData.Factory<ForgeSavings> FACTORY =
            new SavedData.Factory<>(ForgeSavings::new, ForgeSavings::load, null);

    /** How long a hold lasts without being renewed: over the night, from a smith's last look at the work to his next. */
    private static final int HOLD_TICKS = 14000;

    private record Hold(int amount, long until) {}

    private final Map<UUID, IronWatch> watches = new HashMap<>();
    /** Per village and smith; not saved, the next planning writes it again. */
    private final Map<UUID, Map<UUID, Hold>> holds = new HashMap<>();

    public static ForgeSavings get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    @Nullable
    public IronWatch watch(UUID village) {
        return watches.get(village);
    }

    public void watch(UUID village, IronWatch watch) {
        if (!watch.equals(watches.put(village, watch))) setDirty();
    }

    /** Days the village did not live through do not count as days without iron; never moved past {@code today}. */
    public void skipDays(UUID village, long days, long today) {
        IronWatch watch = watches.get(village);
        if (watch != null && days > 0) watch(village, watch.skip(days, today));
    }

    /** {@code smith} keeps {@code amount} iron (ingots and raw) in storage for its next piece; 0 frees it. */
    public void hold(UUID village, UUID smith, int amount, long now) {
        if (amount > 0) {
            holds.computeIfAbsent(village, key -> new HashMap<>()).put(smith, new Hold(amount, now + HOLD_TICKS));
        } else {
            Map<UUID, Hold> his = holds.get(village);
            if (his != null) his.remove(smith);
        }
    }

    /** Iron in storage only the smiths may take: the most one of them saves for, they save for the same piece. */
    public int held(UUID village, long now) {
        Map<UUID, Hold> his = holds.get(village);
        if (his == null || his.isEmpty()) return 0;
        his.entrySet().removeIf(hold -> VillagerPause.lapsed(hold.getKey(), hold.getValue().until(), now));
        int most = 0;
        for (Hold hold : his.values()) most = Math.max(most, hold.amount());
        return most;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        watches.forEach((village, watch) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("village", village);
            entry.putInt("high", watch.high());
            entry.putLong("rise", watch.riseDay());
            list.add(entry);
        });
        tag.put("villages", list);
        return tag;
    }

    private static ForgeSavings load(CompoundTag tag, HolderLookup.Provider registries) {
        ForgeSavings savings = new ForgeSavings();
        ListTag list = tag.getList("villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("village")) {
                savings.watches.put(entry.getUUID("village"), new IronWatch(entry.getInt("high"), entry.getLong("rise")));
            }
        }
        return savings;
    }
}
