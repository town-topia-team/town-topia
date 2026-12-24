package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The bard's violin and bow, drawn while it plays them (PLAY_VIOLIN, VIOLIN_PLAY, VIOLIN_DANCE).
 *
 * <p>The model is {@code geckolib/models/bard_violin.geo.json} with {@code textures/entity/bard_violin.png}:
 * whole-pixel boxes in the bass's style, bones {@code violin} (authored lying on its back,
 * tail at the origin, scroll toward north) and {@code bow} (frog at the origin, tip toward
 * +x). Both are written by {@code tools/violin/ViolinTool.java}.
 *
 * <p>They are placed by the {@code bard_violin} and {@code bard_bow} bones of
 * {@code geckolib/models/base_villager.json}: children of {@code hips} with no boxes, as the arms are.
 * The violin's locator is never keyed, so it stays put on the shoulder whatever moves the
 * torso; the clips key the bow's to follow the right hand. The hands in those clips were
 * solved against exactly these placements, so moving either bone in Blockbench means
 * re-running the tool's compose step.
 */
public class BardViolinGeoLayer<T extends NpcEntity> extends PropGeoLayer<T> {

    public static final String VIOLIN_LOCATOR = "bard_violin";
    public static final String BOW_LOCATOR = "bard_bow";

    /** Violin and bow share one picture, drawn from the set the bard's skin comes from ({@link VillagerTheme.Prop}). */
    private static final VillagerTheme.Prop TEXTURE = new VillagerTheme.Prop(id("textures/entity/bard_violin.png"));

    public BardViolinGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer, npc -> npc.getProfession() == Profession.BARD && npc.getAnimation().isViolin(),
                new Prop(VIOLIN_LOCATOR, id("bard_violin"), "violin", TEXTURE),
                new Prop(BOW_LOCATOR, id("bard_violin"), "bow", TEXTURE));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
