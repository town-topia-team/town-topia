package com.alex.test.mixin;

import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The region files of a level's entities: {@code synchronize} says when every save sent so far is on disk. */
@Mixin(EntityStorage.class)
public interface EntityStorageAccessor {

    @Accessor("simpleRegionStorage")
    SimpleRegionStorage dv$entityRegions();
}
