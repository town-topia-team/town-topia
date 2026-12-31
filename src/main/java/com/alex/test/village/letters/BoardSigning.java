package com.alex.test.village.letters;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.visitors.NewcomerWalk;
import com.alex.test.village.visitors.TravelerGatheringSpots;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import com.alex.test.village.villagers.core.ProfessionSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A nomad looking for work: while posters hang on the Village Board, a guest who knows one of those jobs and has settled at
 * the Town Hall walks over by day, writes their name on it and goes back. The Hire page marks whoever signed. Nothing here is
 * saved but the name: a walk cut off begins again.
 */
public final class BoardSigning {

    private static final int LOOK_EVERY_TICKS = 40;
    /** One in so many looks, so a group does not go all at once. */
    private static final int ODDS = 5;
    private static final int WRITING_TICKS = 50;
    /** Nobody sets off later than this: the camps go up at dusk. */
    private static final int LAST_CLOCK = 10_000;

    private final NomadEntity nomad;
    @Nullable private BlockPos goal;
    private int writing;

    public BoardSigning(NomadEntity nomad) { this.nomad = nomad; }

    /** One tick; true while the nomad is busy with the board. */
    public boolean tick(ServerLevel level) {
        if (goal == null && nomad.tickCount % LOOK_EVERY_TICKS != 0) return false;
        VillageManager village = nomad.getVillageId() == null ? null
                : VillageManagerRegistry.get(level.getServer()).get(nomad.getVillageId());
        if (village == null || !wants(village, level)) {
            stop();
            return false;
        }
        if (goal == null) {
            BlockPos place = TravelerGatheringSpots.claimAtTownHall(nomad, level, village);
            if (place.distSqr(nomad.blockPosition()) > 4 || nomad.getRandom().nextInt(ODDS) != 0) return false;
            goal = VillageBoards.standBefore(village, level, nomad.blockPosition());
            return goal != null;
        }
        if (writing == 0 && !NewcomerWalk.tick(nomad, level, village, goal)) return true;
        write(village, level);
        return true;
    }

    private boolean wants(VillageManager village, ServerLevel level) {
        VillageLetters letters = LettersData.get(level.getServer()).of(village);
        return knowsWanted(letters) && (writing > 0 || !letters.hasSigned(nomad.getUUID()))
                && BoardDesk.canSign(nomad, village) && !village.raids().isBusy()
                && Math.floorMod(level.getDayTime(), TravelerLifecycleRules.DAY_TICKS) < LAST_CLOCK;
    }

    /** Only for a job they know; somebody who came for one job signs for that one only. */
    private boolean knowsWanted(VillageLetters letters) { return knowsWanted(nomad, letters); }

    /** After a poster came down: whoever signed only for that job may sign again when it is wanted again. */
    static void forgetOld(VillageManager village, ServerLevel level, VillageLetters letters) {
        for (NomadEntity each : village.nomads().currentNomads(level)) {
            if (letters.hasSigned(each.getUUID()) && !knowsWanted(each, letters)) letters.signed.remove(each.getUUID());
        }
    }

    private static boolean knowsWanted(NomadEntity nomad, VillageLetters letters) {
        java.util.List<String> wanted = letters.wanted();
        if (wanted.isEmpty()) return false;
        if (nomad.newcomer() != null) return wanted.contains(nomad.newcomer().name());
        for (ProfessionSkill skill : nomad.getProfessionSkills()) if (wanted.contains(skill.profession().name())) return true;
        return false;
    }

    private void write(VillageManager village, ServerLevel level) {
        nomad.holdStillForAnimation();
        BlockPos board = VillageBoards.nearest(village, level, nomad.blockPosition());
        if (board != null) face(Vec3.atCenterOf(board));
        if (writing == 0) {
            nomad.setAnimation(VillagerAnimationState.IDLE);
            nomad.holdDisplayItem(new ItemStack(Items.FEATHER), level.getGameTime() + WRITING_TICKS);
        }
        if (writing == 10 || writing == 24 || writing == 38) nomad.swing(InteractionHand.MAIN_HAND);
        if (writing == 38) {
            LettersData data = LettersData.get(level.getServer());
            // Whoever has left the village since is forgotten.
            data.of(village).signed.removeIf(id -> village.nomads().departureFor(id) == null);
            data.of(village).signed.add(nomad.getUUID());
            data.setDirty();
            level.playSound(null, nomad, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.NEUTRAL, 0.7F, 1.1F);
        }
        if (++writing >= WRITING_TICKS) stop();
    }

    private void stop() {
        if (goal == null) return;
        goal = null;
        writing = 0;
        nomad.clearDisplayItem();
        NewcomerWalk.stop(nomad);
    }

    private void face(Vec3 at) {
        float yaw = (float) Math.toDegrees(Math.atan2(-(at.x - nomad.getX()), at.z - nomad.getZ()));
        nomad.setYRot(yaw);
        nomad.setYBodyRot(yaw);
        nomad.setYHeadRot(yaw);
    }
}
