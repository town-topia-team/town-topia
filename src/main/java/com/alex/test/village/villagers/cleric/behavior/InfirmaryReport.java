package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.SickBedActivity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.cleric.rescue.SickBedRules;
import com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the Infirmary's window shows, counted by the cleric's own rules: change a rule there, not here.
 * Only bodies the game has loaded are known; nothing here loads a chunk.
 */
public final class InfirmaryReport {

    /** What a hurt villager is doing about it. The order is the window's: worst first. */
    public enum Care { ON_THE_GROUND, IN_BED, ASLEEP_IN_BED, ON_THE_WAY, NO_FREE_BED, UP }

    /** The room: its floor, the beds patients may lie in and the ones too many, by their heads, the stands and the chests. */
    public record Room(boolean loaded, List<BlockPos> floor, List<BlockPos> beds, List<BlockPos> spareBeds,
                       List<BlockPos> stands, List<BlockPos> shelves) {}

    /**
     * Somebody hurt, in bed, or saved today.
     *
     * @param bed        the bed he has or walks to, or null
     * @param savedToday the cleric got him up from the ground today: he stays in bed until morning
     * @param visited    the cleric is beside him now
     * @param secondsLeft about how long he still lies there without the cleric's help; -1: until morning, or not in bed
     */
    public record Patient(int entityId, String name, Profession job, int health, int maxHealth, Care care,
                          @Nullable BlockPos bed, boolean savedToday, boolean visited, int secondsLeft) {}

    /** What a cleric is at. */
    public enum Doing { HEALING, VISITING, BREWING, SHELVING, PRAYING, ON_CALL, WORKING, ASLEEP, BREAK }

    /**
     * A cleric and its satchel.
     *
     * @param doing   what it is at; {@code reason}: why it is not at work
     * @param percent how far the brew under way is, or -1 for none
     * @param strong  the brew under way (or the next) makes healing potions, not herb bottles
     * @param batches how many more healing brews it carries the goods for
     * @param stand   the stand it works at now, or null
     * @param order   the brew under way is for a player's order or for the next fight: which potion; null for its healing bottles
     * @param fight   that brew is for the fight ({@link FightPotions}), not an order
     * @param strength bottles for the guards before a raid; {@code weakness}: to throw at a monster
     */
    public record Healer(int entityId, String name, int level, Doing doing, WorkReason reason, int herbs, int potions, int most, int potionsWanted,
                         int batches, int percent, boolean strong, @Nullable BlockPos stand, @Nullable PotionKind order,
                         boolean fight, int strength, int weakness) {}

    /** What the clerics may take from the storages: nether wart, and what goes in beside it for each kind of potion. The Stock tab's share is left out. */
    public record Goods(int wart, List<Integer> beside) {
        public int of(PotionKind kind) { return beside.get(kind.ordinal()); }
    }

    /** Where an order stands, or why nobody is at it. */
    public enum OrderState { READY, SHELVING, BREWING, FETCHING, NO_CLERIC, SWITCHED_OFF, LEVEL, SHELF_FULL, NO_WART, NO_THING, OWN_FIRST, LATER, NEXT }

    /**
     * A player's order of potions.
     *
     * @param made    bottles put on the shelf so far (Once)
     * @param stored  bottles lying there now
     * @param percent how far its brew is, or -1
     */
    public record Ordered(UUID id, PotionKind kind, int count, boolean once, int made, int stored, String by,
                          OrderState state, int percent) {}

    private InfirmaryReport() {}

    public static Goods goods(VillageManager village, ServerLevel level) {
        List<Integer> beside = new ArrayList<>();
        for (PotionKind kind : PotionKind.values()) beside.add(GetBrewingGoodsActivity.spare(village, level, PotionOrders.ingredient(kind)));
        return new Goods(GetBrewingGoodsActivity.spare(village, level, Items.NETHER_WART), List.copyOf(beside));
    }

    /** The village's orders, oldest first: judged as {@link OrderWork#next} picks them. */
    public static List<Ordered> orders(VillageManager village, ServerLevel level, Goods goods) {
        List<PotionOrders.Order> orders = PotionOrders.get(level.getServer()).orders(village.getVillageId());
        if (orders.isEmpty()) return List.of();
        List<NpcEntity> clerics = new ArrayList<>();
        Map<NpcEntity, Integer> levels = new java.util.HashMap<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved() || npc.getProfession() != Profession.CLERIC || model.brain() == null) continue;
            clerics.add(npc);
            levels.put(npc, model.brain().clericSkillLevel());
        }
        boolean room = OrderShelf.anyRoom(village, level);
        List<Ordered> list = new ArrayList<>();
        for (PotionOrders.Order order : orders) {
            // Two clerics at one order: the one that is furthest.
            NpcEntity at = null;
            for (NpcEntity cleric : clerics) {
                OrderWork.Job job = OrderWork.of(cleric);
                if (job == null || !job.order().equals(order.id) || OrderWork.isLeftLying(cleric, job, level.getGameTime())) continue;
                if (at == null || job.stage().compareTo(OrderWork.of(at).stage()) > 0) at = cleric;
            }
            list.add(new Ordered(order.id, order.kind, order.count(), order.once(), order.made(), order.stored(), order.orderedByName(),
                    at != null ? stateAt(at, levels.get(at), room) : waiting(order, clerics, levels, room, goods),
                    at != null && Brewing.isOrder(at) ? Brewing.percent(at) : -1));
        }
        return List.copyOf(list);
    }

    static boolean mayBrew(NpcEntity cleric) {
        ProfessionSettings settings = ClericCare.settings(cleric);
        return settings.getBool(ClericSettingsSchema.WORK_ENABLED) && settings.getBool(ClericSettingsSchema.BREWING);
    }

    private static OrderState stateAt(NpcEntity cleric, int level, boolean room) {
        // Told to stop, it still finishes the brew it stands at, and puts away what is finished.
        if (!mayBrew(cleric) && !Brewing.isOrder(cleric) && !(OrderWork.isAt(cleric, OrderWork.Stage.BOTTLES) && ClericCare.settings(cleric).getBool(ClericSettingsSchema.WORK_ENABLED))) return OrderState.SWITCHED_OFF;
        return switch (OrderWork.of(cleric).stage()) {
            case BOTTLES -> room ? OrderState.SHELVING : OrderState.SHELF_FULL;
            case BREWING -> OrderState.BREWING;
            case GOODS -> OrderWork.isBusyWithOwn(cleric, level) ? OrderState.OWN_FIRST : OrderState.FETCHING;
            case FETCHING -> OrderState.FETCHING;
        };
    }

    private static OrderState waiting(PotionOrders.Order order, List<NpcEntity> clerics, Map<NpcEntity, Integer> levels, boolean room, Goods goods) {
        if (order.brews(0) <= 0) return OrderState.READY;
        if (clerics.isEmpty()) return OrderState.NO_CLERIC;
        boolean brewing = false, able = false, free = false;
        for (NpcEntity cleric : clerics) {
            if (!mayBrew(cleric)) continue;
            brewing = true;
            if (levels.get(cleric) < order.kind.level) continue;
            able = true;
            free |= !OrderWork.isBusyWithOwn(cleric, levels.get(cleric));
        }
        return !brewing ? OrderState.SWITCHED_OFF : !able ? OrderState.LEVEL : !room ? OrderState.SHELF_FULL
                : goods.wart() <= 0 ? OrderState.NO_WART : goods.of(order.kind) <= 0 ? OrderState.NO_THING
                // Set aside for a few minutes: somebody came back from storage without what it needs.
                : OrderWork.isPassedOver(order.id, clerics.get(0).level().getGameTime()) ? OrderState.LATER
                : free ? OrderState.NEXT : OrderState.OWN_FIRST;
    }

    /** The room as of the last scan. */
    public static Room room(ServerLevel level, InfirmaryBuilding infirmary) {
        List<BlockPos> beds = infirmary.getPatientBeds();
        List<BlockPos> spare = new ArrayList<>(infirmary.getBeds());
        spare.removeAll(beds);
        return new Room(level.isLoaded(infirmary.getDoorPos()), sorted(infirmary.getNavMeshBlocks()), List.copyOf(beds),
                List.copyOf(spare), sorted(infirmary.getStands()), sorted(infirmary.getShelves()));
    }

    /** The village's hurt, worst off first. */
    public static List<Patient> patients(VillageManager village, ServerLevel level) {
        List<Patient> list = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved()) continue;
            SickBedActivity bed = SickBedActivity.of(npc);
            boolean saved = KnockedDown.fellToday(npc), down = npc.knockedDown() != null;
            if (bed == null && !down && !SickBedRules.goes(npc.getHealth(), npc.getMaxHealth(),
                    // A cleric goes to no bed: saved and well again it is no patient.
                    saved && npc.getProfession() != Profession.CLERIC)) continue;
            Care care = down ? Care.ON_THE_GROUND
                    : bed == null ? (npc.getProfession() != Profession.CLERIC && noFreeBed(village, level) ? Care.NO_FREE_BED : Care.UP)
                    : bed.isWalking() ? Care.ON_THE_WAY : bed.isAsleep() ? Care.ASLEEP_IN_BED : Care.IN_BED;
            list.add(new Patient(npc.getId(), VillageManager.displayName(model), npc.getProfession(),
                    Mth.ceil(npc.getHealth()), Mth.ceil(npc.getMaxHealth()), care, bed == null ? null : bed.bed(), saved && !down,
                    bed != null && bed.isVisited(), care != Care.IN_BED || saved ? -1 : secondsLeft(npc.getHealth(), npc.getMaxHealth())));
        }
        list.sort(Comparator.comparing(Patient::care).thenComparingInt(p -> p.health() * 100 / Math.max(1, p.maxHealth()))
                .thenComparing(Patient::name).thenComparingInt(Patient::entityId));
        return List.copyOf(list);
    }

    /** What the bed alone still takes, in steps of ten seconds so the window does not count down. */
    static int secondsLeft(float health, float maxHealth) {
        int ticks = Math.min(SickBedRules.LONGEST_TICKS, Mth.ceil(Math.max(0, maxHealth - health)) * SickBedRules.HEAL_TICKS);
        return Mth.ceil(ticks / 200f) * 10;
    }

    /** Beds there are, and every one of them taken. */
    private static boolean noFreeBed(VillageManager village, ServerLevel level) {
        boolean any = false;
        for (var building : village.getBuildings()) {
            if (!building.isValid() || !(building instanceof InfirmaryBuilding infirmary)) continue;
            for (BlockPos bed : infirmary.getPatientBeds()) {
                if (!level.isLoaded(bed)) continue;
                if (SickBeds.isFreeFor(level, bed, null)) return false;
                any = true;
            }
        }
        return any;
    }

    /** The village's clerics and what each has on its belt. */
    public static List<Healer> healers(VillageManager village, ServerLevel world) {
        List<Healer> list = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved() || npc.getProfession() != Profession.CLERIC || model.brain() == null) continue;
            int level = model.brain().clericSkillLevel();
            // Asked by its activity: a cleric healing on a night call is no less at work.
            Doing doing = npc.isSleeping() ? Doing.ASLEEP : model.brain().currentActivity() instanceof ClericActivity work ? work.doing() : Doing.BREAK;
            // Switched off a moment ago: the brain says so only at its next look.
            WorkReason reason = ClericCare.settings(npc).getBool(ClericSettingsSchema.WORK_ENABLED) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
            list.add(new Healer(npc.getId(), VillageManager.displayName(model), level, doing, reason, ClericBottles.herbs(npc, level), ClericBottles.potions(npc),
                    ClericBalance.bottles(level), ClericBalance.potionsWanted(level), ClericGoods.batches(npc),
                    Brewing.percent(npc), Brewing.isStrong(npc, level), BrewingStands.of(world, npc.getUUID()),
                    Brewing.isOrder(npc) ? OrderWork.of(npc).kind() : null, FightPotions.isOwn(OrderWork.of(npc)),
                    FightPotions.strength(npc), FightPotions.weakness(npc)));
        }
        list.sort(Comparator.comparing(Healer::name).thenComparingInt(Healer::entityId));
        return List.copyOf(list);
    }

    /** Villagers of whom nobody can say now whether they are clerics: not loaded, and not out on a trip. */
    public static int unseen(VillageManager village) {
        int unseen = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if ((npc == null || npc.isRemoved()) && !village.isOnTrip(model.npcId)) unseen++;
        }
        return unseen;
    }

    private static List<BlockPos> sorted(Collection<BlockPos> cells) {
        List<BlockPos> list = new ArrayList<>(cells.size());
        for (BlockPos cell : cells) list.add(cell.immutable());
        list.sort(null);
        return List.copyOf(list);
    }
}
