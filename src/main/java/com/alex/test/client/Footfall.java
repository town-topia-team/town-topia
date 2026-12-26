package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/** Client: the sound of one footstep of a villager, as Minecraft plays a mob's (NpcEntity decides when: the foot it draws comes down). */
public final class Footfall {

    /** Minecraft's own reach of a sound this soft. */
    private static final double HEARD = 16.0;

    private Footfall() {}

    public static void play(NpcEntity npc, BlockPos under) {
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(npc.position()) > HEARD * HEARD) return;
        BlockState ground = npc.level().getBlockState(under);
        if (ground.isAir()) return;
        SoundType sound = ground.getSoundType(npc.level(), under, npc);
        npc.level().playLocalSound(npc.getX(), npc.getY(), npc.getZ(), sound.getStepSound(), npc.getSoundSource(),
                sound.getVolume() * 0.15F, sound.getPitch(), false);
    }
}
