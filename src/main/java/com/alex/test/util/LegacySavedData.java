package com.alex.test.util;

import com.alex.test.LegacyModId;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The mod's saved data on 26.3, written and read by the same {@code save(CompoundTag, Provider)} / {@code load}
 * methods as in 1.21.1, and found again in worlds made before the port.
 *
 * <p>1.21.1 kept each file at {@code <dimension>/data/<name>.dat}. 26.1 moved worlds to
 * {@code dimensions/<ns>/<dim>/data/<ns>/<path>.dat} and its file fixer moves only vanilla's own files, so ours would
 * be left behind and every village forgotten. Before the first read of a type in a dimension, {@link #get} moves the
 * old file to the new place (once; the file's content is unchanged, 1.21.1 wrote the same {@code {DataVersion, data}}
 * shape). The id's namespace is {@link LegacyModId#SAVE_PREFIX} and its path the old name, so names written into
 * worlds keep {@code dynamicvillages} (see the package notes).
 */
public final class LegacySavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> CHECKED = ConcurrentHashMap.newKeySet();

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
        Identifier id = Identifier.fromNamespaceAndPath(LegacyModId.SAVE_PREFIX, dataName);
        return new SavedDataType<>(id, level -> constructor.get(), level -> codec(level, loader, saver));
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
        moveLegacyFile(level, type);
        return level.getDataStorage().computeIfAbsent(type);
    }

    /** 1.21.1 {@code level.getDataStorage().get(factory, name)}. */
    public static <T extends SavedData> @Nullable T getIfPresent(ServerLevel level, SavedDataType<T> type) {
        moveLegacyFile(level, type);
        return level.getDataStorage().get(type);
    }

    private static void moveLegacyFile(ServerLevel level, SavedDataType<?> type) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        if (!CHECKED.add(root + "|" + level.dimension().identifier() + "|" + type.id())) {
            return;
        }
        Path dataDir = DimensionType.getStorageFolder(level.dimension(), root).resolve("data");
        Path target = type.id().withSuffix(".dat").resolveAgainst(dataDir);
        if (Files.exists(target)) {
            return;
        }
        Path legacy = legacyDimensionFolder(level.dimension(), root).resolve("data").resolve(type.id().getPath() + ".dat");
        if (!Files.exists(legacy)) {
            return;
        }
        try {
            Files.createDirectories(target.getParent());
            Files.move(legacy, target);
            LOGGER.info("TownTopia: moved saved data {} from the 1.21.1 place {} to {}", type.id(), legacy, target);
        } catch (IOException e) {
            LOGGER.error("TownTopia: could not move saved data {} from {} to {}", type.id(), legacy, target, e);
        }
    }

    /** Where 1.21.1 kept a dimension's folder (its {@code DimensionType.getStorageFolder}). */
    private static Path legacyDimensionFolder(ResourceKey<Level> dimension, Path root) {
        if (dimension == Level.OVERWORLD) {
            return root;
        }
        if (dimension == Level.NETHER) {
            return root.resolve("DIM-1");
        }
        if (dimension == Level.END) {
            return root.resolve("DIM1");
        }
        Identifier id = dimension.identifier();
        return root.resolve("dimensions").resolve(id.getNamespace()).resolve(id.getPath());
    }
}
