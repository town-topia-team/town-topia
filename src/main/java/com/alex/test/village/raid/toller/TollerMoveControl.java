package com.alex.test.village.raid.toller;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;

/** An old man with a heavy staff: he comes round slowly, and only sets off once he faces about where he goes. */
final class TollerMoveControl extends MoveControl {

    private static final float TURN = 5.0F;
    /** Full pace this near his heading (degrees), treading on the spot from that far off it. */
    private static final float FULL_WITHIN = 25.0F, NONE_FROM = 75.0F;

    TollerMoveControl(Toller toller) {
        super(toller);
    }

    @Override
    public void tick() {
        boolean walking = operation == Operation.MOVE_TO;
        super.tick();
        if (!walking) return;
        double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
        if (dx * dx + dz * dz < MIN_SPEED_SQR) return;
        float off = Math.abs(Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90 - mob.getYRot()));
        if (off > FULL_WITHIN) mob.setSpeed(mob.getSpeed() * Mth.clamp((NONE_FROM - off) / (NONE_FROM - FULL_WITHIN), 0, 1));
    }

    @Override
    protected float rotlerp(float from, float to, float most) {
        return super.rotlerp(from, to, Math.min(most, TURN));
    }
}
