package com.alex.test.client;


import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.equipment.Equippable;
import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.cache.model.cuboid.GeoCube;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The villagers' own armor: whatever is in the head, chest, legs and feet slots,
 * drawn with the guard armor models instead of vanilla's.
 *
 * <p>Every skin set has its own, and a captain's differs from a guard's ({@link Look});
 * which set's a villager wears is {@link VillagerTheme#armorFor}. Models are
 * {@code geckolib/models/armor/<look>_<piece>.geo.json} and textures
 * {@code textures/entity/armor/<look>/<material>_<piece>.png}, all made by
 * {@code tools/armor/GuardArmor.java}. Each armor bone is drawn when the renderer reaches
 * the villager bone it rides on, in that bone's frame. Arm and leg pieces go
 * through {@link BentLimb#renderWorn} so they bend with the limb.
 *
 * <p>Leather is tinted by its dye and has an undyed overlay (studs, soles).
 * Enchanted pieces get the vanilla armor shimmer. Armor from other mods uses
 * the iron look.
 *
 * <p>Detail by size on screen ({@link DetailCull}): the pieces are built of panels
 * one model pixel thick, plus trims, rivets and straps that are one pixel across in
 * two directions. Far off, those trims are left out
 * ({@link #isTrim}); the panels never are, since they cover the villager underneath.
 * From mid range ({@link DetailCull#boxArmor}) each arm and leg piece is one plain box
 * ({@link ArmorFarModel}) that still bends with the limb; smaller still, those pieces are
 * drawn stiff ({@link BentLimb#renderWorn}).
 */
public class GuardArmorGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    private enum Piece {
        HELMET(EquipmentSlot.HEAD, "helmet"),
        CHESTPLATE(EquipmentSlot.CHEST, "chestplate"),
        LEGGINGS(EquipmentSlot.LEGS, "leggings"),
        BOOTS(EquipmentSlot.FEET, "boots");

        final EquipmentSlot slot;
        final String name;

        Piece(EquipmentSlot slot, String name) {
            this.slot = slot;
            this.name = name;
        }
    }

    /**
     * What the armor looks like: one look per skin set for the guards, and one for that set's captain. A look may
     * have only a helmet and a chestplate of its own; legs and boots are then the look's given here.
     */
    private enum Look {
        /** Modern, the default: combat helmet with goggles, plate vest with pouches, knee pads. */
        PATROL(null),
        PATROL_CAPTAIN(PATROL),
        /** Victorian English: the police helmet in metal, breastplate over the coat. */
        CONSTABLE(null),
        /** Its captain: plumed cavalry helmet, cross belt. */
        HORSE_GUARD(null),
        /** Victorian London: silver star and comb on the helmet, an oilskin cape, a lantern on the belt. */
        BOBBY(CONSTABLE),
        /** Its captain, in a red coat: black plume, a star on the breastplate. */
        LIFE_GUARD(HORSE_GUARD),
        /** Rustic: kettle hat, chest plate strapped on over the tabard. */
        FOOTMAN(null),
        FOOTMAN_CAPTAIN(FOOTMAN);

        /** Per piece ({@link Piece#ordinal}): the look whose files it uses, and its model. */
        private final Look[] from = new Look[Piece.values().length];
        private final Identifier[] models = new Identifier[Piece.values().length];
        /** Per material, its textures by piece: plate at {@code 2 * ordinal}, leather's overlay after it. */
        private final Map<String, Identifier[]> textures = new HashMap<>();
        private final String folder = name().toLowerCase(Locale.ROOT);

        Look(@Nullable Look legs) {
            for (Piece piece : Piece.values()) {
                boolean top = piece == Piece.HELMET || piece == Piece.CHESTPLATE;
                Look look = legs == null || top ? this : legs;
                from[piece.ordinal()] = look;
                // 1.21.11: a GeckoLib 5 model id has no folder and no extension (geckolib/models/armor/<look>_<piece>.geo.json).
                models[piece.ordinal()] = Identifier.fromNamespaceAndPath(DynamicVillages.MODID,
                        "armor/" + look.folder + "_" + piece.name);
            }
        }

        static Look of(VillagerTheme set, boolean captain) {
            return switch (set) {
                case CLASSIC -> captain ? HORSE_GUARD : CONSTABLE;
                case LONDON -> captain ? LIFE_GUARD : BOBBY;
                case MODERN -> captain ? PATROL_CAPTAIN : PATROL;
                case RUSTIC -> captain ? FOOTMAN_CAPTAIN : FOOTMAN;
            };
        }

        Identifier model(Piece piece) {
            return models[piece.ordinal()];
        }

        /** No text built per call: each material's textures are named once and kept. */
        Identifier texture(String material, Piece piece, boolean overlay) {
            Look look = from[piece.ordinal()];
            Identifier[] named = look.textures.get(material);
            if (named == null) look.textures.put(material, named = new Identifier[Piece.values().length * 2]);
            int slot = piece.ordinal() * 2 + (overlay ? 1 : 0);
            Identifier texture = named[slot];
            if (texture == null) {
                texture = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/armor/"
                        + look.folder + "/" + material + "_" + piece.name + (overlay ? "_overlay" : "") + ".png");
                named[slot] = texture;
            }
            return texture;
        }
    }

    /** One armor bone, and which part of the limb it covers (null off the limbs). */
    private record Part(Piece piece, String bone, BentLimb.WornOn on) {}

    private static final String TORSO = "#torso";

    /** Villager bone -> the armor drawn from it. */
    private static final Map<String, List<Part>> PARTS = Map.of(
            "head", List.of(new Part(Piece.HELMET, "armor_head", null),
                            new Part(Piece.HELMET, "armor_feather", null)),
            TORSO, List.of(new Part(Piece.CHESTPLATE, "armor_hips", null)),
            "left_arm", limbArm("left"),
            "right_arm", limbArm("right"),
            "left_leg", limbLeg("left"),
            "right_leg", limbLeg("right"));

    private static List<Part> limbArm(String side) {
        return List.of(new Part(Piece.CHESTPLATE, "armor_" + side + "_arm", BentLimb.WornOn.UPPER),
                       new Part(Piece.CHESTPLATE, "armor_" + side + "_forearm", BentLimb.WornOn.LOWER),
                       new Part(Piece.CHESTPLATE, "armor_" + side + "_elbow", BentLimb.WornOn.JOINT));
    }

    private static List<Part> limbLeg(String side) {
        return List.of(new Part(Piece.LEGGINGS, "armor_" + side + "_leg", BentLimb.WornOn.UPPER),
                       new Part(Piece.LEGGINGS, "armor_" + side + "_knee", BentLimb.WornOn.JOINT),
                       new Part(Piece.LEGGINGS, "armor_" + side + "_shin", BentLimb.WornOn.LOWER),
                       new Part(Piece.BOOTS, "armor_" + side + "_foot", BentLimb.WornOn.LOWER));
    }

    /** Materials with their own textures; anything else wears iron's. */
    private static final Set<String> MATERIALS = Set.of("leather", "chainmail", "iron", "gold", "diamond", "netherite");

    /** Each armor item's material name, worked out once. Render thread only. */
    private static final Map<Item, String> MATERIAL_OF = new java.util.IdentityHashMap<>();

    /** Armor bones by name, per baked model; rebuilt when a resource reload bakes new ones. */
    private static final Map<BakedGeoModel, Map<String, ArmorBone>> BONES = new java.util.IdentityHashMap<>();

    /**
     * An armor bone and its cubes without the trims, both in the order they were authored;
     * and its far stand-ins ({@link ArmorFarModel}): without trims, and with the trims that
     * poke out. Pieces the far box can't stand in for keep their own cubes there. Last, the crowd
     * stand-in's cubes (helmet and chest as plain boxes, {@link StandIn}).
     */
    private record ArmorBone(GeoBone bone, List<GeoCube> withoutTrims, List<GeoCube> far, List<GeoCube> farWithTrims,
                             List<GeoCube> standIn) {}

    /** A cube this thin across its middle size, in model pixels, is a trim ({@link #isTrim}). */
    private static final double TRIM_SIZE = 1.05;

    /** The villager counted as armored this frame ({@link VillagerFrameStats}), and the frame. */
    private T countedFor;
    private int countedFrame = -1;

    public GuardArmorGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    /**
     * 1.21.11 (GeckoLib 5): one per-bone draw on each armored bone (head, torso, the limbs' upper bones), stepped back
     * from the pivot to GeckoLib 4's model-origin frame. Limb pieces are swept along the bend the body walk just
     * worked out ({@link BentLimb#renderWorn}), so they are written right away and the frame gets a copy.
     */
    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        T entity = VillagerRenderData.entity(renderPassInfo.renderState());
        if (entity == null || entity.isInvisible()) return;
        LivingEntityRenderState renderState = renderPassInfo.renderState();
        // The alert outline goes round the armor too (12-22), or its line runs across the helmet instead of round it.
        // The outline runs round the helmet and plates, not across them (seen 12-24).
        int outline = VillageAlertOutlineLayer.outlineColor(renderPassInfo);
        for (String name : new String[]{"head", "hips", "body", "left_arm", "right_arm", "left_leg", "right_leg"}) {
            GeoBone bone = GeoCompat.bone(renderPassInfo.model(), name);
            if (bone == null) continue;
            if (PARTS.get(isTorso(bone) ? TORSO : bone.name()) == null) continue;
            consumer.accept(bone, (pass, posed, renderTasks) -> {
                PoseStack poseStack = pass.poseStack();
                posed.translateAwayFromPivotPoint(poseStack);
                renderForBone(poseStack, entity, posed, renderTasks, pass.packedLight(), renderState, outline);
            });
        }
    }

    private void renderForBone(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector renderTasks,
                               int packedLight, LivingEntityRenderState renderState, int outline) {
        if (entity.isInvisible() || GeoCompat.isHidden(bone)) return;
        List<Part> parts = PARTS.get(isTorso(bone) ? TORSO : bone.name());
        if (parts == null) return;

        boolean trimsOff = DetailCull.dropsArmorTrims();
        Look look = null;
        for (Part part : parts) {
            ItemStack stack = entity.getItemBySlot(part.piece().slot);
            if (stack.isEmpty() || !com.alex.test.util.Legacy.isArmor(stack)) continue;
            if (look == null) {
                boolean captain = entity.getProfession() == Profession.CAPTAIN;
                look = Look.of(VillagerTheme.armorFor(getTextureResource(renderState), captain), captain);
            }
            ArmorBone armorBone = armorBone(look.model(part.piece()), part.bone());
            if (armorBone == null) continue;
            if (countedFor != entity || countedFrame != VillagerFrameStats.frame()) {
                countedFor = entity;
                countedFrame = VillagerFrameStats.frame();
                VillagerFrameStats.armored(trimsOff, DetailCull.stiffArmor());
            }

            List<GeoCube> cubes = trimsOff ? armorBone.withoutTrims() : GeoCompat.cubes(armorBone.bone());
            // Arm and leg pieces as one plain box: once stiff, and from mid range (plan P3), where
            // the box is still swept along the bent limb like the panels were.
            if (part.on() != null && DetailCull.armorFarModel && (DetailCull.stiffArmor() || DetailCull.boxArmor()))
                cubes = trimsOff ? armorBone.far() : armorBone.farWithTrims();
            // A crowd stand-in wears its helmet and chestplate as a few plain boxes too.
            else if (false)  // 1.21.1 crowd stand-ins (StandIn): not on 1.21.11

                cubes = armorBone.standIn();
            if (cubes.isEmpty()) continue;
            String material = materialOf(stack);
            boolean leather = material.equals("leather");
            int colour = leather
                    ? 0xFF000000 | DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR)
                    : 0xFFFFFFFF;
            Identifier plate = look.texture(material, part.piece(), false);
            Identifier studs = leather ? look.texture(material, part.piece(), true) : null;
            boolean shimmer = stack.hasFoil();

            // 1.21.11 draws an enchantment's shimmer as a second pass over the plate (26.3 folds it into the plate's).
            submit(renderTasks, poseStack, entity, bone, part, cubes, RenderTypes.armorCutoutNoCull(plate),
                    packedLight, colour);
            if (shimmer)
                submit(renderTasks, poseStack, entity, bone, part, cubes, RenderTypes.armorEntityGlint(),
                        packedLight, 0xFFFFFFFF);
            if (studs != null)
                submit(renderTasks, poseStack, entity, bone, part, cubes, RenderTypes.armorCutoutNoCull(studs),
                        packedLight, 0xFFFFFFFF);
            // The plates once more in the alert's colour, as the body is drawn for its outline (VillageAlertOutlineLayer).
            if (outline != 0)
                submit(renderTasks, poseStack, entity, bone, part, cubes, RenderTypes.outline(plate),
                        LightTexture.FULL_BRIGHT, outline);
        }
    }

    /** Writes a piece now (it may follow the bend) and hands the frame a copy. */
    private void submit(SubmitNodeCollector renderTasks, PoseStack poseStack, T entity, GeoBone bone, Part part,
                        List<GeoCube> cubes, RenderType renderType, int packedLight, int colour) {
        RecordedVertices out = new RecordedVertices();
        draw(poseStack, entity, bone, part, cubes, out, packedLight, colour);
        if (out.size() > 0)
            renderTasks.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> out.replay(buffer));
    }

    private void draw(PoseStack poseStack, T entity, GeoBone bone, Part part, List<GeoCube> cubes,
                      VertexConsumer buffer, int packedLight, int colour) {
        int overlay = OverlayTexture.NO_OVERLAY;
        Object renderer = this;
        if (part.on() == null) {
            drawPlain(renderer, poseStack, cubes, buffer, packedLight, overlay, colour);
            return;
        }
        if (entity.hasRawLimbs()) {
            // Debug view: limbs are two rigid boxes posed by their own bones.
            GeoBone lower = BentLimb.lowerOf(bone);
            poseStack.pushPose();
            if (part.on() != BentLimb.WornOn.UPPER && lower != null)
                RenderUtil.prepMatrixForBone(poseStack, lower);
            drawPlain(renderer, poseStack, cubes, buffer, packedLight, overlay, colour);
            poseStack.popPose();
            return;
        }
        BentLimb.renderWorn(renderer, poseStack, bone, cubes, part.on(), DetailCull.stiffArmor(),
                buffer, packedLight, overlay, colour);
    }

    private static void drawPlain(Object renderer, PoseStack poseStack, List<GeoCube> cubes,
                                  VertexConsumer buffer, int packedLight, int overlay, int colour) {
        VillagerFrameStats.armorQuads(ArmorFarModel.quads(cubes));
        for (GeoCube cube : cubes)
            CubeWriter.draw(renderer, poseStack, cube, buffer, packedLight, overlay, colour);
    }

    private static ArmorBone armorBone(Identifier file, String name) {
        BakedGeoModel model = GeoCompat.model(file);
        if (model == null) return null;
        Map<String, ArmorBone> bones = BONES.get(model);
        if (bones == null) {
            // Old bakes from earlier resource reloads: every look together has 24 models.
            if (BONES.size() > 4 * Look.values().length * Piece.values().length) BONES.clear();
            bones = new HashMap<>();
            for (GeoBone b : model.topLevelBones()) {
                List<GeoCube> withoutTrims = new ArrayList<>();
                List<GeoCube> trims = new ArrayList<>();
                for (GeoCube cube : GeoCompat.cubes(b))
                    (isTrim(cube) ? trims : withoutTrims).add(cube);
                List<GeoCube> box = ArmorFarModel.merge(withoutTrims);
                List<GeoCube> far = box == null ? List.copyOf(withoutTrims) : box;
                List<GeoCube> farWithTrims = box == null ? GeoCompat.cubes(b) : new ArrayList<>(far);
                if (box != null) farWithTrims.addAll(ArmorFarModel.outside(trims, box.get(0)));
                List<GeoCube> standIn = b.name().equals("armor_head")
                        ? ArmorFarModel.standInHelmet(withoutTrims) : ArmorFarModel.standIn(withoutTrims);
                bones.put(b.name(), new ArmorBone(b, List.copyOf(withoutTrims), far, List.copyOf(farWithTrims),
                        standIn == null ? List.copyOf(withoutTrims) : standIn));
            }
            BONES.put(model, bones);
        }
        return bones.get(name);
    }

    /**
     * A trim, rivet or strap: at most a pixel across in two of its three sizes (the
     * middle one, inflation counted). A plate panel is a pixel thick too, but wide in
     * the other two, and stays: leaving it out would open a hole onto the villager.
     */
    private static boolean isTrim(GeoCube cube) {
        double grow = 0;   // 1.21.11: GeckoLib 5 cubes keep no inflate (none of the armor rigs inflate a cube)
        double x = cube.size().x + grow, y = cube.size().y + grow, z = cube.size().z + grow;
        double middle = Math.max(Math.min(x, y), Math.min(Math.max(x, y), z));
        return middle <= TRIM_SIZE;
    }

    /** The armor's material: 1.21.11 names it by the piece's equipment asset ({@code minecraft:iron}, ...). */
    private static String materialOf(ItemStack stack) {
        String known = MATERIAL_OF.get(stack.getItem());
        if (known != null) return known;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        String name = equippable == null ? "iron"
                : equippable.assetId().map(k -> k.identifier().getPath()).orElse("iron");
        String material = MATERIALS.contains(name) ? name : "iron";
        MATERIAL_OF.put(stack.getItem(), material);
        return material;
    }

    /** Same torso rule as {@link CapeGeoLayer}: {@code hips} on base_villager, {@code body} on the old rig. */
    private static boolean isTorso(GeoBone bone) {
        return "hips".equals(bone.name())
                || ("body".equals(bone.name()) && !GeoCompat.cubes(bone).isEmpty());
    }
}
