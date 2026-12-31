package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.HouseBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is close to a villager, for its diary (honest diary round 4,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md): its own children and parents, kept on the villager from the
 * birth on (nobody born before 2026-12-28 has any), and who has a bed in the same house. Server thread only. It changes
 * nothing a villager does.
 */
final class DiaryFamily {

    /** What somebody is to a villager, as the book writes it. */
    static final String CHILD = "CHILD", PARENT = "PARENT", HOUSEMATE = "HOUSEMATE", FRIEND = "FRIEND", NOBODY = "-";

    /** BrainData keys: its children and parents (id -> CHILD or PARENT); the house it wrote about, who it knows there, when. */
    private static final String TAG_KIN = "DiaryKin", TAG_HOUSE = "DiaryHouse", TAG_MATES = "DiaryMates", TAG_TOLD = "DiaryHouseTold";
    /** BrainData key: where its bed was; a bed further than this from it is in another house. */
    private static final String TAG_BED = "DiaryBedAt";
    private static final double ANOTHER_HOUSE = 12;

    private DiaryFamily() {}

    /** A child was born to these two. */
    static void born(NpcEntity child, List<NpcEntity> parents) {
        for (NpcEntity parent : parents) {
            note(parent, child.getNpcId(), CHILD);
            note(child, parent.getNpcId(), PARENT);
        }
    }

    private static void note(NpcEntity npc, @Nullable UUID who, String kin) {
        if (who == null) return;
        CompoundTag all = npc.getBrainData().getCompound(TAG_KIN);
        all.putString(who.toString(), kin);
        npc.getBrainData().put(TAG_KIN, all);
    }

    /** What {@code who} is to {@code npc}: CHILD, PARENT, HOUSEMATE, FRIEND (one of the three it talks with most) or "-". */
    static String closeness(VillageManager village, NpcEntity npc, @Nullable UUID who) {
        if (who == null || who.equals(npc.getNpcId())) return NOBODY;
        String kin = npc.getBrainData().getCompound(TAG_KIN).getString(who.toString());
        if (!kin.isEmpty()) return kin;
        UUID house = houseOf(village, npc.getNpcId());
        if (house != null && house.equals(houseOf(village, who))) return HOUSEMATE;
        VillagerModel friend = village.getModel(who);
        return friend != null && DiaryBook.isFriend(npc, friend.name()) ? FRIEND : NOBODY;
    }

    /** A child or parent of its is one of {@code others}. */
    static boolean hasKinAmong(NpcEntity npc, Set<UUID> others) {
        CompoundTag kin = npc.getBrainData().getCompound(TAG_KIN);
        if (kin.isEmpty()) return false;
        for (UUID other : others) {
            if (kin.contains(other.toString())) return true;
        }
        return false;
    }

    /** The house its bed is in; null for a barracks, the Town Hall and the like, or without a bed. */
    @Nullable
    private static UUID houseOf(VillageManager village, @Nullable UUID villager) {
        Building house = villager == null ? null : village.getAssignedBedBuilding(villager);
        return house instanceof HouseBuilding ? house.getItemFrameId() : null;
    }

    /**
     * It has just lain down in its bed. The first night in another house has a line ({@code HOUSE MOVED}), and who else
     * lives in this house gets one, once.
     */
    static void liesInBed(NpcEntity npc, VillageManager village) {
        UUID house = houseOf(village, npc.getNpcId());
        if (house == null) return;
        CompoundTag data = npc.getBrainData(), kin = data.getCompound(TAG_KIN);
        Map<String, String> family = new LinkedHashMap<>(), others = new LinkedHashMap<>();
        for (VillagerModel model : village.getVillagers()) {
            if (model.npcId.equals(npc.getNpcId()) || model.name() == null || !house.equals(houseOf(village, model.npcId))) continue;
            (kin.contains(model.npcId.toString()) ? family : others).put(model.npcId.toString(), model.name());
        }
        Set<String> kinIds = new HashSet<>(family.keySet());
        family.putAll(others);
        Set<String> known = new HashSet<>();
        for (Tag id : data.getList(TAG_MATES, Tag.TAG_STRING)) known.add(id.getAsString());
        long dayTime = npc.level().getDayTime(), page = DiaryBook.pageOf(npc, dayTime);
        long pages = data.contains(TAG_TOLD) ? page - data.getLong(TAG_TOLD) : Long.MAX_VALUE;
        boolean sameHouse = house.toString().equals(data.getString(TAG_HOUSE));
        DiaryHousemates.Look look = DiaryHousemates.look(sameHouse, known, family, kinIds, pages);
        // The same house with a new token on it is no move: its bed has to be somewhere else, too.
        BlockPos bed = village.getAssignedBed(npc.getNpcId());
        boolean moved = bed != null && !sameHouse && data.contains(TAG_BED) && !DiaryHousemates.quiet(pages)
                && BlockPos.of(data.getLong(TAG_BED)).distSqr(bed) > ANOTHER_HOUSE * ANOTHER_HOUSE;
        if (bed != null) data.putLong(TAG_BED, bed.asLong());
        if (moved) {
            data.putLong(TAG_TOLD, page);
            DiaryBook.add(npc, dayTime, "HOUSE", "MOVED");
        }
        data.putString(TAG_HOUSE, house.toString());
        ListTag mates = new ListTag();
        for (String id : look.known()) mates.add(StringTag.valueOf(id));
        data.put(TAG_MATES, mates);
        if (look.line().isEmpty()) return;
        if (look.line().get(0).equals("SHARE")) data.putLong(TAG_TOLD, page);
        DiaryBook.add(npc, dayTime, "HOUSE", look.line().toArray(String[]::new));
    }
}
