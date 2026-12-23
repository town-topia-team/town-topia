package com.alex.test.entity.merchant;

import com.alex.test.entity.MiniMerchantPreview;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Walks a merchant inside his stall tile by tile ({@link MiniMerchantPreview#stepTarget}): straight at each tile's
 * middle in turn, never by the path finder, so he keeps to the tiles his stroll chose and off his goods. The merchant
 * drops each tile once he is within 0.4 blocks of it; a walk that runs past the limit is dropped there.
 */
public final class StallWalkGoal extends Goal {

    private final MiniMerchantPreview merchant;
    private int ticks;

    public StallWalkGoal(MiniMerchantPreview merchant) {
        this.merchant = merchant;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return merchant.stepTarget() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        ticks = 0;
        merchant.getNavigation().stop();
    }

    @Override
    public void stop() {
        merchant.getMoveControl().setWantedPosition(merchant.getX(), merchant.getY(), merchant.getZ(), 0);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Vec3 to = merchant.stepTarget();
        if (to == null) return;
        if (++ticks > StallRoutine.WALK_LIMIT_TICKS) {
            merchant.dropStroll();
            ticks = 0;
            return;
        }
        merchant.getMoveControl().setWantedPosition(to.x, merchant.getY(), to.z, merchant.walkModifier());
    }
}
