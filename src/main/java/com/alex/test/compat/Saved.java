package com.alex.test.compat;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * 1.21's {@code SavedData.Factory} on 1.20.1, where saved data is looked up with a loader and a constructor and
 * saves without a registry lookup. The loaders keep their 1.21 shape and get the server's registries from here.
 */
public final class Saved {

    private Saved() {}

    /** What 1.21 passed to {@code computeIfAbsent}: a fresh instance, a loader, and an unused data-fixer type. */
    public record Factory<T extends SavedData>(Supplier<T> constructor,
            BiFunction<CompoundTag, HolderLookup.Provider, T> deserializer, @Nullable Object type) {}

    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, Factory<T> factory, String name) {
        return storage.computeIfAbsent(tag -> factory.deserializer().apply(tag, registries()), factory.constructor(), name);
    }

    @Nullable
    public static <T extends SavedData> T get(DimensionDataStorage storage, Factory<T> factory, String name) {
        return storage.get(tag -> factory.deserializer().apply(tag, registries()), name);
    }

    /** The running server's registries; the built-in ones when no server runs (never in practice for saves). */
    public static HolderLookup.Provider registries() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) return server.registryAccess();
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
