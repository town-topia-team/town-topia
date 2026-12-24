package com.alex.test.animation;

import com.alex.test.entity.NpcEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import com.alex.test.util.Legacy;

/**
 * Client: what a lumberjack's moves show and sound besides his body ({@link LumberMove.Cue}): thunks and chips, cracks
 * that grow in the trunk with every blow, the creak, the leaves that rain down when it falls, a pat on the soil.
 * Only looks and noise on this computer: no block changes, nothing is sent.
 */
final class LumberSights {

    /** How far up the trunk its top is looked for, and how far from it leaves are taken from, in blocks. */
    private static final int CROWN_UP = 24, CROWN_OUT = 3;
    private static final int CROWN_TRIES = 90, CROWN_LEAVES = 36;
    private static final ParticleOptions DUST = Legacy.dust(new Vector3f(0.72f, 0.72f, 0.70f), 0.5f);

    private final NpcEntity npc;
    /** The two lowest logs, cracked (null: not); their crack numbers are this villager's alone. */
    private final BlockPos[] cracked = new BlockPos[2];
    /** Some of the crown, looked up as the trunk creaks: at the fall the server may have taken it already. */
    private final List<BlockPos> crown = new ArrayList<>();
    private BlockState crownLeaves;

    LumberSights(NpcEntity npc) {
        this.npc = npc;
    }

    void show(LumberShow.Moment moment) {
        LumberMove.Cue cue = moment.cue();
        Level level = npc.level();
        RandomSource random = npc.getRandom();
        Vec3 at = at(cue.right(), cue.up(), cue.ahead());
        float strength = cue.strength();
        switch (cue.kind()) {
            case 'H' -> {
                // deeper in, the trunk sounds lower
                sound(at, SoundEvents.WOOD_HIT, 0.55f + 0.2f * strength, 1.0f - 0.18f * moment.cut() + random.nextFloat() * 0.14f);
                chips(at, Math.round(8 * strength), 0.24);
                cracks(moment.cut());
            }
            case 'T' -> sound(at, SoundEvents.WOOD_HIT, 0.22f, 1.35f + random.nextFloat() * 0.1f);
            case 'K' -> {
                sound(at, SoundEvents.CHEST_OPEN, 0.5f, 0.5f);
                lookAtCrown();
                leaves(6);
            }
            case 'F' -> {
                cracks(0f);
                if (crownLeaves != null) {
                    SoundType leaf = crownLeaves.getSoundType();
                    sound(at.add(0, 2.5, 0), leaf.getBreakSound(), 1.0f, 0.6f);
                    sound(at.add(0, 1.5, 0), leaf.getBreakSound(), 0.8f, 0.8f);
                }
                leaves(CROWN_LEAVES);
                crown.clear();
                crownLeaves = null;
            }
            case 'C' -> chips(at, 2, 0.12);
            case 'S' -> sound(at, SoundEvents.WOOL_STEP, 0.25f, 1.3f);
            case 'B' -> {
                double yaw = Math.toRadians(npc.yBodyRot);
                for (int i = 0; i < 5; i++) {
                    level.addParticle(DUST, at.x + spread(0.12), at.y + spread(0.08), at.z + spread(0.12),
                            -Math.sin(yaw) * 0.5, 0.1, Math.cos(yaw) * 0.5);
                }
            }
            case 'A' -> sound(at, ground().getSoundType().getStepSound(), 0.3f, 0.8f);
            case 'D' -> {
                BlockState soil = ground(at);
                if (!soil.isAir()) burst(soil, at.add(0, 0.05, 0), 5, 0.08);
                sound(at, SoundEvents.ROOTED_DIRT_STEP, 0.45f, 0.9f + random.nextFloat() * 0.1f);
            }
            case 'P' -> sound(at, SoundEvents.GRASS_PLACE, 0.5f, 0.9f);
            default -> { }
        }
    }

    /** Cracks in the two lowest logs in front of him, this far through ({@code cut} 0: none). */
    void cracks(float cut) {
        if (cut <= 0f) {
            clear();
            return;
        }
        int stage = Math.max(0, Math.min(9, (int) (cut * 10f) - 1));
        BlockPos foot = trunkFoot();
        if (foot == null) return;
        for (int i = 0; i < cracked.length; i++) {
            BlockPos log = foot.above(i);
            if (!npc.level().getBlockState(log).is(BlockTags.LOGS)) continue;
            cracked[i] = log;
            npc.level().destroyBlockProgress(crackId(i), log, stage);
        }
    }

    /** Takes the cracks away again. */
    void clear() {
        for (int i = 0; i < cracked.length; i++) {
            if (cracked[i] == null) continue;
            npc.level().destroyBlockProgress(crackId(i), cracked[i], -1);
            cracked[i] = null;
        }
    }

    /** Minecraft keeps cracks by the breaker's entity id; far below zero no entity and no machine counts. */
    private int crackId(int i) {
        return Integer.MIN_VALUE + npc.getId() * 2 + i;
    }

    /** The trunk's log at his feet's height, straight ahead; null when there is none (a slope, a felled tree). */
    private BlockPos trunkFoot() {
        for (int ahead = 21; ahead <= 33; ahead += 6) {
            BlockPos pos = BlockPos.containing(at(0f, 2f, ahead));
            if (npc.level().getBlockState(pos).is(BlockTags.LOGS)) return pos;
        }
        return null;
    }

    /** Picks leaves out of the crown, for the fall. */
    private void lookAtCrown() {
        crown.clear();
        crownLeaves = null;
        BlockPos foot = trunkFoot();
        if (foot == null) return;
        Level level = npc.level();
        int top = 0;
        while (top < CROWN_UP && level.getBlockState(foot.above(top + 1)).is(BlockTags.LOGS)) top++;
        RandomSource random = npc.getRandom();
        for (int i = 0; i < CROWN_TRIES && crown.size() < CROWN_LEAVES; i++) {
            BlockPos pos = foot.offset(random.nextInt(2 * CROWN_OUT + 1) - CROWN_OUT, top + 1 - random.nextInt(5),
                    random.nextInt(2 * CROWN_OUT + 1) - CROWN_OUT);
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.LEAVES)) continue;
            crownLeaves = state;
            crown.add(pos);
        }
    }

    /** That many leaves let go of the crown and drift down. */
    private void leaves(int count) {
        if (crownLeaves == null) return;
        ParticleOptions leaf = new BlockParticleOption(ParticleTypes.BLOCK, crownLeaves);
        for (int i = 0; i < Math.min(count, crown.size()); i++) {
            BlockPos pos = crown.get(i);
            for (int n = 0; n < 2; n++) {
                npc.level().addParticle(leaf, pos.getX() + npc.getRandom().nextDouble(), pos.getY() + 0.1,
                        pos.getZ() + npc.getRandom().nextDouble(), spread(0.2), 0, spread(0.2));
            }
        }
    }

    /** Wood chips off the trunk at this point. */
    private void chips(Vec3 at, int count, double fling) {
        // the blade bites just into the bark: look a hair further along for the log, then half a block
        double yaw = Math.toRadians(npc.yBodyRot);
        for (double further = 0.1; further < 0.6; further += 0.4) {
            BlockState wood = npc.level().getBlockState(
                    BlockPos.containing(at.x - Math.sin(yaw) * further, at.y, at.z + Math.cos(yaw) * further));
            if (!wood.is(BlockTags.LOGS)) continue;
            burst(wood, at, count, fling);
            return;
        }
    }

    private void burst(BlockState of, Vec3 at, int count, double fling) {
        ParticleOptions bits = new BlockParticleOption(ParticleTypes.BLOCK, of);
        for (int i = 0; i < count; i++) {
            npc.level().addParticle(bits, at.x + spread(0.1), at.y + spread(0.16), at.z + spread(0.1),
                    spread(fling), npc.getRandom().nextDouble() * fling * 0.5, spread(fling));
        }
    }

    private void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        npc.level().playLocalSound(at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch, false);
    }

    private BlockState ground() {
        return npc.level().getBlockState(BlockPos.containing(npc.getX(), npc.getY() - 0.5, npc.getZ()));
    }

    private BlockState ground(Vec3 under) {
        return npc.level().getBlockState(BlockPos.containing(under.x, npc.getY() - 0.5, under.z));
    }

    private double spread(double width) {
        return (npc.getRandom().nextDouble() - 0.5) * width;
    }

    /** A point of his, in px from his feet as he faces the trunk, in the world. */
    private Vec3 at(float right, float up, float ahead) {
        double yaw = Math.toRadians(npc.yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
        double r = right / 16.0, a = ahead / 16.0;
        return new Vec3(npc.getX() - sin * a - cos * r, npc.getY() + up / 16.0, npc.getZ() + cos * a - sin * r);
    }
}
