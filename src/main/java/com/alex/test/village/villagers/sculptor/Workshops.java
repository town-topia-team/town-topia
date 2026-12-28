package com.alex.test.village.villagers.sculptor;

import com.alex.test.village.NavGraph;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.VillageSnowGolem;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Finding the workshop a Sculptor works in today: one Sculptor per workshop, held through its stonecutter. */
public final class Workshops {

    private Workshops() {}

    /** A workshop, its stonecutter and the tile to stand on beside it. */
    public record Bench(GolemWorkshopBuilding workshop, BlockPos stonecutter, BlockPos stand) {}

    /** What stands in the way of a bench. */
    public enum Trouble { NONE, NO_WORKSHOP, ALL_TAKEN, NO_WAY }

    /** The answer of a look round: a bench, or why there is none. */
    public record Search(@Nullable Bench bench, Trouble trouble) {}

    /** The nearest workshop no other Sculptor holds. {@code skip}: a stonecutter he could not get to a moment ago. */
    public static Search search(Activity.Context ctx, @Nullable BlockPos skip) {
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos feet = ctx.npc().blockPosition();
        boolean any = false, blocked = false;
        List<Bench> benches = new ArrayList<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof GolemWorkshopBuilding workshop) || !workshop.isValid()) continue;
            BlockPos cutter = workshop.stonecutter();
            if (cutter == null) continue;
            any = true;
            if (ctx.mgr().getClaims().isClaimedByOther(cutter, ctx.model().npcId)) continue;
            BlockPos stand = cutter.equals(skip) ? null : workshop.standAtStonecutter(graph, feet);
            if (stand == null) {
                blocked = true;
                continue;
            }
            benches.add(new Bench(workshop, cutter, stand));
        }
        // With more than one to choose from: where a hurt golem sits waiting.
        if (benches.size() > 1 && SculptorSettingsSchema.of(ctx.npc()).getBool(SculptorSettingsSchema.MEND_GOLEMS)) {
            Set<UUID> waiting = new HashSet<>();
            for (IronGolem golem : ctx.level().getEntities(EntityType.IRON_GOLEM, g -> g.isAlive() && g.getHealth() < g.getMaxHealth())) {
                VillageGolem own = VillageGolem.isIronGolem(golem) ? VillageGolem.of(golem) : null;
                if (own != null && own.mendPlace() != null && own.move() == GolemMove.SIT) waiting.add(own.mendPlace().workshop());
            }
            for (SnowGolem golem : ctx.level().getEntities(EntityType.SNOW_GOLEM, g -> g.isAlive() && g.getHealth() < g.getMaxHealth()))
                if (VillageSnowGolem.of(golem).isAtItsPlace()) waiting.add(VillageSnowGolem.of(golem).mendPlace().workshop());
            for (CopperGolemEntity golem : ctx.level().getEntities(DynamicVillages.COPPER_GOLEM.get(), g -> g.isAlive() && g.isAtItsPlace())) waiting.add(golem.mendPlace().workshop());
            if (benches.stream().anyMatch(b -> waiting.contains(b.workshop().getItemFrameId()))) benches.removeIf(b -> !waiting.contains(b.workshop().getItemFrameId()));
        }
        Bench best = benches.stream().min(Comparator.comparingDouble(b -> b.stonecutter().distSqr(feet))).orElse(null);
        if (best != null) return new Search(best, Trouble.NONE);
        return new Search(null, !any ? Trouble.NO_WORKSHOP : blocked ? Trouble.NO_WAY : Trouble.ALL_TAKEN);
    }
}
