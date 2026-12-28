package com.alex.test.client;

import com.alex.test.ModSounds;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.LibraryCues;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Client: the pages, books and small voices of the readers ({@link LibraryCues}), each on the moment it is seen, by the clip
 * this client shows. The server plays none of them. As {@link TeacherSounds}.
 */
public final class LibrarySounds {

    /** Minecraft's own reach for a sound of loudness 1 or less: it gets softer in a straight line up to there. */
    private static final double REACH = 16.0;
    private static final LibraryCues.Ear EAR = new LibraryCues.Ear();
    /** How much a sound's height wanders, so that no two pages are alike. */
    private static final float WANDER = 0.1f;

    private LibrarySounds() {}

    /** Every client tick of a villager, drawn or not, once its move is known ({@code NpcEntity.seeLibraryMove}). */
    public static void tick(NpcEntity npc) {
        VillagerAnimationState move = npc.getAnimation();
        if (!move.isLibraryMove() && move != VillagerAnimationState.READ || !npc.isAlive() || npc.isSilent()) return;
        // What this tick has moved the clip on by; nothing is kept per villager
        double now = npc.libraryClipTicks(), before = now - npc.workClipSpeed();
        LibraryCues.between(move, npc.isLibrarySeated(), before, now, cue -> play(npc, cue));
    }

    private static void play(NpcEntity npc, LibraryCues.Cue cue) {
        double far = Math.sqrt(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(npc.getX(), npc.getY() + 1.3, npc.getZ()));
        double heard = LibraryCues.heard(cue, far);
        if (far >= REACH || !EAR.takes(npc.level().getGameTime(), heard)) return;
        // Minecraft takes its own part off again
        float volume = (float) (heard / (1 - far / REACH));
        // A child's voice is higher, as in the rest of the game.
        float child = npc.isBaby() && cue.noise().voice ? 1.3f : 1f;
        npc.level().playLocalSound(npc.getX(), npc.getY() + 1.3, npc.getZ(), sound(cue.noise()), SoundSource.NEUTRAL, volume,
                cue.pitch() * child + (npc.getRandom().nextFloat() - 0.5f) * WANDER, false);
    }

    /** Minecraft's own sounds, all of them: a resource pack that changes those changes these. */
    private static SoundEvent sound(LibraryCues.Noise noise) {
        return switch (noise) {
            case PAGE -> SoundEvents.BOOK_PAGE_TURN;
            case TAKE -> SoundEvents.CHISELED_BOOKSHELF_PICKUP;
            case PUT -> SoundEvents.CHISELED_BOOKSHELF_INSERT;
            case SHUT -> SoundEvents.BOOK_PUT;
            case DUST -> SoundEvents.SAND_FALL;
            case PAT -> SoundEvents.WOOL_HIT;
            case BRUSH -> SoundEvents.BRUSH_GENERIC;
            case WHOOSH -> SoundEvents.PLAYER_ATTACK_NODAMAGE;
            case SNIFF -> SoundEvents.FOX_SNIFF;
            case HMM, YAWN, SIGH -> SoundEvents.VILLAGER_AMBIENT;
            case LAUGH, GIGGLE, AHA -> SoundEvents.VILLAGER_YES;
            case UGH -> SoundEvents.VILLAGER_NO;
            case GASP, YELP -> SoundEvents.VILLAGER_TRADE;
            case SNORE -> ModSounds.VILLAGER_SNORE.get();
            case SHH -> SoundEvents.FIRE_EXTINGUISH;
        };
    }
}
