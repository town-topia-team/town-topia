package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.util.LegacyNbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Vanilla structure files ({@code .nbt} from a structure block, and Create's
 * schematics, which are the same format): {@code size}, a {@code palette} (or
 * {@code palettes}, of which the first is used), and a {@code blocks} list of
 * {@code {pos, state, nbt}}.
 *
 * <p>Cells the file does not list stay {@link Blueprint#VOID}: a structure
 * block leaves out structure void, so "missing" means "leave the world block".
 * Air that is listed is real and clears the block.
 */
final class VanillaStructureFormat {
    private VanillaStructureFormat() {
    }

    /** What vanilla's StructureTemplateManager assumes for a file with no version: very old. */
    private static final int NO_VERSION = 500;

    static BlueprintReader.Raw read(CompoundTag root) throws BlueprintException {
        int dataVersion = NbtUtils.getDataVersion(root, NO_VERSION);
        BlueprintFixer.checkSupported(dataVersion);

        ListTag size = LegacyNbt.list(root, "size", Tag.TAG_INT);
        if (size.size() != 3) {
            throw BlueprintReader.damaged();
        }
        int sx = size.getIntOr(0, 0), sy = size.getIntOr(1, 0), sz = size.getIntOr(2, 0);
        BlueprintLimits.checkSize(sx, sy, sz);

        ListTag paletteTag;
        if (LegacyNbt.contains(root, "palettes", Tag.TAG_LIST)) {
            // Several palettes = random variants (shipwrecks); the first is as good as any.
            ListTag palettes = LegacyNbt.list(root, "palettes", Tag.TAG_LIST);
            paletteTag = palettes.isEmpty() ? new ListTag() : palettes.getListOrEmpty(0);
        } else {
            paletteTag = LegacyNbt.list(root, "palette", Tag.TAG_COMPOUND);
        }
        BlueprintLimits.checkPalette(paletteTag.size());
        List<CompoundTag> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(paletteTag.getCompoundOrEmpty(i).copy());
        }

        BlueprintReader.Raw raw = new BlueprintReader.Raw(Blueprint.SourceFormat.STRUCTURE, sx, sy, sz, palette, dataVersion);
        ListTag blocks = LegacyNbt.list(root, "blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompoundOrEmpty(i);
            ListTag pos = LegacyNbt.list(block, "pos", Tag.TAG_INT);
            int state = block.getIntOr("state", 0);
            if (pos.size() != 3 || state < 0 || state >= palette.size()) {
                continue; // One broken entry is skipped; the rest of the building still counts.
            }
            int x = pos.getIntOr(0, 0), y = pos.getIntOr(1, 0), z = pos.getIntOr(2, 0);
            if (!raw.contains(x, y, z)) {
                continue;
            }
            int cell = raw.index(x, y, z);
            raw.cells[cell] = state;
            if (LegacyNbt.contains(block, "nbt", Tag.TAG_COMPOUND)) {
                CompoundTag nbt = block.getCompoundOrEmpty("nbt").copy();
                nbt.remove("x");
                nbt.remove("y");
                nbt.remove("z");
                raw.blockEntities.put(cell, nbt);
            } else {
                raw.blockEntities.remove(cell);
            }
        }
        return raw;
    }
}
