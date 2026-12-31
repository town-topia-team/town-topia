package com.alex.test.village.villagers.archer;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.WatchtowerBuilding;
import com.alex.test.village.villagers.archer.TowerTips.Height;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Archer;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Doing;
import com.alex.test.village.villagers.archer.behavior.WatchtowerDuty;
import com.alex.test.village.villagers.archer.settings.ArcherSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What the Watchtower's window shows of the tower and who keeps watch on it (12-28): its height, bell and open edges as
 * the building itself measured them, who has the watch by {@link WatchtowerDuty}'s own list. Looking changes nothing.
 */
public final class WatchtowerReport {

    private WatchtowerReport() {}

    /**
     * {@code feetY}: where feet stand on the platform; {@code blocks}: its height above the ground, worth nothing while
     * {@code height} is UNKNOWN; {@code farther}: how many blocks farther one sees up there; {@code standing}: tiles of
     * the floor that can be walked to from the village; {@code open}: those with a side open to a drop.
     */
    public record Tower(boolean loaded, List<BlockPos> floor, int feetY, int blocks, Height height, int farther, int standing,
                        List<BlockPos> open, @Nullable BlockPos bell) {}

    /**
     * {@code archers}: all of the village; those on duty here have the token's place. {@code unseen}: villagers too far
     * away to know what they do. {@code watchOff}: every archer in sight has keeping watch switched off.
     */
    public record People(List<Archer> archers, int unseen, boolean watchOff) {}

    /** What keeps the tower from being used, the first thing to put right first. */
    public enum Problem { NO_FLOOR, BOXED_IN, TOO_LOW, NO_WAY, NO_ARCHER, WATCH_OFF }

    /** Looks the tower over. */
    public static Tower tower(VillageManager village, ServerLevel level, WatchtowerBuilding tower) {
        boolean loaded = village.getGraph() != null && !tower.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, tower);
        // As the archers do before they choose a tower: only when some ground was missing the last time.
        tower.remeasureIfIncomplete(level);
        Height height = TowerTips.height(tower.getHeightAboveGround(), tower.isHeightComplete(), WatchtowerBuilding.MIN_HEIGHT);
        return new Tower(loaded, RoomStations.floor(level, village.getGraph(), tower, loaded), tower.platformFeetY(), tower.getHeightAboveGround(), height,
                height == Height.FINE ? tower.spotBonus() : 0,
                BuildingAccess.connectedStallTiles(village.getGraph(), village.getBellPos(), tower.getNavMeshBlocks()).size(),
                tower.unrailedTiles(), tower.getBell());
    }

    public static People people(VillageManager village, ServerLevel level, WatchtowerBuilding tower) {
        UUID lookout = WatchtowerDuty.lookout(level, tower), reliever = WatchtowerDuty.reliever(level, tower);
        List<Archer> archers = new ArrayList<>();
        int unseen = 0, seen = 0, off = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            // One out on a trip is not here to keep watch.
            if (npc == null && !village.isOnTrip(model.npcId)) unseen++;
            if (model.brain().profession() != Profession.ARCHER) continue;
            boolean up = npc != null && tower.isOnPlatform(npc.blockPosition());
            Archer archer = ArcherRoster.look(village, level, model, up);
            if (npc != null) {
                seen++;
                if (!ArcherBowUtils.setting(npc, ArcherSettingsSchema.TOWER_WATCH) || archer.reason() == WorkReason.WORK_SWITCHED_OFF) off++;
                if (model.npcId.equals(lookout) || model.npcId.equals(reliever)) {
                    // From up here it also fights: that is said, and it is still the one on duty.
                    Doing doing = archer.doing() == Doing.FIGHTING ? Doing.FIGHTING : up ? Doing.WATCHING : Doing.CLIMBING;
                    archer = archer.at(doing, tower.getItemFramePos());
                }
            }
            archers.add(archer);
        }
        return new People(ArcherRoster.sorted(archers), unseen, seen > 0 && seen == off && seen == archers.size());
    }

    public static List<Problem> problems(ServerLevel level, WatchtowerBuilding building, Tower tower, People people) {
        List<Problem> problems = new ArrayList<>();
        if (!building.isValid()) {
            problems.add(Problem.NO_FLOOR);
        } else {
            if (tower.height() == Height.LOW) problems.add(building.isBoxedIn() ? Problem.BOXED_IN : Problem.TOO_LOW);
            if (tower.standing() == 0 || WatchtowerDuty.wasClimbedInVain(level, building)) problems.add(Problem.NO_WAY);
        }
        if (people.archers().isEmpty()) problems.add(Problem.NO_ARCHER);
        else if (people.watchOff()) problems.add(Problem.WATCH_OFF);
        return List.copyOf(problems);
    }

    /** What the blocks do not show is not said: an unloaded tower gets no tips. */
    public static List<TowerTips.Kind> tips(Tower tower) {
        return tower.loaded() ? TowerTips.of(tower.open().size(), tower.bell() != null) : List.of();
    }
}
