package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The bard's upright bass, drawn while it plays (BASS_PLAY, BASS_JAM).
 *
 * <p>The model is {@code geckolib/models/bard_bass.geo.json} with {@code textures/entity/bard_bass.png}:
 * ten whole-pixel boxes, authored upright with the endpin tip at the origin, so it
 * opens in Blockbench on its own. Both are written by {@code tools/bass/BassTool.java}.
 *
 * <p>It is placed by the {@code bard_bass} bone of {@code geckolib/models/base_villager.json}: a root
 * bone with no boxes, its pivot on the floor where the endpin stands and its rotation the
 * bass's lean. The bass clips key that bone, tipping the bass with the hips' sway about
 * its planted endpin, and the hands in those clips were solved against exactly this
 * placement, so moving the bone in Blockbench means re-running the tool's compose step.
 */
public class BardBassGeoLayer<T extends NpcEntity> extends PropGeoLayer<T> {

    public static final String LOCATOR = "bard_bass";

    /** Drawn from the set the bard's skin comes from: a set may paint the bass again ({@link VillagerTheme.Prop}). */
    private static final VillagerTheme.Prop TEXTURE = new VillagerTheme.Prop(id("textures/entity/bard_bass.png"));

    public BardBassGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer, npc -> npc.getProfession() == Profession.BARD && npc.getAnimation().isBass(),
                new Prop(LOCATOR, id("bard_bass"), "bass", TEXTURE));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
