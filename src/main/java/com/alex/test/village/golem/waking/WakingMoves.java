package com.alex.test.village.golem.waking;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.animation.WakingHands;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemWaker;
import net.minecraft.world.phys.Vec3;

/** What the villagers play in a waking, and where the caster's hands are at each moment of it. */
final class WakingMoves {

    private WakingMoves() {}

    /** The caster's clip by whose magic it is; NONE is the Sculptor's. All as long as the scene. */
    static VillagerAnimationState of(GolemWaker who) {
        return switch (who) {
            case MAGE -> VillagerAnimationState.MAGE_WAKING;
            case DRUID -> VillagerAnimationState.DRUID_WAKING;
            case NONE -> VillagerAnimationState.SCULPTOR_WAKING;
        };
    }

    /** The Sculptor taps the pumpkin, and that of a copper golem sits a block lower. */
    static VillagerAnimationState sculptorOf(GolemKind kind) {
        return kind == GolemKind.COPPER ? VillagerAnimationState.SCULPTOR_WAKING_LOW : VillagerAnimationState.SCULPTOR_WAKING;
    }

    /** One hand in the world, where the clip has it at this tick of the scene. */
    static Vec3 hand(NpcEntity caster, GolemWaker who, float clock, boolean right) {
        float[] fist = WakingHands.at(of(who), right, clock / 20f);
        double ahead = fist[0], side = fist[1], up = fist[2];
        double yaw = Math.toRadians(caster.yBodyRot), x = -Math.sin(yaw), z = Math.cos(yaw);
        return caster.position().add(x * ahead - z * side, up, z * ahead + x * side);
    }
}
