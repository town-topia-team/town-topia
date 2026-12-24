package com.alex.test;

import com.alex.test.block.DiscardBinBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Block entities of the mod's own blocks (the first one: the Discard Bin, storage plan 12-21 round 7). */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DynamicVillages.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DiscardBinBlockEntity>> DISCARD_BIN =
            BLOCK_ENTITIES.register("discard_bin",
                    () -> new BlockEntityType<>(DiscardBinBlockEntity::new, ModBlocks.DISCARD_BIN.get()));

    private ModBlockEntities() {}

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }
}
