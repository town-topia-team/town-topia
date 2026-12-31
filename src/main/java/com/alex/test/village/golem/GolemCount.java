package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** How many golems of a kind a village has. Looks through the loaded golems, so not for every tick. */
public final class GolemCount {

    private GolemCount() {}

    /**
     * The living ones: those woken here, wherever they are now, and any other that is inside the border (from before
     * there were Sculptors, or brought along). A fallen one is a core, and one
     * taken away for good is gone: neither counts. The old one a Delver dug up comes on top.
     */
    public static int living(ServerLevel level, VillageManager village, GolemKind kind) {
        Set<UUID> golems = new HashSet<>();
        GolemBook book = GolemBook.get(level.getServer());
        for (GolemRecord record : book.records(village.getVillageId())) {
            if (record.kind() == kind && record.state() == GolemRecord.State.ALIVE && !record.isAway() && !record.isAncient()) golems.add(record.golem());
        }
        // Snow golems a player brought along are no work for a Sculptor: only the ones woken here count. Copper ones are all woken by somebody.
        if (kind != GolemKind.IRON) return golems.size();
        VillageManagerRegistry villages = VillageManagerRegistry.get(level.getServer());
        for (IronGolem golem : level.getEntities(EntityType.IRON_GOLEM, IronGolem::isAlive)) {
            if (golems.contains(golem.getUUID()) || book.record(village.getVillageId(), golem.getUUID()) != null || isAnothers(level, village, golem.getUUID())) continue;
            if (villages.findVillageAt(level, golem.blockPosition()) == village) golems.add(golem.getUUID());
        }
        return golems.size();
    }

    /** Whether another village that still stands has made this golem: it counts there. */
    public static boolean isAnothers(ServerLevel level, VillageManager village, UUID golem) {
        UUID maker = GolemBook.get(level.getServer()).villageOf(golem);
        return maker != null && !maker.equals(village.getVillageId()) && VillageManagerRegistry.get(level.getServer()).exists(maker);
    }
}
