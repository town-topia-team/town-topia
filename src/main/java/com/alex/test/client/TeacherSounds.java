package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.teacher.TeachCues;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Client: the bell, stick, pages, quill and voice of the Teacher's moves ({@link TeachCues}), each on the moment it is seen,
 * by the clip this client shows. The server plays none of them.
 */
public final class TeacherSounds {

    /** Minecraft's own reach for a sound of loudness 1 or less; a louder one carries that much further. */
    private static final double REACH = 16.0;
    /** How much a sound's height wanders, so that a lesson does not tick like a clock; the bell is always the same bell. */
    private static final float WANDER = 0.08f;

    private TeacherSounds() {}

    /** Every client tick of a villager, drawn or not, once its move is known ({@code NpcEntity.seeTeacherMove}). */
    public static void tick(NpcEntity npc) {
        VillagerAnimationState clip = npc.getAnimation();
        if (!clip.isTeacherWork() || !npc.isAlive() || npc.isSilent()) return;
        // What this tick has moved the clip on by; nothing is kept per villager
        double now = npc.teacherClipTicks(), before = now - npc.workClipSpeed();
        TeachCues.between(clip, before, now, cue -> play(npc, cue));
    }

    private static void play(NpcEntity npc, TeachCues.Cue cue) {
        double reach = REACH * Math.max(1f, cue.volume());
        if (Minecraft.getInstance().gameRenderer.getMainCamera().position().distanceToSqr(npc.position()) > reach * reach) return;
        boolean foot = cue.noise() == TeachCues.Noise.STEP, bell = cue.noise() == TeachCues.Noise.BELL;
        npc.level().playLocalSound(npc.getX(), npc.getY() + (foot ? 0.1 : 1.3), npc.getZ(),
                foot ? npc.getBlockStateOn().getSoundType().getStepSound() : sound(cue.noise()), SoundSource.NEUTRAL,
                cue.volume(), bell ? cue.pitch() : cue.pitch() + (npc.getRandom().nextFloat() - 0.5f) * WANDER, false);
    }

    /** Minecraft's own sounds, all of them: a resource pack that changes those changes these. */
    private static SoundEvent sound(TeachCues.Noise noise) {
        return switch (noise) {
            case BELL -> SoundEvents.BELL_BLOCK;
            case TAP -> SoundEvents.ITEM_FRAME_ADD_ITEM;
            case PAGE -> SoundEvents.BOOK_PAGE_TURN;
            case BOOK_SHUT -> SoundEvents.CHISELED_BOOKSHELF_INSERT;
            case QUILL -> SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT;   // a pen on paper
            case PAT -> SoundEvents.WOOL_HIT;
            case WHOOSH -> SoundEvents.PLAYER_ATTACK_NODAMAGE;
            case STEEL -> SoundEvents.ARMOR_EQUIP_IRON.value();
            case SWEEP -> SoundEvents.PLAYER_ATTACK_SWEEP;
            case STRING -> SoundEvents.CROSSBOW_LOADING_MIDDLE.value();   // a bow has no sound of its own for this
            case SHOOT -> SoundEvents.ARROW_SHOOT;
            case SNIFF -> SoundEvents.FOX_SNIFF;
            case HMM -> SoundEvents.VILLAGER_AMBIENT;
            case HUH -> SoundEvents.VILLAGER_TRADE;
            case YES -> SoundEvents.VILLAGER_YES;
            case NO -> SoundEvents.VILLAGER_NO;
            case STEP -> SoundEvents.WOOD_STEP;                           // never asked for: the floor's own is played
        };
    }
}
