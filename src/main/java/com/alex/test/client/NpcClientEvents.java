package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import java.util.List;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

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
        event.registerEntityRenderer(DynamicVillages.MINI_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.MID_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.LARGE_MERCHANT_PREVIEW.get(), MiniMerchantRenderer::new);
        event.registerEntityRenderer(DynamicVillages.STALL_DISPLAY.get(), StallDisplayRenderer::new);
        event.registerEntityRenderer(DynamicVillages.STALL_SIGN.get(), StallSignRenderer::new);
    }

    @SubscribeEvent
    public static void registerReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "thought_icons"), new ThoughtIconPreloader());
        // Also makes every skin set look for its files again (VillagerTheme).
        event.addListener(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "farmer_dirt"), new FarmerDirtTextures());
        // 26.3 wants a name for every listener: the prop tracks go by their folder's.
        for (String job : CookProps.JOBS)
            event.addListener(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, job + "_props"), new CookPropTracks(job));
        event.addListener(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "cartographer_props"), new CartographerPropTracks());
    }

    /**
     * The things villagers work with in their new clips (cook, smith, Cartographer): models of their own, never items.
     * On 26.3 this is asked again at every resource reload, off the render thread: each class registers its models
     * under keys it keeps ({@code StandaloneModelKey}) and later reads the baked faces back with
     * {@code getModelManager().getStandaloneModel(key)}.
     */
    // PORT-CHECK: ModelEvent.RegisterStandalone is NeoForge 26.3.0.118's name, read in its sources, never compiled here.
    @SubscribeEvent
    public static void registerPropModels(ModelEvent.RegisterStandalone event) {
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
    }

    /**
     * Muddy wash water in cauldrons farmers have washed in; replaces vanilla's water-cauldron colour (26.3: a block
     * tint source).
     */
    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.BlockTintSources event) {
        event.register(List.of(new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return ClientMuddyCauldrons.waterColor(state, null, null, 0);
            }

            @Override
            public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return ClientMuddyCauldrons.waterColor(state, level, pos, 0);
            }
        }), Blocks.WATER_CAULDRON);
    }
}
