package com.alex.test.client;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantStock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A merchant's stock drawn at his item spots ({@code x_spot_N}) while they show: on him while he unpacks and packs
 * up, on his stall display while it stands. What lies there is his {@link com.alex.test.entity.merchant.StallMerchant#wareIds}:
 * the real merchant's wares (a sold-out spot empty, project 2 R8), the test figures' sample stock.
 */
public final class MerchantStockLayer<T extends GeoAnimatable> extends BlockAndItemGeoLayer<T> {

    /** One item per id, made once. */
    private final Map<String, ItemStack> items = new HashMap<>();
    private final Function<T, MerchantKind> kindOf;
    private final Function<T, List<String>> stockOf;

    public MerchantStockLayer(GeoRenderer<T> renderer, Function<T, MerchantKind> kindOf, Function<T, List<String>> stockOf) {
        super(renderer);
        this.kindOf = kindOf;
        this.stockOf = stockOf;
    }

    @Override
    protected ItemStack getStackForBone(GeoBone bone, T animatable) {
        if (bone.isHidden()) return null;
        int n = MerchantStock.spotNumber(bone.getName());
        if (n < 1) return null;
        List<String> stock = stockOf.apply(animatable);
        if (stock == null || n > stock.size() || stock.get(n - 1).isEmpty()) return null;
        ItemStack item = items.computeIfAbsent(stock.get(n - 1),
                id -> new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(id))));
        return item.isEmpty() ? null : item;
    }

    @Override
    protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, T animatable) {
        return ItemDisplayContext.FIXED;
    }

    /**
     * Lies the item flat on the cloth or chest floor, its top toward him (upright to a customer), as wide as its spot
     * ({@link MerchantStock#itemWidthPx}): a neat row, not standing up and bobbing like a dropped item.
     */
    @Override
    protected void renderStackForBone(PoseStack pose, GeoBone bone, ItemStack stack, T animatable,
                                      MultiBufferSource buffers, float partialTick, int light, int overlay) {
        float s = (float) (MerchantStock.itemWidthPx(kindOf.apply(animatable), MerchantStock.spotNumber(bone.getName())) / 16);
        pose.translate(0, s / 32 + 0.002F, 0);       // its underside on the spot (a flat item is 1/16 thick)
        if (animatable instanceof net.minecraft.world.entity.Entity e) {     // where it lies, for its price line
            org.joml.Vector3f v = ViewFrame.toWorld(pose.last().pose().transformPosition(new org.joml.Vector3f()));   // camera-relative
            net.minecraft.world.phys.Vec3 cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            MerchantRugPrices.note(e, MerchantStock.spotNumber(bone.getName()), cam.add(v.x(), v.y(), v.z()));
        }
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(s, s, s);
        super.renderStackForBone(pose, bone, stack, animatable, buffers, partialTick, light, overlay);
    }
}
