package com.alex.test.village;

import com.alex.test.util.LegacyNbt;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Persistent identity link from an NPC entity to its owning village.
 *
 * <p>The village UUID is authoritative. The dimension and Town Hall/anchor
 * position are deliberately duplicated as repair data for migrated worlds or
 * a registry that has not finished loading when the entity joins the level.
 */
public record VillagerVillageLink(
        UUID villageId,
        ResourceKey<Level> dimension,
        BlockPos townHallPos) {

    private static final String TAG_VILLAGE = "VillageId";
    private static final String TAG_DIMENSION = "VillageDimension";
    private static final String TAG_TOWN_HALL_X = "VillageTownHallX";
    private static final String TAG_TOWN_HALL_Y = "VillageTownHallY";
    private static final String TAG_TOWN_HALL_Z = "VillageTownHallZ";

    public void save(CompoundTag tag) {
        LegacyNbt.putUUID(tag, TAG_VILLAGE, villageId);
        tag.putString(TAG_DIMENSION, dimension.identifier().toString());
        tag.putInt(TAG_TOWN_HALL_X, townHallPos.getX());
        tag.putInt(TAG_TOWN_HALL_Y, townHallPos.getY());
        tag.putInt(TAG_TOWN_HALL_Z, townHallPos.getZ());
    }

    @Nullable
    public static VillagerVillageLink load(CompoundTag tag) {
        if (!LegacyNbt.hasUUID(tag, TAG_VILLAGE) || !tag.contains(TAG_DIMENSION)) return null;
        Identifier dimensionId = Identifier.tryParse(tag.getStringOr(TAG_DIMENSION, ""));
        if (dimensionId == null) return null;

        BlockPos townHallPos = new BlockPos(
                tag.getIntOr(TAG_TOWN_HALL_X, 0),
                tag.getIntOr(TAG_TOWN_HALL_Y, 0),
                tag.getIntOr(TAG_TOWN_HALL_Z, 0));
        return new VillagerVillageLink(
                LegacyNbt.getUUID(tag, TAG_VILLAGE),
                ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimensionId),
                townHallPos);
    }
}
