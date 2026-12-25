package com.alex.test.mixin;

import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The region files of section data such as a level's points of interest (its {@code PoiManager}). */
@Mixin(SectionStorage.class)
public interface SectionStorageAccessor {

    @Accessor("simpleRegionStorage")
    SimpleRegionStorage dv$sectionRegions();
}
