package com.alex.test.ui;

import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * What the Mayor's window knows about this player and the Mayor's Book, sent with the window
 * (plan docs/features/mayor/2026-12-21-mayors-book.plan.md). Made by {@code MayorBook.infoFor}.
 *
 * @param byBook the window was opened by the book, not at the Mayor: nothing is sold and no room opens from it
 * @param byHall the window was opened by the button in the Town Hall, away from the Mayor: limited the same way as by book,
 *               but it is no book (no cover, no Guide tab)
 * @param taken  this player has had a Mayor's Book before, so the button that offers one does not glow
 * @param lastLook the world's day time when this player last looked at this village's Overview, before now; -1 never.
 *               What the Village Log noted since shows "New"
 * @param stepsDone the first steps the village has done ({@code FirstStep} bits); 0 for a window without a Guide tab
 * @param stepsNew the ones finished since this player last read the list
 * @param stepsOff the ones that cannot be done here as things are set now (raids off): left out of the list
 * @param stepsHidden this player put the first steps away
 * @param boardWaiting nobody of this village has taken its free Village Board yet
 * @param boardStands a Village Board stands in the village
 * @param allSeen everybody who lives here was loaded once, so no job somebody already does is missing from the shop
 */
public record MayorBookInfo(boolean byBook, boolean byHall, boolean taken, long lastLook, int stepsDone, int stepsNew, int stepsOff,
                            boolean stepsHidden, boolean boardWaiting, boolean boardStands, boolean allSeen) {

    /** For a window without a village behind it. */
    public static MayorBookInfo none(boolean byBook, boolean byHall) {
        return new MayorBookInfo(byBook, byHall, true, -1L, 0, 0, 0, false, false, false, true);
    }

    /** Not standing at the Mayor: nothing is sold and no other window opens from this one. */
    public boolean remote() { return byBook || byHall; }

    MayorBookInfo withSteps(int done, int fresh) {
        return new MayorBookInfo(byBook, byHall, taken, lastLook, done, fresh, stepsOff, stepsHidden, boardWaiting, boardStands, allSeen);
    }

    MayorBookInfo withHidden(boolean hidden) {
        return new MayorBookInfo(byBook, byHall, taken, lastLook, stepsDone, stepsNew, stepsOff, hidden, boardWaiting, boardStands, allSeen);
    }

    void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeBoolean(byBook);
        buffer.writeBoolean(byHall);
        buffer.writeBoolean(taken);
        buffer.writeLong(lastLook);
        buffer.writeVarInt(stepsDone);
        buffer.writeVarInt(stepsNew);
        buffer.writeVarInt(stepsOff);
        buffer.writeBoolean(stepsHidden);
        buffer.writeBoolean(boardWaiting);
        buffer.writeBoolean(boardStands);
        buffer.writeBoolean(allSeen);
    }

    static MayorBookInfo read(RegistryFriendlyByteBuf buffer) {
        return new MayorBookInfo(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readLong(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readBoolean(), buffer.readBoolean());
    }
}
