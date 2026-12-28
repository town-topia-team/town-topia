package com.alex.test.mixin;

import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemRule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every way of making an iron or a snow golem (by hand, a dispenser, shears on the pumpkin, a piston, a command) ends here, once the
 * pumpkin is down. In a village the shape stays blocks ({@link GolemRule}). Snow golems are what
 * Minecraft looks for first. Start-of-method hook only (see this folder's notes).
 */
@Mixin(CarvedPumpkinBlock.class)
public abstract class CarvedPumpkinGolemMixin {

    @Shadow
    private BlockPattern getOrCreateSnowGolemFull() { throw new AssertionError(); }

    @Shadow
    private BlockPattern getOrCreateIronGolemFull() { throw new AssertionError(); }

    @Inject(method = "trySpawnGolem", at = @At("HEAD"), cancellable = true)
    private void towntopia$golemStaysStatue(Level level, BlockPos pos, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server)) return;
        // What stands under this pumpkin first: Minecraft also looks two blocks round it and may find a neighbour.
        GolemKind own = GolemRule.kindUnder(server, pos);
        if (own != null) {
            if (GolemRule.staysBlocks(server, own, pos, pos, pos.below(own == GolemKind.COPPER ? 1 : 2))) {
                ci.cancel();
                return;
            }
            // Free to live, just outside a border: Minecraft may still find a neighbour that stands inside.
        }
        BlockPattern.BlockPatternMatch snow = getOrCreateSnowGolemFull().find(level, pos);
        if (snow != null) {
            if (GolemRule.staysBlocks(server, GolemKind.SNOW, pos, snow.getBlock(0, 0, 0).getPos(), snow.getBlock(0, 2, 0).getPos())) ci.cancel();
            return;
        }
        BlockPattern.BlockPatternMatch iron = getOrCreateIronGolemFull().find(level, pos);
        if (iron != null && GolemRule.staysBlocks(server, GolemKind.IRON, pos, iron.getBlock(1, 0, 0).getPos(), iron.getBlock(1, 2, 0).getPos())) ci.cancel();
    }
}
