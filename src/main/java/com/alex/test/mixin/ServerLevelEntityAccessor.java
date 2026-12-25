package com.alex.test.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets {@code village.delete.VillageBackup} wait for a level's entity saves to reach the disk without blocking the
 * server thread ({@link PersistentEntitySectionManagerAccessor}, {@link EntityStorageAccessor}).
 */
@Mixin(ServerLevel.class)
public interface ServerLevelEntityAccessor {

    @Accessor("entityManager")
    PersistentEntitySectionManager<Entity> dv$entityManager();
}
