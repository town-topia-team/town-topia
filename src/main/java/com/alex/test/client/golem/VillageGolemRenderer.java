package com.alex.test.client.golem;

import com.alex.test.ClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.IronGolemRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * Draws every iron golem as Minecraft's own, but with joints and TownTopia's moves, or, with the switch in the client settings off, exactly as
 * Minecraft does. The golem itself stays Minecraft's.
 */
public final class VillageGolemRenderer extends GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> {

    private final IronGolemRenderer vanilla;
    private final GolemPartsLayer parts;

    public VillageGolemRenderer(EntityRendererProvider.Context context) {
        super(context, new VillageGolemModel(), new VillageGolemAnimatable());
        vanilla = new IronGolemRenderer(context);
        parts = new GolemPartsLayer(this, context.getModelSet());
        vanilla.addLayer(new VanillaGolemMarks(vanilla, parts, context.getBlockRenderDispatcher()));
        shadowRadius = 0.7F;
        addRenderLayer(new GolemMarksLayer(this));
        addRenderLayer(new GolemSeamsLayer(this));
        addRenderLayer(new GolemCracksLayer(this));
        addRenderLayer(new GolemPlatesLayer(this));
        addRenderLayer(parts);
        addRenderLayer(new GolemFlowerLayer(this, context.getBlockRenderDispatcher()));
        addRenderLayer(new GolemLogLayer(this, context.getBlockRenderDispatcher(), parts));
    }

    @Override
    public void render(IronGolem golem, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        if (isStillAStatue(golem)) return;
        parts.standsAt(poseStack);
        if (ClientConfig.newGolemLook()) super.render(golem, yaw, partialTick, poseStack, buffers, light);
        else {
            // Its moves are not drawn, but end all the same: the one on its shoulder goes by them.
            GolemMotion.of(golem).tick(golem);
            vanilla.render(golem, yaw, partialTick, poseStack, buffers, light);
        }
    }

    /** A woken golem reaches the client a moment before its blocks go: drawn inside them, black pieces of it would stick out. */
    private static boolean isStillAStatue(IronGolem golem) {
        if (golem.tickCount > 10) return false;
        BlockPos in = BlockPos.containing(golem.getX(), golem.getY() + 0.5, golem.getZ());
        return golem.level().getBlockState(in).isSolidRender(golem.level(), in);
    }

    @Override
    protected int getBlockLightLevel(IronGolem golem, BlockPos at) {
        return super.getBlockLightLevel(golem, outOfTheWall(golem, at));
    }

    @Override
    protected int getSkyLightLevel(IronGolem golem, BlockPos at) {
        return super.getSkyLightLevel(golem, outOfTheWall(golem, at));
    }

    /** Minecraft lights it by its eyes. Ducked under a door they are up in the wall, where it is pitch dark. */
    private static BlockPos outOfTheWall(IronGolem golem, BlockPos at) {
        BlockPos lit = at;
        while (lit.getY() > golem.getBlockY() && golem.level().getBlockState(lit).isSolidRender(golem.level(), lit)) lit = lit.below();
        return lit;
    }

    /** It comes apart where it stands (its crumble move) instead of tipping over. */
    @Override
    protected float getDeathMaxRotation(VillageGolemAnimatable animatable) {
        return 0.0F;
    }
}
