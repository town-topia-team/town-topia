package com.alex.test.village.names;

import com.alex.test.village.VillageManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;

/**
 * A village was renamed, or given back its first name ({@code newName} empty), on the NeoForge event bus,
 * on the server thread. For other mods that keep something named after the village (a waystone, a map
 * marker) or their own parts of its name: a reset also comes when the village had no name of its own, so
 * those can go back too.
 */
public class VillageRenamedEvent extends Event {

    private final VillageManager village;
    private final String oldName;
    private final String newName;
    @Nullable private final ServerPlayer player;

    public VillageRenamedEvent(VillageManager village, String oldName, String newName, @Nullable ServerPlayer player) {
        this.village = village;
        this.oldName = oldName;
        this.newName = newName;
        this.player = player;
    }

    public VillageManager village() {
        return village;
    }

    /** The name before, "" when it had none of its own. */
    public String oldName() {
        return oldName;
    }

    /** The name now, "" when it goes back to its first name ("Village of Evergreen"). */
    public String newName() {
        return newName;
    }

    public boolean isReset() {
        return newName.isEmpty();
    }

    /** Who did it; null for the server console or a command block. */
    @Nullable
    public ServerPlayer player() {
        return player;
    }
}
