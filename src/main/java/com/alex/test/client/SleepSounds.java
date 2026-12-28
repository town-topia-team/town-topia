package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.ModSounds;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.brain.SleepStyle;
import com.alex.test.village.brain.Snoring;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/**
 * Client: villagers snoring in bed. One in four does ({@link SleepStyle#snores}), always the same ones, softly, every
 * 8 to 12 seconds, heard to about 6 blocks ({@link Snoring}). Played here by what this game sees, as the readers'
 * sounds are ({@link LibrarySounds}): the server sends nothing, a far sleeper costs nothing, and each player can turn
 * it off ({@link ClientConfig#sleepSnoring}). The sound is the fox's sleep under our own name ({@link ModSounds#VILLAGER_SNORE}), as for the reader who dozes off.
 */
public final class SleepSounds {

    /** Minecraft's own reach for a sound of loudness 1 or less: it gets softer in a straight line up to there. */
    private static final double GAME_REACH = 16.0;
    /** How much a snore's height wanders, so that no two are alike. */
    private static final float WANDER = 0.04f;
    /** The mouth of somebody lying in a bed, above its feet position. */
    private static final double MOUTH = 0.3;

    private SleepSounds() {}

    /** Every client tick of a villager, drawn or not. */
    public static void tick(NpcEntity npc) {
        Snoring.Clock clock = npc.snoreClock;
        if (clock == null) {
            if (!npc.isSleeping() || !snoresInBed(npc)) return;
            // Its entity id: the one every game knows it by (the village's own id for it stays on the server).
            clock = npc.snoreClock = new Snoring.Clock(npc.getUUID());
        }
        if (clock.tick(npc.isSleeping() && snoresInBed(npc))) play(npc);
    }

    /**
     * Lying asleep in one of the ways to lie: not while it stands startled beside the bed or is getting up. Villagers
     * only: the Mayor and travellers sleep quietly.
     */
    private static boolean snoresInBed(NpcEntity npc) {
        return npc.getAnimation().bedLoopClip() != null && npc.isAlive()
                && !(npc instanceof MayorEntity) && !(npc instanceof AbstractTravelerEntity);
    }

    private static void play(NpcEntity npc) {
        if (!ClientConfig.sleepSnoring() || npc.isSilent()) return;
        double x = npc.getX(), y = npc.getY() + MOUTH, z = npc.getZ();
        double far = Math.sqrt(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z));
        double heard = Snoring.heard(far);
        if (heard <= 0.005) return;
        // Minecraft takes its own part off again
        float volume = (float) (heard / (1 - far / GAME_REACH));
        // A child's voice is higher, as in the rest of the game.
        float pitch = Snoring.pitch(npc.getUUID()) * (npc.isBaby() ? 1.3f : 1f) + (npc.getRandom().nextFloat() - 0.5f) * WANDER;
        npc.level().playLocalSound(x, y, z, ModSounds.VILLAGER_SNORE.get(), SoundSource.NEUTRAL, volume, pitch, false);
    }
}
