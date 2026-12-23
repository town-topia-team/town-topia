package com.alex.test.compat.top;

import com.alex.test.DynamicVillages;
import com.alex.test.compat.LookAtTooltips;
import com.alex.test.entity.NpcEntity;
import mcjty.theoneprobe.api.IProbeHitEntityData;
import mcjty.theoneprobe.api.IProbeInfo;
import mcjty.theoneprobe.api.IProbeInfoEntityProvider;
import mcjty.theoneprobe.api.ITheOneProbe;
import mcjty.theoneprobe.api.ProbeMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;

import java.util.function.Function;

/**
 * The One Probe: the same lines as Jade and WTHIT ({@link LookAtTooltips}). The One Probe asks on the server, so the
 * facts are gathered and turned into lines in one go. Only registered when The One Probe is installed
 * ({@link DynamicVillages}).
 */
public final class TownTopiaProbe implements IProbeInfoEntityProvider {

    private TownTopiaProbe() {}

    /** Mod bus: hands The One Probe this provider. */
    public static void enqueue(InterModEnqueueEvent event) {
        InterModComms.sendTo("theoneprobe", "getTheOneProbe", () -> (Function<ITheOneProbe, Void>) probe -> {
            probe.registerEntityProvider(new TownTopiaProbe());
            return null;
        });
    }

    @Override
    public String getID() {
        return DynamicVillages.MODID + ":look_at";
    }

    @Override
    public void addProbeEntityInfo(ProbeMode mode, IProbeInfo info, Player player, Level level, Entity entity, IProbeHitEntityData data) {
        CompoundTag tag = new CompoundTag();
        if (entity instanceof NpcEntity npc) {
            LookAtTooltips.villagerData(npc, tag);
            LookAtTooltips.villagerLines(npc, tag).forEach(info::text);
        } else if (entity instanceof ItemFrame frame && LookAtTooltips.isTokenFrame(frame)) {
            LookAtTooltips.buildingData(frame, tag);
            LookAtTooltips.buildingLines(tag).forEach(info::text);
        }
    }
}
