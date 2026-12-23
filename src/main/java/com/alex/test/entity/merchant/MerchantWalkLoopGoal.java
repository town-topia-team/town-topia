package com.alex.test.entity.merchant;

import com.alex.test.entity.MiniMerchantPreview;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Walks a merchant figure: round a 4 x 4 block square from where the walk began (walk mode), or to the spot the
 * stall routine walks him to. Holds him still while a stop beat plays.
 */
public final class MerchantWalkLoopGoal extends Goal {

    private static final double SIDE = 4.0, NEAR = 0.6, LAST_STEP = 1.5;

    private final MiniMerchantPreview merchant;
    private Vec3 anchor;
    private int corner;

    public MerchantWalkLoopGoal(MiniMerchantPreview merchant) {
        this.merchant = merchant;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return merchant.mode() == MiniMerchantPreview.MODE_WALK || merchant.walkTarget() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        if (merchant.mode() == MiniMerchantPreview.MODE_WALK && anchor == null) anchor = merchant.position();
    }

    @Override
    public void stop() {
        merchant.getNavigation().stop();
        if (merchant.mode() != MiniMerchantPreview.MODE_WALK) anchor = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (merchant.stopped()) {
            merchant.getNavigation().stop();
            return;
        }
        Vec3 target = merchant.walkTarget();
        if (target == null) {
            if (anchor == null) anchor = merchant.position();
            target = cornerAt(corner);
            if (merchant.position().distanceToSqr(target.x, merchant.getY(), target.z) < NEAR * NEAR) {
                corner = (corner + 1) % 4;
                target = cornerAt(corner);
            }
        }
        double dx = target.x - merchant.getX(), dz = target.z - merchant.getZ();
        if (dx * dx + dz * dz < LAST_STEP * LAST_STEP) {
            // the path finder stops a block short; the last step is steered straight at the spot
            if (!merchant.getNavigation().isDone()) merchant.getNavigation().stop();
            merchant.getMoveControl().setWantedPosition(target.x, merchant.getY(), target.z, merchant.walkModifier());
        } else if (merchant.getNavigation().isDone() || merchant.tickCount % 20 == 0) {
            merchant.getNavigation().moveTo(merchant.getNavigation().createPath(
                    net.minecraft.core.BlockPos.containing(target), 0), merchant.walkModifier());
        }
    }

    private Vec3 cornerAt(int i) {
        double dx = i == 1 || i == 2 ? SIDE : 0, dz = i >= 2 ? SIDE : 0;
        return anchor.add(dx, 0, dz);
    }
}
