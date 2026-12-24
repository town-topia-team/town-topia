package com.alex.test.block;

import com.alex.test.ModBlockEntities;
import com.alex.test.util.LegacyNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.List;

/**
 * The Discard Bin's 27 slots: a copy of vanilla's {@code BarrelBlockEntity} with its own type, since
 * vanilla's barrel type only accepts the barrel block. Same save format as a barrel ("Items").
 */
public final class DiscardBinBlockEntity extends RandomizableContainerBlockEntity {
    public static final int SIZE = 27;
    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    private final ContainerOpenersCounter openersCounter = new ContainerOpenersCounter() {
        @Override
        protected void onOpen(Level level, BlockPos pos, BlockState state) {
            playSound(state, SoundEvents.BARREL_OPEN);
            updateBlockState(state, true);
        }

        @Override
        protected void onClose(Level level, BlockPos pos, BlockState state) {
            playSound(state, SoundEvents.BARREL_CLOSE);
            updateBlockState(state, false);
        }

        @Override
        protected void openerCountChanged(Level level, BlockPos pos, BlockState state, int before, int after) {
        }

        @Override
        public boolean isOwnContainer(Player player) {
            return player.containerMenu instanceof ChestMenu menu && menu.getContainer() == DiscardBinBlockEntity.this;
        }
    };

    public DiscardBinBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DISCARD_BIN.get(), pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!trySaveLootTable(output)) ContainerHelper.saveAllItems(output, items);
        // So the next load knows for certain these stacks are in this version's shape (see loadItems).
        output.putInt(LegacyNbt.SAVED_WITH, LegacyNbt.dataVersion());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        if (!tryLoadLootTable(input)) loadItems(input);
    }

    /**
     * 1.21.1 {@code ContainerHelper.loadAllItems}, one saved stack at a time. Minecraft upgrades old saves only inside
     * its own block entities, so a bin filled on 1.21.1 still holds its stacks in that version's shape; 1.21.11's own
     * loader would drop the ones whose shape changed since (enchanted things, food...). Only a bin with no version of
     * its own is read as that old save: one this version saved says so, and what a player put in it is read as it is.
     */
    // Seen on 12-24: a bin given 1.21.1's shape (no version, an enchanted sword, old names) came up with every stack,
    // the enchantment and the real names; and 1.21.11's upgrade of a real 1.21.1 chunk left a bin in it as it was saved
    // while upgrading the chests beside it.
    private void loadItems(ValueInput input) {
        List<CompoundTag> saved = input.read(ContainerHelper.TAG_ITEMS, CompoundTag.CODEC.listOf()).orElse(List.of());
        int savedWith = input.getIntOr(LegacyNbt.SAVED_WITH, 0);
        for (CompoundTag one : saved) {
            int slot = one.getByteOr("Slot", (byte) 0) & 255;
            if (slot < items.size()) items.set(slot, LegacyNbt.parseItem(input.lookup(), one, savedWith).orElse(ItemStack.EMPTY));
        }
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable("block.towntopia.discard_bin");
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return ChestMenu.threeRows(id, player, this);
    }

    @Override
    public void startOpen(ContainerUser user) {
        if (!remove && !user.getLivingEntity().isSpectator()) {
            openersCounter.incrementOpeners(user.getLivingEntity(), getLevel(), getBlockPos(), getBlockState(),
                    user.getContainerInteractionRange());
        }
    }

    @Override
    public void stopOpen(ContainerUser user) {
        if (!remove && !user.getLivingEntity().isSpectator()) {
            openersCounter.decrementOpeners(user.getLivingEntity(), getLevel(), getBlockPos(), getBlockState());
        }
    }

    @Override
    public List<ContainerUser> getEntitiesWithContainerOpen() {
        return openersCounter.getEntitiesWithContainerOpen(getLevel(), getBlockPos());
    }

    void recheckOpen() {
        if (!remove) openersCounter.recheckOpeners(getLevel(), getBlockPos(), getBlockState());
    }

    private void updateBlockState(BlockState state, boolean open) {
        if (level != null && state.hasProperty(DiscardBinBlock.OPEN)) {
            level.setBlock(getBlockPos(), state.setValue(DiscardBinBlock.OPEN, open), 3);
        }
    }

    private void playSound(BlockState state, SoundEvent sound) {
        if (level == null || !state.hasProperty(DiscardBinBlock.FACING)) return;
        Vec3i facing = state.getValue(DiscardBinBlock.FACING).getUnitVec3i();
        double x = worldPosition.getX() + 0.5 + facing.getX() / 2.0;
        double y = worldPosition.getY() + 0.5 + facing.getY() / 2.0;
        double z = worldPosition.getZ() + 0.5 + facing.getZ() / 2.0;
        level.playSound(null, x, y, z, sound, SoundSource.BLOCKS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
    }
}
