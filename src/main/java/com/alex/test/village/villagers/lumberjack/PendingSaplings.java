package com.alex.test.village.villagers.lumberjack;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import java.util.Collection;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import com.alex.test.util.LegacyNbt;

/**
 * The saplings a lumberjack still owes a tree he has felled. He plants them a few seconds after the fall, so between the
 * two they are noted on the villager and saved with him: when the world closes or he is unloaded right then, they are
 * planted once he is back.
 */
public final class PendingSaplings {

    private static final String TAG = "LumberjackSaplings";
    /** Well past the longest time he takes to plant them himself (a huge tree is cleared away for up to 1200 of his ticks, slower when sad). */
    private static final int LATE_AFTER = 1700;

    private PendingSaplings() {}

    /** Felled: these spots (each planted whole or not at all) are owed {@code sapling}, beside what an earlier tree is still owed. */
    public static void note(NpcEntity npc, Block sapling, Collection<? extends Collection<BlockPos>> spots) {
        ListTag list = new ListTag();
        for (Collection<BlockPos> spot : spots) {
            list.add(new LongArrayTag(spot.stream().mapToLong(BlockPos::asLong).toArray()));
        }
        CompoundTag owed = new CompoundTag();
        owed.putString("Sapling", BuiltInRegistries.BLOCK.getKey(sapling).toString());
        owed.put("Spots", list);
        owed.putLong("After", npc.level().getGameTime() + LATE_AFTER);
        ListTag all = LegacyNbt.list(npc.getBrainData(), TAG, Tag.TAG_COMPOUND);
        all.add(owed);
        npc.getBrainData().put(TAG, all);
    }

    /** The tree noted last is planted, or there is nothing to plant there any more. */
    public static void settle(NpcEntity npc) {
        ListTag all = LegacyNbt.list(npc.getBrainData(), TAG, Tag.TAG_COMPOUND);
        if (!all.isEmpty()) all.remove(all.size() - 1);
        if (all.isEmpty()) npc.getBrainData().remove(TAG);
    }

    /** Server, now and then: plants what he should have planted long ago. */
    public static void check(NpcEntity npc) {
        if (!LegacyNbt.contains(npc.getBrainData(), TAG, Tag.TAG_LIST)) return;
        ListTag all = LegacyNbt.list(npc.getBrainData(), TAG, Tag.TAG_COMPOUND);
        VillageManager village = npc.level() instanceof ServerLevel level ? npc.resolveVillageManager(level) : null;
        all.removeIf(owed -> plantLate(npc.level(), village, (CompoundTag) owed));
        if (all.isEmpty()) npc.getBrainData().remove(TAG);
    }

    /** One felled tree's saplings, if their time has come: true once there is nothing more to do for it. */
    private static boolean plantLate(Level level, @Nullable VillageManager village, CompoundTag owed) {
        long now = level.getGameTime(), after = owed.getLongOr("After", 0L);
        if (now < after && after - now <= LATE_AFTER) return false;
        ListTag spots = LegacyNbt.list(owed, "Spots", Tag.TAG_LONG_ARRAY);
        List<List<BlockPos>> places = spots.stream()
                .map(t -> java.util.Arrays.stream(((LongArrayTag) t).getAsLongArray()).mapToObj(BlockPos::of).toList()).toList();
        for (List<BlockPos> spot : places) for (BlockPos pos : spot) if (!level.isLoaded(pos)) return false;   // later
        Identifier id = Identifier.tryParse(owed.getStringOr("Sapling", ""));
        Block sapling = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (sapling != null) for (List<BlockPos> spot : places) {
            // "Keep clear" drawn on the village map since then: nothing grows back there.
            if (village == null || spot.stream().noneMatch(village::keepsClear)) plant(level, sapling.defaultBlockState(), spot);
        }
        return true;
    }

    /** One trunk's sapling(s), all or none: how many were planted. */
    public static int plant(Level level, BlockState sapling, Collection<BlockPos> spot) {
        if (spot.isEmpty() || !fits(level, sapling, spot)) return 0;
        for (BlockPos pos : spot) level.setBlock(pos, sapling, Block.UPDATE_ALL);
        return spot.size();
    }

    /** Every cell of the spot is loaded and empty enough, on soil this sapling lives on. */
    public static boolean fits(Level level, BlockState sapling, Collection<BlockPos> spot) {
        for (BlockPos pos : spot) {
            if (!level.isLoaded(pos) || !level.getBlockState(pos).canBeReplaced() || !sapling.canSurvive(level, pos)) return false;
        }
        return true;
    }
}
