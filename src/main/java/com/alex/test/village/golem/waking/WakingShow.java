package com.alex.test.village.golem.waking;

import com.alex.test.entity.NpcEntity;
import com.alex.test.network.GolemStatuePayload;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.golem.GolemWaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

/**
 * What a waking looks and sounds like, beat by beat, besides the villagers' own moves. The Druid's grows: roots run over
 * the ground, leaves wind up the statue, petals fall. The Mage's is built: letters fly in, a ring climbs, sparks. The
 * light in the carved lines is drawn by the clients ({@link GolemStatuePayload}); here are the particles and the sounds.
 */
final class WakingShow {

    private static final DustParticleOptions LEAF = dust(0.36F, 0.78F, 0.30F, 0.8F), MOSS = dust(0.44F, 0.55F, 0.20F, 0.9F);
    private static final DustParticleOptions ARCANE = dust(0.62F, 0.32F, 1.0F, 0.9F), PALE = dust(0.85F, 0.70F, 1.0F, 0.6F);
    private static final int TOLD_WITHIN = 64;

    private WakingShow() {}

    private static DustParticleOptions dust(float r, float g, float b, float size) {
        return new DustParticleOptions(new Vector3f(r, g, b), size);
    }

    static void tick(GolemWaking waking, int clock) {
        if (clock % 20 == 0 && clock < WakingClock.SWAP) tell(waking, clock);
        ServerLevel level = waking.level();
        if (clock == WakingClock.FIRST_TAP || clock == WakingClock.LAST_TAP) tap(waking);
        if (waking.waker() == GolemWaker.MAGE) mage(level, waking, clock);
        else druid(level, waking, clock);
        if (clock == WakingClock.SWAP) awake(level, waking);
        if (clock > WakingClock.SWAP && waking.golem() instanceof IronGolem iron && VillageGolem.of(iron).move() == GolemMove.WAKE_ANCIENT) old(level, iron, clock - WakingClock.SWAP);
    }

    /** The one from the ground: earth trickles off it the whole time, and twice a thick lump of moss comes down ({@code GolemParts.FALLS}). */
    private static void old(ServerLevel level, IronGolem golem, int woke) {
        if (woke % 6 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.COARSE_DIRT.defaultBlockState()),
                golem.getX(), golem.getY() + 1.6, golem.getZ(), 2, 0.5, 0.5, 0.35, 0);
        if (woke == 14) sound(level, golem.position().add(0, 2, 0), SoundEvents.IRON_GOLEM_REPAIR, 0.5F, 0.5F);
        boolean first = woke == 34;
        if (!first && woke != 66) return;
        Vec3 at = golem.position().add(0, first ? 2.4 : 1.7, 0);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), at.x, at.y, at.z, 45, first ? 0.45 : 0.6, 0.25, 0.35, 0.05);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), at.x, at.y, at.z, 14, 0.4, 0.3, 0.3, 0.05);
        sound(level, at, SoundEvents.MOSS_BREAK, 1.2F, 0.6F);
        sound(level, at, SoundEvents.ROOTED_DIRT_BREAK, 0.9F, 0.7F);
    }

    /** Broken off before the golem came: the light goes out. */
    static void over(GolemWaking waking) {
        if (waking.golem() == null) tell(waking, -1);
        if (waking.golem() == null && waking.clock() > WakingClock.REACHES_FEET)
            sound(waking.level(), waking.middle().add(0, 1.5, 0), SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.3F);
    }

    private static void tell(GolemWaking waking, int clock) {
        BlockPos base = waking.statue().base();
        PacketDistributor.sendToPlayersNear(waking.level(), null, base.getX(), base.getY(), base.getZ(), TOLD_WITHIN,
                new GolemStatuePayload(base, (byte) waking.statue().front().get2DDataValue(), waking.statue().shaped(),
                        (byte) (clock < 0 ? GolemWaker.NONE : waking.waker()).ordinal(), Math.max(0, clock), (byte) waking.statue().kind().ordinal()));
    }

    /** The Sculptor's last two taps on the face. */
    private static void tap(GolemWaking waking) {
        ServerLevel level = waking.level();
        Vec3 face = face(waking);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CARVED_PUMPKIN.defaultBlockState()),
                face.x, face.y, face.z, 5, 0.06, 0.06, 0.06, 0.02);
        sound(level, face, SoundEvents.WOOD_HIT, 0.7F, 1.3F);
        if (isIron(waking)) sound(level, face, SoundEvents.METAL_HIT, 0.4F, 1.6F);
    }

    /** The player's own hit, louder than his. */
    static void lastBlow(GolemWaking waking, BlockPos at) {
        ServerLevel level = waking.level();
        Vec3 middle = Vec3.atCenterOf(at);
        level.sendParticles(ParticleTypes.CRIT, middle.x, middle.y, middle.z, 14, 0.45, 0.45, 0.45, 0.2);
        if (isSnow(waking)) {
            sound(level, middle, SoundEvents.SNOW_BREAK, 1F, 0.8F);
            return;
        }
        sound(level, middle, SoundEvents.ANVIL_LAND, 0.35F, 1.5F);
        sound(level, middle, SoundEvents.METAL_HIT, 1F, 0.8F);
    }

    private static boolean isSnow(GolemWaking waking) {
        return waking.statue().kind() == GolemKind.SNOW;
    }

    private static boolean isIron(GolemWaking waking) {
        return waking.statue().kind() == GolemKind.IRON;
    }

    /** As high as the magic climbs, and half as wide as what stands there. */
    private static double tall(GolemWaking waking) {
        return waking.statue().kind().head().up + 0.9;
    }

    private static double wide(GolemWaking waking) {
        return waking.statue().kind() == GolemKind.COPPER ? 0.4 : 0.7;
    }

    private static Vec3 face(GolemWaking waking) {
        var front = waking.statue().front();
        return waking.middle().add(front.getStepX() * 0.55, waking.statue().kind().head().up + 0.5, front.getStepZ() * 0.55);
    }

    // =========================================================================
    // The Druid
    // =========================================================================

    private static void druid(ServerLevel level, GolemWaking waking, int clock) {
        NpcEntity druid = waking.caster();
        Vec3 base = waking.middle(), from = druid.position();
        RandomSource random = level.random;
        if (clock == 20) sound(level, from, SoundEvents.ROOTED_DIRT_BREAK, 0.9F, 0.7F);
        if (clock == 24 || clock == 40) sound(level, from, SoundEvents.BONE_MEAL_USE, 0.8F, 0.7F);
        if (clock >= 20 && clock <= WakingClock.REACHES_FEET) {
            // Three roots run along the ground, each its own way, and meet at the statue's feet.
            double along = (clock - 20) / (double) (WakingClock.REACHES_FEET - 20);
            Vec3 way = base.subtract(from), across = new Vec3(-way.z, 0, way.x).normalize();
            for (int root = -1; root <= 1; root++) {
                double bend = Math.sin(along * Math.PI) * root * 0.7 + Math.sin(along * 9 + root * 2) * 0.09;
                Vec3 at = from.add(way.scale(0.2 + along * 0.62)).add(across.scale(bend));
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (root == 0 ? Blocks.ROOTED_DIRT : Blocks.MOSS_BLOCK).defaultBlockState()),
                        at.x, at.y + 0.05, at.z, 2, 0.04, 0.02, 0.04, 0);
                if (clock % 3 == 0) level.sendParticles(LEAF, at.x, at.y + 0.1, at.z, 1, 0.03, 0.03, 0.03, 0);
            }
        }
        if (clock > WakingClock.REACHES_FEET && clock < WakingClock.SWAP) {
            double up = WakingClock.climbed(clock) * tall(waking);
            // Two shoots wind up round it, leaves at their tips.
            for (int shoot = 0; shoot < 2; shoot++) {
                double turn = clock * 0.19 + shoot * Math.PI, wide = waking.statue().kind() != GolemKind.COPPER && up > 1 && up < 2.05 ? 1.25 : 0.8;
                Vec3 at = base.add(Math.cos(turn) * wide, up, Math.sin(turn) * wide);
                level.sendParticles(MOSS, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
                if (clock % 2 == 0) level.sendParticles(LEAF, at.x, at.y + 0.08, at.z, 1, 0.05, 0.05, 0.05, 0);
                if (clock % 6 == shoot * 3) leaf(level, at);
            }
            if (clock % 4 == 0) fromHand(level, waking, clock, clock % 8 == 0, LEAF, base.add(0, up, 0));
            if (clock % 14 == 0) sound(level, base.add(0, up, 0), SoundEvents.AZALEA_LEAVES_PLACE, 0.8F, 0.75F + 0.5F * WakingClock.climbed(clock));
            if (clock % 22 == 0) sound(level, base.add(0, up, 0), SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 0.6F + 0.6F * WakingClock.climbed(clock));
        }
        if (clock > WakingClock.SWAP && clock < WakingClock.SWAP + 50 && clock % 2 == 0) {
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, base.x + (random.nextDouble() - 0.5) * 3, base.y + tall(waking) + 0.5, base.z + (random.nextDouble() - 0.5) * 3,
                    1, 0, 0, 0, 0);
        }
    }

    private static void leaf(ServerLevel level, Vec3 at) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState()), at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0);
    }

    // =========================================================================
    // The Mage
    // =========================================================================

    private static void mage(ServerLevel level, GolemWaking waking, int clock) {
        Vec3 base = waking.middle();
        Vec3 right = WakingMoves.hand(waking.caster(), waking.waker(), clock, true), left = WakingMoves.hand(waking.caster(), waking.waker(), clock, false);
        Vec3 between = right.add(left).scale(0.5);
        if (clock < 50) {
            // Letters fly in from all round to between the hands (Minecraft's own enchanting letters end 1.2 lower).
            if (clock % 2 == 0) {
                double turn = level.random.nextDouble() * Math.PI * 2, far = 1.4 + level.random.nextDouble();
                level.sendParticles(ParticleTypes.ENCHANT, between.x, between.y + 1.2, between.z, 0,
                        Math.cos(turn) * far, level.random.nextDouble() - 1.2, Math.sin(turn) * far, 1);
            }
            if (clock % 4 == 0) level.sendParticles(ARCANE, between.x, between.y, between.z, 1 + clock / 20, 0.07, 0.07, 0.07, 0);
            if (clock % 16 == 8) sound(level, between, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 0.7F + clock / 80F);
        } else if (clock <= WakingClock.REACHES_FEET + 8) {
            // Low over the ground to the statue's feet.
            if (clock == 50) sound(level, between, SoundEvents.ILLUSIONER_CAST_SPELL, 0.8F, 1.2F);
            double along = Mth.clamp((clock - 50) / (double) (WakingClock.REACHES_FEET - 50), 0, 1);
            Vec3 at = between.lerp(base.add(0, 0.15, 0), along).add(0, -Math.sin(along * Math.PI) * 0.35, 0);
            level.sendParticles(ARCANE, at.x, at.y, at.z, 5, 0.06, 0.06, 0.06, 0);
            level.sendParticles(PALE, at.x, at.y, at.z, 2, 0.03, 0.03, 0.03, 0);
        }
        if (clock > WakingClock.REACHES_FEET && clock < WakingClock.SWAP) {
            double up = WakingClock.climbed(clock) * tall(waking), wide = waking.statue().kind() != GolemKind.COPPER && up > 1 && up < 2.05 ? 1.7 : 1.0;
            if (clock >= WakingClock.REACHES_TOP) wide *= 1 - 0.8 * (clock - WakingClock.REACHES_TOP) / (double) (WakingClock.SWAP - WakingClock.REACHES_TOP);
            // A square turning ring, corner by corner: built, not grown.
            for (int corner = 0; corner < 4; corner++) {
                double turn = corner * Math.PI / 2 + clock * 0.06, slide = clock % 10 / 10.0, next = turn + Math.PI / 2;
                double x = Mth.lerp(slide, Math.cos(turn), Math.cos(next)) * wide, z = Mth.lerp(slide, Math.sin(turn), Math.sin(next)) * wide;
                level.sendParticles(corner % 2 == 0 ? ARCANE : PALE, base.x + x, base.y + up, base.z + z, 1, 0, 0, 0, 0);
            }
            if (clock % 3 == 0) fromHand(level, waking, clock, clock % 6 == 0, ARCANE, base.add(0, up, 0));
            if (clock % 12 == 0) sound(level, base.add(0, up, 0), SoundEvents.AMETHYST_BLOCK_CHIME, 1F, 0.5F + 1.1F * WakingClock.climbed(clock));
            if (clock == 90 || clock == 125) sound(level, base, SoundEvents.ENCHANTMENT_TABLE_USE, 0.7F, clock == 90 ? 0.7F : 0.95F);
        }
        if (clock > WakingClock.SWAP && clock < WakingClock.SWAP + 40 && clock % 5 == 0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, base.x, base.y + tall(waking) * 0.55, base.z, 3, wide(waking), tall(waking) * 0.28, wide(waking), 0.05);
        }
    }

    /** A mote on its way from one of the hands to the statue. */
    private static void fromHand(ServerLevel level, GolemWaking waking, int clock, boolean right, ParticleOptions colour, Vec3 to) {
        Vec3 hand = WakingMoves.hand(waking.caster(), waking.waker(), clock, right);
        for (int i = 0; i < 4; i++) {
            Vec3 at = hand.lerp(to, (i + (clock % 12) / 12.0) / 5);
            level.sendParticles(colour, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
        }
    }

    // =========================================================================
    // The golem is there
    // =========================================================================

    private static void awake(ServerLevel level, GolemWaking waking) {
        Vec3 middle = waking.middle().add(0, tall(waking) / 2, 0);
        double across = wide(waking), up = tall(waking) * 0.3;
        boolean mage = waking.waker() == GolemWaker.MAGE;
        sound(level, middle, isSnow(waking) ? SoundEvents.SNOW_GOLEM_AMBIENT : isIron(waking) ? SoundEvents.IRON_GOLEM_REPAIR : SoundEvents.COPPER_BULB_TURN_ON, 1F, 0.6F);
        if (isSnow(waking)) {
            sound(level, middle, SoundEvents.SNOW_BREAK, 1.2F, 0.7F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), middle.x, middle.y - 0.4, middle.z, 50, 0.45, 0.7, 0.45, 0.12);
            level.sendParticles(ParticleTypes.SNOWFLAKE, middle.x, middle.y, middle.z, 30, 0.6, 0.8, 0.6, 0.05);
        }
        if (mage) {
            sound(level, middle, SoundEvents.TRIDENT_THUNDER.value(), 0.25F, 1.7F);
            sound(level, middle, SoundEvents.AMETHYST_CLUSTER_BREAK, 1F, 0.7F);
            level.sendParticles(ARCANE, middle.x, middle.y, middle.z, 50, across * 1.1, up, across * 1.1, 0);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, middle.x, middle.y, middle.z, 30, across * 0.7, up, across * 0.7, 0.35);
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.AMETHYST_SHARD)), middle.x, middle.y, middle.z, 14, across * 0.7, up * 0.8, across * 0.7, 0.12);
        } else {
            sound(level, middle, SoundEvents.FLOWERING_AZALEA_BREAK, 1F, 0.7F);
            sound(level, middle, SoundEvents.MOSS_BREAK, 1F, 0.6F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), middle.x, middle.y, middle.z, 40, across * 0.85, up, across * 0.85, 0.1);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, middle.x, middle.y, middle.z, 22, across * 1.3, up * 1.15, across * 1.3, 0);
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, middle.x, middle.y + tall(waking) * 0.6, middle.z, 24, across * 1.5, 0.3, across * 1.5, 0);
        }
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
