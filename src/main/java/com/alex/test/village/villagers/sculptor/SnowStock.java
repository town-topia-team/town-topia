package com.alex.test.village.villagers.sculptor;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemCount;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.workshop.GolemWorkshops;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

/** How much snow the village's Mage should conjure: for the next snow golem, and some to mend the ones there are. */
public final class SnowStock {

    /** Kept ready once snow golems live here: a hurt one should not have to wait for magic. */
    private static final int FOR_MENDING = 2;

    private SnowStock() {}

    /** Blocks still wanted, 0 when there is enough or nobody to work with them. */
    public static int wanted(VillageManager village, ServerLevel level) {
        if (GolemWorkshops.of(village).isEmpty()) return 0;
        int most = 0, had = SculptorSupplies.stored(village, level, Items.SNOW_BLOCK);
        boolean mends = false;
        for (VillagerModel villager : village.getVillagers()) {
            Profession job = villager.brain().profession();
            NpcEntity npc = villager.puppet();
            if (npc == null || job != Profession.SCULPTOR && job != Profession.MAGE) continue;
            had += SculptorSupplies.carried(npc, Items.SNOW_BLOCK);
            if (job == Profession.MAGE) continue;
            ProfessionSettings settings = SculptorSettingsSchema.of(npc);
            if (!settings.getBool(SculptorSettingsSchema.WORK_ENABLED)) continue;
            mends |= settings.getBool(SculptorSettingsSchema.MEND_GOLEMS);
            most = Math.max(most, Math.min(SculptorSettingsSchema.wanted(settings, GolemKind.SNOW), SculptorBalance.golemLimit(villager.brain().sculptorSkillLevel())));
        }
        int living = GolemCount.living(level, village, GolemKind.SNOW), whole = 0;
        for (GolemStatue statue : GolemBook.get(level.getServer()).statues(village.getVillageId())) if (statue.kind() == GolemKind.SNOW && statue.finished() && (statue.isReady() || GolemWorkshops.isInOne(village, statue.base()))) whole++;
        int wanted = (living + whole < most ? SculptorBalance.GOLEM_SNOW_BLOCKS : 0) + (mends && living > 0 ? FOR_MENDING : 0);
        return Math.max(0, wanted - had);
    }
}
