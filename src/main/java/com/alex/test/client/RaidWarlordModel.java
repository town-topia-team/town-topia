package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.warlord.RaidWarlord;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import net.minecraft.resources.Identifier;

/**
 * The Warlord's GeckoLib model ({@code geckolib/models/entity/raid_warlord.geo.json} and its
 * animation and texture). Its head turn (clamped so the helmet never swings into its banner) is
 * set by {@link RaidWarlordRenderer} on 1.21.11, where GeckoLib 5 adjusts bones per draw.
 */
public final class RaidWarlordModel extends DefaultedEntityGeoModel<RaidWarlord> {

    public RaidWarlordModel() {
        super(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "raid_warlord"));
    }
}
