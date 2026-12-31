package com.alex.test.village.golem.ancient;

import com.alex.test.Tr;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.AncientFinds;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemPart;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/** The Delvers' side of the old golem in the ground: a block of theirs may hold a piece of it, and the players in town hear of it. */
public final class AncientDig {

    private AncientDig() {}

    /** The piece in the block this Delver has just dug, {@code depth} below the rim's ground, or null. It is the village's from this moment on. */
    @Nullable
    public static GolemPart dug(ServerLevel level, VillageManager village, VillagerModel delver, int depth) {
        if (!WalkFeel.ancientGolem || !AncientFinds.isDeepEnough(depth)) return null;
        return GolemBook.get(level.getServer()).digDeep(village.getVillageId(), level.random.nextDouble(), level.random.nextDouble(),
                VillageManager.displayName(delver), VillageDays.dayIndex(level.getDayTime()));
    }

    public static boolean hasAll(ServerLevel level, VillageManager village) {
        return AncientFinds.count(GolemBook.get(level.getServer()).ancientPieces(village.getVillageId())) >= AncientFinds.count(AncientFinds.ALL);
    }

    /** "[Village] Mira dug up a piece of an old golem: its head! 3 of 5." And once in a village, who can do something with it. */
    public static void tell(ServerLevel level, VillageManager village, VillagerModel delver, GolemPart part) {
        GolemBook book = GolemBook.get(level.getServer());
        int have = AncientFinds.count(book.ancientPieces(village.getVillageId())), all = AncientFinds.count(AncientFinds.ALL);
        say(level, village, Tr.c("chat.dynamicvillages.golem.piece", "[Village] %1$s dug up a piece of an old golem: %2$s! %3$s of %4$s.",
                VillageManager.displayName(delver), nameOf(part), have, all));
        boolean first = book.firstTellingOfAncient(village.getVillageId());
        if (have >= all) say(level, village, canBuild(village)
                ? Tr.c("chat.dynamicvillages.golem.piece_all", "[Village] That was the last piece. The Golem Sculptor can put the old golem together now.")
                : Tr.c("chat.dynamicvillages.golem.piece_all_nobody", "[Village] That was the last piece. A Golem Sculptor with a Golem Workshop can put the old golem together."));
        else if (first) say(level, village, Tr.c("chat.dynamicvillages.golem.piece_first",
                "[Village] The other pieces must be down there too. With all of them a Golem Sculptor can put the old golem together."));
    }

    public static Component nameOf(GolemPart part) {
        return switch (part) {
            case LEGS -> Tr.c("golem.dynamicvillages.piece.legs", "its legs");
            case BODY -> Tr.c("golem.dynamicvillages.piece.body", "its body");
            case RIGHT_ARM -> Tr.c("golem.dynamicvillages.piece.right_arm", "its right arm");
            case LEFT_ARM -> Tr.c("golem.dynamicvillages.piece.left_arm", "its left arm");
            case HEAD, LOW_HEAD -> Tr.c("golem.dynamicvillages.piece.head", "its head");
        };
    }

    private static boolean canBuild(VillageManager village) {
        boolean sculptor = false, workshop = false;
        for (VillagerModel villager : village.getVillagers()) sculptor |= villager.brain().profession() == Profession.SCULPTOR;
        for (Building building : village.getBuildings()) workshop |= building instanceof GolemWorkshopBuilding;
        return sculptor && workshop;
    }

    private static void say(ServerLevel level, VillageManager village, MutableComponent line) {
        for (ServerPlayer player : VillageDamageAlerts.playersInsideTown(village, level)) player.sendSystemMessage(line.withStyle(ChatFormatting.GOLD));
    }
}
