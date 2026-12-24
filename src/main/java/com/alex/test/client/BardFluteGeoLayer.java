package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The bard's flute, drawn while it plays it (PLAY_FLUTE, FLUTE_PLAY, FLUTE_DANCE).
 *
 * <p>The model is {@code geckolib/models/bard_flute.geo.json} with {@code textures/entity/bard_flute.png}:
 * one whole-pixel silver tube with its keys painted on, bone {@code flute} (authored along
 * x, the embouchure hole at the origin, the foot toward the villager's right). It is
 * written by {@code tools/flute/FluteTool.java}.
 *
 * <p>It is placed by the {@code bard_flute} bone of {@code geckolib/models/base_villager.json}: a child of
 * the head with no boxes, at the mouth under the nose. It is never keyed, so the flute
 * stays at the lips whatever the head does; the clips solved both hands onto exactly this
 * placement, so moving the bone in Blockbench means re-running the tool's compose step.
 */
public class BardFluteGeoLayer<T extends NpcEntity> extends PropGeoLayer<T> {

    public static final String FLUTE_LOCATOR = "bard_flute";

    public BardFluteGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer, npc -> npc.getProfession() == Profession.BARD && npc.getAnimation().isFlute(),
                new Prop(FLUTE_LOCATOR, id("bard_flute"), "flute", id("textures/entity/bard_flute.png")));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
