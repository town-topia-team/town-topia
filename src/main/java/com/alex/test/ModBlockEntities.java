package com.alex.test;

import com.alex.test.block.DiscardBinBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/** Block entities of the mod's own blocks (the first one: the Discard Bin, storage plan 12-21 round 7). */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DynamicVillages.MODID);

    @SuppressWarnings("DataFlowIssue") // vanilla builds every block entity type with a null data fixer
    public static final RegistryObject<BlockEntityType<DiscardBinBlockEntity>> DISCARD_BIN =
            BLOCK_ENTITIES.register("discard_bin", () -> BlockEntityType.Builder
                    .of(DiscardBinBlockEntity::new, ModBlocks.DISCARD_BIN.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }
}
