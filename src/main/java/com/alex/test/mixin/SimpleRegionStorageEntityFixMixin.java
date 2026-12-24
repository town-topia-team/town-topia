package com.alex.test.mixin;

import com.alex.test.util.LegacyEntityFix;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Old entity chunks that hold our mobs are upgraded like any other (see {@link LegacyEntityFix}):
 * our ids are swapped for vanilla stand-ins around the fixer, then put back. Covers chunks loaded
 * in play and the "Optimize world" upgrade, which both go through {@code upgradeChunkTag}.
 */
// Priority 1100 and require = 0: a mid-method hook (mixin/CLAUDE.md); missing it only means vanilla's upgrade.
@Mixin(value = SimpleRegionStorage.class, priority = 1100)
public abstract class SimpleRegionStorageEntityFixMixin {

    // 1.21.11: upgradeChunkTag(tag, version, context) runs DataFixTypes.updateToCurrentVersion (26.3: update(.., from, to)).
    @WrapOperation(method = "upgradeChunkTag(Lnet/minecraft/nbt/CompoundTag;ILnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/datafix/DataFixTypes;updateToCurrentVersion(Lcom/mojang/datafixers/DataFixer;Lnet/minecraft/nbt/CompoundTag;I)Lnet/minecraft/nbt/CompoundTag;"),
            require = 0)
    private CompoundTag towntopia$upgradeAroundOurMobs(DataFixTypes type, DataFixer fixer, CompoundTag chunk,
                                                      int fromVersion, Operation<CompoundTag> original) {
        if (type != DataFixTypes.ENTITY_CHUNK || !LegacyEntityFix.disguise(chunk)) {
            return original.call(type, fixer, chunk, fromVersion);
        }
        CompoundTag upgraded = original.call(type, fixer, chunk, fromVersion);
        LegacyEntityFix.restore(upgraded);
        // A failed upgrade hands the input back; it must not keep the stand-in ids either.
        if (upgraded != chunk) LegacyEntityFix.restore(chunk);
        return upgraded;
    }
}
