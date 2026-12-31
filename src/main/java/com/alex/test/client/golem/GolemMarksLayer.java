package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.GolemStatePayload;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.GolemWaker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What its waker's magic left on a golem: moss of a Druid, purple lines a Mage cut. And what the one left who lent a hand with it:
 * an Enchanter's runes, a Cleric's heart, a Bard's ribbon (a Blacksmith's plates: {@link GolemPlatesLayer}). Only the marks are in our pictures, the
 * skin under them stays the game's (or the resource pack's). A golem nobody woke has none. The old one from the ground has chipped
 * edges and moss in its joints under all of that. Made by {@code tools/golem/GolemLooks}.
 */
final class GolemMarksLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    private static final ResourceLocation DRUID = marks("druid"), MAGE = marks("mage"),
            ENCHANTER = marks("enchanter"), CLERIC = marks("cleric"), BARD = marks("bard"), ANCIENT = marks("ancient");

    /** The signs of the rune fists, as far as they are cut: lit from within, their own dots only. */
    private static final ResourceLocation[] RUNES = {null, null, marks("runes_2"), marks("runes_3")};

    @Nullable
    static ResourceLocation runes(IronGolem golem) {
        return RUNES[GolemPartsLayer.stage(GolemStates.of(golem), GolemUpgrade.RUNES)];
    }

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;

    GolemMarksLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer) {
        super(renderer);
        golems = renderer;
    }

    private static ResourceLocation marks(String whose) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/golem/golem_" + whose + ".png");
    }

    /** The marks on this golem: its age, over that the waker's, then the helper's. */
    static List<ResourceLocation> of(IronGolem golem) {
        GolemStatePayload state = GolemStates.of(golem);
        if (state == null) return List.of();
        ResourceLocation waker = state.waker() == GolemWaker.DRUID.ordinal() ? DRUID : state.waker() == GolemWaker.MAGE.ordinal() ? MAGE : null;
        ResourceLocation helper = state.helper() == GolemHelper.ENCHANTER.ordinal() ? ENCHANTER : state.helper() == GolemHelper.CLERIC.ordinal() ? CLERIC
                : state.helper() == GolemHelper.BARD.ordinal() ? BARD : null;
        if (state.ancient()) return java.util.stream.Stream.of(ANCIENT, waker, helper).filter(java.util.Objects::nonNull).toList();
        if (waker == null) return helper == null ? List.of() : List.of(helper);
        return helper == null ? List.of(waker) : List.of(waker, helper);
    }

    @Override
    public void render(PoseStack poseStack, VillageGolemAnimatable animatable, BakedGeoModel body, RenderType renderType,
                       MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || golem.isInvisible()) return;
        for (ResourceLocation marks : of(golem)) {
            RenderType type = RenderType.entityCutoutNoCull(marks);
            getRenderer().reRender(body, poseStack, buffers, animatable, type, buffers.getBuffer(type), partialTick, light, overlay, -1);
        }
        ResourceLocation runes = runes(golem);
        if (runes == null) return;
        RenderType type = RenderType.entityCutoutNoCull(runes);
        getRenderer().reRender(body, poseStack, buffers, animatable, type, buffers.getBuffer(type), partialTick, LightTexture.FULL_BRIGHT, overlay, -1);
    }
}
