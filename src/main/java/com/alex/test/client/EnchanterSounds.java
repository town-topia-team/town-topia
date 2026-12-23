package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.enchanter.EnchanterCues;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Client: pages, quill, cloth and thuds of the enchanter's moves ({@link EnchanterCues}), each on the moment it is seen: by
 * the clip this client shows, so a player in the trance hears the trance and a friend further off the calm writing.
 */
final class EnchanterSounds {

    /** Not played at all from further than this: Minecraft's own reach for a sound of this loudness. */
    private static final double REACH = 16.0;
    /** How much a sound's height wanders, so a loop does not tick like a clock. */
    private static final float WANDER = 0.08f;

    private EnchanterSounds() {}

    /** Every client tick of an enchanter, after its clip has moved on ({@link EnchanterMoments#tick}). */
    static void tick(NpcEntity npc) {
        VillagerAnimationState clip = npc.shownWorkState();
        if (!clip.isEnchanterWork() || !npc.isAlive()) return;
        // What this tick has moved the clip on by; nothing is kept per enchanter, one that comes back into view is another object
        double now = npc.enchanterClipTicks(), before = now - npc.workClipSpeed();
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.gameRenderer.getMainCamera().getPosition().distanceToSqr(npc.position()) > REACH * REACH) return;
        EnchanterCues.between(clip, before, now, cue -> play(npc, cue, EnchanterSound.roomShare(npc, game.player)));
    }

    private static void play(NpcEntity npc, EnchanterCues.Cue cue, float share) {
        boolean foot = cue.noise() == EnchanterCues.Noise.STEP;
        Vec3 at = foot ? npc.position() : EnchanterMoments.book(npc);
        RandomSource random = npc.getRandom();
        npc.level().playLocalSound(at.x, at.y, at.z, foot ? npc.getBlockStateOn().getSoundType().getStepSound() : sound(cue.noise()),
                SoundSource.NEUTRAL, cue.volume() * share, cue.pitch() + (random.nextFloat() - 0.5f) * WANDER, false);
    }

    /** Minecraft's own sounds, all of them: a resource pack that changes those changes these. */
    private static SoundEvent sound(EnchanterCues.Noise noise) {
        return switch (noise) {
            case PAGE -> SoundEvents.BOOK_PAGE_TURN;
            case QUILL -> SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT;   // a pen on paper
            case BOOK_DOWN -> SoundEvents.BOOK_PUT;
            case BOOK_SHUT -> SoundEvents.CHISELED_BOOKSHELF_INSERT;
            case OFF_SHELF -> SoundEvents.CHISELED_BOOKSHELF_PICKUP;
            case TAP -> SoundEvents.ITEM_FRAME_ADD_ITEM;
            case ROBE -> SoundEvents.ARMOR_EQUIP_LEATHER;
            case CLOTH -> SoundEvents.WOOL_HIT;
            case FLUTTER -> SoundEvents.BAT_TAKEOFF;                      // all its pages at once
            case NOTE -> SoundEvents.AMETHYST_BLOCK_HIT;
            case CRACK -> SoundEvents.AMETHYST_CLUSTER_BREAK;
            case GRIND -> SoundEvents.BRUSH_GRAVEL;
            case BRUSH -> SoundEvents.BRUSH_GENERIC;
            case BREATH -> SoundEvents.CANDLE_EXTINGUISH;
            case SPARKLE -> SoundEvents.BONE_MEAL_USE;
            case CANE -> SoundEvents.GRASS_BREAK;
            case STALK -> SoundEvents.BAMBOO_PLACE;
            case TABLE -> SoundEvents.WOOD_PLACE;
            case THREAD -> SoundEvents.LEASH_KNOT_PLACE;
            case THREAD_SNAP -> SoundEvents.LEASH_KNOT_BREAK;
            case WHOOSH -> SoundEvents.PLAYER_ATTACK_NODAMAGE;
            case SPELL -> SoundEvents.ENCHANTMENT_TABLE_USE;
            case INHALE -> SoundEvents.PLAYER_BREATH;                      // 1.21: the breeze drawing in air
            case WINGS -> SoundEvents.ENDER_DRAGON_FLAP;
            case BONE -> SoundEvents.BONE_BLOCK_BREAK;
            case WHISPER -> SoundEvents.SOUL_ESCAPE;
            case YES -> SoundEvents.VILLAGER_YES;
            case NO -> SoundEvents.VILLAGER_NO;
            case STEP -> SoundEvents.WOOD_STEP;                           // never asked for: the floor's own is played
        };
    }
}
