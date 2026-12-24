package com.alex.test.ui.render;

import com.alex.test.DynamicVillages;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The render pipelines and render types the mod's 3D views use on 1.21.11, where GL state (depth mask, cull, blend,
 * colour mask) is no longer set by hand but baked into a {@link RenderPipeline}. Each 1.21.1 state combination the
 * views used is one pipeline here. Also registers them and the {@link GuiSceneRenderer} (the 3D-in-GUI views).
 *
 * <p>Depth works as on 1.21.1: cleared to 1, nearer is smaller, LEQUAL tests.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class UiRender {
    private UiRender() {
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    /** One sampler a draw binds: its name in the shader, the texture and how it is read. */
    public record Texture(String name, GpuTextureView textureView, GpuSampler sampler) {
    }

    // =========================================================================
    // Flat colour (position + colour), as 1.21.1's position-colour shader / RenderType.gui()
    // =========================================================================

    /** Coloured quads, depth tested and written, blended, both sides (1.21.1 RenderType.gui() in a depth band). */
    public static final RenderPipeline QUADS = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(id("pipeline/view_quads"))
            .withDepthWrite(true)
            .withCull(false)
            .build();
    /** As {@link #QUADS}, unblended: always-opaque faces, drawn with the solid features. */
    public static final RenderPipeline QUADS_OPAQUE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(id("pipeline/view_quads_opaque"))
            .withoutBlend()
            .withDepthWrite(true)
            .withCull(false)
            .build();
    /** Coloured see-through quads: depth tested, not written (shells, red boxes). Vanilla's debug quads. */
    public static final RenderPipeline QUADS_SEE_THROUGH = RenderPipelines.DEBUG_QUADS;
    /** Coloured quads drawn over everything (a picked side seen through walls). */
    public static final RenderPipeline QUADS_ON_TOP = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(id("pipeline/view_quads_on_top"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    /** One-pixel lines (1.21.1 DEBUG_LINES), depth tested, not written. */
    public static final RenderPipeline LINES = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(id("pipeline/view_lines"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
            .withCull(false)
            .build();
    /** One-pixel lines over everything. */
    public static final RenderPipeline LINES_ON_TOP = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(id("pipeline/view_lines_on_top"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();

    // =========================================================================
    // Blocks drawn from the mod's own static buffers (the Builder's desk map, the plan's world ghost)
    // =========================================================================

    /** The chunk layers' look without culling: the desk map's camera matrix mirrors, so winding flips. */
    public static final RenderPipeline MAP_SOLID = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/village_map_solid"))
            .withCull(false)
            .build();
    public static final RenderPipeline MAP_CUTOUT = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/village_map_cutout"))
            .withShaderDefine("ALPHA_CUTOUT", 0.5F)
            .withCull(false)
            .build();
    public static final RenderPipeline MAP_TRANSLUCENT = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/village_map_translucent"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    /** The world ghost's first pass: depth only, so the second shows only the nearest faces. */
    public static final RenderPipeline GHOST_DEPTH = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/plan_ghost_depth"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withColorWrite(false, false)
            .build();
    /** The world ghost's second pass: colour where the depth matches, nothing written to depth. */
    public static final RenderPipeline GHOST_COLOR = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/plan_ghost"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    /** Translucent real blocks in a GUI view (1.21.11 has no translucent block pipeline outside the chunk layers). */
    private static final RenderPipeline VIEW_TRANSLUCENT_PIPELINE = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(id("pipeline/view_translucent"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withBlend(BlendFunction.TRANSLUCENT)
            .build();

    // =========================================================================
    // World overlays (client/: debug views, the village border)
    // =========================================================================

    /**
     * Lines of a set width in screen pixels (1.21.1's {@code RenderSystem.lineWidth} with DEBUG_LINES), blended, over
     * everything: vanilla's line shader, POSITION_COLOR_NORMAL_LINE_WIDTH, two vertices a line ({@link WorldLines}).
     */
    public static final RenderPipeline WIDE_LINES_ON_TOP = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(id("pipeline/wide_lines_on_top"))
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();
    /**
     * Textured, tinted see-through quads (position, texture, colour), depth tested and not written, both sides; blend
     * (src alpha, 1 - src alpha) for colour and (0, 1) for alpha: 1.21.1's village border state.
     */
    public static final RenderPipeline TEXTURED_SEE_THROUGH = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(id("pipeline/textured_see_through"))
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA,
                    SourceFactor.ZERO, DestFactor.ONE))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();

    private static final List<RenderPipeline> OWN_PIPELINES = List.of(QUADS, QUADS_OPAQUE, QUADS_ON_TOP, LINES, LINES_ON_TOP,
            MAP_SOLID, MAP_CUTOUT, MAP_TRANSLUCENT, GHOST_DEPTH, GHOST_COLOR, VIEW_TRANSLUCENT_PIPELINE, WIDE_LINES_ON_TOP,
            TEXTURED_SEE_THROUGH);

    // =========================================================================
    // Render types for real blocks replayed through a GUI view (features, see GuiScene)
    // =========================================================================

    /** The block atlas without mipmaps, as inventory icons draw: mip levels shimmered as a view turned. */
    private static final Supplier<GpuSampler> FLAT_ATLAS = () -> RenderSystem.getSamplerCache()
            .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
    /** The block atlas mipmapped, as the world draws it (a far-off map's blocks are a few pixels). */
    private static final Supplier<GpuSampler> MIPPED_ATLAS = () -> RenderSystem.getSamplerCache()
            .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true);

    private static RenderSetup blockSetup(RenderPipeline pipeline, Supplier<GpuSampler> sampler, boolean sort) {
        RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(pipeline)
                .useLightmap()
                .withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS, sampler);
        if (sort) setup.sortOnUpload();
        return setup.createRenderSetup();
    }

    private static RenderType blockType(String name, RenderPipeline pipeline, Supplier<GpuSampler> sampler, boolean sort) {
        return RenderType.create(DynamicVillages.MODID + "_" + name, blockSetup(pipeline, sampler, sort));
    }

    private static final RenderType VIEW_SOLID = blockType("view_solid", RenderPipelines.SOLID_BLOCK, FLAT_ATLAS, false);
    private static final RenderType VIEW_CUTOUT = blockType("view_cutout", RenderPipelines.CUTOUT_BLOCK, FLAT_ATLAS, false);
    private static final RenderType VIEW_TRANSLUCENT = blockType("view_translucent", VIEW_TRANSLUCENT_PIPELINE,
            FLAT_ATLAS, true);

    /**
     * Flat coloured quads in a GUI view, as features (1.21.1 {@code RenderType.gui()} in the view's depth band):
     * opaque ones go with the solid features, blended ones (shadows, marks) after them.
     */
    public static final RenderType FLAT = RenderType.create(DynamicVillages.MODID + "_view_flat",
            RenderSetup.builder(QUADS_OPAQUE).createRenderSetup());
    public static final RenderType FLAT_BLENDED = RenderType.create(DynamicVillages.MODID + "_view_flat_blended",
            RenderSetup.builder(QUADS).createRenderSetup());

    /** The un-mipmapped view type for a quad's chunk layer (1.21.1's RoomSchematicView.viewRenderType). */
    public static RenderType viewType(ChunkSectionLayer layer) {
        return switch (layer) {
            case SOLID -> VIEW_SOLID;
            case CUTOUT -> VIEW_CUTOUT;
            case TRANSLUCENT, TRIPWIRE -> VIEW_TRANSLUCENT;
        };
    }

    // Textures for the mod's own draws (GpuMesh): block atlas + lightmap.
    private static final RenderSetup MAP_TEXTURES = blockSetup(MAP_SOLID, MIPPED_ATLAS, false);
    private static final RenderSetup FLAT_TEXTURES = blockSetup(MAP_SOLID, FLAT_ATLAS, false);

    /** Sampler0 (the block atlas, mipmapped or not) and Sampler2 (the lightmap), for a block draw from a GpuMesh. */
    public static List<Texture> blockTextures(boolean mipped) {
        Map<String, RenderSetup.TextureAndSampler> textures = (mipped ? MAP_TEXTURES : FLAT_TEXTURES).getTextures();
        List<Texture> out = new ArrayList<>(textures.size());
        textures.forEach((name, texture) -> out.add(new Texture(name, texture.textureView(), texture.sampler())));
        return out;
    }

    // =========================================================================
    // Registration
    // =========================================================================

    @SubscribeEvent
    static void registerPipelines(RegisterRenderPipelinesEvent event) {
        for (RenderPipeline pipeline : OWN_PIPELINES) event.registerPipeline(pipeline);
    }

    @SubscribeEvent
    static void registerPictureInPicture(RegisterPictureInPictureRenderersEvent event) {
        event.register(GuiScene.class, GuiSceneRenderer::new);
    }

    /** True once the game can draw (the device and pipelines exist). */
    static boolean canDraw() {
        return RenderSystem.tryGetDevice() != null && Minecraft.getInstance().level != null;
    }
}
