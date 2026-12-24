package com.alex.test.entity.mayor;

import com.alex.test.util.LegacyNbt;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/** Persistent identity link between a Mayor, its village manager, and its Town Hall. */
public record MayorTownHallLink(UUID villageId, UUID townHallId) {

    private static final String TAG_VILLAGE = "MayorVillageId";
    private static final String TAG_TOWN_HALL = "MayorTownHallId";

    public void save(CompoundTag tag) {
        LegacyNbt.putUUID(tag, TAG_VILLAGE, villageId);
        LegacyNbt.putUUID(tag, TAG_TOWN_HALL, townHallId);
    }

    @Nullable
    public static MayorTownHallLink load(CompoundTag tag) {
        if (!LegacyNbt.hasUUID(tag, TAG_VILLAGE) || !LegacyNbt.hasUUID(tag, TAG_TOWN_HALL)) return null;
        return new MayorTownHallLink(LegacyNbt.getUUID(tag, TAG_VILLAGE), LegacyNbt.getUUID(tag, TAG_TOWN_HALL));
    }
}
