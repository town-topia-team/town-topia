package com.alex.test.client.golem;

import com.alex.test.network.GolemStatePayload;
import com.google.common.collect.MapMaker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Map;

/** What the server told this player about each village golem ({@link GolemStatePayload}). */
public final class GolemStates {

    private static final Map<IronGolem, GolemStatePayload> KNOWN = new MapMaker().weakKeys().makeMap();

    private GolemStates() {}

    public static void apply(GolemStatePayload state) {
        if (Minecraft.getInstance().level == null
                || !(Minecraft.getInstance().level.getEntity(state.entityId()) instanceof IronGolem golem)) return;
        GolemStatePayload before = KNOWN.put(golem, state);
        GolemMotion.of(golem).follow(golem, before, state);
    }

    @Nullable
    static GolemStatePayload of(IronGolem golem) {
        return KNOWN.get(golem);
    }

    /** The wood it carries, lying on its side. */
    static BlockState log(IronGolem golem) {
        GolemStatePayload state = KNOWN.get(golem);
        ResourceLocation id = state == null || state.log().isEmpty() ? null : ResourceLocation.tryParse(state.log());
        net.minecraft.world.level.block.Block wood = id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.get(id);
        BlockState log = (wood == Blocks.AIR ? Blocks.OAK_LOG : wood).defaultBlockState();
        return log.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)
                ? log.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X) : log;
    }

    /** The flower it gives; a poppy where the server sent none, as in Minecraft. */
    static BlockState flower(IronGolem golem) {
        GolemStatePayload state = KNOWN.get(golem);
        ResourceLocation id = state == null || state.flower().isEmpty() ? null : ResourceLocation.tryParse(state.flower());
        return id != null && BuiltInRegistries.ITEM.get(id) instanceof BlockItem item ? item.getBlock().defaultBlockState()
                : Blocks.POPPY.defaultBlockState();
    }
}
