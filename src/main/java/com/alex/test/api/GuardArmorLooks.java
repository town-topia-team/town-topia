package com.alex.test.api;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Which guard armour textures another mod's armour wears on TownTopia's villagers.
 *
 * <p>Most mods need nothing here. Guard armour is drawn with one model per skin set ("look"), and a piece looks for
 * its texture at
 * <pre>{@code <namespace>:textures/entity/armor/<look>/<material>_<piece>.png}</pre>
 * where {@code <material>} is the path of the armour's {@link ArmorMaterial} id, {@code <piece>} is
 * {@code helmet}, {@code chestplate}, {@code leggings} or {@code boots}, and {@code <namespace>} is tried as the
 * material's namespace, then the armour item's, then {@code towntopia}. So a mod with the material
 * {@code mymod:bronze} that ships {@code assets/mymod/textures/entity/armor/patrol/bronze_chestplate.png} gets a
 * Patrol bronze chestplate with no code. An optional {@code bronze_chestplate_overlay.png} is drawn over it
 * untinted, as leather's studs are; a dyeable item tints the plate with its dye. The looks are
 * {@code patrol}, {@code patrol_captain}, {@code constable}, {@code horse_guard}, {@code bobby},
 * {@code life_guard}, {@code footman} and {@code footman_captain}; the textures are 64x64 and use the same layout as
 * TownTopia's own {@code iron_*} files for that look, so those are the template to paint over. A piece with no such
 * texture is drawn with the armour's own (vanilla-style) armour texture, fitted to the villager.
 *
 * <p>When the texture names do not match the material's name (one material for several looks, or textures per
 * item), register the name to use here, once, at client setup:
 * <pre>{@code
 * GuardArmorLooks.registerMaterial(ResourceLocation.parse("mymod:bronze"), ResourceLocation.parse("mymod:old_bronze"));
 * GuardArmorLooks.registerItem(MyItems.CROWN.get(), ResourceLocation.parse("mymod:crown"));
 * }</pre>
 * The second makes the crown look for {@code mymod:textures/entity/armor/<look>/crown_helmet.png}. An item's
 * registration comes before its material's. Safe to call on a dedicated server (nothing is drawn there).
 */
public final class GuardArmorLooks {

    private static final Map<ResourceLocation, ResourceLocation> BY_MATERIAL = new ConcurrentHashMap<>();
    private static final Map<Item, ResourceLocation> BY_ITEM = new ConcurrentHashMap<>();
    /** Bumped on every registration, so the renderer looks its textures up again. */
    private static final AtomicInteger CHANGES = new AtomicInteger();

    private GuardArmorLooks() {}

    /**
     * Armour of this material looks for {@code <textures namespace>:textures/entity/armor/<look>/<textures path>_<piece>.png}.
     */
    public static void registerMaterial(ResourceLocation material, ResourceLocation textures) {
        if (material == null || textures == null) return;
        BY_MATERIAL.put(material, textures);
        CHANGES.incrementAndGet();
    }

    /** The same, by the material's holder (a registered material only). */
    public static void registerMaterial(Holder<ArmorMaterial> material, ResourceLocation textures) {
        if (material == null) return;
        material.unwrapKey().ifPresent(key -> registerMaterial(key.location(), textures));
    }

    /** This one armour item looks for {@code <textures namespace>:textures/entity/armor/<look>/<textures path>_<piece>.png}. */
    public static void registerItem(ItemLike item, ResourceLocation textures) {
        if (item == null || textures == null) return;
        BY_ITEM.put(item.asItem(), textures);
        CHANGES.incrementAndGet();
    }

    /** The texture name registered for this item, or null. */
    @Nullable
    public static ResourceLocation forItem(Item item) {
        return BY_ITEM.get(item);
    }

    /** The texture name registered for this material, or null. */
    @Nullable
    public static ResourceLocation forMaterial(@Nullable ResourceLocation material) {
        return material == null ? null : BY_MATERIAL.get(material);
    }

    /** Goes up by one with every registration. */
    public static int changes() {
        return CHANGES.get();
    }
}
