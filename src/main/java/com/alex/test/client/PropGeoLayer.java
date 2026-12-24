package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.cache.model.cuboid.GeoCube;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import javax.annotation.Nullable;

/**
 * A prop model drawn at a boxless locator bone of the villager rig: the bard's instruments (1.21.11 port).
 *
 * <p>Each prop is one bone of its own geo file, authored with its anchor at the origin, drawn rigidly at the
 * locator's pivot as the clip poses that locator (as on 1.21.1: GeckoLib's frame for the locator, then carried out to
 * its pivot). GeckoLib 5 hands a per-bone render exactly that frame. 1.21.11 submits geometry for later and batches it by
 * texture itself, so the 1.21.1 "note the pose, draw after the body" step ({@code DrawBatching}) is gone.
 */
public class PropGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    /**
     * One prop: drawn at {@code locator}, the cubes of {@code bone} in {@code model}, with {@code texture}, or with the
     * file {@code themed} has for the set its villager's skin comes from (the bards' instruments).
     */
    public record Prop(String locator, Identifier model, String bone, @Nullable Identifier texture,
                       @Nullable VillagerTheme.Prop themed) {

        /** A prop with one file for every villager. */
        public Prop(String locator, Identifier model, String bone, Identifier texture) {
            this(locator, model, bone, texture, null);
        }

        /** A prop a set of skins may paint again: drawn from the set of the villager it is drawn with. */
        public Prop(String locator, Identifier model, String bone, VillagerTheme.Prop texture) {
            this(locator, model, bone, null, texture);
        }
    }

    private final List<Prop> props;
    private final Predicate<NpcEntity> shown;

    public PropGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer, Predicate<NpcEntity> shown, Prop... props) {
        super(renderer);
        this.props = List.of(props);
        this.shown = shown;
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        NpcEntity npc = VillagerRenderData.entity(renderPassInfo.renderState());
        if (npc == null || npc.isInvisible() || !shown.test(npc)) return;
        for (Prop prop : props) {
            GeoBone locator = GeoCompat.bone(renderPassInfo.model(), prop.locator());
            BakedGeoModel propModel = GeoCompat.model(prop.model());
            GeoBone part = propModel == null ? null : GeoCompat.bone(propModel, prop.bone());
            if (locator == null || part == null) continue;
            List<GeoCube> cubes = GeoCompat.cubes(part);
            Identifier texture = prop.themed() != null
                    ? prop.themed().forSkin(getTextureResource(renderPassInfo.renderState())) : prop.texture();
            if (texture == null) continue;
            consumer.accept(locator, (pass, bone, renderTasks) -> GeoCompat.submitCubes(renderTasks, pass.poseStack(),
                    RenderTypes.entityCutout(texture), cubes, pass.packedLight(), OverlayTexture.NO_OVERLAY,
                    0xFFFFFFFF));
        }
    }
}
