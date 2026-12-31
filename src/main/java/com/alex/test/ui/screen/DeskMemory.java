package com.alex.test.ui.screen;

import com.alex.test.client.BlueprintFiles;
import com.alex.test.client.BlueprintThemes;
import com.alex.test.village.villagers.builder.blueprint.BlockSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * How the player left each Builder's desk, so it opens the same way again: the tab, the picked building with its turn
 * and spot, the map's view. Only in this game's memory, and gone on leaving the world ({@link BuilderPlanClient}).
 * The desk writes it when it closes; what a Builder's plan brings back wins over it.
 */
final class DeskMemory {
    /**
     * Turn, flip and spot of the picked building. {@code origin}: its lowest corner, null when no spot is picked;
     * {@code middle}: the column it stands around, which another building picked after it takes over;
     * {@code lift}: how far the player moved it up from the ground.
     */
    record Kept(@Nullable BlockPos origin, @Nullable BlockPos middle, Rotation rotation, Mirror mirror, int lift) {
        /** For another building: the same place, straight and on the ground. */
        Kept next() {
            return new Kept(null, middle, Rotation.NONE, Mirror.NONE, 0);
        }

        /** That place is built on now: only the turn stays. */
        Kept taken() {
            return new Kept(null, null, rotation, mirror, 0);
        }

        boolean somewhere() {
            return origin != null || middle != null;
        }
    }

    /** The Build tab. {@code entry}: the picked file; {@code cleared}: the files with "Clear the box". */
    record Build(boolean copiedList, @Nullable BlueprintFiles.Entry entry, @Nullable Kept kept,
                 @Nullable VillageModelView.Camera camera, boolean map, boolean blocks, boolean folded, Set<Path> cleared) {}

    /** The Themes tab: the open pack, the picked building, the list of blocks instead of the picture. */
    record Themes(@Nullable String pack, @Nullable BlueprintThemes.Building building, boolean blocks) {}

    /**
     * "Use another" in the list of blocks: the wood and colors picked for each file. The Build and Themes tabs share it, so
     * a file read again (or on the other tab) is built of the same.
     */
    static final class Swaps {
        private final Map<Path, BlockSwap> picked = new HashMap<>();

        /** What was picked for this file, null when nothing was. */
        @Nullable
        BlockSwap of(Path file) {
            return picked.get(file);
        }

        void pick(Path file, @Nullable BlockSwap swap) {
            if (swap == null || swap.plain()) picked.remove(file);
            else picked.put(file, swap);
        }

        /** This file was read before something else was picked for it; {@code read}: what it was read in, null when it can't be read. */
        boolean outdated(Path file, @Nullable BlockSwap read) {
            return read != null && !read.keeping(picked.get(file)).equals(read);
        }

        /** The file has another name now. */
        void renamed(Path from, Path to) {
            BlockSwap swap = picked.remove(from);
            if (swap != null) picked.put(to, swap);
        }
    }

    /** {@code tab}: the desk's own number of it; {@code order}: the order picked on the Projects tab. */
    record Desk(int tab, Build build, Themes themes, @Nullable UUID order, Swaps swaps) {}

    private static final Map<UUID, Desk> DESKS = new HashMap<>();

    private DeskMemory() {}

    @Nullable
    static Desk of(UUID builder) {
        return DESKS.get(builder);
    }

    static void keep(UUID builder, Desk desk) {
        DESKS.put(builder, desk);
    }

    /** An order was made there after the desk closed: a building waiting on that very spot does not stand there next time. */
    static void spotTaken(UUID builder, BlockPos origin) {
        DESKS.computeIfPresent(builder, (id, desk) -> {
            Build b = desk.build();
            if (b.kept() == null || !origin.equals(b.kept().origin())) return desk;
            return new Desk(desk.tab(), new Build(b.copiedList(), b.entry(), b.kept().taken(), b.camera(), b.map(),
                    b.blocks(), b.folded(), b.cleared()), desk.themes(), desk.order(), desk.swaps());
        });
    }

    static void clear() {
        DESKS.clear();
    }

    /** The file is still there (a building shipped with the mod or a resource pack has none). */
    static boolean there(BlueprintFiles.Entry entry) {
        return entry.resource() != null || Files.isRegularFile(entry.path());
    }
}
