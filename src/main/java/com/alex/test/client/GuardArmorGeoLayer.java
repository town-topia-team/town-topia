package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.api.GuardArmorLooks;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoRenderer;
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
 * {@code geo/armor/<look>_<piece>.geo.json} and textures
 * {@code textures/entity/armor/<look>/<material>_<piece>.png}, all made by
 * {@code tools/armor/GuardArmor.java}. Each armor bone is drawn when the renderer reaches
 * the villager bone it rides on, in that bone's frame. Arm and leg pieces go
 * through {@link BentLimb#renderWorn} so they bend with the limb.
 *
 * <p>Leather is tinted by its dye and has an undyed overlay (studs, soles).
 * Enchanted pieces get the vanilla armor shimmer.
 *
 * <p>Any other armor (another mod's, copper, the turtle shell) first looks for a guard look of its own, by the same
 * file names: {@code <namespace>:textures/entity/armor/<look>/<material>_<piece>.png}, with {@code <material>} the
 * path of its armor material's id and {@code <namespace>} tried as the material's, then the item's, then
 * {@code towntopia}. For example {@code mymod:bronze} armor wears
 * {@code assets/mymod/textures/entity/armor/patrol/bronze_chestplate.png} on a Patrol guard. A mod whose texture names
 * differ from its material's name registers them with {@link GuardArmorLooks}. A piece with no guard look is drawn
 * with the armor's own humanoid armor texture, as vanilla boxes around the villager ({@link GuardArmorOwnModel}):
 * the guard models' faces point into their own 64x64 sheets, so that texture can't go on them. Armor whose texture
 * does not fit those boxes (none at all, or painted for a 3D model of its own) wears the iron look. Found once per item,
 * look and piece, and looked up again at every resource reload ({@link #clearCaches}).
 *
 * <p>Detail by size on screen ({@link DetailCull}): the pieces are built of panels
 * one model pixel thick, plus trims, rivets and straps that are one pixel across in
 * two directions. Far off, those trims are left out
 * ({@link #isTrim}); the panels never are, since they cover the villager underneath.
 * From mid range ({@link DetailCull#boxArmor}) each arm and leg piece is one plain box
 * ({@link ArmorFarModel}) that still bends with the limb; smaller still, those pieces are
 * drawn stiff ({@link BentLimb#renderWorn}).
 */
public class GuardArmorGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T> implements NpcGeoRenderer.PerBone {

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
        private final ResourceLocation[] models = new ResourceLocation[Piece.values().length];
        /** Per material, its textures by piece: plate at {@code 2 * ordinal}, leather's overlay after it. */
        private final Map<String, ResourceLocation[]> textures = new HashMap<>();
        private final String folder = name().toLowerCase(Locale.ROOT);

        Look(@Nullable Look legs) {
            for (Piece piece : Piece.values()) {
                boolean top = piece == Piece.HELMET || piece == Piece.CHESTPLATE;
                Look look = legs == null || top ? this : legs;
                from[piece.ordinal()] = look;
                models[piece.ordinal()] = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID,
                        "geo/armor/" + look.folder + "_" + piece.name + ".geo.json");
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

        ResourceLocation model(Piece piece) {
            return models[piece.ordinal()];
        }

        /** The folder this look's piece takes its textures from. */
        String folder(Piece piece) {
            return from[piece.ordinal()].folder;
        }

        /** No text built per call: each material's textures are named once and kept. */
        ResourceLocation texture(String material, Piece piece, boolean overlay) {
            Look look = from[piece.ordinal()];
            ResourceLocation[] named = look.textures.get(material);
            if (named == null) look.textures.put(material, named = new ResourceLocation[Piece.values().length * 2]);
            int slot = piece.ordinal() * 2 + (overlay ? 1 : 0);
            ResourceLocation texture = named[slot];
            if (texture == null) {
                texture = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/armor/"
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
            // armor_waist: in none of the guard models, only drawn with an armor's own texture (GuardArmorOwnModel).
            TORSO, List.of(new Part(Piece.LEGGINGS, "armor_waist", null),
                            new Part(Piece.CHESTPLATE, "armor_hips", null)),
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

    /** Vanilla materials TownTopia paints for every look. */
    private static final Set<String> MATERIALS = Set.of("leather", "chainmail", "iron", "gold", "diamond", "netherite");

    /**
     * How one item's piece is drawn in one look: a guard texture with its optional untinted overlay, or (no plate)
     * its own armor texture on {@link GuardArmorOwnModel}'s boxes. {@code leather}: TownTopia's own leather texture,
     * painted grey for the dye, so it is brown when undyed.
     */
    private record Style(@Nullable ResourceLocation plate, @Nullable ResourceLocation overlay, boolean leather) {
        boolean own() {
            return plate == null;
        }
    }

    private static final Style OWN = new Style(null, null, false);

    private static Style iron(Look look, Piece piece) {
        return new Style(look.texture("iron", piece, false), null, false);
    }

    /** Per armor item, its {@link Style} by look and piece, found once. Render thread only. */
    private static final Map<Item, Style[]> STYLES = new java.util.IdentityHashMap<>();
    /** {@link GuardArmorLooks#changes} when {@link #STYLES} was last cleared. */
    private static int stylesAt = -1;
    /** Set once {@link GuardArmorOwnModel} fails; such armor then wears the iron look. Logged once. */
    private static boolean ownBroken;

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

    /** Drawing order of the noted pieces: every plate first, leather's studs over them, the shimmer last. */
    private static final int PASS_BASE = 0;
    private static final int PASS_OVERLAY = 1;
    private static final int PASS_GLINT = 2;

    /**
     * An armor piece met while the body was drawn, to draw after it; see
     * {@link DrawBatching}. {@code texture} is null for the enchantment shimmer.
     */
    private record Pending(PoseStack.Pose pose, GeoBone bone, Part part, List<GeoCube> cubes,
                           ResourceLocation texture, int pass, int colour, int light) {}

    private final List<Pending> pending = new ArrayList<>();
    /** The villager {@link #pending} belongs to; anything left from another is dropped. */
    private T pendingFor;
    private final List<ResourceLocation> groupTextures = new ArrayList<>();
    private final PoseStack replay = new PoseStack();
    /** The villager counted as armored this frame ({@link VillagerFrameStats}), and the frame. */
    private T countedFor;
    private int countedFrame = -1;

    public GuardArmorGeoLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    public void renderForBone(PoseStack poseStack, T entity, GeoBone bone,
                              RenderType renderType, MultiBufferSource bufferSource,
                              VertexConsumer buffer, float partialTick,
                              int packedLight, int packedOverlay) {
        if (entity.isInvisible() || bone.isHidden()) return;
        List<Part> parts = PARTS.get(isTorso(bone) ? TORSO : bone.getName());
        if (parts == null) return;

        boolean later = DrawBatching.afterBody;
        if (later && pendingFor != entity) {
            pending.clear();
            pendingFor = entity;
        }
        boolean trimsOff = DetailCull.dropsArmorTrims();
        PoseStack.Pose kept = null;
        Look look = null;
        for (Part part : parts) {
            // What is off for the night beside its bed is not drawn (village/brain/ArmorDressing).
            ItemStack stack = entity.shownArmor(part.piece().slot);
            if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor)) continue;
            if (look == null) {
                boolean captain = entity.getProfession() == Profession.CAPTAIN;
                look = Look.of(VillagerTheme.armorFor(getTextureResource(entity), captain), captain);
            }
            Style style = style(entity, stack, armor, look, part.piece());
            // Not every look has every bone (no leggings have shins): only its own textures need it.
            ArmorBone armorBone = armorBone(look.model(part.piece()), part.bone());
            if (armorBone == null && !style.own()) continue;
            if (countedFor != entity || countedFrame != VillagerFrameStats.frame()) {
                countedFor = entity;
                countedFrame = VillagerFrameStats.frame();
                VillagerFrameStats.armored(trimsOff, DetailCull.stiffArmor());
            }

            if (style.own()) {
                List<GeoCube> own = ownCubes(bone, part.bone(),
                        armorBone == null ? List.of() : armorBone.withoutTrims());
                if (own == null) {
                    if (armorBone == null) continue;
                    style = iron(look, part.piece());
                } else {
                    if (own.isEmpty()) continue;
                    if (later && kept == null) kept = DrawBatching.keep(poseStack);
                    drawOwn(poseStack, kept, later, entity, bone, part, own, stack, armor, bufferSource, packedLight);
                    continue;
                }
            }

            List<GeoCube> cubes = trimsOff ? armorBone.withoutTrims() : armorBone.bone().getCubes();
            // Arm and leg pieces as one plain box: once stiff, and from mid range (plan P3), where
            // the box is still swept along the bent limb like the panels were.
            if (part.on() != null && DetailCull.armorFarModel && (DetailCull.stiffArmor() || DetailCull.boxArmor()))
                cubes = trimsOff ? armorBone.far() : armorBone.farWithTrims();
            // A crowd stand-in wears its helmet and chestplate as a few plain boxes too.
            else if (part.on() == null && StandIn.drawing())
                cubes = armorBone.standIn();
            if (cubes.isEmpty()) continue;
            int colour = stack.is(ItemTags.DYEABLE) && (style.leather() || stack.has(DataComponents.DYED_COLOR))
                    ? 0xFF000000 | DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR)
                    : 0xFFFFFFFF;
            ResourceLocation plate = style.plate();
            ResourceLocation studs = style.overlay();
            boolean shimmer = stack.hasFoil();

            if (later) {
                // Every piece on this bone shares its frame: one copy.
                if (kept == null) kept = DrawBatching.keep(poseStack);
                pending.add(new Pending(kept, bone, part, cubes, plate, PASS_BASE, colour, packedLight));
                if (studs != null)
                    pending.add(new Pending(kept, bone, part, cubes, studs, PASS_OVERLAY, 0xFFFFFFFF, packedLight));
                if (shimmer)
                    pending.add(new Pending(kept, bone, part, cubes, null, PASS_GLINT, 0xFFFFFFFF, packedLight));
                continue;
            }

            draw(poseStack, entity, bone, part, cubes,
                    bufferSource.getBuffer(RenderType.armorCutoutNoCull(plate)), packedLight, colour);
            if (studs != null)
                draw(poseStack, entity, bone, part, cubes,
                        bufferSource.getBuffer(RenderType.armorCutoutNoCull(studs)), packedLight, 0xFFFFFFFF);
            if (shimmer)
                draw(poseStack, entity, bone, part, cubes,
                        bufferSource.getBuffer(RenderType.armorEntityGlint()), packedLight, 0xFFFFFFFF);
        }
    }

    /**
     * A piece with no guard look: each of its material's layers with the texture and tint vanilla gives it
     * (including a mod's own texture or tint through NeoForge's item hooks), then the shimmer.
     */
    private void drawOwn(PoseStack poseStack, @Nullable PoseStack.Pose kept, boolean later, T entity, GeoBone bone,
                         Part part, List<GeoCube> cubes, ItemStack stack, ArmorItem armor,
                         MultiBufferSource bufferSource, int packedLight) {
        boolean inner = part.piece() == Piece.LEGGINGS;
        List<ArmorMaterial.Layer> layers = armor.getMaterial().value().layers();
        IClientItemExtensions hooks = IClientItemExtensions.of(stack);
        int dye = hooks.getDefaultDyeColor(stack);
        for (int i = 0; i < layers.size(); i++) {
            ArmorMaterial.Layer layer = layers.get(i);
            int colour = hooks.getArmorLayerTintColor(stack, entity, layer, i, dye);
            if (colour == 0) continue;
            ResourceLocation texture = ClientHooks.getArmorTexture(entity, stack, layer, inner, part.piece().slot);
            int pass = i == 0 ? PASS_BASE : PASS_OVERLAY;
            if (later) pending.add(new Pending(kept, bone, part, cubes, texture, pass, colour, packedLight));
            else draw(poseStack, entity, bone, part, cubes,
                    bufferSource.getBuffer(RenderType.armorCutoutNoCull(texture)), packedLight, colour);
        }
        if (!stack.hasFoil()) return;
        if (later) pending.add(new Pending(kept, bone, part, cubes, null, PASS_GLINT, 0xFFFFFFFF, packedLight));
        else draw(poseStack, entity, bone, part, cubes,
                bufferSource.getBuffer(RenderType.armorEntityGlint()), packedLight, 0xFFFFFFFF);
    }

    /**
     * Draws the pieces noted while the body was drawn, one texture at a time:
     * each texture is asked for once, so the graphics card gets one batch per
     * texture instead of two per armored bone. GeckoLib calls this once the body
     * is done, for the same villager, so its bones and {@link BentLimb}'s limb
     * shapes still hold this villager's pose.
     */
    @Override
    public void render(PoseStack poseStack, T entity, BakedGeoModel bakedModel, @Nullable RenderType renderType,
                       MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, float partialTick,
                       int packedLight, int packedOverlay) {
        if (pending.isEmpty()) return;
        if (pendingFor != entity) {
            pending.clear();
            pendingFor = null;
            return;
        }
        OutlineBufferSource outline = VillageAlertOutlineLayer.buffers(entity);
        for (int pass = PASS_BASE; pass <= PASS_GLINT; pass++) {
            groupTextures.clear();
            for (Pending piece : pending) {
                if (piece.pass() == pass && !groupTextures.contains(piece.texture())) groupTextures.add(piece.texture());
            }
            for (ResourceLocation texture : groupTextures) {
                drawPending(entity, pass, texture, bufferSource.getBuffer(texture == null
                        ? RenderType.armorEntityGlint() : RenderType.armorCutoutNoCull(texture)));
                if (outline != null && pass == PASS_BASE)
                    drawPending(entity, pass, texture, outline.getBuffer(RenderType.outline(texture)));
            }
        }
        pending.clear();
        pendingFor = null;
    }

    private void drawPending(T entity, int pass, @Nullable ResourceLocation texture, VertexConsumer out) {
        for (Pending piece : pending) {
            if (piece.pass() != pass || !Objects.equals(piece.texture(), texture)) continue;
            DrawBatching.moveTo(replay, piece.pose());
            draw(replay, entity, piece.bone(), piece.part(), piece.cubes(), out, piece.light(), piece.colour());
        }
    }

    private void draw(PoseStack poseStack, T entity, GeoBone bone, Part part, List<GeoCube> cubes,
                      VertexConsumer buffer, int packedLight, int colour) {
        int overlay = OverlayTexture.NO_OVERLAY;
        GeoRenderer<T> renderer = getRenderer();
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

    /** Only the bones in {@link #PARTS}: the head, the torso and the four limbs' upper bones. */
    @Override
    public boolean usesBone(GeoBone bone) {
        return PARTS.containsKey(isTorso(bone) ? TORSO : bone.getName());
    }

    private static void drawPlain(GeoRenderer<?> renderer, PoseStack poseStack, List<GeoCube> cubes,
                                  VertexConsumer buffer, int packedLight, int overlay, int colour) {
        VillagerFrameStats.armorQuads(ArmorFarModel.quads(cubes));
        for (GeoCube cube : cubes)
            CubeWriter.draw(renderer, poseStack, cube, buffer, packedLight, overlay, colour);
    }

    private static ArmorBone armorBone(ResourceLocation file, String name) {
        BakedGeoModel model = GeckoLibCache.getBakedModels().get(file);
        if (model == null) return null;
        Map<String, ArmorBone> bones = BONES.get(model);
        if (bones == null) {
            // Old bakes from earlier resource reloads: every look together has 24 models.
            if (BONES.size() > 4 * Look.values().length * Piece.values().length) BONES.clear();
            bones = new HashMap<>();
            for (GeoBone b : model.topLevelBones()) {
                List<GeoCube> withoutTrims = new ArrayList<>();
                List<GeoCube> trims = new ArrayList<>();
                for (GeoCube cube : b.getCubes())
                    (isTrim(cube) ? trims : withoutTrims).add(cube);
                List<GeoCube> box = ArmorFarModel.merge(withoutTrims);
                List<GeoCube> far = box == null ? List.copyOf(withoutTrims) : box;
                List<GeoCube> farWithTrims = box == null ? b.getCubes() : new ArrayList<>(far);
                if (box != null) farWithTrims.addAll(ArmorFarModel.outside(trims, box.get(0)));
                List<GeoCube> standIn = b.getName().equals("armor_head")
                        ? ArmorFarModel.standInHelmet(withoutTrims) : ArmorFarModel.standIn(withoutTrims);
                bones.put(b.getName(), new ArmorBone(b, List.copyOf(withoutTrims), far, List.copyOf(farWithTrims),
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
        double grow = 2 * cube.inflate();
        double x = cube.size().x + grow, y = cube.size().y + grow, z = cube.size().z + grow;
        double middle = Math.max(Math.min(x, y), Math.min(Math.max(x, y), z));
        return middle <= TRIM_SIZE;
    }

    /** Forgets every item's looks, so they are found again: at resource reload, when packs may add or drop some. */
    public static void clearCaches() {
        STYLES.clear();
        if (ownBroken) return;
        try {
            GuardArmorOwnModel.clear();
        } catch (LinkageError e) {
            ownFailed(e);
        }
    }

    /**
     * {@link GuardArmorOwnModel}'s boxes, or null once they can't be built: they are made with GeckoLib's model
     * classes, which a GeckoLib update may change. Such armor is then drawn in the iron look instead of crashing.
     */
    @Nullable
    private static List<GeoCube> ownCubes(GeoBone bone, String armorBone, List<GeoCube> fallback) {
        if (ownBroken) return null;
        try {
            return GuardArmorOwnModel.cubes(bone, armorBone, fallback);
        } catch (LinkageError | RuntimeException e) {
            ownFailed(e);
            return null;
        }
    }

    private static void ownFailed(Throwable e) {
        ownBroken = true;
        DynamicVillages.LOGGER.warn("Guard armour from other mods can't be drawn in its own look, so it is drawn"
                + " as iron: {}", e.toString());
    }

    private static Style style(NpcEntity entity, ItemStack stack, ArmorItem armor, Look look, Piece piece) {
        if (stylesAt != GuardArmorLooks.changes()) {
            STYLES.clear();
            stylesAt = GuardArmorLooks.changes();
        }
        Style[] styles = STYLES.get(armor);
        if (styles == null) STYLES.put(armor, styles = new Style[Look.values().length * Piece.values().length]);
        int slot = look.ordinal() * Piece.values().length + piece.ordinal();
        Style style = styles[slot];
        if (style == null) {
            style = findStyle(armor, look, piece);
            if (style.own() && !fitsBoxes(entity, stack, armor, piece)) style = iron(look, piece);
            styles[slot] = style;
        }
        return style;
    }

    /**
     * Whether the armor's own texture can go on {@link GuardArmorOwnModel}'s boxes: it has one for every layer drawn, and
     * no 3D model of its own, whose texture is laid out for that model and would show as patches. A mod whose
     * hooks fail on a villager counts as not fitting.
     */
    private static boolean fitsBoxes(NpcEntity entity, ItemStack stack, ArmorItem armor, Piece piece) {
        if (armor instanceof software.bernie.geckolib.animatable.GeoItem) return false;
        try {
            boolean inner = piece == Piece.LEGGINGS;
            HumanoidModel<?> plain = new HumanoidModel<>(Minecraft.getInstance().getEntityModels()
                    .bakeLayer(inner ? ModelLayers.PLAYER_INNER_ARMOR : ModelLayers.PLAYER_OUTER_ARMOR));
            if (ClientHooks.getArmorModel(entity, stack, piece.slot, plain) != plain) return false;
            ResourceManager resources = Minecraft.getInstance().getResourceManager();
            List<ArmorMaterial.Layer> layers = armor.getMaterial().value().layers();
            IClientItemExtensions hooks = IClientItemExtensions.of(stack);
            int dye = hooks.getDefaultDyeColor(stack);
            boolean any = false;
            for (int i = 0; i < layers.size(); i++) {
                ArmorMaterial.Layer layer = layers.get(i);
                if (hooks.getArmorLayerTintColor(stack, entity, layer, i, dye) == 0) continue;
                if (resources.getResource(ClientHooks.getArmorTexture(entity, stack, layer, inner, piece.slot)).isEmpty())
                    return false;
                any = true;
            }
            return any;
        } catch (LinkageError | RuntimeException e) {
            DynamicVillages.LOGGER.warn("The armour {} can't be drawn in its own look on a guard, so it is drawn as iron: {}",
                    BuiltInRegistries.ITEM.getKey(armor), e.toString());
            return false;
        }
    }

    /**
     * A registered name first ({@link GuardArmorLooks}), then TownTopia's own vanilla materials, then the
     * material's name in its namespace, the item's namespace and TownTopia's; else the armor's own texture.
     */
    private static Style findStyle(ArmorItem armor, Look look, Piece piece) {
        ResourceLocation material = armor.getMaterial().unwrapKey().map(ResourceKey::location).orElse(null);
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        ResourceLocation registered = GuardArmorLooks.forItem(armor);
        if (registered == null) registered = GuardArmorLooks.forMaterial(material);
        Style found = registered == null ? null : themedStyle(resources, registered, look, piece);
        if (found != null) return found;
        if (material == null) return OWN;
        if (material.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && MATERIALS.contains(material.getPath())) {
            String name = material.getPath();
            boolean leather = name.equals("leather");
            return new Style(look.texture(name, piece, false), leather ? look.texture(name, piece, true) : null, leather);
        }
        java.util.LinkedHashSet<ResourceLocation> names = new java.util.LinkedHashSet<>();
        names.add(material);
        names.add(ResourceLocation.fromNamespaceAndPath(BuiltInRegistries.ITEM.getKey(armor).getNamespace(),
                material.getPath()));
        names.add(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, material.getPath()));
        for (ResourceLocation name : names) {
            found = themedStyle(resources, name, look, piece);
            if (found != null) return found;
        }
        return OWN;
    }

    /** The guard look named {@code name} for this look's piece, or null when no pack has its texture. */
    @Nullable
    private static Style themedStyle(ResourceManager resources, ResourceLocation name, Look look, Piece piece) {
        ResourceLocation plate = themed(name, look, piece, "");
        if (resources.getResource(plate).isEmpty()) return null;
        ResourceLocation overlay = themed(name, look, piece, "_overlay");
        return new Style(plate, resources.getResource(overlay).isPresent() ? overlay : null,
                plate.equals(look.texture("leather", piece, false)));
    }

    private static ResourceLocation themed(ResourceLocation name, Look look, Piece piece, String suffix) {
        return ResourceLocation.fromNamespaceAndPath(name.getNamespace(), "textures/entity/armor/"
                + look.folder(piece) + "/" + name.getPath() + "_" + piece.name + suffix + ".png");
    }

    /** Same torso rule as {@link CapeGeoLayer}: {@code hips} on base_villager, {@code body} on the old rig. */
    private static boolean isTorso(GeoBone bone) {
        return "hips".equals(bone.getName())
                || ("body".equals(bone.getName()) && !bone.getCubes().isEmpty());
    }
}
