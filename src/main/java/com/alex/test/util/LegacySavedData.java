package com.alex.test.util;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jspecify.annotations.Nullable;

/**
 * The mod's saved data on 1.21.11, written and read by the same {@code save(CompoundTag, Provider)} / {@code load}
 * methods as in 1.21.1.
 *
 * <p>1.21.5 replaced {@code SavedData.Factory} with a codec-based {@link SavedDataType}; the id is still the file name,
 * so each file stays at {@code <dimension>/data/<name>.dat}, where 1.21.1 kept it, and old worlds find it with no
 * move. (The 26.3 port also moves files to 26.1's new place; 1.21.11 needs none of that.)
 */
public final class LegacySavedData {
    private LegacySavedData() {
    }

    @FunctionalInterface
    public interface Loader<T> {
        T load(CompoundTag tag, HolderLookup.Provider registries);
    }

    @FunctionalInterface
    public interface Saver<T> {
        CompoundTag save(T data, CompoundTag tag, HolderLookup.Provider registries);
    }

    public static <T extends SavedData> SavedDataType<T> type(String dataName, Supplier<T> constructor, Loader<T> loader, Saver<T> saver) {
        return new SavedDataType<T>(dataName, level -> constructor.get(), level -> codec(level, loader, saver));
    }

    private static <T> Codec<T> codec(@Nullable ServerLevel level, Loader<T> loader, Saver<T> saver) {
        return CompoundTag.CODEC.xmap(
                tag -> loader.load(tag, registries(level)),
                data -> saver.save(data, new CompoundTag(), registries(level)));
    }

    private static HolderLookup.Provider registries(@Nullable ServerLevel level) {
        if (level != null) {
            return level.registryAccess();
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            throw new IllegalStateException("TownTopia saved data read with no server running");
        }
        return server.registryAccess();
    }

    /** 1.21.1 {@code level.getDataStorage().computeIfAbsent(factory, name)}. */
    public static <T extends SavedData> T get(ServerLevel level, SavedDataType<T> type) {
        return level.getDataStorage().computeIfAbsent(type);
    }

    /** 1.21.1 {@code level.getDataStorage().get(factory, name)}. */
    public static <T extends SavedData> @Nullable T getIfPresent(ServerLevel level, SavedDataType<T> type) {
        return level.getDataStorage().get(type);
    }
}
