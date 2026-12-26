package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Client: which way a villager has to look to see somebody. */
public final class PlayerGlance {

    private PlayerGlance() {}

    /** How far round from its front {@code at} is, in degrees to its right. */
    public static float off(NpcEntity npc, Entity at) {
        float to = (float) Math.toDegrees(Math.atan2(at.getZ() - npc.getZ(), at.getX() - npc.getX())) - 90f;
        return Mth.wrapDegrees(to - (npc.isChairSeated() ? npc.yBodyRotO : npc.yBodyRot));
    }

    /** How far up it has to look to see {@code at}'s eyes. */
    static float up(NpcEntity npc, Entity at) {
        return up(npc, at, npc.getEyeY());
    }

    /** The same from a height of its own body: the shoulder's, for an arm. */
    static float up(NpcEntity npc, Entity at, double from) {
        double dx = at.getX() - npc.getX(), dz = at.getZ() - npc.getZ();
        return (float) Math.toDegrees(Math.atan2(at.getEyeY() - from, Math.max(0.5, Math.sqrt(dx * dx + dz * dz))));
    }
}
