package com.alex.test.village.golem.copper.errand;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** One thing to fetch and where it goes: to somebody, into the main storage, or (left over) back. On the board {@link GolemErrands} while it lasts. */
final class Errand {

    enum Kind { TOOL, SUPPLY, MEAL, COLLECT, HAUL, BACK }

    final Kind kind;
    /** Out of this chest; null once it carries it, and for {@link Kind#BACK} and {@link Kind#COLLECT} (that comes from {@link #who}). */
    @Nullable final StorageBuilding from;
    @Nullable final BlockPos chest;
    final ItemStack what;
    @Nullable final NpcEntity who;
    @Nullable final ProfessionToolRequirement need;
    final long since;
    /** For {@link Kind#HAUL} and {@link Kind#COLLECT}: the room it is meant for; looked up anew on the way. */
    @Nullable StorageBuilding to;
    /** Their tool broke: they stand and wait. */
    boolean urgent;
    /** It has the thing out of the chest: from then on it is no longer among what is there. */
    boolean took;
    /** The player who put the tool or the food into the chest, or null. */
    @Nullable String giver;
    /** Ticks it was at it, whatever it was called away for in between. */
    int worked;
    /** No longer wanted; what it carries goes back. */
    boolean off;

    Errand(Kind kind, @Nullable StorageBuilding from, @Nullable BlockPos chest, ItemStack what, @Nullable NpcEntity who, @Nullable ProfessionToolRequirement need, long since) {
        this.kind = kind;
        this.from = from;
        this.chest = chest;
        this.what = what;
        this.who = who;
        this.need = need;
        this.since = since;
    }

    private boolean released;

    /** Once: later on the promise under this name may be their own. */
    void letGo() {
        if (released) return;
        released = true;
        if (kind == Kind.TOOL && from != null && who != null) from.releaseToolReservations(who.getNpcId());
    }
}
