package com.alex.test.ui.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix4fStack;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Renders a {@link GuiScene} into its own colour and depth texture and blits it into the GUI. Vanilla's
 * {@link PictureInPictureRenderer#prepare} with three changes: the pose maps GUI coordinates (so the 1.21.1 views'
 * maths stays as it was), the depth range is wide enough for their z band at any GUI scale, and the view may draw
 * its own GPU meshes in the same pass before and after the features.
 */
final class GuiSceneRenderer extends PictureInPictureRenderer<GuiScene> {
    private @Nullable GpuTexture texture, depthTexture;
    private @Nullable GpuTextureView textureView, depthTextureView;
    private final Projection projection = new Projection();
    private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("TownTopia 3D view");
    private final SubmitNodeStorage storage = new SubmitNodeStorage();
    private @Nullable GpuBuffer lights;

    @Override
    public Class<GuiScene> getRenderStateClass() {
        return GuiScene.class;
    }

    @Override
    protected String getTextureLabel() {
        return "towntopia 3d view";
    }

    @Override
    protected void renderToTexture(GuiScene state, PoseStack poseStack, SubmitNodeCollector collector) {
        // Not used: prepare does the whole job.
    }

    @Override
    public boolean canBeReusedFor(GuiScene state, int textureWidth, int textureHeight) {
        return texture == null || texture.getWidth(0) == textureWidth && texture.getHeight(0) == textureHeight;
    }

    @Override
    public void prepare(GuiScene state, GuiRenderState guiRenderState, FeatureRenderDispatcher dispatcher, int guiScale) {
        int width = (state.x1() - state.x0()) * guiScale;
        int height = (state.y1() - state.y0()) * guiScale;
        if (width <= 0 || height <= 0) return;
        ensureTextures(width, height);
        GpuDevice device = RenderSystem.getDevice();
        device.createCommandEncoder().clearColorAndDepthTextures(texture, GuiRenderer.CLEAR_COLOR, depthTexture, 0.0);
        // The views keep 1.21.1's GUI z band (a few hundred either side of 0), scaled with the GUI.
        float range = 1200F * guiScale;
        projection.setupOrtho(-range, range, width, height, true);
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.ORTHOGRAPHIC);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            PoseStack pose = new PoseStack();
            pose.scale(guiScale, guiScale, guiScale);
            pose.translate(-state.x0(), -state.y0(), 0F);
            GuiScene.Frame frame = new GuiScene.Frame(this, pose, storage, guiScale);
            state.painter().submit(frame);
            try (FeatureRenderDispatcher.PreparedFrame prepared = dispatcher.prepareFrame(storage);
                 RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "TownTopia 3D view", textureView,
                         Optional.empty(), depthTextureView, OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                state.painter().drawBefore(frame, pass);
                FeatureRenderDispatcher.renderAllFeatures(pass, prepared);
                state.painter().drawAfter(frame, pass);
            }
        } finally {
            modelView.popMatrix();
            // As 1.21.1's views left it: the GUI's item light.
            Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        }
        guiRenderState.addBlitToCurrentLayer(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                TextureSetup.singleTexture(textureView, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
                state.pose(), state.x0(), state.y0(), state.x1(), state.y1(),
                0.0F, 1.0F, 1.0F, 0.0F, -1, state.scissorArea(), null));
    }

    private void ensureTextures(int width, int height) {
        if (texture != null && (texture.getWidth(0) != width || texture.getHeight(0) != height)) closeTextures();
        if (texture != null) return;
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> "UI towntopia 3d view texture", 13, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        textureView = device.createTextureView(texture);
        // As NeoForge's PiP: the main target's depth format, so a stencil setting carries over.
        GpuFormat depthFormat = Minecraft.getInstance().gameRenderer.mainRenderTarget().getDepthTexture().getFormat();
        depthTexture = device.createTexture(() -> "UI towntopia 3d view depth", 9, depthFormat, width, height, 1, 1);
        depthTextureView = device.createTextureView(depthTexture);
    }

    /** Writes the two light directions into this renderer's own light buffer and lights with it. */
    void setLights(Vector3fc light0, Vector3fc light1) {
        if (lights == null) {
            lights = RenderSystem.getDevice().createBuffer(() -> "TownTopia 3D view lights",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, Lighting.UBO_SIZE);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, Lighting.UBO_SIZE).putVec3(light0).putVec3(light1).get();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(lights.slice(), data);
        }
        RenderSystem.setShaderLights(lights.slice());
    }

    private void closeTextures() {
        if (texture != null) texture.close();
        if (textureView != null) textureView.close();
        if (depthTexture != null) depthTexture.close();
        if (depthTextureView != null) depthTextureView.close();
        texture = depthTexture = null;
        textureView = depthTextureView = null;
    }

    @Override
    public void close() {
        closeTextures();
        projectionBuffer.close();
        if (lights != null) lights.close();
        lights = null;
        super.close();
    }
}
