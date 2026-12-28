package com.alex.test.ui;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/** The menu behind the window of a room villagers work in, as the window needs it whatever the room is. */
public interface WorkRoomMenu {
    /** The item frame with the room's token. */
    UUID frameId();

    BlockPos doorPos();

    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    int version();

    /** The Mayor to go back to, or -1 when the room's token opened this window. */
    int mayorId();
}
