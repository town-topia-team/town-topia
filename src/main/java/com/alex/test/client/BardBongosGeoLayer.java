package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The bongo bard's drums and the low stool it sits on, drawn while it plays (BONGOS_PLAY,
 * BONGOS_JAM).
 *
 * <p>The models are {@code geckolib/models/bard_bongos.geo.json} (bone "bongos") and
 * {@code geckolib/models/bard_stool.geo.json} (bone "stool"), each with its own texture, written by
 * {@code tools/art/BongosModel.java}. They are placed by two root bones of
 * {@code geckolib/models/base_villager.json} with no boxes: {@code bard_bongos} (the drums held in
 * front of the shins) and {@code bard_stool} (on the floor under the seat). Neither is
 * keyed by the clips, so both stay still while the body sways. The hands and legs in the
 * clips were solved against exactly these pivots (tools/bongos/BongosTool.java), so moving
 * either bone means re-running that tool's compose step.
 */
public class BardBongosGeoLayer<T extends NpcEntity> extends PropGeoLayer<T> {

    public static final String BONGOS_LOCATOR = "bard_bongos";
    public static final String STOOL_LOCATOR = "bard_stool";

    /** Each drawn from the set the bard's skin comes from: a set may paint them again ({@link VillagerTheme.Prop}). */
    private static final VillagerTheme.Prop BONGOS_TEXTURE = new VillagerTheme.Prop(id("textures/entity/bard_bongos.png"));
    private static final VillagerTheme.Prop STOOL_TEXTURE = new VillagerTheme.Prop(id("textures/entity/bard_stool.png"));

    public BardBongosGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer, npc -> npc.getProfession() == Profession.BARD && npc.getAnimation().isBongos(),
                new Prop(BONGOS_LOCATOR, id("bard_bongos"), "bongos", BONGOS_TEXTURE),
                new Prop(STOOL_LOCATOR, id("bard_stool"), "stool", STOOL_TEXTURE));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
