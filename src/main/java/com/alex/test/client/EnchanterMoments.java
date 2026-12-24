package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client: what happens round an enchanter at one moment of a clip, timed from what this client shows (the server only
 * knows when a move began, not what a player in a trance sees of it): the word that flies from the shelves into its
 * hand, and the chime when a finished book's covers meet. The sounds of all its moves are {@link EnchanterSounds}.
 */
public final class EnchanterMoments {

    /** The enchanters at the end of a book whose covers have met; those who have caught it after the trance. */
    private static final Set<NpcEntity> SHUT = Collections.newSetFromMap(new WeakHashMap<>()),
            CAUGHT = Collections.newSetFromMap(new WeakHashMap<>());
    /** After the trance the shut book drops into its arms here (clip ticks). */
    private static final int CATCH = 21;
    /** Where the shut book is: this far before it and up (blocks). */
    private static final double AHEAD = 0.65, UP = 1.35;
    /** Minecraft's flying letters sink this far on their way (FlyTowardsPositionParticle). */
    private static final double SINK = 1.2;

    /** Reaching for a word: its letters set off between these clip ticks and are all in its hand when it snatches. */
    private static final int WORD_FROM = 6, WORD_TO = 18, SNATCH = 24;
    /** Its open hand then (blocks: right, up, ahead), and where the letters come from with no shelf on that side. */
    private static final Vec3 HAND = new Vec3(0.92, 1.7, 0.1), NO_SHELF = new Vec3(2.75, 1.5, 0.6);
    /** How far off a shelf may stand, and how far to its right at least. */
    private static final int SHELF_REACH = 5;
    private static final double SHELF_RIGHT = 1.4;

    private EnchanterMoments() {}

    /** Every client tick of an enchanter (NpcEntity.tickEnchanterClip). */
    public static void tick(NpcEntity npc) {
        EnchanterSounds.tick(npc);
        if (npc.shownWorkState() == VillagerAnimationState.ENCH_REACH && npc.isAlive()) word(npc);
        if (npc.getAnimation() != VillagerAnimationState.ENCH_SEAL || !npc.isAlive()) {
            SHUT.remove(npc);
            CAUGHT.remove(npc);
            return;
        }
        boolean slam = npc.shownWorkState() == VillagerAnimationState.ENCH_SLAM;
        int shut = slam ? VillagerAnimationState.ENCH_SLAM_SHUT_TICKS : VillagerAnimationState.ENCH_SEAL_SHUT_TICKS;
        if (npc.enchanterClipTicks() >= shut && SHUT.add(npc)) chime(npc, slam);
        if (slam && npc.enchanterClipTicks() >= CATCH && CAUGHT.add(npc)) {
            npc.level().playLocalSound(npc.getX(), npc.getY() + 1.0, npc.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT,
                    SoundSource.NEUTRAL, 1.0f, 0.5f, false);
        }
    }

    private static void chime(NpcEntity npc, boolean slam) {
        Level level = npc.level();
        Vec3 book = book(npc);
        Player player = Minecraft.getInstance().player;
        float share = player == null ? 1f : EnchanterSound.roomShare(npc, player);
        level.playLocalSound(book.x, book.y, book.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.NEUTRAL, 0.8f * share, slam ? 0.7f : 1.0f, false);
        // Minecraft's amethyst chime is next to silent, even at full volume; the tap on amethyst is the bell one hears
        level.playLocalSound(book.x, book.y, book.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.NEUTRAL, share, slam ? 0.6f : 1.1f, false);
        level.playLocalSound(book.x, book.y, book.z, SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.NEUTRAL, share, slam ? 0.6f : 0.95f, false);
        RandomSource random = npc.getRandom();
        for (int i = 0; i < 70; i++) {       // they all sink into the book
            level.addParticle(ParticleTypes.ENCHANT, book.x + random.nextGaussian() * 0.15, book.y + SINK + random.nextGaussian() * 0.1,
                    book.z + random.nextGaussian() * 0.15, random.nextGaussian() * 0.7, random.nextGaussian() * 0.5,
                    random.nextGaussian() * 0.7);
        }
    }

    /** Two letters a tick, from a shelf on its right into the open hand, the later the faster. */
    private static void word(NpcEntity npc) {
        double now = npc.enchanterClipTicks();
        Minecraft game = Minecraft.getInstance();
        if (now < WORD_FROM || now >= WORD_TO || game.options.particles().get() == ParticleStatus.MINIMAL) return;
        RandomSource random = npc.getRandom();
        Vec3 hand = beside(npc, HAND);
        if (game.gameRenderer.getMainCamera().position().distanceToSqr(hand) > 32.0 * 32.0) return;
        List<BlockPos> shelves = shelvesOnItsRight(npc);
        int ticks = Math.max(4, (int) Math.round((SNATCH - now) / Math.max(0.1f, npc.workClipSpeed())));
        for (int i = 0; i < 2; i++) {
            Vec3 from = shelves.isEmpty() ? beside(npc, NO_SHELF)
                    : Vec3.atCenterOf(shelves.get(random.nextInt(shelves.size())));
            from = from.add(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5);
            Particle letter = game.particleEngine.createParticle(ParticleTypes.ENCHANT, hand.x, hand.y + SINK, hand.z,
                    from.x - hand.x, from.y - hand.y - SINK, from.z - hand.z);
            if (letter != null) letter.setLifetime(ticks);
        }
    }

    private static List<BlockPos> shelvesOnItsRight(NpcEntity npc) {
        List<BlockPos> shelves = new ArrayList<>();
        double yaw = Math.toRadians(npc.yBodyRot);
        BlockPos at = npc.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-SHELF_REACH, 0, -SHELF_REACH), at.offset(SHELF_REACH, 2, SHELF_REACH))) {
            double x = pos.getX() + 0.5 - npc.getX(), z = pos.getZ() + 0.5 - npc.getZ();
            double right = -Math.cos(yaw) * x - Math.sin(yaw) * z;
            if (right >= SHELF_RIGHT && npc.level().getBlockState(pos).getEnchantPowerBonus(npc.level(), pos) > 0f) shelves.add(pos.immutable());
        }
        return shelves;
    }

    /** Where its book and hands are, near enough for a sound. */
    static Vec3 book(NpcEntity npc) {
        return beside(npc, new Vec3(0.0, UP, AHEAD));
    }

    /** A point given by how far to its right, up and ahead, in the world. */
    private static Vec3 beside(NpcEntity npc, Vec3 by) {
        double yaw = Math.toRadians(npc.yBodyRot);
        return new Vec3(npc.getX() - Math.sin(yaw) * by.z - Math.cos(yaw) * by.x, npc.getY() + by.y,
                npc.getZ() + Math.cos(yaw) * by.z - Math.sin(yaw) * by.x);
    }
}
