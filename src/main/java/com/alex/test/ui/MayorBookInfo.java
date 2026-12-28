package com.alex.test.ui;

import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * What the Mayor's window knows about this player and the Mayor's Book, sent with the window
 * (plan docs/features/mayor/2026-12-21-mayors-book.plan.md). Made by {@code MayorBook.infoFor}.
 *
 * @param byBook the window was opened by the book, not at the Mayor: nothing is sold and no room opens from it
 * @param taken  this player has had a Mayor's Book before, so the button that offers one does not glow
 * @param lastLook the world's day time when this player last looked at this village's Overview, before now; -1 never.
 *               What the Village Log noted since shows "New"
 * @param stepsDone the first steps the village has done ({@code FirstStep} bits); 0 for a window without a Guide tab
 * @param stepsNew the ones finished since this player last read the list
 * @param stepsOff the ones that cannot be done here as things are set now (raids off): left out of the list
 * @param stepsHidden this player put the first steps away
 * @param boardWaiting nobody of this village has taken its free Village Board yet
 */
public record MayorBookInfo(boolean byBook, boolean taken, long lastLook, int stepsDone, int stepsNew, int stepsOff,
                            boolean stepsHidden, boolean boardWaiting) {

    MayorBookInfo withSteps(int done, int fresh) {
        return new MayorBookInfo(byBook, taken, lastLook, done, fresh, stepsOff, stepsHidden, boardWaiting);
    }

    MayorBookInfo withHidden(boolean hidden) {
        return new MayorBookInfo(byBook, taken, lastLook, stepsDone, stepsNew, stepsOff, hidden, boardWaiting);
    }

    void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeBoolean(byBook);
        buffer.writeBoolean(taken);
        buffer.writeLong(lastLook);
        buffer.writeVarInt(stepsDone);
        buffer.writeVarInt(stepsNew);
        buffer.writeVarInt(stepsOff);
        buffer.writeBoolean(stepsHidden);
        buffer.writeBoolean(boardWaiting);
    }

    static MayorBookInfo read(RegistryFriendlyByteBuf buffer) {
        return new MayorBookInfo(buffer.readBoolean(), buffer.readBoolean(), buffer.readLong(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean());
    }
}
