package com.alex.test.client;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantStock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * A merchant's stock drawn at his item spots ({@code x_spot_N}) while they show: on him while he unpacks and packs
 * up, on his stall display while it stands. What lies there is his {@link com.alex.test.entity.merchant.StallMerchant#wareIds}:
 * the real merchant's wares (a sold-out spot empty, project 2 R8), the test figures' sample stock.
 *
 * <p>1.21.11 (GeckoLib 5): one per-bone draw on every spot bone. Its frame stands at the spot's pivot, where GeckoLib 4's
 * item layer moved to by itself.
 */
public final class MerchantStockLayer<T extends GeoAnimatable, R extends GeoRenderState> extends GeoRenderLayer<T, Void, R> {

    /** Whose stock a render state shows (GeckoLib 5 draws from the state, with no entity at hand). */
    private static final DataTicket<GeoAnimatable> OWNER = DataTicket.create("towntopia_stock_owner", GeoAnimatable.class);

    /** One item per id, made once. */
    private final Map<String, ItemStack> items = new HashMap<>();
    /** The spot bones per loaded model (a resource reload bakes new ones). */
    private final Map<BakedGeoModel, GeoBone[]> spotsByModel = new IdentityHashMap<>();
    private final Function<T, MerchantKind> kindOf;
    private final Function<T, List<String>> stockOf;

    public MerchantStockLayer(GeoRenderer<T, Void, R> renderer, Function<T, MerchantKind> kindOf, Function<T, List<String>> stockOf) {
        super(renderer);
        this.kindOf = kindOf;
        this.stockOf = stockOf;
    }

    @Override
    public void addRenderData(T animatable, @Nullable Void relatedObject, R renderState, float partialTick) {
        renderState.addGeckolibData(OWNER, animatable);
    }

    private GeoBone[] spots(BakedGeoModel model) {
        GeoBone[] known = spotsByModel.get(model);
        if (known != null) return known;
        List<GeoBone> found = new ArrayList<>();
        for (GeoBone bone : model.boneLookup().get().values())
            if (MerchantStock.spotNumber(bone.name()) >= 1) found.add(bone);
        if (spotsByModel.size() > 64) spotsByModel.clear();     // models of past reloads
        known = found.toArray(new GeoBone[0]);
        spotsByModel.put(model, known);
        return known;
    }

    /**
     * Whether a bone's own things draw now: not hidden itself, and under no bone that hides what hangs on it. GeckoLib 4
     * never came to a bone under a hidden one; a GeckoLib 5 per-bone draw is asked for by bone, so it is checked here.
     * Only inside a per-bone draw (the model is posed there).
     */
    static boolean shows(GeoBone bone) {
        if (GeoCompat.isHidden(bone)) return false;
        for (GeoBone up = bone.parent(); up != null; up = up.parent())
            if (up.frameSnapshot != null && up.frameSnapshot.areChildrenHidden()) return false;
        return true;
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<R> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<R>> consumer) {
        if (!renderPassInfo.willRender()) return;
        @SuppressWarnings("unchecked")
        T animatable = (T) renderPassInfo.renderState().getGeckolibData(OWNER);
        if (animatable == null) return;
        List<String> stock = stockOf.apply(animatable);
        if (stock == null) return;
        MerchantKind kind = kindOf.apply(animatable);
        for (GeoBone spot : spots(renderPassInfo.model())) {
            int n = MerchantStock.spotNumber(spot.name());
            if (n > stock.size() || stock.get(n - 1).isEmpty()) continue;
            ItemStack item = items.computeIfAbsent(stock.get(n - 1),
                    id -> new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))));
            if (item.isEmpty()) continue;
            consumer.accept(spot, (pass, bone, renderTasks) -> {
                if (!shows(bone)) return;
                PoseStack pose = pass.poseStack();
                pose.pushPose();
                // GeckoLib 4's item layer turned the stack by the bone's own turn once more (the frame already carried
                // it); the spots were placed with that, so it is kept.
                GeoCompat.optionalRotateZYX(pose, GeoCompat.rotZ(bone), GeoCompat.rotY(bone), GeoCompat.rotX(bone));
                submitLying(pose, renderTasks, animatable, kind, n, item, pass.cameraState().initialized,
                        pass.packedLight(), pass.packedOverlay());
                pose.popPose();
            });
        }
    }

    /**
     * Lies the item flat on the cloth or chest floor, its top toward him (upright to a customer), as wide as its spot
     * ({@link MerchantStock#itemWidthPx}): a neat row, not standing up and bobbing like a dropped item.
     * {@code inWorld}: drawn in the world, not in a screen's picture (only there the frame is told from the camera).
     */
    private void submitLying(PoseStack pose, SubmitNodeCollector renderTasks, T animatable, MerchantKind kind, int spot,
                             ItemStack stack, boolean inWorld, int light, int overlay) {
        float s = (float) (MerchantStock.itemWidthPx(kind, spot) / 16);
        pose.translate(0, s / 32 + 0.002F, 0);       // its underside on the spot (a flat item is 1/16 thick)
        if (inWorld && animatable instanceof Entity e) {     // where it lies, for its price line
            org.joml.Vector3f v = pose.last().pose().transformPosition(new org.joml.Vector3f());   // camera-relative
            net.minecraft.world.phys.Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().position();
            MerchantRugPrices.note(e, spot, cam.add(v.x(), v.y(), v.z()));
        }
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(s, s, s);
        if (animatable instanceof LivingEntity living) {
            GeoCompat.submitItem(pose, renderTasks, living, stack, ItemDisplayContext.FIXED, light, overlay);
            return;
        }
        // not a mob (his stall display): the item by itself, as GeckoLib 4's layer drew it for such an owner
        Minecraft mc = Minecraft.getInstance();
        ItemStackRenderState state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.FIXED, mc.level, null,
                animatable instanceof Entity e ? e.getId() : 0);
        state.submit(pose, renderTasks, light, overlay, 0);
    }
}
