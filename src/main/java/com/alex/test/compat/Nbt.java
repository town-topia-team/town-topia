package com.alex.test.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.Optional;

/** NBT reads 1.21 has and 1.20.1 lacks. */
public final class Nbt {

    private Nbt() {}

    /**
     * 1.21's {@code NbtUtils.readBlockPos(tag, key)}. 1.21 writes a position as an int array, 1.20.1's
     * {@code NbtUtils.writeBlockPos} as {X, Y, Z}; both are read.
     */
    public static Optional<BlockPos> readBlockPos(CompoundTag tag, String key) {
        if (tag.contains(key, Tag.TAG_INT_ARRAY)) {
            int[] xyz = tag.getIntArray(key);
            return xyz.length == 3 ? Optional.of(new BlockPos(xyz[0], xyz[1], xyz[2])) : Optional.empty();
        }
        if (tag.contains(key, Tag.TAG_COMPOUND)) return Optional.of(NbtUtils.readBlockPos(tag.getCompound(key)));
        return Optional.empty();
    }
}
