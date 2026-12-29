package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.minecraft.world.level.block.Blocks;

@EventBusSubscriber(value = Dist.CLIENT)
public class NpcClientEvents {

    @SubscribeEvent
    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DynamicVillages.NPC.get(), NpcGeoRenderer::new);
        event.registerEntityRenderer(DynamicVillages.MAYOR.get(), MayorGeoRenderer::new);
        event.registerEntityRenderer(DynamicVillages.VISITOR.get(), VisitorMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.NOMAD.get(), NomadGeoRenderer::new);
        event.registerEntityRenderer(DynamicVillages.NIGHT_PEDDLER.get(), NightPeddlerRenderer::new);
        event.registerEntityRenderer(DynamicVillages.RAID_WARLORD.get(), RaidWarlordRenderer::new);
        event.registerEntityRenderer(DynamicVillages.RAIDING_THIEF.get(), RaidThiefRenderer::new);
        event.registerEntityRenderer(DynamicVillages.TOLLER.get(), TollerRenderer::new);
        event.registerEntityRenderer(DynamicVillages.RISEN.get(), RisenRenderer::new);
        event.registerEntityRenderer(DynamicVillages.TOLLER_BOLT.get(), TollerBoltRenderer::new);
        event.registerEntityRenderer(DynamicVillages.TOLLER_STAFF.get(), TollerStaffRenderer::new);
        event.registerEntityRenderer(DynamicVillages.TOLLER_GRIP.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(DynamicVillages.MINI_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.MID_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.LARGE_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.STALL_DISPLAY.get(), StallDisplayRenderer::new);
        event.registerEntityRenderer(DynamicVillages.STALL_SIGN.get(), StallSignRenderer::new);
        event.registerEntityRenderer(net.minecraft.world.entity.EntityType.IRON_GOLEM, com.alex.test.client.golem.VillageGolemRenderer::new);
        event.registerEntityRenderer(net.minecraft.world.entity.EntityType.SNOW_GOLEM, com.alex.test.client.golem.VillageSnowGolemRenderer::new);
        event.registerEntityRenderer(DynamicVillages.COPPER_GOLEM.get(), com.alex.test.client.golem.CopperGolemRenderer::new);
    }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new ThoughtIconPreloader());
        // Also makes every skin set look for its files again (VillagerTheme).
        event.registerReloadListener(new FarmerDirtTextures());
        event.registerReloadListener(new CursedLook());
        for (String job : CookProps.JOBS) event.registerReloadListener(new CookPropTracks(job));
        event.registerReloadListener(new CartographerPropTracks());
        event.registerReloadListener(new EatenFood());
        // Packs may add or drop guard looks for other armour: each item looks for its textures again.
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                resources -> GuardArmorGeoLayer.clearCaches());
        event.registerReloadListener(new com.alex.test.client.golem.GolemClips());
    }

    /** The things villagers work with in their new clips (cook, smith, Cartographer): models of their own, never items. */
    @SubscribeEvent
    public static void registerPropModels(ModelEvent.RegisterAdditional event) {
        CookProps.registerModels(event);
        CartographerProps.registerModels(event);
    }

    /** The client config loaded or was edited by hand: villagers follow its skin set at once. */
    @SubscribeEvent
    public static void configLoaded(ModConfigEvent.Loading event) {
        ClientConfig.applyModernDefaultOnce();
        VillagerTheme.refresh();
    }

    @SubscribeEvent
    public static void configChanged(ModConfigEvent.Reloading event) {
        VillagerTheme.refresh();
        net.minecraft.client.Minecraft.getInstance().execute(PlayerGlance::tellServer);
    }

    /** Muddy wash water in cauldrons farmers have washed in; replaces vanilla's water-cauldron colour. */
    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register(ClientMuddyCauldrons::waterColor, Blocks.WATER_CAULDRON);
    }
}
