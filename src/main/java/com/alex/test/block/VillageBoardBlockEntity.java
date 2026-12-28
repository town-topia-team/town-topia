package com.alex.test.block;

import com.alex.test.ModBlockEntities;
import com.alex.test.village.letters.VillageBoards;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * What hangs on a Village Board, for drawing it only: the village's own record (village/letters/LettersData) is the
 * truth, so nothing of this is lost with the block.
 */
public final class VillageBoardBlockEntity extends BlockEntity {
    /** By Newcomer name. */
    private List<String> letters = List.of();
    /** Profession names of the job tokens pinned below. */
    private List<String> pins = List.of();

    public VillageBoardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.VILLAGE_BOARD.get(), pos, state);
    }

    public List<String> letters() { return letters; }

    public List<String> pins() { return pins; }

    /** Server: only tells the players near when something is different. */
    public void show(List<String> nowLetters, List<String> nowPins) {
        if (letters.equals(nowLetters) && pins.equals(nowPins)) return;
        letters = List.copyOf(nowLetters);
        pins = List.copyOf(nowPins);
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) VillageBoards.loaded(server, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Letters", String.join(",", letters));
        tag.putString("Pins", String.join(",", pins));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        letters = split(tag.getString("Letters"));
        pins = split(tag.getString("Pins"));
    }

    private static List<String> split(String names) {
        return names.isEmpty() ? List.of() : List.of(names.split(","));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
