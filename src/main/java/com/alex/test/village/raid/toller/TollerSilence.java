package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** The Hush while it lasts (server): the village's defenders stand still, all but those who hold a called one back ({@link HushRules}). */
final class TollerSilence {

    private int left;

    boolean isOn() {
        return left > 0;
    }

    int left() {
        return left;
    }

    void begin() {
        left = HushRules.LASTS;
    }

    /** A saved world goes on in it. */
    void goOn(int saved) {
        left = HushRules.left(saved);
    }

    /** True: it was on. They come to themselves within a moment, each by itself. */
    boolean end(String why) {
        if (left <= 0) return false;
        DynamicVillages.LOGGER.info("[Toller] the hush ends after {} ticks: {}", HushRules.LASTS - left, why);
        left = 0;
        return true;
    }

    void tick(ServerLevel level, @Nullable VillageManager village, TollerGuards guards) {
        if (left <= 0) return;
        if (left == 1) {
            end("it ran out");
            return;
        }
        left--;
        if (village == null) return;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level) continue;
            if (!HushRules.takes(npc.getProfession().isDefender(), guards.isHolding(npc), npc.knockedDown() != null, npc.called() != NpcEntity.NOT_CALLED || npc.isCursed(), npc.isSleeping())) continue;
            if (!npc.isHushed()) {
                model.stopMoving();
                npc.setRunning(false);
                npc.setShieldRaised(false);
            }
            npc.hushFor(HushRules.TOLD_FOR);
            npc.setTarget(null);
            npc.holdStillForAnimation();
            npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0);
        }
    }
}
