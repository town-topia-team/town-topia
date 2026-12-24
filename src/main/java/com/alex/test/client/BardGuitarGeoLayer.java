package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The bard's acoustic guitar, drawn while it plays it (PLAY_GUITAR, GUITAR_PLAY, GUITAR_JAM).
 *
 * <p>The model is {@code geckolib/models/bard_guitar.geo.json} with {@code textures/entity/bard_guitar.png}:
 * five whole-pixel boxes in the bass's style, bone {@code guitar} (authored lying on its back,
 * the tail at the origin, the headstock toward north). It is written by
 * {@code tools/guitar/GuitarTool.java}.
 *
 * <p>It is placed by the {@code bard_guitar} bone of {@code geckolib/models/base_villager.json}: a child of
 * {@code hips} with no boxes, as the arms are. It is never keyed, so it rests on the belly
 * whatever moves the torso; the clips solved both hands onto exactly this placement, so
 * moving the bone in Blockbench means re-running the tool's compose step.
 */
public class BardGuitarGeoLayer<T extends NpcEntity> extends PropGeoLayer<T> {

    public static final String GUITAR_LOCATOR = "bard_guitar";

    /** Drawn from the set the bard's skin comes from: a set may paint the guitar again ({@link VillagerTheme.Prop}). */
    private static final VillagerTheme.Prop TEXTURE = new VillagerTheme.Prop(id("textures/entity/bard_guitar.png"));

    public BardGuitarGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer, npc -> npc.getProfession() == Profession.BARD && npc.getAnimation().isGuitar(),
                new Prop(GUITAR_LOCATOR, id("bard_guitar"), "guitar", TEXTURE));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
