package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.brain.WorkReason;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.UUID;

/** The order that keeps a village's Builder waiting, for his own screen and his diary (round 10 of the 12-28 plan). */
public record HeldUp(BuildProjects.Project order, WorkReason reason) {

    /**
     * The first order that can't go on, when there is none he builds or can begin; all of them paused: the first one.
     * Null: nothing keeps him.
     */
    @Nullable
    public static HeldUp of(MinecraftServer server, UUID villageId, String dimension) {
        HeldUp first = null;
        BuildProjects.Project paused = null;
        boolean open = false;
        for (BuildProjects.Project order : BuildProjects.get(server).forVillage(villageId)) {
            if (!order.dimension.equals(dimension)) continue;
            if (order.paused) {
                if (paused == null) paused = order;
                continue;
            }
            open = true;
            BuildStatus.Kind kind = order.status.kind();
            if (order.status.atWork() || kind == BuildStatus.Kind.AWAY || kind == BuildStatus.Kind.WAITING) return null;
            WorkReason reason = reason(order.status);
            if (first == null && reason != WorkReason.NONE) first = new HeldUp(order, reason);
        }
        if (first != null) return first;
        return paused == null || open ? null : new HeldUp(paused, WorkReason.BUILD_PAUSED);
    }

    /** What an order's status is to the Builder; NONE when it is nothing a player could help with. */
    public static WorkReason reason(BuildStatus status) {
        return switch (status.kind()) {
            case NEEDS, LATER -> !status.missing().isEmpty() ? WorkReason.BUILD_NEEDS_BLOCKS
                    : status.ask() != null ? WorkReason.BUILD_IN_THE_WAY : WorkReason.NONE;
            case NO_WAY -> WorkReason.WORK_UNREACHABLE;
            case FULL -> WorkReason.STORAGE_FULL;
            case PAUSED -> WorkReason.BUILD_PAUSED;
            default -> WorkReason.NONE;
        };
    }

    /** The one block to name, for {@link WorkReason#BUILD_NEEDS_BLOCKS}. */
    @Nullable
    public Item item() {
        return reason == WorkReason.BUILD_NEEDS_BLOCKS ? order.status.missing().get(0).item() : null;
    }
}
